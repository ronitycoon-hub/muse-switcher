import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";

// Updates and downloads must point at this fork's own repository, never
// at the upstream/intermediate forks (attribution links in README fork
// notices are separate and intentionally not scanned here).
const OWN = "wisnurafi/muse-switcher";
const OLD = ["fallahibagaskara/muse-switcher", "lucaisgrowing/muse-switcher"];

const FILES = [
  "windows/src-tauri/src/updater.rs",
  "windows/src-tauri/src/models.rs",
  "windows/src-tauri/src/manager.rs",
  "windows/src-tauri/src/relay.rs",
  "macos/Sources/Updater.swift",
  "macos/Sources/Models.swift",
  "macos/Sources/AppController.swift",
  "macos/Sources/RelayService.swift",
  "ios/MuseSwitcher/DashboardView.swift",
  "android/app/src/main/java/com/fallahibagaskara/museswitcher/UpdateCheck.kt",
  "src/renderer/main.ts",
  "src/mobile/main.ts",
  "src/mobile/transport.ts",
  "README.md",
  "README.id.md",
  "README.zh-CN.md",
  "docs/index.html",
  "docs/zh.html",
  "docs/llms.txt",
];

test("update and download endpoints point at the own repository", () => {
  for (const file of FILES) {
    const text = readFileSync(join(process.cwd(), file), "utf8");
    // README fork notices credit the upstream repos; strip those lines.
    const scanned = text
      .split("\n")
      .filter(
        (line) =>
          !/fork|upstream|credited/i.test(line) &&
          !/^\[(fallahibagaskara|lucaisgrowing)\/muse-switcher\]/.test(line.trim())
      )
      .join("\n");
    for (const old of OLD) {
      assert.ok(
        !scanned.includes(`github.com/${old}`) &&
          !scanned.includes(`api.github.com/repos/${old}`),
        `${file} still points updates/downloads at ${old}`
      );
    }
    // Phone Link pairing must open this fork's own Pages site, never the
    // upstream fork's (the QR carries relay room + E2EE key in the hash).
    assert.ok(
      !scanned.includes("fallahibagaskara.github.io") &&
        !scanned.includes("lucaisgrowing.github.io"),
      `${file} still points Phone Link at an upstream Pages site`
    );
  }
  const updater = readFileSync(
    join(process.cwd(), "windows/src-tauri/src/updater.rs"),
    "utf8"
  );
  assert.ok(updater.includes(`api.github.com/repos/${OWN}/releases/latest`));
  const renderer = readFileSync(
    join(process.cwd(), "src/renderer/main.ts"),
    "utf8"
  );
  assert.ok(
    renderer.includes(
      'mobileBaseUrl: "https://wisnurafi.github.io/muse-switcher/mobile/"'
    )
  );
});
