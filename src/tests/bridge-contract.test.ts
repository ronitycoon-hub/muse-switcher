import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";

const root = path.resolve(__dirname, "../..");
const read = (rel: string) => fs.readFileSync(path.join(root, rel), "utf8");

describe("Desktop bridge contract", () => {
  it("every renderer method has a macOS and a Tauri handler", () => {
    const bridge = read("src/renderer/bridge.ts");
    const swift = read("macos/Sources/AppController.swift");
    const rust = read("windows/src-tauri/src/manager.rs");
    const methods = [...bridge.matchAll(/invoke\("(\w+)"/g)].map((m) => m[1]);
    assert.ok(methods.length >= 90, `only ${methods.length} bridge methods found`);
    for (const method of new Set(methods)) {
      assert.ok(swift.includes(`case "${method}":`), `macOS missing ${method}`);
      assert.ok(rust.includes(`"${method}" =>`), `Tauri missing ${method}`);
    }
  });

  it("macOS team room backend pieces are wired", () => {
    const build = read("scripts/build-app.sh");
    assert.ok(build.includes("TeamEngine.swift"), "TeamEngine not in macOS build");
    const scripts = read("macos/Sources/MuseScripts.swift");
    assert.ok(scripts.includes("const domToMarkdown"), "domToMarkdown missing on macOS");
    assert.ok(scripts.includes("buildAttachFilesJs"), "attach-files JS missing on macOS");
    const main = read("macos/Sources/main.swift");
    assert.ok(main.includes("runningApplications"), "single-instance guard missing on macOS");
  });
});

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
