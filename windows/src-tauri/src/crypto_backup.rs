use crate::models::{
  now_ms, BackupEnvelope, BackupPayload, BackupSummary, CookieSpec, PlainCookieBackup,
  ProxyTestResult, WebDavConfig, WebDavPushResult, WebDavTestResult,
};
use aes_gcm::aead::{Aead, KeyInit};
use aes_gcm::{Aes256Gcm, Nonce};
use base64::engine::general_purpose::STANDARD as B64;
use base64::Engine;
use hmac::Hmac;
use pbkdf2::pbkdf2;
use rand::RngCore;
use serde_json::Value;
use sha2::Sha256;
use std::time::{Duration, Instant};

pub const BACKUP_FORMAT: &str = "muse-switcher-backup-v1";
pub const PBKDF2_ITERATIONS: u32 = 150_000;

pub fn is_muse_allowed_cookie_domain(domain: &str) -> bool {
  let d = domain.trim().trim_start_matches('.').to_lowercase();
  d == "muse.ai"
    || d.ends_with(".muse.ai")
    || d == "meta.com"
    || d.ends_with(".meta.com")
    || d == "facebook.com"
    || d.ends_with(".facebook.com")
}

pub fn normalize_account_proxy(raw: Option<&str>) -> Result<Option<String>, String> {
  let Some(s) = raw else { return Ok(None) };
  let trimmed = s.trim();
  if trimmed.is_empty() {
    return Ok(None);
  }
  let parsed = url::Url::parse(trimmed)
    .map_err(|_| "代理地址格式无效，请使用 http://、https:// 或 socks5://".to_string())?;
  let scheme = parsed.scheme().to_lowercase();
  if !matches!(scheme.as_str(), "http" | "https" | "socks5" | "socks5h") {
    return Err("不支持的代理协议，仅支持 http / https / socks5".to_string());
  }
  if parsed.host_str().unwrap_or("").is_empty() {
    return Err("代理地址缺少主机名".to_string());
  }
  Ok(Some(trimmed.to_string()))
}

pub fn parse_cookie_input(raw: &str) -> Result<Vec<CookieSpec>, String> {
  let text = raw.trim();
  if text.is_empty() {
    return Err("Cookie 内容为空".to_string());
  }
  let mut out: Vec<CookieSpec> = Vec::new();
  if text.starts_with('[') || text.starts_with('{') {
    if let Ok(val) = serde_json::from_str::<Value>(text) {
      let arr = if let Some(a) = val.as_array() {
        Some(a.clone())
      } else {
        val
          .get("cookies")
          .and_then(|c| c.as_array())
          .cloned()
      };
      if let Some(items) = arr {
        for item in items {
          let name = item.get("name").and_then(|v| v.as_str()).unwrap_or("").trim();
          let value = item.get("value").and_then(|v| v.as_str()).unwrap_or("");
          let domain = item
            .get("domain")
            .and_then(|v| v.as_str())
            .unwrap_or(".muse.ai")
            .trim();
          if name.is_empty() || !is_muse_allowed_cookie_domain(domain) {
            continue;
          }
          let path = item.get("path").and_then(|v| v.as_str()).unwrap_or("/");
          let secure = item.get("secure").and_then(|v| v.as_bool()).unwrap_or(true);
          let http_only = item
            .get("httpOnly")
            .or_else(|| item.get("http_only"))
            .and_then(|v| v.as_bool())
            .unwrap_or(false);
          let same_site = item
            .get("sameSite")
            .or_else(|| item.get("same_site"))
            .and_then(|v| v.as_str())
            .map(|s| s.to_string());
          let exp = item
            .get("expirationDate")
            .or_else(|| item.get("expires"))
            .and_then(|v| v.as_f64());
          let session = item.get("session").and_then(|v| v.as_bool());
          out.push(CookieSpec {
            name: name.to_string(),
            value: value.to_string(),
            domain: domain.to_string(),
            path: if path.is_empty() { "/".into() } else { path.into() },
            secure,
            http_only,
            same_site,
            expiration_date: exp,
            host_only: item.get("hostOnly").and_then(|v| v.as_bool()),
            session,
          });
        }
      }
    }
  }

  if out.is_empty() && text.contains('\t') {
    for line in text.lines() {
      let mut l = line.trim();
      if l.is_empty() {
        continue;
      }
      let mut http_only = false;
      if let Some(rest) = l.strip_prefix("#HttpOnly_") {
        http_only = true;
        l = rest;
      } else if l.starts_with('#') {
        continue;
      }
      let cols: Vec<&str> = l.split('\t').collect();
      if cols.len() < 7 {
        continue;
      }
      let domain = cols[0].trim();
      let path = cols[2].trim();
      let secure = cols[3].eq_ignore_ascii_case("true");
      let exp_raw = cols[4].trim().parse::<f64>().unwrap_or(0.0);
      let name = cols[5].trim();
      let value = cols[6];
      if name.is_empty() || !is_muse_allowed_cookie_domain(domain) {
        continue;
      }
      out.push(CookieSpec {
        name: name.to_string(),
        value: value.to_string(),
        domain: domain.to_string(),
        path: if path.is_empty() { "/".into() } else { path.into() },
        secure,
        http_only,
        same_site: None,
        expiration_date: if exp_raw > 0.0 { Some(exp_raw) } else { None },
        host_only: Some(!domain.starts_with('.')),
        session: Some(exp_raw <= 0.0),
      });
    }
  }

  if out.is_empty() && text.contains('=') {
    let header = text
      .strip_prefix("Cookie:")
      .or_else(|| text.strip_prefix("cookie:"))
      .unwrap_or(text);
    for pair in header.split(';') {
      let p = pair.trim();
      if let Some((k, v)) = p.split_once('=') {
        let name = k.trim();
        let val = v.trim();
        if !name.is_empty() {
          out.push(CookieSpec {
            name: name.to_string(),
            value: val.to_string(),
            domain: ".muse.ai".into(),
            path: "/".into(),
            secure: true,
            http_only: false,
            same_site: None,
            expiration_date: None,
            host_only: Some(false),
            session: Some(true),
          });
        }
      }
    }
  }

  if out.is_empty() {
    return Err("未解析到有效的 Muse / Meta Cookie".to_string());
  }
  Ok(out)
}

