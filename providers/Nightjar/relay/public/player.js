import "./vendor/movi.js";
import { relayPath } from "./route.js";
import { HlsSubtitles, pickTrack } from "./subtitles.js";

const PROBE_LIMIT_MS = 10_000;
const START_LIMIT_MS = 40_000;
// The player pauses itself for a moment while it loads.
const SETTLE_MS = 300;

/**
 * Plays the host's link. The only part that knows movi-player.
 * Fires `change` when its state does, `nosubtitle` when the picked one does not load, and `local` with what the user did: playPause, seek or speed.
 */
export class Player extends EventTarget {
  link = null;
  state = "empty"; // empty, loading, ready or failed
  error = null;
  isRelayed = false;
  isBlocked = false;
  askHost = async () => null; // Resolves to a subtitle's text, for sites that refuse the relay.
  #element = document.createElement("movi-player");
  #phase = "idle";
  #isSettingSpeed = false;
  #isMySeek = false;
  #isUserSeek = false;
  #isMeantToPlay = true;
  #canSeek = true;
  #speed = { asked: 1, actual: 1 };
  #attempt = 0;
  #tracks = [];
  #files = new Map(); // Addresses of the subtitles the host sent, by language.
  #picks = 0;
  #hls = new HlsSubtitles(this.#element);
  #subtitle; // The label the viewer picked, or null for off.
  #isPicking = false;
  #isHls = false;
  #startTimer = null;
  #stuckTimer = null;

