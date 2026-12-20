package com.fallahibagaskara.museswitcher

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Models and on-disk stores, ported from the iOS app (Models.swift,
 * AccountStore.swift, GroupChatModels.swift, GroupChatStore.swift,
 * Quota.swift). JSON files in the app's private files dir, written
 * atomically (temp file + rename). The backup cookie format is the Mac /
 * iOS PlainCookieBackup format byte for byte in field names, so backups
 * move between all three apps.
 */

val accountPalette = listOf(
    "#3B82F6", "#22C55E", "#F59E0B", "#EF4444",
    "#8B5CF6", "#EC4899", "#14B8A6", "#F97316"
)

fun newId(): String = UUID.randomUUID().toString()

/** One stored cookie; JSON keys match the Mac app's CookieSpec exactly. */
data class StoredCookie(
    var name: String,
    var value: String,
    var domain: String,
    var path: String = "/",
    /** Seconds since epoch, like the Mac/iOS `expirationDate`. */
    var expirationDate: Double? = null,
    var secure: Boolean = false,
    var httpOnly: Boolean = false,
    var sameSite: String? = null,
    var hostOnly: Boolean? = null,
    var session: Boolean? = null
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("name", name); o.put("value", value); o.put("domain", domain)
        o.put("path", path)
        expirationDate?.let { o.put("expirationDate", it) }
        o.put("secure", secure); o.put("httpOnly", httpOnly)
        sameSite?.let { o.put("sameSite", it) }
        hostOnly?.let { o.put("hostOnly", it) }
        session?.let { o.put("session", it) }
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): StoredCookie? {
            val name = o.optString("name")
            if (name.isEmpty()) return null
            return StoredCookie(
                name = name,
                value = o.optString("value"),
                domain = o.optString("domain").ifEmpty { ".muse.ai" },
                path = o.optString("path").ifEmpty { "/" },
                expirationDate = if (o.has("expirationDate") && !o.isNull("expirationDate"))
                    o.optDouble("expirationDate").takeIf { it > 0 } else null,
                secure = o.optBoolean("secure"),
                httpOnly = o.optBoolean("httpOnly"),
                sameSite = o.optString("sameSite").ifEmpty { null },
                hostOnly = if (o.has("hostOnly") && !o.isNull("hostOnly")) o.optBoolean("hostOnly") else null,
                session = if (o.has("session") && !o.isNull("session")) o.optBoolean("session") else null
            )
        }
    }
}

/**
 * One Muse account. The login itself lives in the account's AndroidX
 * WebKit profile (named by this UUID, never reused); [cookies] is only a
 * guarded mirror kept for backup export, exactly as on iOS.
 */
data class MuseAccount(
    var id: String = newId(),
    var name: String,
    var email: String? = null,
    var colorHex: String,
    var cookies: MutableList<StoredCookie> = mutableListOf(),
    var createdAt: Long = System.currentTimeMillis(),
    var lastOpenedAt: Long? = null,
    /**
     * Per-account dedicated proxy (desktop parity). Null in accounts
     * written before this existed and in every plain cookie backup —
     * CookieLogic.exportBackup builds its JSON by hand with no proxy
     * field, deliberately: a backup must never carry proxy settings
     * or credentials. The password inside is KeyStore-encrypted
     * (ProxyPasswordCrypto), never plain text in accounts.json.
     */
    var proxy: AccountProxySettings? = null,
    /**
     * Per-account auto-approve opt-in (v1.7.6), three states: OFF
     * ([autoApprove] false, the default), Filtered ([autoApprove]
     * true, [autoApproveFull] false — danger cards stay manual),
     * Full (both true — every standard one-time Allow/Approve card
     * is clicked, payment/delete/password included; "Always allow"
     * still never). An account that was simply ON before modes
     * existed decodes as Filtered. Local to this device: the plain
     * cookie backup has neither field, so the mode never travels
     * with an export/import.
     */
    var autoApprove: Boolean = false,
    var autoApproveFull: Boolean = false
) {
    /** Badge wording for the account card. */
    val autoApproveModeLabel: String
        get() = if (!autoApprove) L("OFF", "MATI", "关闭") else if (autoApproveFull) "Full" else "Filtered"

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id); o.put("name", name)
        email?.let { o.put("email", it) }
        o.put("colorHex", colorHex)
        o.put("cookies", JSONArray().also { a -> cookies.forEach { a.put(it.toJson()) } })
        o.put("createdAt", createdAt)
        lastOpenedAt?.let { o.put("lastOpenedAt", it) }
        proxy?.let { o.put("proxy", it.toJson()) }
        o.put("autoApprove", autoApprove)
        o.put("autoApproveFull", autoApproveFull)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): MuseAccount? {
            val id = o.optString("id"); if (id.isEmpty()) return null
            val cookies = mutableListOf<StoredCookie>()
            o.optJSONArray("cookies")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { c ->
                    StoredCookie.fromJson(c)?.let { cookies.add(it) }
                }
            }
            return MuseAccount(
                id = id,
                name = o.optString("name").ifEmpty { "Account" },
                email = o.optString("email").ifEmpty { null },
                colorHex = o.optString("colorHex").ifEmpty { accountPalette[0] },
                cookies = cookies,
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                lastOpenedAt = if (o.has("lastOpenedAt")) o.optLong("lastOpenedAt") else null,
                proxy = o.optJSONObject("proxy")?.let { AccountProxySettings.fromJson(it) },
                autoApprove = o.optBoolean("autoApprove", false),
                // Absent in older accounts.json: ON meant Filtered.
                autoApproveFull = o.optBoolean("autoApproveFull", false)
            )
        }
    }
}

