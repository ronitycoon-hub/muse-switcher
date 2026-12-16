import assert from "node:assert/strict";
import test from "node:test";
import { HELP_SECTIONS, helpList, helpText } from "../shared/help-content";
import {
  parseToolbarCollapsed,
  serializeToolbarCollapsed,
  toggleOpenSection,
} from "../shared/ui-state";

test("toolbar collapsed state round-trips through storage values", () => {
  assert.equal(parseToolbarCollapsed(serializeToolbarCollapsed(true)), true);
  assert.equal(parseToolbarCollapsed(serializeToolbarCollapsed(false)), false);
  assert.equal(parseToolbarCollapsed(null), false);
  assert.equal(parseToolbarCollapsed(undefined), false);
  assert.equal(parseToolbarCollapsed("garbage"), false);
});

test("help accordion toggles one section without mutating the input set", () => {
  const open = new Set(["getting-started"]);
  const added = toggleOpenSection(open, "tasks");
  assert.deepEqual([...added].sort(), ["getting-started", "tasks"]);
  assert.deepEqual([...open], ["getting-started"]);
  const removed = toggleOpenSection(added, "getting-started");
  assert.deepEqual([...removed], ["tasks"]);
});

test("every help section is complete in English, Indonesian, and Chinese", () => {
  const ids = new Set<string>();
  for (const section of HELP_SECTIONS) {
    assert.ok(!ids.has(section.id), `duplicate help id ${section.id}`);
    ids.add(section.id);
    for (const lang of ["en-US", "id-ID", "zh-CN"] as const) {
      assert.ok(helpText(section.title, lang).trim().length > 0, `${section.id} title ${lang}`);
      assert.ok(helpText(section.summary, lang).trim().length > 0, `${section.id} summary ${lang}`);
      const body = helpList(section.body, lang);
      assert.ok(body.length >= 1, `${section.id} body ${lang}`);
      for (const para of body) assert.ok(para.trim().length > 40, `${section.id} short para ${lang}`);
      if (section.bullets) {
        assert.ok(helpList(section.bullets, lang).length >= 2, `${section.id} bullets ${lang}`);
      }
    }
    // Paragraph counts match across languages so no translation is partial.
    assert.equal(section.body.id.length, section.body.en.length, `${section.id} id paragraphs`);
    assert.equal(section.body.zh.length, section.body.en.length, `${section.id} zh paragraphs`);
  }
});

test("help covers every page and the team vs group difference", () => {
  const ids = HELP_SECTIONS.map((s) => s.id);
  for (const required of [
    "dashboard",
    "accounts",
    "team-chat",
    "team-vs-group",
    "tasks",
    "office",
    "group-chat",
    "skills-plugins",
    "skill-sync",
    "sync-backup",
    "phone-link",
    "toolbar",
    "settings",
  ]) {
    assert.ok(ids.includes(required), `missing help section ${required}`);
  }
});

test("indonesian help uses Selesai, never Beres, for done", () => {
  for (const section of HELP_SECTIONS) {
    const idText = [section.title.id, section.summary.id, ...section.body.id].join(" ");
    assert.ok(!/\bBeres\b/.test(idText), `${section.id} uses Beres`);
  }
});