pub fn format_cookies_export(cookies: &[CookieSpec], format: &str) -> String {
  match format {
    "json" => serde_json::to_string_pretty(cookies).unwrap_or_else(|_| "[]".into()),
    "header" => cookies
      .iter()
      .map(|c| format!("{}={}", c.name, c.value))
      .collect::<Vec<_>>()
      .join("; "),
    _ => {
      let mut lines = vec!["# Netscape HTTP Cookie File".to_string()];
      for c in cookies {
        let dom = if c.domain.starts_with('.') {
          c.domain.clone()
        } else {
          format!(".{}", c.domain)
        };
        let prefix = if c.http_only { "#HttpOnly_" } else { "" };
        let sub = if dom.starts_with('.') { "TRUE" } else { "FALSE" };
        let sec = if c.secure { "TRUE" } else { "FALSE" };
        let exp = c.expiration_date.map(|e| e as i64).unwrap_or(0);
        lines.push(format!(
          "{prefix}{dom}\t{sub}\t{}\t{sec}\t{exp}\t{}\t{}",
          c.path, c.name, c.value
        ));
      }
      lines.join("\n")
    }
  }
}

pub fn summarize_cookie_expiry(cookies: &[CookieSpec]) -> (Option<i64>, bool) {
  let now_sec = (now_ms() as f64) / 1000.0;
  let mut best: Option<f64> = None;
  let mut saw_session = false;
  for c in cookies {
    if let Some(exp) = c.expiration_date {
      if exp > now_sec {
        best = Some(match best {
          Some(prev) => prev.max(exp),
          None => exp,
        });
      }
    } else {
      saw_session = true;
    }
  }
  (best.map(|s| (s * 1000.0) as i64), best.is_none() && saw_session)
}

pub fn extract_email_hint_from_cookies(cookies: &[CookieSpec]) -> Option<String> {
  for c in cookies {
    if let Some(e) = find_email_in_str(&c.value) {
      return Some(e);
    }
    if c.value.contains('.') {
      for seg in c.value.split('.') {
        if let Ok(bytes) = base64::engine::general_purpose::URL_SAFE_NO_PAD.decode(seg) {
          if let Ok(txt) = String::from_utf8(bytes) {
            if let Some(e) = find_email_in_str(&txt) {
              return Some(e);
            }
          }
        }
      }
    }
  }
  None
}