// ---- Per-account proxy (iOS Models.swift AccountProxySettings) ----

enum class ProxyType(val raw: String, val label: String) {
    HTTP("http", "HTTP"),
    SOCKS5("socks5", "SOCKS5");

    companion object {
        fun of(s: String): ProxyType =
            values().firstOrNull { it.raw == s.lowercase(Locale.ROOT) } ?: HTTP
    }
}

/**
 * One account's dedicated proxy. [passwordCipher] is the password
 * encrypted with an AndroidKeyStore AES-GCM key (ProxyPasswordCrypto)
 * — accounts.json never holds it in plain text, and the plain cookie
 * backup never holds the proxy at all.
 *
 * Android honesty: androidx.webkit ProxyController is PROCESS-wide
 * ("used by all WebViews in the app"), there is no per-profile proxy
 * API. WebViewManager therefore applies the proxy of the account in
 * use and switches it when the account in use changes; group turns
 * whose members' proxies differ are serialised so no turn ever runs
 * under another account's proxy. iOS, by contrast, is per data store.
 */
data class AccountProxySettings(
    var enabled: Boolean,
    var type: ProxyType,
    var host: String,
    var port: Int,
    var username: String? = null,
    var passwordCipher: String? = null
) {
    /** Switched on AND well-formed; malformed saved data = direct. */
    val isActive: Boolean get() = enabled && validationError() == null
    val hasPassword: Boolean get() = !passwordCipher.isNullOrEmpty()

    fun validationError(): String? = ProxyLogic.validate(host, port, username)

    /** Identity of the effective route, for change detection. */
    val effectiveKey: String
        get() = if (!isActive) "direct"
        else "${type.raw}://${host.lowercase(Locale.ROOT)}:$port|${username ?: ""}"

    /** Card indicator, desktop badge wording; never credentials. */
    val badgeText: String
        get() = if (enabled) L("Dedicated proxy \u00b7 ${type.label} $host:$port", "Proxy khusus \u00b7 ${type.label} $host:$port", "专用代理 \u00b7 ${type.label} $host:$port")
        else L("Proxy off \u00b7 ${type.label} $host:$port", "Proxy mati \u00b7 ${type.label} $host:$port", "代理已关闭 \u00b7 ${type.label} $host:$port")

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("enabled", enabled); o.put("type", type.raw)
        o.put("host", host); o.put("port", port)
        username?.let { o.put("username", it) }
        passwordCipher?.let { o.put("passwordCipher", it) }
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): AccountProxySettings? {
            val host = o.optString("host")
            if (host.isEmpty()) return null
            return AccountProxySettings(
                enabled = o.optBoolean("enabled"),
                type = ProxyType.of(o.optString("type")),
                host = host,
                port = o.optInt("port"),
                username = o.optString("username").ifEmpty { null },
                passwordCipher = o.optString("passwordCipher").ifEmpty { null }
            )
        }
    }
}

/** Proxy field validation + provider-string parsing, mirrored from iOS. */
object ProxyLogic {

    fun validate(host: String, port: Int, username: String?): String? {
        val h = host.trim()
        if (h.isEmpty()) {
            return L("Enter the proxy host \u2014 the address your provider gave you, like gate.example.com or 203.0.113.10.", "Isi host proxy \u2014 alamat yang diberikan provider kamu, seperti gate.example.com atau 203.0.113.10.", "请输入代理主机\u2014\u2014服务商给你的地址，如 gate.example.com 或 203.0.113.10。")
        }
        if (!isValidHost(h)) {
            return L("\"$h\" does not look like a host. Use only the address, without http://, a port, or a path \u2014 for example gate.example.com.", "\"$h\" tidak terlihat seperti host. Pakai alamatnya saja, tanpa http://, port, atau path \u2014 misalnya gate.example.com.", "\"$h\" 不像主机。只填地址，不要 http://、端口或路径\u2014\u2014例如 gate.example.com。")
        }
        if (port !in 1..65535) {
            return L("The port must be a number between 1 and 65535, like 8080 or 1080.", "Port harus angka antara 1 dan 65535, seperti 8080 atau 1080.", "端口必须是 1 到 65535 之间的数字，如 8080 或 1080。")
        }
        if (username != null && username.any { it.isWhitespace() }) {
            return L("The username cannot contain spaces. Copy it exactly as your provider gave it.", "Username tidak boleh mengandung spasi. Salin persis seperti yang diberikan provider kamu.", "用户名不能包含空格。请按服务商给的原样复制。")
        }
        return null
    }

