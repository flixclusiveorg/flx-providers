import "./vendor/movi.js";
import { relayPath } from "./route.js";
import { HlsSubtitles, parseSrt, pickTrack, shift } from "./subtitles.js";

const PROBE_LIMIT_MS = 10_000;
const START_LIMIT_MS = 40_000;
// The player pauses itself for a moment while it loads.
const SETTLE_MS = 300;
// How long the host may take before the relay tries as well.
const HOST_LEAD_MS = 10_000;
const SYNC_ICON = '<svg viewBox="0 0 24 24" width="18" height="18" fill="currentColor" aria-hidden="true"><path d="M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46C19.54 15.03 20 13.57 20 12c0-4.42-3.58-8-8-8zm0 14c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 7.74C4.46 8.97 4 10.43 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z"/></svg>';

/**
 * Plays the host's link. The only part that knows movi-player.
 * Fires `change` when its state does, `subtitle` when another one shows or its delay changes, `sync` when the viewer wants to sync it, `nosubtitle` with the label of one that does not load, and `local` with what the user did: playPause, seek or speed.
 */
export class Player extends EventTarget {
  link = null;
  state = "empty"; // empty, loading, ready or failed
  error = null;
  isRelayed = false;
  isBlocked = false;
  askHost = async () => null; // Resolves to a subtitle's text, or null.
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
  #files = new Map(); // The address and lines of the subtitles fetched so far, by language.
  #delays = new Map(); // In seconds, by the address that the host gave.
  #failed = new Set(); // Languages that did not load.
  #loading = null; // The language being fetched.
  #picks = 0;
  #hls = new HlsSubtitles(this.#element);
  #isHls = false;
  #subtitle; // The label the viewer picked, or null for off.
  #isPicking = false; // This page picks, not the viewer.
  #activeLang = () => undefined;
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
    this.#element.subtitleOverlay.style.maxWidth = "calc(100% - var(--nj-side, 0px))";
    this.#improveMenu();
    this.#listen();
    container.append(this.#element);
  }

  get element() {
    return this.#element;
  }