fn find_email_in_str(s: &str) -> Option<String> {
  if !s.contains('@') {
    return None;
  }
  for tok in s.split(|c: char| !c.is_ascii_alphanumeric() && !matches!(c, '.' | '_' | '%' | '+' | '-' | '@')) {
    if let Some((local, dom)) = tok.split_once('@') {
      if !local.is_empty()
        && dom.contains('.')
        && !dom.ends_with(".muse.ai")
        && !dom.ends_with(".meta.com")
        && !dom.ends_with("example.com")
      {
        return Some(tok.to_lowercase());
      }
    }
  }
  None
}

pub struct LegacyChromeAccount {
  pub alias: String,
  pub note: String,
  pub saved_at: i64,
  pub cookies: Vec<CookieSpec>,
}

/// Legacy Chrome extension export (`muse-accounts-YYYY-MM-DD.json`):
/// `{ "profiles": { "<id>": { name, note, savedAt, cookies: [...] } } }`,
/// the same shape the macOS app and the shared TS parser read. Cookies
/// go through the plain-backup sanitizer, so foreign domains and
/// oversized or malformed values never reach the cookie store.
pub fn parse_legacy_chrome_export(raw: &[u8]) -> Result<Vec<LegacyChromeAccount>, String> {
  if raw.len() > PLAIN_BACKUP_MAX_BYTES {
    return Err("Legacy backup file is too large".into());
  }
  let val: Value = serde_json::from_slice(raw)
    .map_err(|_| "Legacy extension export is not valid JSON".to_string())?;
  let profiles = val
    .get("profiles")
    .and_then(|p| p.as_object())
    .ok_or_else(|| "No profiles field from the legacy Chrome extension detected".to_string())?;
  if profiles.len() > PLAIN_BACKUP_MAX_ACCOUNTS {
    return Err("Too many accounts in this legacy backup file".into());
  }
  let mut out = Vec::new();
  for item in profiles.values() {
    let Some(item) = item.as_object() else { continue };
    let raw_cookies = item
      .get("cookies")
      .and_then(|c| c.as_array())
      .map(|a| a.as_slice())
      .unwrap_or(&[]);
    if raw_cookies.len() > PLAIN_BACKUP_MAX_COOKIES_PER_ACCOUNT {
      return Err("Too many cookies in this legacy backup file".into());
    }
    let cookies = raw_cookies
      .iter()
      .filter_map(|c| {
        let name = c.get("name")?.as_str()?.trim();
        if name.is_empty() {
          return None;
        }
        // Chrome reports SameSite=None as "no_restriction".
        let same_site = c.get("sameSite").and_then(|v| v.as_str()).map(|s| {
          if s.eq_ignore_ascii_case("no_restriction") {
            "none".to_string()
          } else {
            s.to_string()
          }
        });
        sanitize_imported_cookie(CookieSpec {
          name: name.to_string(),
          value: c.get("value").and_then(|v| v.as_str()).unwrap_or("").to_string(),
          domain: c
            .get("domain")
            .and_then(|v| v.as_str())
            .filter(|d| !d.trim().is_empty())
            .unwrap_or(".muse.ai")
            .to_string(),
          path: c.get("path").and_then(|v| v.as_str()).unwrap_or("/").to_string(),
          secure: c.get("secure").and_then(|v| v.as_bool()).unwrap_or(true),
          http_only: c.get("httpOnly").and_then(|v| v.as_bool()).unwrap_or(false),
          same_site,
          expiration_date: c.get("expirationDate").and_then(|v| v.as_f64()),
          host_only: c.get("hostOnly").and_then(|v| v.as_bool()),
          session: c.get("session").and_then(|v| v.as_bool()),
        })
      })
      .collect();
    let alias = item
      .get("name")
      .and_then(|v| v.as_str())
      .map(|s| s.trim().chars().take(48).collect::<String>())
      .filter(|s| !s.is_empty())
      .unwrap_or_else(|| "Imported Account".to_string());
    let note = item
      .get("note")
      .and_then(|v| v.as_str())
      .unwrap_or("")
      .trim()
      .chars()
      .take(500)
      .collect();
    let saved_at = item
      .get("savedAt")
      .and_then(|v| v.as_i64().or_else(|| v.as_f64().map(|f| f as i64)))
      .filter(|ms| *ms > 0 && *ms <= now_ms() + 86_400_000)
      .unwrap_or_else(now_ms);
    out.push(LegacyChromeAccount { alias, note, saved_at, cookies });
  }
  if out.is_empty() {
    return Err("No importable accounts in the legacy extension backup".into());
  }
  // Profile ids are opaque; oldest first keeps import order stable.
  out.sort_by(|a, b| a.saved_at.cmp(&b.saved_at).then_with(|| a.alias.cmp(&b.alias)));
  Ok(out)
}

