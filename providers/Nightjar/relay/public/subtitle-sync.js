import { clock } from "./party.js";

const TICK_MS = 100;
const REST_MS = 300;
const HOLD_MS = 450;
const REPEAT_MS = 110;

const CLOSE = "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z";
const STEPS = [
  [-1, "−1", "1 second earlier"],
  [-0.1, "−0.1", "0.1 seconds earlier"],
  [0.1, "+0.1", "0.1 seconds later"],
  [1, "+1", "1 second later"],
];

// It moves into the player in fullscreen, where the page's own styles do not reach.
const STYLE = `
  :host { display: flex; flex-direction: column; min-width: 0; min-height: 0; overflow: hidden; background: var(--surface); color: var(--text); font: 16px/1.4 ui-rounded, "SF Pro Rounded", "Nunito", "Segoe UI Variable Text", system-ui, sans-serif; }
  :host([hidden]) { display: none; }
  :host(.over) { position: fixed; z-index: 2147483000; inset: 0 0 0 auto; width: clamp(280px, 34%, 360px); border-radius: 28px 0 0 28px; }
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  button { font: inherit; color: inherit; border: 0; background: none; cursor: pointer; touch-action: manipulation; -webkit-user-select: none; user-select: none; -webkit-touch-callout: none; }
  :focus-visible { outline: 2px solid var(--accent); outline-offset: -2px; }

  header { display: flex; align-items: flex-start; padding: 8px 8px 4px 20px; }
  header div { flex: 1; min-width: 0; padding-top: 10px; }
  h2, p { margin: 0; }
  h2 { font-size: 1.05rem; line-height: 1.25; }
  p { color: var(--muted); font-size: 0.88rem; }
  #close { flex: none; display: grid; place-items: center; width: 48px; height: 48px; border-radius: 24px; }
  #close svg { width: 24px; height: 24px; fill: currentColor; }

  .view { position: relative; flex: 1; min-height: 0; }
  #lines { position: relative; height: 100%; overflow-y: auto; overscroll-behavior: contain; padding: 24px 0 45%; scrollbar-width: none; -webkit-mask: linear-gradient(transparent, #000 36px calc(100% - 56px), transparent); mask: linear-gradient(transparent, #000 36px calc(100% - 56px), transparent); }
  #lines::-webkit-scrollbar { display: none; }
  .line { display: block; width: 100%; min-height: 48px; padding: 9px 20px; text-align: left; }
  .line span { display: block; width: 100%; font-size: 1.3rem; font-weight: 600; line-height: 1.28; white-space: pre-line; overflow-wrap: anywhere; opacity: 0.38; transform: scale(0.86); transform-origin: 0 50%; transition: opacity 0.3s, transform 0.3s var(--ease); }
  .line small { display: block; font-size: 0.75rem; font-weight: 400; font-variant-numeric: tabular-nums; opacity: 0.7; }
  .line.past span { opacity: 0.72; }
  .line.now span { opacity: 1; transform: none; font-weight: 700; }
  .line:active span { opacity: 0.8; transform: scale(0.83); transition-duration: 0.1s; }
  .line.now:active span { transform: scale(0.96); }
  @media (hover: hover) { .line:not(.now):hover span { opacity: 0.85; } }

  #back { position: absolute; left: 50%; bottom: 12px; min-height: 40px; padding: 0 18px; border-radius: 20px; background: var(--container); color: var(--on-container); font-size: 0.9rem; font-weight: 600; white-space: nowrap; box-shadow: 0 6px 18px rgb(0 0 0 / 0.5); transform: translateX(-50%); transition: opacity 0.2s, transform 0.25s var(--ease), visibility 0.2s; }
  #back.away { opacity: 0; visibility: hidden; transform: translate(-50%, 16px); }

  footer { padding: 8px 12px max(12px, env(safe-area-inset-bottom)); display: grid; justify-items: center; }
  .steps { width: 100%; max-width: 420px; display: grid; grid-template-columns: 1fr 1fr minmax(84px, 1.7fr) 1fr 1fr; gap: 6px; align-items: center; }
  .steps button { min-height: 48px; padding: 0; border-radius: 24px; background: var(--chip); font-weight: 600; font-variant-numeric: tabular-nums; transition: background 0.15s, transform 0.2s var(--ease); }
  .steps button:active { transform: scale(0.92); background: var(--container); }
  output { text-align: center; line-height: 1.2; font-variant-numeric: tabular-nums; }
  output b { display: block; font-size: 1.35rem; }
  output span { color: var(--muted); font-size: 0.82rem; }
  #reset { min-height: 40px; padding: 0 18px; border-radius: 20px; color: var(--accent); font-size: 0.9rem; font-weight: 600; transition: opacity 0.2s; }
  #reset:disabled { opacity: 0.38; color: var(--muted); cursor: default; }
  @media (hover: hover) {
    .steps button:hover { background: #373149; }
    #close:hover, #reset:enabled:hover { background: var(--chip); }
  }

  /* A phone on its side. */
  @media (max-height: 480px) {
    p { display: none; }
    header { padding: 2px 4px 0 16px; }
    footer { padding: 2px 8px max(4px, env(safe-area-inset-bottom)); }
    .steps { gap: 4px; }
    .steps button { min-height: 44px; font-size: 0.9rem; }
    .line { padding-inline: 16px; }
    .line span { font-size: 1.1rem; }
    #lines { padding-top: 12px; }
    #reset { min-height: 32px; }
  }
  @media (prefers-reduced-motion: reduce) { * { transition-duration: 0.01ms !important; } }
`;

