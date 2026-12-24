import { canControl, host, isHost, shouldPlay, SyncEngine, waitingNames } from "./sync.js";

const TICK_MS = 1_000;
const STALL_REPORT_MS = 600;
const OFFER_LIMIT_MS = 15_000;
const SUBTITLE_LIMIT_MS = 15_000;

/** `Title (2008)` for a film, `Title S1E2` for a show. */
export const label = ({ title, year, season, episode }) => {
  if (episode != null) return `${title} S${season}E${episode}`;
  return year ? `${title} (${year})` : title;
};
const keyOf = (media) => media && JSON.stringify([media.type, media.title, media.season, media.episode]);

/** Keeps the player in step with the room, like PartyController.kt. Fires `status`, `about` and `announce`. */
export class Party extends EventTarget {
  /** What the host's app knows of the title, or null. */
  about = null;
  #session;
  #player;
  #engine = new SyncEngine();
  #media = null;
  #link = "none"; // none, asked, missing or here
  #askTimer = null;
  #ticker;
  #hostId = null;
  #isAligned = false;
  #isKnownToPlay = false;
  #stalledSince = null;
  #presence = null;

  constructor(session, player) {
    super();
    this.#session = session;
    this.#player = player;
    player.askHost = (url) => this.#askSubtitle(url);
    session.addEventListener("room", ({ detail }) => this.#onRoom(detail));
    session.addEventListener("offer", ({ detail }) => this.#onOffer(detail));
    player.addEventListener("change", () => this.step());
    player.addEventListener("local", ({ detail }) => this.#onLocalChange(detail));
    this.#ticker = setInterval(() => this.step(), TICK_MS);
  }

  stop() {
    clearInterval(this.#ticker);
    clearTimeout(this.#askTimer);
  }

  ask() {
    const { room } = this.#session;
    if (!room?.media) return;
    this.#link = "asked";
    this.#session.send({ type: "ask", season: room.media.season, episode: room.media.episode });
    clearTimeout(this.#askTimer);
    this.#askTimer = setTimeout(() => {
      if (this.#link === "asked") this.#link = "missing";
      this.step();
    }, OFFER_LIMIT_MS);
    this.step();
  }

  step() {
    const { room, isConnected } = this.#session;
    if (!isConnected) this.#presence = null;
    if (room && isConnected) {
      this.#follow(room);
      this.#align();
    }
    this.dispatchEvent(new CustomEvent("status", { detail: this.#status() }));
  }

  #onRoom(notice) {
    if (notice && ["seeked", "paused", "media"].includes(notice.kind)) this.#engine.allowCorrection();
    this.step();
  }

  // Asks again when the title or the host is another one.
  #follow(room) {
    const media = keyOf(room.media);
    const isNewHost = this.#hostId !== room.hostId;
    this.#hostId = room.hostId;
    if (media === this.#media) {
      if (isNewHost && this.#link !== "here") this.ask();
      return;
    }
    this.#media = media;
    this.about = null;
    this.dispatchEvent(new Event("about"));
    this.#link = "none";
    this.#isAligned = false;
    this.#isKnownToPlay = false;
    this.#player.clear();
    if (media) this.ask();
  }

  // The host also sends a link unasked, after moving to another one.
  #onOffer(offer) {
    const { room } = this.#session;
    const isCurrent = (offer.season ?? null) === room?.media?.season && (offer.episode ?? null) === room?.media?.episode;
    if (!isCurrent) return;
    if (offer.about) {
      this.about = offer.about;
      this.dispatchEvent(new Event("about"));
    }
    if (!offer.url) {
      if (this.#link === "asked") this.#link = "missing";
      return this.step();
    }
    const isSame = this.#link === "here" && offer.url === this.#player.link?.url && this.#player.state !== "failed";
    this.#link = "here";
    if (!isSame) {
      this.#isAligned = false;
      this.#player.load(offer);
    }
  }

  /** The text of a subtitle, fetched by the host's app, or null. */
  #askSubtitle(url) {
    return new Promise((resolve) => {
      const done = (text) => {
        clearTimeout(timer);
        this.#session.removeEventListener("subtitle", listener);
        resolve(text);
      };
      const listener = ({ detail }) => detail.url === url && done(detail.text);
      const timer = setTimeout(() => done(null), SUBTITLE_LIMIT_MS);
      this.#session.addEventListener("subtitle", listener);
      this.#session.send({ type: "askSubtitle", url });
    });
  }

  #align() {
    const playback = this.#player.playback();
    const now = performance.now();
    if (this.#player.state === "failed" || this.#link !== "here") {
      this.#isKnownToPlay = false;
      return this.#present(false, this.#link === "asked");
    }
    if (playback.isReady && !this.#player.isBlocked) {
      this.#stalledSince = null;
      this.#isKnownToPlay = true;
    } else {
      this.#stalledSince ??= now;
    }
    const isStalled = this.#stalledSince !== null && now - this.#stalledSince >= STALL_REPORT_MS;
    this.#present(this.#isKnownToPlay, this.#isKnownToPlay ? isStalled : !this.#player.isBlocked);

    if (this.#player.isSettling || !playback.isReady) return;
    this.#player.apply(this.#engine.reconcile(playback, this.#session.room, now));
    this.#isAligned = true;
  }

  #onLocalChange(change) {
    const { room, isConnected } = this.#session;
    if (!room || !isConnected || !this.#isAligned) return;
    const control = this.#engine.toPublish(change, this.#player.playback(), room, performance.now());
    if (control && canControl(room)) {
      this.#session.send(control);
    } else if (control) {
      this.#engine.allowCorrection();
      this.dispatchEvent(new CustomEvent("announce", { detail: `${host(room)?.name ?? "The host"} has locked the controls` }));
    }
    this.step();
  }

  /** Buffering without watching means still opening. The room only waits for that when the title is new. */
  #present(isWatching, isBuffering) {
    const next = { type: "presence", isWatching, isBuffering };
    if (JSON.stringify(next) === JSON.stringify(this.#presence)) return;
    this.#presence = next;
    this.#session.send(next);
  }

  /** What to tell the guest: `text`, and maybe `hint`, `action`, `isBusy` or `isQuiet`. Null when all is well. */
  #status() {
    const { room, isConnected } = this.#session;
    if (!room) return { text: "Joining the party…", isBusy: true };
    if (!isConnected) return { text: "Reconnecting…", isBusy: true, isQuiet: this.#isKnownToPlay };
    const leader = host(room);
    if (isHost(room) || !leader || leader.isWeb) {
      const text = "Everyone on the app has left";
      if (this.#link !== "here") return { text, hint: "The party goes on when someone joins from Flixclusive." };
    }
    const name = leader?.name ?? "the host";
    if (!room.media) return { text: `Waiting for ${name} to pick something`, isBusy: true };
    if (this.#link === "asked") return { text: `Getting ${name}'s link…`, isBusy: true };
    if (this.#link !== "here") {
      return { text: `${name} isn't sharing a link`, hint: `Ask ${name} to turn on “Share my stream link” in Nightjar.`, action: "retry" };
    }
    if (this.#player.state === "failed") return { text: this.#player.error, hint: "Try the Flixclusive app.", action: "retry" };
    if (this.#player.isBlocked) return { text: "Your browser is waiting for you", action: "play" };
    if (this.#player.state === "loading") return { text: "Opening the video…", isBusy: true };
    const waiting = waitingNames(room);
    if (waiting.length && room.playing) return { text: `Waiting for ${waiting.join(", ")}`, isBusy: true, isQuiet: true };
    if (this.#player.isRelayed && shouldPlay(room)) return { text: `Playing through ${name}'s relay`, isQuiet: true, isCalm: true };
    return null;
  }
}

export function clock(ms) {
  const seconds = Math.floor(ms / 1000);
  const [h, m, s] = [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60];
  const tail = `${String(m).padStart(h ? 2 : 1, "0")}:${String(s).padStart(2, "0")}`;
  return h ? `${h}:${tail}` : tail;
}