pub const PLAIN_BACKUP_MAX_BYTES: usize = 16 * 1024 * 1024;
const PLAIN_BACKUP_MAX_ACCOUNTS: usize = 500;
const PLAIN_BACKUP_MAX_COOKIES_PER_ACCOUNT: usize = 2000;

fn valid_cookie_name(name: &str) -> bool {
  !name.is_empty()
    && name.len() <= 256
    && name
      .bytes()
      .all(|b| b.is_ascii_graphic() && !b"()<>@,;:\\\"/[]?={}".contains(&b))
}

fn sanitize_imported_cookie(mut c: CookieSpec) -> Option<CookieSpec> {
  c.name = c.name.trim().to_string();
  c.domain = c.domain.trim().to_lowercase();
  if !valid_cookie_name(&c.name) || !is_muse_allowed_cookie_domain(&c.domain) {
    return None;
  }
  if c.value.len() > 8192 || c.value.chars().any(|ch| ch.is_control() || ch == ';') {
    return None;
  }
  c.path = c.path.trim().to_string();
  if c.path.is_empty() {
    c.path = "/".into();
  }
  if !c.path.starts_with('/') || c.path.chars().any(|ch| ch.is_control() || ch == ' ') {
    return None;
  }
  c.same_site = match c
    .same_site
    .as_deref()
    .map(|s| s.trim().to_lowercase())
    .as_deref()
  {
    Some("lax") => Some("lax".into()),
    Some("strict") => Some("strict".into()),
    Some("none") => Some("none".into()),
    _ => None,
  };
  if c.session == Some(true) {
    c.expiration_date = None;
  } else if let Some(exp) = c.expiration_date {
    // Reject non-finite or absurd expiries instead of handing them to
    // the webview cookie store.
    if !exp.is_finite() || exp <= 0.0 || exp > 253_402_300_799.0 {
      c.expiration_date = None;
      c.session = Some(true);
    }
  }
  if c.name.starts_with("__Host-") {
    c.secure = true;
    c.path = "/".into();
    c.host_only = Some(true);
    c.domain = c.domain.trim_start_matches('.').to_string();
  } else if c.name.starts_with("__Secure-") {
    c.secure = true;
  }
  Some(c)
}

fn sanitize_backup_email(raw: Option<String>) -> Option<String> {
  let email = raw?.trim().to_lowercase();
  let (local, domain) = email.split_once('@')?;
  if email.len() > 120
    || local.is_empty()
    || !domain.contains('.')
    || email.chars().any(|ch| ch.is_control() || ch == ' ')
  {
    return None;
  }
  Some(email)
}

/// Parse and validate a plain cookies backup file. Cookies outside the
/// Muse/Meta domains are dropped, matching what export can produce.
pub fn parse_plain_cookie_backup(raw: &[u8]) -> Result<PlainCookieBackup, String> {
  if raw.len() > PLAIN_BACKUP_MAX_BYTES {
    return Err("Backup file is too large".into());
  }
  let mut backup: PlainCookieBackup =
    serde_json::from_slice(raw).map_err(|_| "This is not a plain cookies backup file".to_string())?;
  if backup.app != "Muse Switcher" || backup.version != 1 {
    return Err("Unsupported plain backup format".into());
  }
  if backup.accounts.is_empty() {
    return Err("No accounts in this backup file".into());
  }
  if backup.accounts.len() > PLAIN_BACKUP_MAX_ACCOUNTS {
    return Err("Too many accounts in this backup file".into());
  }
  for account in &mut backup.accounts {
    account.name = account.name.trim().chars().take(48).collect();
    if account.name.is_empty() {
      return Err("An account in this backup file has no name".into());
    }
    account.email = sanitize_backup_email(account.email.take());
    if account.cookies.len() > PLAIN_BACKUP_MAX_COOKIES_PER_ACCOUNT {
      return Err("Too many cookies in this backup file".into());
    }
    account.cookies = std::mem::take(&mut account.cookies)
      .into_iter()
      .filter_map(sanitize_imported_cookie)
      .collect();
  }
  Ok(backup)
}