    /** Hostname labels, an IPv4 literal, or an IPv6 literal (no brackets). */
    fun isValidHost(host: String): Boolean {
        if (host.contains(':')) {
            return host.length <= 45 &&
                host.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        }
        if (host.length > 253) return false
        val labels = host.split('.')
        if (labels.isEmpty()) return false
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return false
            if (label.startsWith("-") || label.endsWith("-")) return false
            if (!label.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return false
        }
        if (labels.size == 4 && labels.all { l -> l.all { it.isDigit() } }) {
            return labels.all { (it.toIntOrNull() ?: 256) <= 255 }
        }
        return true
    }

    /**
     * Parses what providers hand out:
     *   protocol://user:pass@host:port, protocol://host:port,
     *   host:port:user:pass, user:pass@host:port (assumed HTTP).
     * Returns settings (enabled, no password cipher yet) + the plain
     * password separately so the caller encrypts it immediately.
     * Parsed by hand, not java.net.URI: URI returns a null host for
     * underscores, which real provider hostnames contain.
     */
    fun parse(raw: String): Pair<AccountProxySettings, String?>? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.contains("://")) {
            val scheme = text.substringBefore("://").lowercase(Locale.ROOT)
            val type = when (scheme) {
                "http" -> ProxyType.HTTP
                "socks5", "socks5h", "socks" -> ProxyType.SOCKS5
                else -> return null
            }
            var rest = text.substringAfter("://")
            rest = rest.substringBefore('/').substringBefore('?').substringBefore('#')
            var username: String? = null
            var password: String? = null
            val at = rest.lastIndexOf('@')
            if (at >= 0) {
                val userinfo = rest.substring(0, at)
                rest = rest.substring(at + 1)
                val colon = userinfo.indexOf(':')
                if (colon < 0) return null
                username = percentDecode(userinfo.substring(0, colon)).ifEmpty { null }
                password = percentDecode(userinfo.substring(colon + 1)).ifEmpty { null }
                if ((username == null) != (password == null)) return null
            }
            val hostPort = splitHostPort(rest) ?: return null
            val settings = AccountProxySettings(
                true, type, hostPort.first, hostPort.second, username)
            if (settings.validationError() != null) return null
            return settings to password
        }
        if (text.contains('@')) return parse("http://$text")
        val parts = text.split(":", limit = 4)
        if (parts.size == 4) {
            val port = parts[1].toIntOrNull() ?: return null
            if (parts[2].isEmpty() || parts[3].isEmpty()) return null
            val settings = AccountProxySettings(
                true, ProxyType.HTTP, parts[0], port, parts[2])
            if (settings.validationError() != null) return null
            return settings to parts[3]
        }
        return null
    }

    private fun splitHostPort(text: String): Pair<String, Int>? {
        if (text.startsWith("[")) {
            val close = text.indexOf(']')
            if (close < 0) return null
            val host = text.substring(1, close)
            val rest = text.substring(close + 1)
            if (!rest.startsWith(":")) return null
            val port = rest.substring(1).toIntOrNull() ?: return null
            return host to port
        }
        val colon = text.lastIndexOf(':')
        if (colon <= 0) return null
        val port = text.substring(colon + 1).toIntOrNull() ?: return null
        return text.substring(0, colon) to port
    }

    /** %XX decoding only; '+' stays a plus (it is not a space here). */
    private fun percentDecode(text: String): String {
        if (!text.contains('%')) return text
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < text.length) {
            if (text[i] == '%' && i + 2 < text.length) {
                val hex = text.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    bytes.add(hex.toByte()); i += 3; continue
                }
            }
            text[i].toString().toByteArray(Charsets.UTF_8).forEach { bytes.add(it) }
            i++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }
}

/**
 * Proxy passwords encrypted with a hardware-backed-when-available
 * AndroidKeyStore AES-GCM key that never leaves the keystore. Stored
 * form is base64(iv):base64(ciphertext) in accounts.json. If the key
 * is ever invalidated (lock-screen change on some devices), decrypt
 * returns null and the user re-enters the password — the safe failure.
 */
object ProxyPasswordCrypto {
    private const val ALIAS = "muse-switcher-proxy-passwords"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String? = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val body = Base64.encodeToString(
            cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        "$iv:$body"
    } catch (e: Exception) {
        null
    }

