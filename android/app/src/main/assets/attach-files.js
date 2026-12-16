(() => {
  try {
    const files = __MUSE_FILES_JSON__;
    if (!Array.isArray(files) || files.length === 0) {
      return JSON.stringify({ ok: true, method: 'none', count: 0 });
    }
    const made = files.map((item) => {
      const binary = atob(item.dataBase64 || '');
      const bytes = new Uint8Array(binary.length);
      for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
      return new File([bytes], item.name || 'attachment', {
        type: item.mimeType || 'application/octet-stream',
        lastModified: Date.now(),
      });
    });
    const transfer = new DataTransfer();
    for (const file of made) transfer.items.add(file);

    const inputs = Array.from(document.querySelectorAll('input[type="file"]'))
      .filter((input) => !input.disabled);
    for (const input of inputs) {
      try {
        input.files = transfer.files;
        input.dispatchEvent(new Event('input', { bubbles: true }));
        input.dispatchEvent(new Event('change', { bubbles: true }));
        if (input.files && input.files.length === made.length) {
          return JSON.stringify({ ok: true, method: 'file-input', count: made.length });
        }
      } catch (_) {}
    }

    const composers = Array.from(document.querySelectorAll(
      'textarea, [contenteditable="true"], [role="textbox"]'
    )).filter((el) => {
      const r = el.getBoundingClientRect();
      return r.width >= 80 && r.height >= 16 && !el.disabled && !el.readOnly;
    });
    composers.sort((a, b) => b.getBoundingClientRect().bottom - a.getBoundingClientRect().bottom);
    const composer = composers[0];
    if (!composer) {
      return JSON.stringify({ ok: false, error: 'No composer found for attachments' });
    }
    composer.focus();
    let paste;
    try {
      paste = new ClipboardEvent('paste', { bubbles: true, cancelable: true });
      Object.defineProperty(paste, 'clipboardData', { value: transfer });
    } catch (_) {
      paste = new Event('paste', { bubbles: true, cancelable: true });
      Object.defineProperty(paste, 'clipboardData', { value: transfer });
    }
    const pasteHandled = !composer.dispatchEvent(paste);
    if (pasteHandled) {
      return JSON.stringify({ ok: true, method: 'paste', count: made.length });
    }
    let drop;
    try {
      drop = new DragEvent('drop', { bubbles: true, cancelable: true, dataTransfer: transfer });
    } catch (_) {
      drop = new Event('drop', { bubbles: true, cancelable: true });
      Object.defineProperty(drop, 'dataTransfer', { value: transfer });
    }
    const dropHandled = !composer.dispatchEvent(drop);
    return JSON.stringify({
      ok: dropHandled,
      method: dropHandled ? 'drop' : 'none',
      count: made.length,
      error: dropHandled ? '' : 'The Muse composer did not accept the attachments',
    });
  } catch (error) {
    return JSON.stringify({ ok: false, error: String(error && error.message || error) });
  }
})();