fn civil_from_days(days: i64) -> (i64, u32, u32) {
  let z = days + 719_468;
  let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
  let doe = (z - era * 146_097) as u64;
  let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
  let y = yoe as i64 + era * 400;
  let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
  let mp = (5 * doy + 2) / 153;
  let d = (doy - (153 * mp + 2) / 5 + 1) as u32;
  let m = if mp < 10 { mp + 3 } else { mp - 9 } as u32;
  (if m <= 2 { y + 1 } else { y }, m, d)
}

/// UTC `yyyy-MM-dd` for the export file name, like the macOS app.
pub fn utc_date_stamp(ms: i64) -> String {
  let (y, m, d) = civil_from_days(ms.div_euclid(86_400_000));
  format!("{y:04}-{m:02}-{d:02}")
}

/// UTC ISO-8601 timestamp for `exportedAt`, like the macOS app.
pub fn iso8601_utc(ms: i64) -> String {
  let secs = ms.div_euclid(1000);
  let (y, mo, d) = civil_from_days(secs.div_euclid(86_400));
  let day_secs = secs.rem_euclid(86_400);
  format!(
    "{y:04}-{mo:02}-{d:02}T{:02}:{:02}:{:02}Z",
    day_secs / 3600,
    (day_secs % 3600) / 60,
    day_secs % 60
  )
}

pub fn encrypt_backup_payload(
  payload: &BackupPayload,
  passphrase: &str,
) -> Result<BackupEnvelope, String> {
  if passphrase.trim().len() < 4 {
    return Err("加密口令至少需要 4 位字符".to_string());
  }
  let plain = serde_json::to_vec(payload).map_err(|e| format!("序列化失败: {e}"))?;
  let mut salt = [0u8; 16];
  let mut iv = [0u8; 12];
  rand::thread_rng().fill_bytes(&mut salt);
  rand::thread_rng().fill_bytes(&mut iv);

  let mut key = [0u8; 32];
  let _ = pbkdf2::<Hmac<Sha256>>(passphrase.as_bytes(), &salt, PBKDF2_ITERATIONS, &mut key);
  let cipher = Aes256Gcm::new_from_slice(&key).map_err(|_| "初始化加密器失败".to_string())?;
  let sealed = cipher
    .encrypt(Nonce::from_slice(&iv), plain.as_ref())
    .map_err(|_| "加密备份失败".to_string())?;
  if sealed.len() < 16 {
    return Err("密文异常".to_string());
  }
  let (ct, tag) = sealed.split_at(sealed.len() - 16);
  let cookie_account_count = payload
    .account_cookies
    .values()
    .filter(|v| !v.is_empty())
    .count();
  Ok(BackupEnvelope {
    format: BACKUP_FORMAT.into(),
    version: 1,
    kdf: "PBKDF2-HMAC-SHA256".into(),
    iterations: PBKDF2_ITERATIONS,
    cipher: "AES-256-GCM".into(),
    salt: B64.encode(salt),
    iv: B64.encode(iv),
    tag: B64.encode(tag),
    ciphertext: B64.encode(ct),
    created_at_ms: now_ms(),
    summary: BackupSummary {
      account_count: payload.accounts.len(),
      cookie_account_count,
      group_count: payload.group_chats.len(),
      skill_count: payload.skills.len(),
      plugin_count: payload.plugins.len(),
    },
  })
}