    fun decrypt(stored: String?): String? {
        if (stored.isNullOrEmpty()) return null
        return try {
            val parts = stored.split(":", limit = 2)
            if (parts.size != 2) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, key(),
                GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }
}

/** Quota reading: base plan plus optional additional-token row (iOS QuotaSnapshot). */
data class QuotaSnapshot(
    var planLabel: String,
    var planValue: String,
    var planSubtext: String? = null,
    var planUsedPercent: Int? = null,
    var extraLabel: String? = null,
    var extraValue: String? = null,
    var extraSubtext: String? = null,
    var extraUsedPercent: Int? = null,
    var checkedAt: Long = System.currentTimeMillis()
) {
    val planRemainingPercent: Int? get() = planUsedPercent?.let { (100 - it).coerceIn(0, 100) }
    val extraRemainingPercent: Int? get() = extraUsedPercent?.let { (100 - it).coerceIn(0, 100) }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("planLabel", planLabel); o.put("planValue", planValue)
        planSubtext?.let { o.put("planSubtext", it) }
        planUsedPercent?.let { o.put("planUsedPercent", it) }
        extraLabel?.let { o.put("extraLabel", it) }
        extraValue?.let { o.put("extraValue", it) }
        extraSubtext?.let { o.put("extraSubtext", it) }
        extraUsedPercent?.let { o.put("extraUsedPercent", it) }
        o.put("checkedAt", checkedAt)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): QuotaSnapshot = QuotaSnapshot(
            planLabel = o.optString("planLabel"),
            planValue = o.optString("planValue"),
            planSubtext = o.optString("planSubtext").ifEmpty { null },
            planUsedPercent = if (o.has("planUsedPercent")) o.optInt("planUsedPercent") else null,
            extraLabel = o.optString("extraLabel").ifEmpty { null },
            extraValue = o.optString("extraValue").ifEmpty { null },
            extraSubtext = o.optString("extraSubtext").ifEmpty { null },
            extraUsedPercent = if (o.has("extraUsedPercent")) o.optInt("extraUsedPercent") else null,
            checkedAt = o.optLong("checkedAt", 0L)
        )
    }
}

// ---- Group chat models (iOS GroupChatModels.swift) ----

enum class GroupChatStatus {
    QUEUED, PREPARING, SENDING, WAITING, DONE, FAILED,
    NEEDS_LOGIN, TIMED_OUT, CANCELLED;

    val label: String
        get() = when (this) {
            QUEUED -> L("Queued", "Antre", "排队中")
            PREPARING -> L("Preparing", "Menyiapkan", "准备中")
            SENDING -> L("Sending", "Mengirim", "发送中")
            WAITING -> L("Waiting for reply", "Nunggu balasan", "等待回复")
            DONE -> L("Done", "Selesai", "已完成")
            FAILED -> L("Failed", "Gagal", "失败")
            NEEDS_LOGIN -> L("Needs sign-in", "Perlu masuk", "需要登录")
            TIMED_OUT -> L("Timed out", "Kedaluwarsa", "超时")
            CANCELLED -> L("Cancelled", "Batal", "已取消")
        }

    val isTerminal: Boolean
        get() = this == DONE || this == FAILED || this == NEEDS_LOGIN ||
            this == TIMED_OUT || this == CANCELLED

    companion object {
        fun of(s: String): GroupChatStatus =
            values().firstOrNull { it.name == s } ?: DONE
    }
}

enum class GroupWorkflowMode(val raw: String) {
    PARALLEL("parallel"),
    REVIEW("review"),
    A2A_RELAY("a2a_relay"),
    // Team chat room (desktop workflowMode "room"): one shared room,
    // an orchestrator, mention routing, and a task board. A room is a
    // GroupChatGroup with this mode, exactly like the desktop store.
    ROOM("room");

    val label: String
        get() = when (this) {
            PARALLEL -> "Parallel"
            REVIEW -> "Review"
            A2A_RELAY -> "A2A relay"
            ROOM -> L("Room", "Ruang", "房间")
        }

    companion object {
        fun of(s: String): GroupWorkflowMode =
            values().firstOrNull { it.raw == s } ?: PARALLEL
    }
}

data class GroupChatMember(var accountId: String, var role: String? = null) {
    fun toJson() = JSONObject().also { o ->
        o.put("accountId", accountId); role?.let { o.put("role", it) }
    }
    companion object {
        fun fromJson(o: JSONObject) = GroupChatMember(
            o.optString("accountId"), o.optString("role").ifEmpty { null }
        )
    }
}

data class GroupSharedSkill(
    var id: String = newId(),
    var name: String = "",
    var description: String = "",
    var content: String = "",
    var enabled: Boolean = true
) {
    fun toJson() = JSONObject().also { o ->
        o.put("id", id); o.put("name", name); o.put("description", description)
        o.put("content", content); o.put("enabled", enabled)
    }
    companion object {
        fun fromJson(o: JSONObject) = GroupSharedSkill(
            o.optString("id").ifEmpty { newId() }, o.optString("name"),
            o.optString("description"), o.optString("content"),
            if (o.has("enabled")) o.optBoolean("enabled") else true
        )
    }
}

