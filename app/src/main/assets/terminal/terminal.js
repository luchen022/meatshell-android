"use strict";

window.initializeSshTerminal = function (initialFontSize = 13) {
  if (typeof window.Terminal !== "function") throw new Error("找不到 xterm.js");
  if (!window.FitAddon || typeof window.FitAddon.FitAddon !== "function") {
    throw new Error("找不到终端尺寸扩展");
  }

  const container = document.getElementById("terminal");

  const term = new Terminal({
    allowProposedApi: false,
    disableStdin: true,
    fontFamily: "monospace",
    fontSize: initialFontSize,
    scrollback: 3000,
    cursorBlink: true,
    theme: {
      background: "#0d1117",
      foreground: "#d3e1eb",
      cursor: "#78eac8",
      selectionBackground: "#254b4a",
    },
  });
  const fit = new FitAddon.FitAddon();
  term.loadAddon(fit);
  term.open(container);

  let control = false;
  let enabled = false;

  function setControl(armed) {
    control = armed;
    TerminalBridge.controlChanged(armed);
  }

  function send(data) {
    if (!enabled) return;
    if (control) {
      setControl(false);
      if (data.length === 1) {
        const code = data.toUpperCase().charCodeAt(0);
        if (code >= 64 && code <= 95) data = String.fromCharCode(code & 31);
        else if (data === " ") data = "\x00";
        else if (data === "?") data = "\x7f";
      }
    }
    TerminalBridge.input(data);
  }

  term.onData(send);
  term.onBinary(data => {
    if (enabled) TerminalBridge.binaryInput(btoa(data));
  });

  function measureViewport() {
    const width = container.clientWidth;
    const height = container.clientHeight;
    if (width && height) fit.fit();
    return { columns: term.cols, rows: term.rows, width, height };
  }

  // xterm starts at 80×24 when the WebView has not laid out its viewport yet.
  let previousSize = measureViewport();

  function reportSize() {
    const size = measureViewport();
    if (!size.width || !size.height) return;
    if (
      size.columns === previousSize.columns && size.rows === previousSize.rows &&
      size.width === previousSize.width && size.height === previousSize.height
    ) return;

    const firstVisibleLayout = !previousSize.width || !previousSize.height;
    previousSize = size;
    TerminalBridge.resize(size.columns, size.rows, size.width, size.height);
    if (firstVisibleLayout) term.refresh(0, term.rows - 1);
  }

  let requestedFontSize = initialFontSize;
  let previewingFont = false;
  let layoutPending = false;

  function scheduleLayout() {
    if (layoutPending) return;
    layoutPending = true;
    requestAnimationFrame(() => {
      layoutPending = false;
      if (term.options.fontSize !== requestedFontSize) {
        term.options.fontSize = requestedFontSize;
      }
      // Keep the local and remote grids at the same size while the user is pinching.
      if (!previewingFont) reportSize();
    });
  }

  const sequences = {
    Escape: "\x1b",
    Tab: "\t",
    PageUp: "\x1b[5~",
    PageDown: "\x1b[6~",
    Backspace: "\x7f",
    Insert: "\x1b[2~",
    Delete: "\x1b[3~",
  };
  const cursorKeys = {
    ArrowUp: "A",
    ArrowDown: "B",
    ArrowRight: "C",
    ArrowLeft: "D",
    Home: "H",
    End: "F",
  };

  window.sshTerminal = {
    observeSize() {
      window.addEventListener("resize", scheduleLayout);
      if (typeof window.ResizeObserver === "function") {
        new window.ResizeObserver(scheduleLayout).observe(container);
      }
      scheduleLayout();
      term.refresh(0, term.rows - 1);
    },
    fitToViewport: scheduleLayout,
    setFontSize(size, preview) {
      requestedFontSize = size;
      previewingFont = preview;
      scheduleLayout();
    },
    write(encoded) {
      const text = atob(encoded);
      const bytes = Uint8Array.from(text, character => character.charCodeAt(0));
      term.write(bytes, () => TerminalBridge.rendered());
    },
    setEnabled(value) {
      enabled = value;
      term.options.disableStdin = !value;
    },
    focus() {
      term.focus();
    },
    key(name) {
      if (!enabled) return;
      if (name === "Control") {
        setControl(!control);
        return;
      }
      if (Object.prototype.hasOwnProperty.call(cursorKeys, name)) {
        const prefix = term.modes.applicationCursorKeysMode ? "\x1bO" : "\x1b[";
        send(prefix + cursorKeys[name]);
      } else if (Object.prototype.hasOwnProperty.call(sequences, name)) {
        send(sequences[name]);
      }
    },
  };

  return previousSize;
};

if (typeof window.TerminalBridge !== "undefined" && typeof window.TerminalBridge.pageReady === "function") {
  window.TerminalBridge.pageReady();
}
