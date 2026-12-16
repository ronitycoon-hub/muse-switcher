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
  "macos/Sources/Updater.swift",
  "ios/MuseSwitcher/DashboardView.swift",
  "android/app/src/main/java/com/fallahibagaskara/museswitcher/UpdateCheck.kt",
  "src/renderer/main.ts",
  "src/mobile/main.ts",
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
  }
  const updater = readFileSync(
    join(process.cwd(), "windows/src-tauri/src/updater.rs"),
    "utf8"
  );
  assert.ok(updater.includes(`api.github.com/repos/${OWN}/releases/latest`));
});