/** Prompt and reply text only — never cookies or tokens. */
data class GroupChatMessage(
    var id: String = newId(),
    var isUser: Boolean = false,
    var accountId: String? = null,
    var senderName: String = "",
    var colorHex: String? = null,
    var content: String = "",
    var date: Long = System.currentTimeMillis(),
    var status: GroupChatStatus = GroupChatStatus.DONE,
    var targets: MutableList<String> = mutableListOf(),
    var error: String? = null,
    var stageLabel: String? = null,
    var hopDepth: Int? = null,
    var autoRouted: Boolean = false,
    // Team room fields (desktop GroupChatMessage). Absent in group
    // chats written before rooms existed; defaults keep them readable.
    var replyToId: String? = null,
    var mentions: MutableList<String> = mutableListOf(),
    var reactions: MutableList<TeamReaction> = mutableListOf(),
    var attachments: MutableList<TeamAttachment> = mutableListOf(),
    var pinned: Boolean = false,
    var editedAt: Long? = null
) {
    fun toJson() = JSONObject().also { o ->
        o.put("id", id); o.put("isUser", isUser)
        accountId?.let { o.put("accountId", it) }
        o.put("senderName", senderName)
        colorHex?.let { o.put("colorHex", it) }
        o.put("content", content); o.put("date", date); o.put("status", status.name)
        o.put("targets", JSONArray(targets))
        error?.let { o.put("error", it) }
        stageLabel?.let { o.put("stageLabel", it) }
        hopDepth?.let { o.put("hopDepth", it) }
        o.put("autoRouted", autoRouted)
        replyToId?.let { o.put("replyToId", it) }
        o.put("mentions", JSONArray(mentions))
        o.put("reactions", JSONArray().also { a -> reactions.forEach { a.put(it.toJson()) } })
        o.put("attachments", JSONArray().also { a -> attachments.forEach { a.put(it.toJson()) } })
        o.put("pinned", pinned)
        editedAt?.let { o.put("editedAt", it) }
    }
    companion object {
        fun fromJson(o: JSONObject): GroupChatMessage {
            val targets = mutableListOf<String>()
            o.optJSONArray("targets")?.let { a ->
                for (i in 0 until a.length()) targets.add(a.optString(i))
            }
            val mentions = mutableListOf<String>()
            o.optJSONArray("mentions")?.let { a ->
                for (i in 0 until a.length()) mentions.add(a.optString(i))
            }
            val reactions = mutableListOf<TeamReaction>()
            o.optJSONArray("reactions")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let {
                    reactions.add(TeamReaction.fromJson(it))
                }
            }
            val attachments = mutableListOf<TeamAttachment>()
            o.optJSONArray("attachments")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let {
                    attachments.add(TeamAttachment.fromJson(it))
                }
            }
            return GroupChatMessage(
                id = o.optString("id").ifEmpty { newId() },
                isUser = o.optBoolean("isUser"),
                accountId = o.optString("accountId").ifEmpty { null },
                senderName = o.optString("senderName"),
                colorHex = o.optString("colorHex").ifEmpty { null },
                content = o.optString("content"),
                date = o.optLong("date", 0L),
                status = GroupChatStatus.of(o.optString("status")),
                targets = targets,
                error = o.optString("error").ifEmpty { null },
                stageLabel = o.optString("stageLabel").ifEmpty { null },
                hopDepth = if (o.has("hopDepth")) o.optInt("hopDepth") else null,
                autoRouted = o.optBoolean("autoRouted"),
                replyToId = o.optString("replyToId").ifEmpty { null },
                mentions = mentions,
                reactions = reactions,
                attachments = attachments,
                pinned = o.optBoolean("pinned"),
                editedAt = if (o.has("editedAt")) o.optLong("editedAt") else null
            )
        }
    }
}

// ---- Team room models (desktop TeamMemberProfile / TeamTask / ...) ----

/** One team member's room identity: display name, role, color, photo. */
data class TeamMemberProfile(
    var accountId: String,
    var displayName: String = "",
    var role: String = "",
    var description: String = "",
    var colorHex: String = "#2563eb",
    /** Local photo file name under filesDir/team-avatars, if picked. */
    var avatarFile: String? = null,
    /** Don Cobra: private job brief, sent only in this member's own turns. */
    var brief: String = ""
) {
    fun toJson() = JSONObject().also { o ->
        o.put("accountId", accountId); o.put("displayName", displayName)
        o.put("role", role); o.put("description", description)
        o.put("colorHex", colorHex)
        avatarFile?.let { o.put("avatarFile", it) }
        if (brief.isNotEmpty()) o.put("brief", brief)
    }
    companion object {
        fun fromJson(o: JSONObject) = TeamMemberProfile(
            accountId = o.optString("accountId"),
            displayName = o.optString("displayName"),
            role = o.optString("role"),
            description = o.optString("description"),
            colorHex = o.optString("colorHex").ifEmpty { "#2563eb" },
            avatarFile = o.optString("avatarFile").ifEmpty { null },
            brief = o.optString("brief").take(6000)
        )
    }
}

