import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";

const root = path.resolve(__dirname, "../..");
const read = (rel: string) => fs.readFileSync(path.join(root, rel), "utf8");

describe("Plain cookies backup bridge contract", () => {
  it("renderer, macOS, and Tauri handlers all expose both methods", () => {
    const bridge = read("src/renderer/bridge.ts");
    const swift = read("macos/Sources/AppController.swift");
    const rust = read("windows/src-tauri/src/manager.rs");
    for (const method of ["exportAllCookies", "importPlainBackup"]) {
      assert.ok(bridge.includes(`invoke("${method}")`), `bridge missing ${method}`);
      assert.ok(swift.includes(`case "${method}":`), `macOS missing ${method}`);
      assert.ok(rust.includes(`"${method}" =>`), `Tauri missing ${method}`);
    }
  });

  it("NSIS installer ships English, Indonesian, and SimpChinese", () => {
    const conf = JSON.parse(read("windows/src-tauri/tauri.conf.json"));
    const nsis = conf.bundle.windows.nsis;
    assert.deepEqual(nsis.languages, ["English", "Indonesian", "SimpChinese"]);
    assert.equal(nsis.displayLanguageSelector, true);
    const custom = nsis.customLanguageFiles.Indonesian;
    const langFile = read(path.join("windows/src-tauri", custom));
    const lines = langFile.trim().split("\n");
    assert.ok(lines.length >= 28);
    for (const line of lines) {
      assert.match(line, /^LangString \w+ \$\{LANG_INDONESIAN\} ".+"$/);
    }
    assert.ok(!/[^\x00-\x7f]/.test(conf.bundle.shortDescription));
  });
});
