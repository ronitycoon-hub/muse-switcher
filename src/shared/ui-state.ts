// Small pure helpers for local UI state, shared by the renderer and tests.

export const TOOLBAR_COLLAPSED_KEY = "muse_toolbar_collapsed_v1";

export function parseToolbarCollapsed(raw: string | null | undefined): boolean {
  return raw === "1";
}

export function serializeToolbarCollapsed(collapsed: boolean): string {
  return collapsed ? "1" : "0";
}

/** Returns a new set with the section opened if closed, closed if open. */
export function toggleOpenSection(
  open: ReadonlySet<string>,
  sectionId: string
): Set<string> {
  const next = new Set(open);
  if (next.has(sectionId)) next.delete(sectionId);
  else next.add(sectionId);
  return next;
}