/** actorId null = the user (desktop TeamReaction actor None = "You"). */
data class TeamReaction(
    var emoji: String,
    var actorId: String? = null,
    var actorName: String = "",
    var createdAt: Long = System.currentTimeMillis()
) {
    fun toJson() = JSONObject().also { o ->
        o.put("emoji", emoji)
        actorId?.let { o.put("actorId", it) }
        o.put("actorName", actorName); o.put("createdAt", createdAt)
    }
    companion object {
        fun fromJson(o: JSONObject) = TeamReaction(
            emoji = o.optString("emoji"),
            actorId = o.optString("actorId").ifEmpty { null },
            actorName = o.optString("actorName"),
            createdAt = o.optLong("createdAt", 0L)
        )
    }
}

/** A file attached to a team message; bytes live in filesDir. */
data class TeamAttachment(
    var id: String = newId(),
    var name: String = "attachment",
    var mimeType: String = "application/octet-stream",
    var sizeBytes: Long = 0,
    /** File name under filesDir/team-attachments/<groupId>/. */
    var fileName: String = ""
) {
    fun toJson() = JSONObject().also { o ->
        o.put("id", id); o.put("name", name); o.put("mimeType", mimeType)
        o.put("sizeBytes", sizeBytes); o.put("fileName", fileName)
    }
    companion object {
        fun fromJson(o: JSONObject) = TeamAttachment(
            id = o.optString("id").ifEmpty { newId() },
            name = o.optString("name").ifEmpty { "attachment" },
            mimeType = o.optString("mimeType")
                .ifEmpty { "application/octet-stream" },
            sizeBytes = o.optLong("sizeBytes"),
            fileName = o.optString("fileName")
        )
    }
}

data class TeamTask(
    var id: String = newId(),
    var title: String = "",
    var description: String = "",
    var status: String = "backlog",
    var ownerId: String? = null,
    var createdById: String? = null,
    var createdByName: String = "",
    var priority: String = "normal",
    var projectTag: String? = null,
    var createdAt: Long = System.currentTimeMillis(),
    var updatedAt: Long = System.currentTimeMillis(),
    var completedAt: Long? = null
) {
    fun toJson() = JSONObject().also { o ->
        o.put("id", id); o.put("title", title); o.put("description", description)
        o.put("status", status)
        ownerId?.let { o.put("ownerId", it) }
        createdById?.let { o.put("createdById", it) }
        o.put("createdByName", createdByName); o.put("priority", priority)
        projectTag?.let { o.put("projectTag", it) }
        o.put("createdAt", createdAt); o.put("updatedAt", updatedAt)
        completedAt?.let { o.put("completedAt", it) }
    }
    companion object {
        fun fromJson(o: JSONObject) = TeamTask(
            id = o.optString("id").ifEmpty { newId() },
            title = o.optString("title"),
            description = o.optString("description"),
            status = TeamLogic.cleanStatus(o.optString("status")) ?: "backlog",
            ownerId = o.optString("ownerId").ifEmpty { null },
            createdById = o.optString("createdById").ifEmpty { null },
            createdByName = o.optString("createdByName"),
            priority = TeamLogic.cleanPriority(o.optString("priority")) ?: "normal",
            projectTag = o.optString("projectTag").ifEmpty { null },
            createdAt = o.optLong("createdAt", 0L),
            updatedAt = o.optLong("updatedAt", 0L),
            completedAt = if (o.has("completedAt")) o.optLong("completedAt") else null
        )
    }
}

data class TeamTaskActivity(
    var id: String = newId(),
    var taskId: String = "",
    var type: String = "",
    var actorId: String? = null,
    var actorName: String = "",
    var summary: String = "",
    var createdAt: Long = System.currentTimeMillis()
) {
    fun toJson() = JSONObject().also { o ->
        o.put("id", id); o.put("taskId", taskId); o.put("type", type)
        actorId?.let { o.put("actorId", it) }
        o.put("actorName", actorName); o.put("summary", summary)
        o.put("createdAt", createdAt)
    }
    companion object {
        fun fromJson(o: JSONObject) = TeamTaskActivity(
            id = o.optString("id").ifEmpty { newId() },
            taskId = o.optString("taskId"),
            type = o.optString("type"),
            actorId = o.optString("actorId").ifEmpty { null },
            actorName = o.optString("actorName"),
            summary = o.optString("summary"),
            createdAt = o.optLong("createdAt", 0L)
        )
    }
}