  /** The one on screen, or null. Not for those inside the video, which only the player can read. */
  get subtitle() {
    const lang = this.#activeLang();
    const cues = this.#files.get(lang)?.cues;
    if (!cues?.length) return null;
    const { url } = this.#tracks.find(({ srclang }) => srclang === lang).dataset;
    return { url, cues, delay: this.#delays.get(url) ?? 0 };
  }

  /** Later when positive. */
  delaySubtitle(seconds) {
    const delay = Math.round(seconds * 10) / 10 || 0;
    if (!this.subtitle || delay === this.subtitle.delay) return;
    this.#delays.set(this.subtitle.url, delay);
    this.#onSubtitle();
  }

  /** Centers the subtitles in what a panel on the right leaves of the picture. */
  keepClear(width) {
    this.#element.style.setProperty("--nj-side", `${width}px`);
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
    this.#dropSubtitles();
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
    this.#dropSubtitles();
    this.#tracks = tracks;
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
    this.#element.selectSubtitleLang(track.srclang);
    this.#isPicking = false;
  }

  /** The player neither shows that a subtitle is loading nor that it failed, and drops the last one at once. */
  #watchPicks(player) {
    if (Object.hasOwn(player, "selectSubtitleLang")) return;
    const pick = player.selectSubtitleLang.bind(player);
    const list = player.getSubtitleLangs.bind(player);
    this.#activeLang = () => list().find((track) => track.active)?.lang;
    player.getSubtitleLangs = () =>
      this.#loading ? list().map((track) => ({ ...track, active: track.lang === this.#loading, pending: track.lang === this.#loading })) : list();

    player.selectSubtitleLang = async (lang) => {
      const turn = ++this.#picks;
      const isUsers = !this.#isPicking;
      const track = this.#tracks.find(({ srclang }) => srclang === lang);
      this.#loading = track ? lang : null;
      this.#failed.delete(lang);
      this.#element.updateSubtitleTrackMenu();

      const isFetched = !track || (await this.#fetch(player, track, turn));
      if (turn !== this.#picks) return false;
      const isLoaded = isFetched && (await pick(lang));
      if (turn !== this.#picks) return false;
      this.#loading = null;
      if (isLoaded && isUsers) this.#subtitle = track?.label ?? null;
      if (!isLoaded) this.#failed.add(lang);
      this.#element.updateSubtitleTrackMenu();
      if (!isLoaded) this.dispatchEvent(new CustomEvent("nosubtitle", { detail: track?.label }));
      return isLoaded;
    };
  }

  /** From the host first, because many sites refuse the relay. */
  async #fetch(player, { srclang: lang, label, src, dataset }, turn) {
    if (this.#files.has(lang)) return true;
    const host = this.askHost(dataset.url);
    const text =
      (await Promise.race([host, new Promise((resolve) => setTimeout(resolve, HOST_LEAD_MS))])) ||
      (turn === this.#picks && (await fetchText(src))) ||
      (await host);
    if (!text || turn !== this.#picks) return false;
    const file = URL.createObjectURL(new Blob([text]));
    this.#files.set(lang, { file, cues: parseSrt(text) });
    player.addSubtitleTrack({ url: file, lang, label, format: "srt" });
    return true;
  }

  #dropSubtitles() {
    this.#files.forEach(({ file }) => URL.revokeObjectURL(file));
    this.#files.clear();
    this.#failed.clear();
    this.#loading = null;
    this.#picks++;
    this.#onSubtitle();
  }

  #improveMenu() {
    const element = this.#element;
    const draw = element.updateSubtitleTrackMenu;
    element.updateSubtitleTrackMenu = () => {
      draw.call(element);
      const menu = element.shadowRoot?.querySelector(".movi-subtitle-track-list");
      if (!menu) return;
      // Its sliders move in steps of 25.
      menu.querySelectorAll("input[type=range]").forEach((range) => {
        range.step = "1";
        range.value = range.getAttribute("value");
      });
      menu.querySelectorAll("[data-subtitle-lang]").forEach((row) => {
        const { subtitleLang: lang } = row.dataset;
        const spinner = row.querySelector(".movi-subtitle-pending");
        if (spinner) Object.assign(spinner, { title: "Loading", ariaLabel: "Loading" });
        const info = row.querySelector(".movi-subtitle-track-info");
        if (!info || !this.#failed.has(lang)) return;
        info.textContent = "Did not load. Try again";
        Object.assign(info.style, { color: "var(--on-danger)", background: "var(--danger)", borderColor: "transparent" });
      });
      this.#offerSync(menu);
    };
  }

  // Inside the list, because that is all of the menu that shows on a phone.
  #offerSync(list) {
    const { subtitle } = this;
    if (!subtitle || list.querySelector(".movi-sub-cust-back")) return;
    const delay = subtitle.delay ? `${subtitle.delay > 0 ? "+" : "−"}${Math.abs(subtitle.delay).toFixed(1)} s` : "";
    const button = Object.assign(document.createElement("button"), { id: "nj-sync", type: "button", innerHTML: `${SYNC_ICON}<span style="flex: 1">Sync subtitles</span><span>${delay}</span>` });
    button.style.cssText = "all: unset; box-sizing: border-box; position: sticky; top: 4px; z-index: 1; display: flex; align-items: center; gap: 10px; width: calc(100% - 16px); min-height: 44px; margin: 4px 8px 8px; padding: 0 14px; border-radius: 22px; background: var(--container); color: var(--on-container); font-weight: 600; font-size: 14px; cursor: pointer;";
    button.addEventListener("click", (event) => {
      event.stopPropagation();
      this.#element.closeAllBottomMenus();
      this.#element.closeSettingsMenu();
      this.dispatchEvent(new Event("sync"));
    });
    list.prepend(button);
  }

  #onSubtitle() {
    const { subtitle } = this;
    const cues = subtitle ? shift(subtitle.cues, subtitle.delay) : [];
    const { player } = this.#element;
    this.#hls.show(this.#isHls ? cues : []);
    if (subtitle && !this.#isHls) {
      // Not with its own delay, which goes by the old times to find a line and then hides it.
      player._externalSubCues = cues;
      player.videoRenderer.clearSubtitles();
      player.startExternalSubtitles();
    }
    this.#element.updateSubtitleTrackMenu();
    this.dispatchEvent(new Event("subtitle"));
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

async function fetchText(url) {
  try {
    const response = await fetch(url);
    return response.ok ? await response.text() : null;
  } catch {
    return null;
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
