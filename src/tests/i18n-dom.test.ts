import assert from "node:assert/strict";
import test from "node:test";
import { translateToChinese, translateToIndonesian, translateZhToEn } from "../renderer/i18n-dom";

test("translateZhToEn translates core Settings, Sidebar, and dynamic quota strings", () => {
  assert.equal(translateZhToEn("软件更新与自动升级"), "Software Updates");
  assert.equal(translateZhToEn("检查更新"), "Check for Updates");
  assert.equal(translateZhToEn("常规与保活"), "General & Memory");
  assert.equal(translateZhToEn("释放内存"), "Free RAM");
  assert.equal(translateZhToEn("剩余 77 天"), "77d left");
  assert.equal(translateZhToEn("已使用 100%"), "100% used");
  assert.equal(translateZhToEn("3 账号 · 2 已预热"), "3 accounts · 2 warm");
  assert.equal(translateZhToEn("已释放 2 个后台容器内存"), "Freed 2 background WebView(s)");
  // Fork: native error strings
  assert.equal(translateZhToEn("账号不存在"), "Account not found");
  assert.equal(translateZhToEn("注入失败"), "Injection failed");
  // Never corrupt user names or already-English text
  assert.equal(translateZhToEn("Jenny"), "Jenny");
  assert.equal(translateZhToEn("Muse Switcher"), "Muse Switcher");
});

test("native notices translate to English and Indonesian", () => {
  assert.equal(translateZhToEn("已保存账号配置"), "Account settings saved");
  assert.equal(translateZhToEn("已复制 3 条 Cookie（netscape）"), "Copied 3 cookies (netscape)");
  assert.equal(translateZhToEn("发现新版本 v1.9.0"), "New version v1.9.0 available");
  assert.equal(translateToIndonesian("已保存账号配置"), "Pengaturan akun tersimpan");
  assert.equal(translateToIndonesian("消息内容不能为空"), "Pesan tidak boleh kosong");
});

test("team UI English translates to Chinese", () => {
  assert.equal(translateToChinese("Team chat"), "团队聊天");
  assert.equal(translateToChinese("Waiting for you"), "等待你处理");
  assert.equal(translateToChinese("3 members · Orchestrator Roxxane"), "3 名成员 · 协调者 Roxxane");
  assert.equal(translateToChinese("Wisnu"), "Wisnu");
});