data class GroupChatGroup(
    var id: String = newId(),
    var name: String = "",
    var members: MutableList<GroupChatMember> = mutableListOf(),
    var sharedContext: String = "",
    var skills: MutableList<GroupSharedSkill> = mutableListOf(),
    var workflowMode: GroupWorkflowMode = GroupWorkflowMode.PARALLEL,
    var maxRelayHops: Int = 2,
    var messages: MutableList<GroupChatMessage> = mutableListOf(),
    var createdAt: Long = System.currentTimeMillis(),
    // Team room only (workflowMode == ROOM).
    var orchestratorId: String? = null,
    var profiles: MutableList<TeamMemberProfile> = mutableListOf(),
    var tasks: MutableList<TeamTask> = mutableListOf(),
    var taskActivity: MutableList<TeamTaskActivity> = mutableListOf()
) {
    val isTeam: Boolean get() = workflowMode == GroupWorkflowMode.ROOM

    fun profileFor(accountId: String?): TeamMemberProfile? =
        profiles.firstOrNull { it.accountId == accountId }

    fun toJson() = JSONObject().also { o ->
        o.put("id", id); o.put("name", name)
        o.put("members", JSONArray().also { a -> members.forEach { a.put(it.toJson()) } })
        o.put("sharedContext", sharedContext)
        o.put("skills", JSONArray().also { a -> skills.forEach { a.put(it.toJson()) } })
        o.put("workflowMode", workflowMode.raw); o.put("maxRelayHops", maxRelayHops)
        o.put("messages", JSONArray().also { a -> messages.forEach { a.put(it.toJson()) } })
        o.put("createdAt", createdAt)
        orchestratorId?.let { o.put("orchestratorId", it) }
        o.put("profiles", JSONArray().also { a -> profiles.forEach { a.put(it.toJson()) } })
        o.put("tasks", JSONArray().also { a -> tasks.forEach { a.put(it.toJson()) } })
        o.put("taskActivity", JSONArray().also { a -> taskActivity.forEach { a.put(it.toJson()) } })
    }
    companion object {
        fun fromJson(o: JSONObject): GroupChatGroup {
            val g = GroupChatGroup(
                id = o.optString("id").ifEmpty { newId() },
                name = o.optString("name"),
                sharedContext = o.optString("sharedContext").take(8000),
                workflowMode = GroupWorkflowMode.of(o.optString("workflowMode")),
                maxRelayHops = o.optInt("maxRelayHops", 2).coerceIn(1, 8),
                createdAt = o.optLong("createdAt", 0L),
                orchestratorId = o.optString("orchestratorId").ifEmpty { null }
            )
            o.optJSONArray("members")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { g.members.add(GroupChatMember.fromJson(it)) }
            }
            o.optJSONArray("skills")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { g.skills.add(GroupSharedSkill.fromJson(it)) }
            }
            o.optJSONArray("messages")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { g.messages.add(GroupChatMessage.fromJson(it)) }
            }
            o.optJSONArray("profiles")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { g.profiles.add(TeamMemberProfile.fromJson(it)) }
            }
            o.optJSONArray("tasks")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { g.tasks.add(TeamTask.fromJson(it)) }
            }
            o.optJSONArray("taskActivity")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { g.taskActivity.add(TeamTaskActivity.fromJson(it)) }
            }
            return g
        }
    }
}

/**
 * One auto-approved click, for the audit log. Time + account + the
 * button label only — never the approval card's text.
 */
data class AutoApproveLogEntry(
    var id: String = newId(),
    var accountId: String,
    var accountName: String,
    var at: Long,
    var label: String
) {
    fun toJson(): JSONObject = JSONObject().also { o ->
        o.put("id", id); o.put("accountId", accountId)
        o.put("accountName", accountName); o.put("at", at); o.put("label", label)
    }
    companion object {
        fun fromJson(o: JSONObject) = AutoApproveLogEntry(
            id = o.optString("id").ifEmpty { newId() },
            accountId = o.optString("accountId"),
            accountName = o.optString("accountName"),
            at = o.optLong("at", 0L),
            label = o.optString("label")
        )
    }
}

// ---- Store ----

class AppStore(context: Context) {
    private val dir: File = context.filesDir
    val accounts = mutableListOf<MuseAccount>()
    val groups = mutableListOf<GroupChatGroup>()
    val quota = mutableMapOf<String, QuotaSnapshot>()
    /** Audit log of auto-approved clicks (newest last, capped at 100). */
    val autoApproveLog = mutableListOf<AutoApproveLogEntry>()

    init {
        readJson("accounts.json")?.optJSONArray("accounts")?.let { a ->
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { o ->
                MuseAccount.fromJson(o)?.let { accounts.add(it) }
            }
        }
        readJson("groups.json")?.optJSONArray("groups")?.let { a ->
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { groups.add(GroupChatGroup.fromJson(it)) }
        }
        // A round interrupted by process death must not come back "waiting"
        // forever: anything non-terminal is honestly marked failed.
        var repaired = false
        for (g in groups) for (m in g.messages) {
            if (!m.isUser && !m.status.isTerminal) {
                m.status = GroupChatStatus.FAILED
                m.error = L("The app closed while this round was running. The prompt may already have been sent — open the account to check the chat.", "Aplikasi ditutup saat ronde ini jalan. Prompt mungkin sudah terkirim — buka akunnya untuk memeriksa chat.", "应用在这一轮运行期间关闭。提示词可能已经发送——打开账号查看聊天。")
                repaired = true
            }
        }
        if (repaired) saveGroups()
        readJson("quota-cache.json")?.let { o ->
            for (key in o.keys()) o.optJSONObject(key)?.let { quota[key] = QuotaSnapshot.fromJson(it) }
        }
        readJson("auto-approve-log.json")?.optJSONArray("entries")?.let { a ->
            for (i in 0 until a.length()) a.optJSONObject(i)?.let {
                autoApproveLog.add(AutoApproveLogEntry.fromJson(it))
            }
        }
    }

