"use strict";

const container = document.getElementById("terminal");
const term = new Terminal({
  allowProposedApi: false,
  fontFamily: "monospace",
  fontSize: 13,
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
let previousSize = "";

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

function reportSize() {
  const width = container.clientWidth;
  const height = container.clientHeight;
  if (!width || !height) return;
  fit.fit();
  const size = [term.cols, term.rows, width, height];
  const signature = size.join(",");
  if (signature !== previousSize) {
    previousSize = signature;
    TerminalBridge.resize(...size);
  }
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

term.options.disableStdin = true;
new ResizeObserver(reportSize).observe(container);
requestAnimationFrame(reportSize);