pub fn decrypt_backup_envelope(raw: &[u8], passphrase: &str) -> Result<BackupPayload, String> {
  let env: BackupEnvelope =
    serde_json::from_slice(raw).map_err(|_| "备份文件格式无效".to_string())?;
  if env.format != BACKUP_FORMAT {
    return Err("不支持的备份文件格式".to_string());
  }
  let salt = B64.decode(&env.salt).map_err(|_| "Salt 解码失败".to_string())?;
  let iv = B64.decode(&env.iv).map_err(|_| "IV 解码失败".to_string())?;
  let tag = B64.decode(&env.tag).map_err(|_| "Tag 解码失败".to_string())?;
  let ct = B64
    .decode(&env.ciphertext)
    .map_err(|_| "密文解码失败".to_string())?;
  if iv.len() != 12 || tag.len() != 16 {
    return Err("备份加密头无效".to_string());
  }
  let mut key = [0u8; 32];
  let _ = pbkdf2::<Hmac<Sha256>>(passphrase.as_bytes(), &salt, env.iterations.max(10_000), &mut key);
  let cipher = Aes256Gcm::new_from_slice(&key).map_err(|_| "解密初始化失败".to_string())?;
  let mut combined = Vec::with_capacity(ct.len() + tag.len());
  combined.extend_from_slice(&ct);
  combined.extend_from_slice(&tag);
  let plain = cipher
    .decrypt(Nonce::from_slice(&iv), combined.as_ref())
    .map_err(|_| "口令错误或备份文件已损坏".to_string())?;
  serde_json::from_slice::<BackupPayload>(&plain).map_err(|_| "解密后内容解析失败".to_string())
}

pub async fn test_proxy_connection(raw_proxy: &str) -> ProxyTestResult {
  let start = Instant::now();
  let norm = match normalize_account_proxy(Some(raw_proxy)) {
    Ok(v) => v,
    Err(e) => {
      return ProxyTestResult {
        ok: false,
        status_code: None,
        latency_ms: 0,
        message: e,
      };
    }
  };
  let mut builder = reqwest::Client::builder()
    .timeout(Duration::from_secs(10))
    .user_agent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
  if let Some(p) = &norm {
    match reqwest::Proxy::all(p) {
      Ok(px) => builder = builder.proxy(px),
      Err(e) => {
        return ProxyTestResult {
          ok: false,
          status_code: None,
          latency_ms: 0,
          message: format!("代理配置无效: {e}"),
        };
      }
    }
  }
  let Ok(client) = builder.build() else {
    return ProxyTestResult {
      ok: false,
      status_code: None,
      latency_ms: 0,
      message: "创建网络客户端失败".into(),
    };
  };
  match client.get("https://muse.ai/").send().await {
    Ok(resp) => {
      let code = resp.status().as_u16() as i32;
      let ms = start.elapsed().as_millis() as i64;
      let ok = code < 500;
      ProxyTestResult {
        ok,
        status_code: Some(code),
        latency_ms: ms,
        message: if ok {
          format!("连接正常（HTTP {code} · {ms} ms）")
        } else {
          format!("服务端返回 HTTP {code}（{ms} ms）")
        },
      }
    }
    Err(e) => ProxyTestResult {
      ok: false,
      status_code: None,
      latency_ms: start.elapsed().as_millis() as i64,
      message: format!("连接失败：{e}"),
    },
  }
}

fn webdav_remote_url(cfg: &WebDavConfig) -> Result<String, String> {
  let base = cfg.url.trim().trim_end_matches('/');
  if !base.starts_with("https://") && !base.starts_with("http://") {
    return Err("请输入有效的 WebDAV 地址（https://...）".into());
  }
  let file = if cfg.filename.trim().is_empty() {
    "muse-switcher-sync.musebackup"
  } else {
    cfg.filename.trim().trim_start_matches('/')
  };
  Ok(format!("{base}/{file}"))
}

pub async fn test_webdav_connection(cfg: &WebDavConfig) -> Result<WebDavTestResult, String> {
  let base = cfg.url.trim();
  if !base.starts_with("https://") && !base.starts_with("http://") {
    return Err("请输入有效的 WebDAV 地址".into());
  }
  let client = reqwest::Client::builder()
    .timeout(Duration::from_secs(12))
    .build()
    .map_err(|e| e.to_string())?;
  let mut req = client.request(
    reqwest::Method::from_bytes(b"PROPFIND").unwrap_or(reqwest::Method::HEAD),
    base,
  );
  req = req.header("Depth", "0");
  if !cfg.username.is_empty() {
    req = req.basic_auth(&cfg.username, Some(&cfg.password));
  }
  let resp = req.send().await.map_err(|e| format!("WebDAV 连接失败：{e}"))?;
  let code = resp.status().as_u16() as i32;
  let ok = code < 400 || code == 405;
  Ok(WebDavTestResult {
    ok,
    status_code: Some(code),
    message: if ok {
      format!("WebDAV 连接成功（HTTP {code}）")
    } else {
      format!("WebDAV 认证或路径失败（HTTP {code}）")
    },
  })
}