    fun account(id: String?): MuseAccount? = accounts.firstOrNull { it.id == id }
    fun group(id: String?): GroupChatGroup? = groups.firstOrNull { it.id == id }

    fun saveAccounts() = writeJson("accounts.json", JSONObject().also { o ->
        o.put("accounts", JSONArray().also { a -> accounts.forEach { a.put(it.toJson()) } })
    })

    fun saveGroups() = writeJson("groups.json", JSONObject().also { o ->
        o.put("groups", JSONArray().also { a -> groups.forEach { a.put(it.toJson()) } })
    })

    fun saveQuota() = writeJson("quota-cache.json", JSONObject().also { o ->
        for ((k, v) in quota) o.put(k, v.toJson())
    })

    /** Appends drained page-side clicks to the audit log. */
    fun appendAutoApproveLog(entries: List<AutoApproveLogEntry>) {
        if (entries.isEmpty()) return
        autoApproveLog.addAll(entries)
        while (autoApproveLog.size > 100) autoApproveLog.removeAt(0)
        writeJson("auto-approve-log.json", JSONObject().also { o ->
            o.put("entries", JSONArray().also { a -> autoApproveLog.forEach { a.put(it.toJson()) } })
        })
    }

    /**
     * Guarded cookie mirror update (iOS AccountStore.updateCookies):
     * never empty-over-good, never lose every auth cookie at once — one
     * partial read must not destroy a good backup mirror.
     */
    fun updateCookieMirror(id: String, fresh: List<StoredCookie>) {
        val acc = account(id) ?: return
        if (fresh.isEmpty() && acc.cookies.isNotEmpty()) return
        val hadAuth = acc.cookies.any { CookieLogic.isAuthCookieName(it.name) }
        val hasAuth = fresh.any { CookieLogic.isAuthCookieName(it.name) }
        if (hadAuth && !hasAuth) return
        val sorted = fresh.sortedWith(compareBy({ it.domain }, { it.path }, { it.name }))
        if (sorted != acc.cookies) {
            acc.cookies = sorted.toMutableList()
            saveAccounts()
        }
    }

    // Pending profile deletions: ProfileStore.deleteProfile only works
    // cleanly when the profile was not touched this process, so deleted
    // UUIDs are recorded and processed at the next startup, before any
    // profile is touched.
    fun pendingProfileDeletions(): List<String> {
        val f = File(dir, "pending-profile-deletions.json")
        if (!f.exists()) return emptyList()
        return try {
            val a = JSONArray(f.readText())
            (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() }
        } catch (e: Exception) { emptyList() }
    }

    fun setPendingProfileDeletions(ids: List<String>) {
        val f = File(dir, "pending-profile-deletions.json")
        if (ids.isEmpty()) { f.delete(); return }
        writeAtomic(f, JSONArray(ids.distinct()).toString())
    }

    fun addPendingProfileDeletions(ids: List<String>) =
        setPendingProfileDeletions(pendingProfileDeletions() + ids)

    /** Team attachment bytes: filesDir/team-attachments/<groupId>/<file>. */
    fun attachmentFile(groupId: String, attachment: TeamAttachment): File =
        File(File(File(dir, "team-attachments"), groupId), attachment.fileName)

    fun attachmentDir(groupId: String): File =
        File(File(dir, "team-attachments"), groupId).apply { mkdirs() }

    /** Member photo: filesDir/team-avatars/<file>. */
    fun avatarFile(profile: TeamMemberProfile): File? =
        profile.avatarFile?.let { File(File(dir, "team-avatars"), it) }

    fun avatarDir(): File = File(dir, "team-avatars").apply { mkdirs() }

    /**
     * The account's photo wherever it is shown: the first photo set for
     * this account in any team, so one upload works everywhere.
     */
    fun accountPhoto(accountId: String?): File? {
        if (accountId == null) return null
        for (g in groups) for (p in g.profiles) {
            if (p.accountId != accountId) continue
            val f = avatarFile(p) ?: continue
            if (f.exists()) return f
        }
        return null
    }

    private fun readJson(name: String): JSONObject? = StoreFiles.readJson(dir, name)

    private fun writeJson(name: String, o: JSONObject) =
        StoreFiles.writeJson(dir, name, o)

    private fun writeAtomic(f: File, text: String) =
        StoreFiles.writeAtomic(dir, f, text)
}