/** The subtitles as a list that follows the video. Tapping the line one hears moves them all to fit. Fires `toggle`. */
export class SubtitleSync extends EventTarget {
  #player;
  #host;
  #root;
  #rows = [];
  #cues = null;
  #active = -1;
  #isFollowing = true;
  #restTimer = null;
  #pressed = null; // The time at which a finger went down. The tap itself comes later.

  constructor(host, player) {
    super();
    this.#host = host;
    this.#player = player;
    this.#root = host.attachShadow({ mode: "open" });
    this.#root.innerHTML = `
      <style>${STYLE}</style>
      <header>
        <div><h2>Sync subtitles</h2><p>Tap the line you hear.</p></div>
        <button id="close" type="button" aria-label="Close" title="Close"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="${CLOSE}" /></svg></button>
      </header>
      <div class="view">
        <div id="lines" role="group" aria-label="Subtitle lines"></div>
        <button id="back" class="away" type="button">Back to current line</button>
      </div>
      <footer>
        <div class="steps" role="group" aria-label="Delay"></div>
        <button id="reset" type="button">Reset</button>
      </footer>`;

    const steps = STEPS.map(([seconds, text, name]) => this.#step(seconds, text, name));
    steps.splice(2, 0, document.createElement("output"));
    this.#$(".steps").append(...steps);
    this.#$("#close").addEventListener("click", () => this.close());
    this.#$("#reset").addEventListener("click", () => this.#player.delaySubtitle(0));
    this.#$("#back").addEventListener("click", () => this.#follow());
    this.#listenToLines();

    // Else the player takes them as its own clicks and shortcuts.
    for (const type of ["click", "dblclick", "pointerdown", "pointerup", "pointermove", "mousedown", "mouseup", "mousemove", "touchstart", "touchmove", "touchend", "wheel", "contextmenu", "keydown", "keyup"]) {
      host.addEventListener(type, (event) => event.stopPropagation(), { passive: true });
    }
    host.addEventListener("keydown", (event) => event.key === "Escape" && this.close());
    player.addEventListener("subtitle", () => this.isOpen && this.#update());
    setInterval(() => this.isOpen && this.#tick(), TICK_MS);
  }

  get isOpen() {
    return !this.#host.hidden;
  }

  open() {
    this.#host.hidden = false;
    this.dispatchEvent(new Event("toggle"));
    this.#update();
    this.#follow(true);
    this.#$("#close").focus({ preventScroll: true });
  }

  close() {
    if (!this.isOpen) return;
    this.#host.hidden = true;
    this.dispatchEvent(new Event("toggle"));
  }

  #$(selector) {
    return this.#root.querySelector(selector);
  }

  #update() {
    const { subtitle } = this.#player;
    if (!subtitle) return this.close();
    if (subtitle.cues !== this.#cues) this.#fill(subtitle.cues);
    const { delay } = subtitle;
    const value = Object.assign(document.createElement("b"), { textContent: `${Math.abs(delay).toFixed(1)} s` });
    const side = Object.assign(document.createElement("span"), { textContent: delay > 0 ? "later" : delay < 0 ? "earlier" : "no delay" });
    this.#$("output").replaceChildren(value, side);
    this.#$("#reset").disabled = delay === 0;
    this.#tick();
  }

  #fill(cues) {
    this.#cues = cues;
    this.#active = -1;
    this.#rows = cues.map(({ start, text }) => {
      const row = Object.assign(document.createElement("button"), { type: "button", className: "line", tabIndex: -1 });
      const words = document.createElement("span");
      words.append(Object.assign(document.createElement("small"), { textContent: clock(start * 1000) }), text);
      row.append(words);
      return row;
    });
    this.#rows[0].tabIndex = 0;
    this.#$("#lines").replaceChildren(...this.#rows);
    this.#follow(true);
  }

  #tick() {
    const now = this.#player.element.currentTime - this.#player.subtitle.delay;
    const active = this.#cues.findLastIndex(({ start }) => start <= now);
    if (active === this.#active) return;
    this.#rows.forEach((row, i) => {
      row.classList.toggle("past", i < active);
      row.classList.toggle("now", i === active);
      row.tabIndex = i === Math.max(active, 0) ? 0 : -1;
    });
    this.#active = active;
    if (this.#isFollowing) this.#follow();
    else this.#showBack();
  }

  #follow(isInstant = false) {
    this.#isFollowing = true;
    const lines = this.#$("#lines");
    const row = this.#rows[this.#active];
    const top = row ? row.offsetTop - lines.clientHeight * 0.3 : 0;
    const isFar = Math.abs(top - lines.scrollTop) > lines.clientHeight * 3;
    const isCalm = matchMedia("(prefers-reduced-motion: reduce)").matches;
    lines.scrollTo({ top, behavior: isInstant || isFar || isCalm ? "instant" : "smooth" });
    this.#showBack();
  }

  #isActiveVisible() {
    const lines = this.#$("#lines");
    const row = this.#rows[Math.max(this.#active, 0)];
    return row.offsetTop + row.offsetHeight > lines.scrollTop && row.offsetTop < lines.scrollTop + lines.clientHeight;
  }

  #showBack() {
    this.#$("#back").classList.toggle("away", this.#isFollowing || this.#isActiveVisible());
  }

  #listenToLines() {
    const lines = this.#$("#lines");
    const wander = () => (this.#isFollowing = false);
    lines.addEventListener("wheel", wander, { passive: true });
    lines.addEventListener("touchmove", wander, { passive: true });
    lines.addEventListener("scroll", () => {
      if (this.#isFollowing) return;
      this.#showBack();
      clearTimeout(this.#restTimer);
      this.#restTimer = setTimeout(() => (this.#isFollowing ||= this.#isActiveVisible()), REST_MS);
    });

    lines.addEventListener("pointerdown", () => (this.#pressed = this.#player.element.currentTime));
    lines.addEventListener("click", (event) => {
      const index = this.#rows.indexOf(event.target.closest(".line"));
      if (index < 0) return;
      // A keyboard has no press before its click.
      const heard = event.detail ? (this.#pressed ?? this.#player.element.currentTime) : this.#player.element.currentTime;
      this.#player.delaySubtitle(heard - this.#cues[index].start);
      this.#tick();
      this.#follow();
    });
    lines.addEventListener("keydown", (event) => {
      const by = { ArrowUp: -1, ArrowDown: 1 }[event.key];
      const row = this.#rows[this.#rows.indexOf(this.#root.activeElement) + by];
      if (!row) return;
      event.preventDefault();
      wander();
      row.focus();
    });
  }

  /** One step for a tap, more for as long as it is held. */
  #step(seconds, text, name) {
    const button = Object.assign(document.createElement("button"), { type: "button", textContent: text, ariaLabel: name, title: name });
    const move = () => this.#player.subtitle && this.#player.delaySubtitle(this.#player.subtitle.delay + seconds);
    let timer = null;
    let isHeld = false;
    const stop = () => clearTimeout(timer);
    button.addEventListener("pointerdown", () => {
      isHeld = false;
      const repeat = () => {
        isHeld = true;
        move();
        timer = setTimeout(repeat, REPEAT_MS);
      };
      timer = setTimeout(repeat, HOLD_MS);
    });
    for (const type of ["pointerup", "pointerleave", "pointercancel"]) button.addEventListener(type, stop);
    button.addEventListener("contextmenu", (event) => event.preventDefault());
    button.addEventListener("click", (event) => {
      if (!isHeld || !event.detail) move();
      isHeld = false;
    });
    return button;
  }
}