pub async fn push_encrypted_webdav(
  cfg: &WebDavConfig,
  payload: &BackupPayload,
  passphrase: &str,
) -> Result<WebDavPushResult, String> {
  let remote = webdav_remote_url(cfg)?;
  let env = encrypt_backup_payload(payload, passphrase)?;
  let body = serde_json::to_vec_pretty(&env).map_err(|e| e.to_string())?;
  let size_bytes = body.len();
  let client = reqwest::Client::builder()
    .timeout(Duration::from_secs(20))
    .build()
    .map_err(|e| e.to_string())?;
  let mut req = client
    .put(&remote)
    .header("Content-Type", "application/json")
    .body(body);
  if !cfg.username.is_empty() {
    req = req.basic_auth(&cfg.username, Some(&cfg.password));
  }
  let resp = req.send().await.map_err(|e| format!("WebDAV 上传失败：{e}"))?;
  if !resp.status().is_success() {
    return Err(format!("WebDAV 上传失败（HTTP {}）", resp.status().as_u16()));
  }
  Ok(WebDavPushResult {
    ok: true,
    remote_url: remote,
    account_count: env.summary.account_count,
    size_bytes,
  })
}

pub async fn pull_encrypted_webdav(
  cfg: &WebDavConfig,
  passphrase: &str,
) -> Result<BackupPayload, String> {
  let remote = webdav_remote_url(cfg)?;
  let client = reqwest::Client::builder()
    .timeout(Duration::from_secs(20))
    .build()
    .map_err(|e| e.to_string())?;
  let mut req = client.get(&remote);
  if !cfg.username.is_empty() {
    req = req.basic_auth(&cfg.username, Some(&cfg.password));
  }
  let resp = req.send().await.map_err(|e| format!("WebDAV 拉取失败：{e}"))?;
  if !resp.status().is_success() {
    return Err(format!("WebDAV 拉取失败（HTTP {}）", resp.status().as_u16()));
  }
  let bytes = resp.bytes().await.map_err(|e| e.to_string())?;
  decrypt_backup_envelope(&bytes, passphrase)
}

#[cfg(test)]
mod tests {
  use super::*;