  constructor(container) {
    super();
    const attributes = {
      controls: "",
      noerrorscreen: "",
      wasmurl: "/vendor/movi.wasm",
      fastseek: "",
      persist: "volume muted",
      persistkey: "nightjar",
      controlslist: "noloop noprev nonext",
    };
    Object.entries(attributes).forEach(([name, value]) => this.#element.setAttribute(name, value));
    this.#listen();
    container.append(this.#element);
  }

  get element() {
    return this.#element;
  }

  playback() {
    const { paused, currentTime, duration, playbackRate } = this.#element;
    return {
      isPlaying: !paused,
      positionMs: currentTime * 1000,
      durationMs: (duration || 0) * 1000,
      // It cannot play as fast as the app can. That is not the user changing the speed.
      speed: playbackRate === this.#speed.actual ? this.#speed.asked : playbackRate,
      isReady: this.state === "ready" && ["playing", "paused", "ended"].includes(this.#phase),
      canSeek: this.#canSeek,
    };
  }

  apply({ speed, isPlaying, positionMs }) {
    if (speed !== undefined) {
      this.#isSettingSpeed = true;
      this.#element.playbackRate = speed;
      this.#isSettingSpeed = false;
      this.#speed = { asked: speed, actual: this.#element.playbackRate };
    }
    // Paused before a seek, because one that starts while playing also ends playing.
    if (isPlaying !== undefined) this.#isMeantToPlay = isPlaying;
    if (isPlaying === false) this.#element.pause();
    if (positionMs !== undefined) {
      this.#isMySeek = true;
      this.#element.currentTime = positionMs / 1000;
    }
    if (isPlaying && !this.isBlocked) this.#play();
  }

  async load(link) {
    const attempt = this.#begin("loading");
    this.link = link;
    this.#element.removeAttribute("sw");
    const isMixed = location.protocol === "https:" && !link.url.startsWith("https:");
    const canRead = !isMixed && (await probe(link.url)).ok;
    if (attempt === this.#attempt) await this.#start(!canRead);
  }

  clear() {
    this.#begin("empty");
    this.link = null;
    this.#element.pause();
    this.#element.replaceChildren();
    this.#hls.show(null);
  }

  #begin(state) {
    clearTimeout(this.#startTimer);
    this.state = state;
    this.error = null;
    this.isBlocked = false;
    this.#canSeek = true;
    this.#isMySeek = false;
    this.#isUserSeek = false;
    this.#changed();
    return ++this.#attempt;
  }

  async #start(isRelayed) {
    const attempt = this.#begin("loading");
    const { url, pass, subtitlePass, subtitles } = this.link;
    const address = isRelayed ? relayPath(pass, url) : url;
    this.isRelayed = isRelayed;
    if (isRelayed) {
      const { ok, status } = await probe(address);
      if (attempt !== this.#attempt) return;
      if (!ok) return this.#fail(status === 403 || status === 401 ? "The video's server refused the link." : "The video's server did not answer.");
    }

    const tracks = subtitles.map((subtitle, i) => {
      const track = document.createElement("track");
      // The player tells tracks apart by language alone, so each needs its own.
      Object.assign(track, { kind: "subtitles", label: subtitle.label, srclang: `${subtitle.label} ${i + 1}` });
      track.src = relayPath(subtitlePass, subtitle.url, "subtitle");
      track.dataset.format = "srt";
      track.dataset.url = subtitle.url;
      return track;
    });
    this.#tracks = tracks;
    this.#files.forEach((file) => URL.revokeObjectURL(file));
    this.#files.clear();
    this.#hls.show(null);
    // As children rather than `src`, or it would keep the subtitles of the last video.
    // The fragment makes each load a new address. It ignores one it already has, as when the host replays a film.
    const source = Object.assign(document.createElement("source"), { src: `${address}#${attempt}` });
    this.#element.replaceChildren(source, ...tracks);
    this.#startTimer = setTimeout(() => this.#onError(), START_LIMIT_MS);
    this.#isMeantToPlay = true;
    this.#play();
  }

  async #play() {
    try {
      await this.#element.play();
    } catch (e) {
      if (e?.name !== "NotAllowedError") return;
      this.isBlocked = true;
      this.#changed();
    }
  }

  #listen() {
    const on = (type, listener) => this.#element.addEventListener(type, listener);
    on("statechange", ({ detail }) => {
      this.#phase = detail;
      // Not `seeked`, which it never fires for HLS.
      if (detail === "seeking") {
        this.#isUserSeek = !this.#isMySeek;
        this.#isMySeek = false;
      } else if (this.#isUserSeek && this.playback().isReady) {
        this.#isUserSeek = false;
        this.#local("seek");
      }
      if (detail === "paused") this.#unstick();
      this.#changed();
    });
    on("canplay", () => {
      if (this.state !== "loading") return;
      clearTimeout(this.#startTimer);
      this.state = "ready";
      this.#changed();
      this.#startSubtitles();
      // A second video does not start by itself.
      setTimeout(() => this.#element.paused && this.#play());
    });
    on("playing", () => {
      this.isBlocked = false;
      this.#changed();
    });
    on("linearmode", () => (this.#canSeek = false));
    on("error", () => this.#onError());
    on("errordisplay", ({ detail }) => this.#onError(detail.canTrySoftware));

    on("subtitletrackchange", () => this.#onSubtitle());

    on("play", () => this.#settle());
    on("pause", () => this.#settle());
    on("ratechange", () => !this.#isSettingSpeed && this.#local("speed"));
  }

  async #startSubtitles() {
    const { player } = this.#element;
    if (!this.#tracks.length || !player) return;
    // It leaves them out for HLS.
    this.#isHls = !player.getSubtitleLangs().length;
    if (this.#isHls) this.#tracks.forEach(({ src, srclang, label }) => player.addSubtitleTrack({ url: src, lang: srclang, label, format: "srt" }));
    this.#watchPicks(player);
    if (this.#subtitle === null) return this.#element.updateSubtitleTrackMenu();
    const track = this.#tracks.find(({ label }) => label === this.#subtitle) ?? pickTrack(this.#tracks, navigator.language);
    this.#isPicking = true;
    await this.#element.selectSubtitleLang(track.srclang);
    this.#isPicking = false;
    this.#element.updateSubtitleTrackMenu();
  }

  /** When a subtitle does not load, the player says nothing, and keeps the last one ticked without showing it. */
  #watchPicks(player) {
    if (Object.hasOwn(player, "selectSubtitleLang")) return;
    const pick = player.selectSubtitleLang.bind(player);
    player.selectSubtitleLang = async (lang) => {
      const turn = ++this.#picks;
      const isLoaded = await pick(lang);
      if (isLoaded || !lang) return isLoaded;
      const isFetched = await this.#fetchFromHost(player, lang);
      if (turn !== this.#picks) return false;
      if (isFetched && (await pick(lang))) return true;
      // Off for now, but the choice still counts for the next video.
      const wanted = this.#subtitle;
      await pick(null);
      this.#subtitle = wanted;
      this.#element.updateSubtitleTrackMenu();
      this.dispatchEvent(new Event("nosubtitle"));
      return false;
    };
  }

  async #fetchFromHost(player, lang) {
    const attempt = this.#attempt;
    const track = this.#tracks.find(({ srclang }) => srclang === lang);
    const text = track && !this.#files.has(lang) ? await this.askHost(track.dataset.url) : null;
    if (!text || attempt !== this.#attempt) return false;
    const file = URL.createObjectURL(new Blob([text]));
    this.#files.set(lang, file);
    player.addSubtitleTrack({ url: file, lang, label: track.label, format: "srt" });
    return true;
  }

  #onSubtitle() {
    if (this.state !== "ready") return;
    const active = this.#element.player?.getSubtitleLangs().find((track) => track.active);
    if (!this.#isPicking) this.#subtitle = active?.label ?? null;
    const track = this.#tracks.find(({ srclang }) => srclang === active?.lang);
    if (this.#isHls) this.#hls.show(this.#files.get(active?.lang) ?? track?.src ?? null);
  }

  /** Asked to play right after a pause, it can stay paused while it says that it plays. */
  #unstick() {
    clearTimeout(this.#stuckTimer);
    this.#stuckTimer = setTimeout(() => {
      const isStuck = this.state === "ready" && this.#phase === "paused" && !this.#element.paused;
      if (isStuck && !this.isBlocked) this.#play();
    }, SETTLE_MS);
  }

  #settle() {
    const { paused } = this.#element;
    // Decided now, because by the time the check below runs the room may have moved on.
    if (paused !== this.#isMeantToPlay) return;
    const attempt = this.#attempt;
    this.isSettling = true;
    setTimeout(() => {
      this.isSettling = false;
      const isUsers = attempt === this.#attempt && paused === this.#element.paused && this.playback().isReady && !this.#element.ended;
      if (!isUsers) return;
      this.#isMeantToPlay = !paused;
      this.#local("playPause");
    }, SETTLE_MS);
  }

  #onError(canTrySoftware = false) {
    if (this.state !== "loading" && this.state !== "ready") return;
    // Some browsers cannot decode HEVC. The player can, only slower.
    if (canTrySoftware && !this.#element.hasAttribute("sw")) {
      this.#element.setAttribute("sw", "");
      this.#start(this.isRelayed);
      return;
    }
    // A playlist can be readable while its videos are not.
    if (!this.isRelayed) this.#start(true);
    else this.#fail("Your browser cannot play this video.");
  }

  #fail(error) {
    this.#begin("failed");
    this.error = error;
    this.#changed();
  }

  #local(change) {
    if (this.state === "ready") this.dispatchEvent(new CustomEvent("local", { detail: change }));
  }

  #changed() {
    this.dispatchEvent(new Event("change"));
  }
}

/** Whether this page may read the file. Asks for two bytes and drops the rest. */
async function probe(url) {
  const abort = new AbortController();
  const timer = setTimeout(() => abort.abort(), PROBE_LIMIT_MS);
  try {
    const { ok, status } = await fetch(url, { headers: { Range: "bytes=0-1" }, signal: abort.signal });
    return { ok, status };
  } catch {
    return { ok: false, status: 0 };
  } finally {
    clearTimeout(timer);
    abort.abort();
  }
}
