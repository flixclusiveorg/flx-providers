const SHOWN_MS = 7_000;
const MAX_LINES = 5;

// It lives inside the player, where the page's own styles do not reach.
const STYLE = `
  .nj { width: min(340px, 80vw); font: 16px/1.4 ui-rounded, "SF Pro Rounded", system-ui, sans-serif; color: #eae6f5; display: grid; gap: 6px; }
  .nj p { margin: 0; justify-self: end; max-width: 100%; padding: 6px 12px; border-radius: 14px; background: rgb(19 17 26 / .8); overflow-wrap: anywhere; animation: nj-line ${SHOWN_MS}ms both; }
  .nj p b { color: #b9a7ff; margin-right: 6px; }
  .nj.open p { animation: none; }
  .nj form { display: none; }
  .nj.open form { display: block; }
  .nj input { width: 100%; box-sizing: border-box; min-height: 44px; padding: 10px 14px; border: 0; border-radius: 12px; font: inherit; color: inherit; background: #292536; }
  .nj input:focus-visible { outline: 2px solid #b9a7ff; }
  @keyframes nj-line { 0% { opacity: 0; transform: translateY(8px) } 4%, 90% { opacity: 1; transform: none } 100% { opacity: 0 } }
  @media (prefers-reduced-motion: reduce) { @keyframes nj-line { 0%, 95% { opacity: 1 } 100% { opacity: 0 } } }
`;
const ICON = '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M20 2H4a2 2 0 0 0-2 2v18l4-4h14a2 2 0 0 0 2-2V4a2 2 0 0 0-2-2z"/></svg>';

/** Chat on top of the video, for as long as the chat beside it is out of sight. */
export class FullscreenChat {
  #player;
  #root = document.createElement("div");
  #input = document.createElement("input");
  #isShown = false;
  #isPanelHidden = false;

  constructor(player, onSend) {
    this.#player = player;
    this.#root.className = "nj";
    const style = document.createElement("style");
    style.textContent = STYLE;
    const form = document.createElement("form");
    Object.assign(this.#input, { placeholder: "Message", maxLength: 300, autocomplete: "off" });
    this.#input.setAttribute("aria-label", "Message");
    form.append(this.#input);
    this.#root.append(style, form);

    form.addEventListener("submit", (event) => {
      event.preventDefault();
      if (this.#input.value.trim()) onSend(this.#input.value.trim());
      this.#input.value = "";
      this.#toggle(false);
    });
    this.#input.addEventListener("keydown", (event) => {
      event.stopPropagation();
      if (event.key === "Escape") this.#toggle(false);
    });
    this.#input.addEventListener("blur", () => this.#toggle(false));

    player.addControl({ id: "chat", label: "Chat", icon: ICON, hotkey: "Enter", screen: "fullscreen", onSelect: () => this.#toggle(true) });
    player.addEventListener("fullscreenchange", () => this.#update());
  }

  setPanelHidden(isHidden) {
    this.#isPanelHidden = isHidden;
    this.#update();
  }

  #update() {
    this.#show(this.#isPanelHidden || document.fullscreenElement !== null);
  }

  add(name, text) {
    if (!this.#isShown) return;
    const line = document.createElement("p");
    if (name) line.append(Object.assign(document.createElement("b"), { textContent: name }));
    line.append(text);
    line.addEventListener("animationend", () => line.remove());
    this.#root.lastElementChild.before(line);
    const lines = this.#root.querySelectorAll("p");
    if (lines.length > MAX_LINES) lines[0].remove();
  }

  #show(isShown) {
    if (isShown === this.#isShown) return;
    this.#isShown = isShown;
    if (isShown) {
      this.#player.showOverlay({ id: "chat", content: this.#root, placement: "bottom-end" });
    } else {
      this.#player.hideOverlay("chat");
      this.#root.querySelectorAll("p").forEach((line) => line.remove());
    }
  }

  #toggle(isOpen) {
    if (this.#root.classList.contains("open") === isOpen) return;
    this.#root.classList.toggle("open", isOpen);
    if (isOpen) this.#input.focus();
    else this.#player.focus();
  }
}