  #[test]
  fn plain_backup_round_trip_and_domain_filter() {
    // Shape the macOS app writes: nil optionals are omitted entirely.
    let raw = br#"{
      "app": "Muse Switcher", "version": 1,
      "exportedAt": "2026-12-16T04:35:00Z",
      "accounts": [{
        "name": "Alice", "email": " Alice@Example.com ",
        "cookies": [
          {"name": "session", "value": "abc", "domain": ".muse.ai", "path": "/",
           "secure": true, "httpOnly": true, "sameSite": "lax",
           "expirationDate": 1893456000.0, "hostOnly": false, "session": false},
          {"name": "evil", "value": "x", "domain": ".other-site.com", "path": "/",
           "secure": true, "httpOnly": false},
          {"name": "__Host-token", "value": "y", "domain": ".muse.ai", "path": "/app",
           "secure": false, "httpOnly": true, "session": true}
        ]
      }, {"name": "Bob", "cookies": []}]
    }"#;
    let backup = parse_plain_cookie_backup(raw).unwrap();
    assert_eq!(backup.accounts.len(), 2);
    assert_eq!(backup.accounts[0].email.as_deref(), Some("alice@example.com"));
    assert_eq!(backup.accounts[1].email, None);
    let cookies = &backup.accounts[0].cookies;
    assert_eq!(cookies.len(), 2);
    assert_eq!(cookies[0].name, "session");
    assert_eq!(cookies[1].domain, "muse.ai");
    assert_eq!(cookies[1].path, "/");
    assert!(cookies[1].secure);
    assert_eq!(cookies[1].expiration_date, None);
    let encoded = serde_json::to_string(&backup).unwrap();
    assert_eq!(parse_plain_cookie_backup(encoded.as_bytes()).unwrap(), backup);
  }

  #[test]
  fn legacy_export_parses_profiles_and_filters_cookies() {
    // Real legacy shape: profiles keyed by id, Chrome cookie fields.
    let raw = br#"{
      "profiles": {
        "p_2": {"id": "p_2", "name": "Second", "note": "n2", "savedAt": 1700000001000,
          "cookies": []},
        "p_1": {"id": "p_1", "name": " First ", "note": " main ", "savedAt": 1700000000000,
          "cookies": [
            {"name": "sid", "value": "fake-session", "domain": ".muse.ai", "path": "/",
             "secure": true, "httpOnly": true, "sameSite": "no_restriction",
             "expirationDate": 1893456000.0, "hostOnly": false, "session": false},
            {"name": "evil", "value": "x", "domain": ".other-site.com", "path": "/",
             "secure": true, "httpOnly": false},
            {"name": "bad name", "value": "x", "domain": ".muse.ai", "path": "/"},
            {"name": "__Host-token", "value": "y", "domain": ".muse.ai", "path": "/app",
             "secure": false, "httpOnly": true, "session": true}
          ]}
      }
    }"#;
    let accounts = parse_legacy_chrome_export(raw).unwrap();
    assert_eq!(accounts.len(), 2);
    // Oldest profile first, alias/note trimmed.
    assert_eq!(accounts[0].alias, "First");
    assert_eq!(accounts[0].note, "main");
    assert_eq!(accounts[0].saved_at, 1_700_000_000_000);
    let cookies = &accounts[0].cookies;
    assert_eq!(cookies.len(), 2);
    assert_eq!(cookies[0].name, "sid");
    assert!(cookies[0].http_only);
    assert_eq!(cookies[0].same_site.as_deref(), Some("none"));
    assert_eq!(cookies[1].domain, "muse.ai");
    assert_eq!(cookies[1].path, "/");
    assert!(cookies[1].secure);
    assert_eq!(accounts[1].alias, "Second");
    assert!(accounts[1].cookies.is_empty());
  }

  #[test]
  fn legacy_export_rejects_bad_shapes_and_caps() {
    assert!(parse_legacy_chrome_export(b"not json").is_err());
    assert!(parse_legacy_chrome_export(br#"{"accounts":[]}"#).is_err());
    assert!(parse_legacy_chrome_export(br#"[]"#).is_err());
    assert!(parse_legacy_chrome_export(br#"{"profiles":{}}"#).is_err());
    assert!(parse_legacy_chrome_export(br#"{"profiles":{"p":42}}"#).is_err());
    // Cookie-count cap per account.
    let many = format!(
      r#"{{"profiles":{{"p":{{"name":"A","cookies":[{}]}}}}}}"#,
      vec![r#"{"name":"c","value":"v","domain":".muse.ai"}"#; PLAIN_BACKUP_MAX_COOKIES_PER_ACCOUNT + 1]
        .join(",")
    );
    assert!(parse_legacy_chrome_export(many.as_bytes()).is_err());
    // Oversized cookie values are dropped, not stored.
    let big = format!(
      r#"{{"profiles":{{"p":{{"name":"A","cookies":[{{"name":"c","value":"{}","domain":".muse.ai"}}]}}}}}}"#,
      "x".repeat(8193)
    );
    let accounts = parse_legacy_chrome_export(big.as_bytes()).unwrap();
    assert!(accounts[0].cookies.is_empty());
  }

  #[test]
  fn plain_backup_rejects_wrong_format() {
    assert!(parse_plain_cookie_backup(b"{}").is_err());
    assert!(parse_plain_cookie_backup(
      br#"{"app":"Other","version":1,"exportedAt":"x","accounts":[{"name":"A","cookies":[]}]}"#
    )
    .is_err());
    assert!(parse_plain_cookie_backup(
      br#"{"app":"Muse Switcher","version":2,"exportedAt":"x","accounts":[{"name":"A","cookies":[]}]}"#
    )
    .is_err());
    assert!(parse_plain_cookie_backup(
      br#"{"app":"Muse Switcher","version":1,"exportedAt":"x","accounts":[]}"#
    )
    .is_err());
  }

  #[test]
  fn utc_stamps() {
    assert_eq!(utc_date_stamp(0), "1970-01-01");
    assert_eq!(iso8601_utc(0), "1970-01-01T00:00:00Z");
    assert_eq!(iso8601_utc(1_766_000_100_000), "2025-12-17T19:35:00Z");
    assert_eq!(utc_date_stamp(1_766_000_100_000), "2025-12-17");
  }
}
