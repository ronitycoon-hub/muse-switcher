import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";
import vm from "node:vm";

// The identity probe ships as a JS string inside the Rust (Linux/Windows)
// and Swift (macOS) sources. Extract and run the real script against a
// fake page so the upstream-error detection is tested at its actual seam.
function extractProbe(file: string, startMarker: string, endMarker: string): string {
  const src = fs.readFileSync(path.join(process.cwd(), file), "utf8");
  const start = src.indexOf(startMarker);
  assert.ok(start >= 0, `probe start not found in ${file}`);
  const bodyStart = start + startMarker.length;
  const end = src.indexOf(endMarker, bodyStart);
  assert.ok(end > bodyStart, `probe end not found in ${file}`);
  return src.slice(bodyStart, end);
}

const probes: Array<[string, string]> = [
  [
    "tauri (Linux/Windows)",
    extractProbe(
      "windows/src-tauri/src/muse_scripts.rs",
      'pub const IDENTITY_PROBE_JS: &str = r####"',
      '"####;'
    ),
  ],
  [
    "macos",
    extractProbe("macos/Sources/MuseScripts.swift", 'static let identityProbeJs: String = #"""', '"""#'),
  ],
];

interface FakePage {
  bodyText: string;
  contentType?: string;
  hasComposer?: boolean;
  hostname?: string;
  pathname?: string;
}

function runProbe(script: string, page: FakePage): Record<string, unknown> {
  const composer = page.hasComposer
    ? [{ disabled: false, getBoundingClientRect: () => ({ width: 400 }) }]
    : [];
  const sandbox: Record<string, unknown> = {
    location: {
      hostname: page.hostname ?? "muse.ai",
      pathname: page.pathname ?? "/",
    },
    document: {
      readyState: "complete",
      contentType: page.contentType ?? "text/html",
      body: { innerText: page.bodyText },
      querySelectorAll: () => composer,
      querySelector: () => null,
    },
    localStorage: { getItem: () => null },
    self: {},
    console,
  };
  sandbox.window = sandbox;
  const out = vm.runInNewContext(script, sandbox) as string;
  return JSON.parse(out) as Record<string, unknown>;
}

const SSL_TIMEOUT = "AsyncSocketException: SSL connect timed out after 7998ms, type = Timed out";

describe("identity probe upstream error detection", () => {
  for (const [name, script] of probes) {
    it(`${name}: flags the plain-text SSL timeout body as upstreamError`, () => {
      const res = runProbe(script, { bodyText: SSL_TIMEOUT, contentType: "text/plain" });
      assert.equal(res.upstreamError, SSL_TIMEOUT);
    });

    it(`${name}: flags a short text/plain error body even without known wording`, () => {
      const res = runProbe(script, {
        bodyText: "upstream connect error or disconnect/reset before headers",
        contentType: "text/plain",
      });
      assert.match(String(res.upstreamError ?? ""), /upstream connect error/);
    });

    it(`${name}: does not flag a normal page with a composer`, () => {
      const res = runProbe(script, {
        bodyText: `Chat history ${SSL_TIMEOUT}`,
        contentType: "text/html",
        hasComposer: true,
      });
      assert.equal(res.upstreamError ?? "", "");
    });

    it(`${name}: does not flag long HTML pages that merely mention an error`, () => {
      const res = runProbe(script, {
        bodyText: `${"Some article text. ".repeat(60)}${SSL_TIMEOUT}`,
        contentType: "text/html",
      });
      assert.equal(res.upstreamError ?? "", "");
    });

    it(`${name}: does not flag other hosts`, () => {
      const res = runProbe(script, {
        bodyText: SSL_TIMEOUT,
        contentType: "text/plain",
        hostname: "example.com",
      });
      assert.equal(res.upstreamError ?? "", "");
    });
  }
});
