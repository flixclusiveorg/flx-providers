const CUE = /(\d+):(\d{2}):(\d{2})[.,](\d{3})\s*-->\s*(\d+):(\d{2}):(\d{2})[.,](\d{3})/;
const TICK_MS = 100;

/** The track to start with: the viewer's language, else the first. */
export function pickTrack(tracks, language) {
  const name = new Intl.DisplayNames("en", { type: "language" }).of(language.split("-")[0]).toLowerCase();
  const own = new RegExp(`^(${language.split("-")[0]}|${name.slice(0, 3)}|${name})\\b`, "i");
  return tracks.find(({ label }) => own.test(label.trim())) ?? tracks[0] ?? null;
}

/** Reads the SRT that the relay hands out. */
export function parseSrt(text) {
  return text.split(/\n{2,}/).flatMap((block) => {
    const lines = block.split("\n");
    const at = lines.findIndex((line) => CUE.test(line));
    if (at < 0) return [];
    const [h1, m1, s1, ms1, h2, m2, s2, ms2] = CUE.exec(lines[at]).slice(1).map(Number);
    const words = lines.slice(at + 1).join("\n").replace(/<[^>]*>|\{\\[^}]*\}/g, "").trim();
    return words ? [{ start: h1 * 3600 + m1 * 60 + s1 + ms1 / 1000, end: h2 * 3600 + m2 * 60 + s2 + ms2 / 1000, text: words }] : [];
  });
}

/** Draws subtitles over HLS. The player lists and loads them there, but never shows them. */
export class HlsSubtitles {
  #element;
  #line = document.createElement("div");
  #cues = [];
  #src = null;

  constructor(element) {
    this.#element = element;
    Object.assign(this.#line.style, {
      position: "absolute",
      inset: "auto 5% 12%",
      textAlign: "center",
      whiteSpace: "pre-line",
      font: "500 clamp(18px, 3.2cqw, 40px)/1.35 system-ui, sans-serif",
      color: "#fff",
      textShadow: "0 1px 3px rgb(0 0 0 / .9), 0 0 2px rgb(0 0 0 / .9)",
      pointerEvents: "none",
      zIndex: 2,
    });
    setInterval(() => this.#draw(), TICK_MS);
  }

  /** `src` is null when there is nothing to draw. */
  async show(src) {
    if (src === this.#src) return;
    this.#src = src;
    this.#cues = [];
    if (!src) return;
    (this.#element.shadowRoot ?? this.#element).append(this.#line);
    const text = await fetch(src).then((response) => (response.ok ? response.text() : ""), () => "");
    if (src === this.#src) this.#cues = parseSrt(text);
  }

  #draw() {
    const now = this.#cues.length ? this.#element.currentTime : 0;
    const text = this.#cues.filter(({ start, end }) => start <= now && now < end).map((cue) => cue.text).join("\n");
    if (this.#line.textContent !== text) this.#line.textContent = text;
  }
}
