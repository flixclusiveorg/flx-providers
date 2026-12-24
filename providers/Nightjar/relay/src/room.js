import { toSrt } from "./subtitles.js";

export const MAX_MEMBERS = 8;
export const STALL_MS = 15_000;
export const OFFLINE_MS = 30_000;
export const EMPTY_ROOM_MS = 30 * 60_000;

const MAX_NAME = 24;
const MAX_CHAT = 300;
const ONE_EMOJI = /^\p{RGI_Emoji}$/v;

export class Room {
  constructor(saved = {}) {
    this.members = [];
    this.banned = [];
    this.hostId = null;
    this.awayHostId = null; // Lost the role by dropping out, and gets it back on return.
    this.isLocked = false;
    this.media = null;
    this.mediaAt = null;
    this.playing = false;
    this.positionMs = 0;
    this.speed = 1;
    this.at = 0;
    this.emptySince = null;
    Object.assign(this, saved);
  }

  has(id) {
    return this.members.some((m) => m.id === id);
  }

  /** A browser has no link to share, so it only hosts when nobody else is left. */
  join(id, name, now, isWeb = false) {
    if (this.banned.includes(id)) return "kicked";
    this.#settle(now);

    const known = this.#member(id);
    if (known) {
      Object.assign(known, { name: cleanName(name), offlineSince: null });
    } else {
      if (this.members.length >= MAX_MEMBERS && id !== this.awayHostId) return "full";
      this.members.push({
        id,
        name: cleanName(name),
        isWeb,
        isWatching: false,
        isBuffering: false,
        stalledSince: null,
        offlineSince: null,
      });
    }
    if (!isWeb && this.#member(this.hostId)?.isWeb) this.hostId = id;
    if (id === this.awayHostId) {
      this.hostId = id;
      this.awayHostId = null;
    }
    this.hostId ??= id;
    this.emptySince = null;
    return null;
  }

  disconnect(id, now) {
    const member = this.#member(id);
    if (!member) return;
    this.#settle(now);
    Object.assign(member, { isWatching: false, isBuffering: false, stalledSince: null, offlineSince: now });
    this.#markEmpty(now);
  }

  /** Returns null when nothing changed, else what to tell the room. */
  apply(id, message, now) {
    const member = this.#member(id);
    if (!member) return null;
    const isHost = this.hostId === id;
    const canControl = isHost || !this.isLocked;
    const notice = (kind, about = member) => ({ notice: { kind, memberId: about.id, name: about.name } });
    this.#settle(now);

    switch (message?.type) {
      case "control":
        return canControl ? this.#control(message, notice) : null;

      case "media": {
        const media = cleanMedia(message.media);
        if (!canControl || !media) return null;
        this.media = media;
        this.mediaAt = now;
        this.playing = message.playing === true;
        this.positionMs = isPosition(message.positionMs) ? message.positionMs : 0;
        // Those sure to open it. They have not said so yet, and a quick one would start the clock without the others.
        for (const m of this.members) {
          if (m.offlineSince !== null || !(m.isWeb || (m === member && !m.isWatching))) continue;
          Object.assign(m, { isWatching: false, isBuffering: true, stalledSince: now });
        }
        return notice("media");
      }

      case "presence": {
        const isWatching = message.isWatching === true;
        const isBuffering = message.isBuffering === true;
        // Everyone starts a title together. Someone who opens it later does not hold up the room.
        const holdsUp = isWatching || (this.mediaAt !== null && now < this.mediaAt + STALL_MS);
        if (member.isWatching === isWatching && member.isBuffering === isBuffering) return null;
        if (member.isBuffering !== isBuffering) member.stalledSince = isBuffering && holdsUp ? now : null;
        Object.assign(member, { isWatching, isBuffering });
        return {};
      }

      case "chat": {
        const text = typeof message.text === "string" ? message.text.trim().slice(0, MAX_CHAT) : "";
        return text ? { event: { type: "chat", memberId: id, name: member.name, text } } : null;
      }

      case "react":
        return isEmoji(message.emoji)
          ? { event: { type: "react", memberId: id, name: member.name, emoji: message.emoji } }
          : null;

      // Links go straight from the host to whoever asked. They can carry the host's account, so none is kept.
      case "ask":
        if (isHost) return null;
        return {
          to: this.hostId,
          event: { type: "ask", memberId: id, season: integer(message.season), episode: integer(message.episode) },
        };

      case "offer": {
        const target = this.#member(message.memberId);
        if (!isHost || !target) return null;
        return {
          to: target.id,
          event: {
            type: "offer",
            season: integer(message.season),
            episode: integer(message.episode),
            url: isLink(message.url) ? message.url : null,
            headers: texts(message.headers),
            subtitles: cleanSubtitles(message.subtitles),
            about: cleanAbout(message.about),
          },
        };
      }

      // Some sites refuse the relay, but not the host.
      case "askSubtitle":
        if (isHost || !member.isWeb || !isLink(message.url)) return null;
        return { to: this.hostId, event: { type: "askSubtitle", memberId: id, url: message.url } };

      case "subtitle": {
        const target = this.#member(message.memberId);
        if (!isHost || !target?.isWeb || !isLink(message.url)) return null;
        return { to: target.id, event: { type: "subtitle", url: message.url, text: readFile(message.data) } };
      }

      case "lock":
        if (!isHost || typeof message.isLocked !== "boolean" || message.isLocked === this.isLocked) return null;
        this.isLocked = message.isLocked;
        return notice(message.isLocked ? "locked" : "unlocked");

      case "host": {
        const next = this.#member(message.memberId);
        if (!isHost || !next || next === member || next.isWeb) return null;
        this.hostId = next.id;
        this.awayHostId = null;
        return notice("host", next);
      }

      case "kick": {
        const target = this.#member(message.memberId);
        if (!isHost || !target || target === member) return null;
        this.banned.push(target.id);
        this.#remove(target.id, now);
        return { kicked: target.id, ...notice("kicked", target) };
      }

      case "leave":
        this.#remove(id, now);
        return notice("left");

      default:
        return null;
    }
  }

  /** Applies whatever is due. Returns whether the room changed. */
  tick(now) {
    this.#settle(now);
    let hasChanged = false;
    for (const member of [...this.members]) {
      if (member.stalledSince !== null && now >= member.stalledSince + STALL_MS) {
        member.stalledSince = null;
        hasChanged = true;
      }
      if (member.offlineSince !== null && now >= member.offlineSince + OFFLINE_MS) {
        if (member.id === this.hostId && !member.isWeb) this.awayHostId ??= member.id;
        this.#remove(member.id, now);
        hasChanged = true;
      }
    }
    return hasChanged;
  }

  nextAlarm() {
    const due = [];
    for (const member of this.members) {
      if (member.stalledSince !== null) due.push(member.stalledSince + STALL_MS);
      if (member.offlineSince !== null) due.push(member.offlineSince + OFFLINE_MS);
    }
    if (this.emptySince !== null) due.push(this.emptySince + EMPTY_ROOM_MS);
    return due.length ? Math.min(...due) : null;
  }

  isExpired(now) {
    return this.emptySince !== null && now >= this.emptySince + EMPTY_ROOM_MS;
  }

  snapshot(now) {
    return {
      type: "state",
      hostId: this.hostId,
      isLocked: this.isLocked,
      media: this.media,
      playing: this.playing,
      positionMs: this.#position(now),
      speed: this.speed,
      waiting: this.#waiting(),
      members: this.members.map(({ id, name, isWeb, isWatching, offlineSince }) => ({
        id,
        name,
        isWeb: isWeb === true,
        isWatching,
        isOnline: offlineSince === null,
      })),
    };
  }

  /** What someone with the invite may see before joining. */
  preview() {
    return {
      host: this.#member(this.hostId)?.name ?? null,
      media: this.media && { title: this.media.title, year: this.media.year, season: this.media.season, episode: this.media.episode },
      members: this.members.filter((m) => m.offlineSince === null).length,
      isFull: this.members.length >= MAX_MEMBERS,
    };
  }

  isWeb(id) {
    return this.#member(id)?.isWeb === true;
  }

  #control({ playing, positionMs, speed }, notice) {
    let kind = null;
    if (isSpeed(speed) && speed !== this.speed) {
      this.speed = speed;
      kind = "speed";
    }
    if (isPosition(positionMs)) {
      this.positionMs = positionMs;
      kind = "seeked";
    }
    if (typeof playing === "boolean" && playing !== this.playing) {
      this.playing = playing;
      kind = playing ? "resumed" : "paused";
    }
    return kind && notice(kind);
  }

  #member(id) {
    return this.members.find((m) => m.id === id);
  }

  #remove(id, now) {
    this.members = this.members.filter((m) => m.id !== id);
    if (this.hostId === id) this.hostId = this.#nextHost()?.id ?? null;
    this.#markEmpty(now);
  }

  #nextHost() {
    const apps = this.members.filter((m) => !m.isWeb);
    const candidates = apps.length ? apps : this.members;
    return candidates.find((m) => m.offlineSince === null) ?? candidates[0];
  }

  #markEmpty(now) {
    if (this.members.every((m) => m.offlineSince !== null)) this.emptySince ??= now;
  }

  #waiting() {
    return this.members.filter((m) => m.isBuffering && m.stalledSince !== null).map((m) => m.id);
  }

  #position(now) {
    const isMoving = this.playing && this.members.some((m) => m.isWatching) && this.#waiting().length === 0;
    const position = isMoving ? this.positionMs + (now - this.at) * this.speed : this.positionMs;
    return Math.round(Math.min(position, this.media?.durationMs || Infinity));
  }

  // Must run before any change, because the position so far depends on the old state.
  #settle(now) {
    this.positionMs = this.#position(now);
    this.at = now;
  }
}

const isPosition = (value) => Number.isFinite(value) && value >= 0;
const isSpeed = (value) => Number.isFinite(value) && value >= 0.1 && value <= 8;
const isText = (value) => typeof value === "string" && value.length > 0;
const isLink = (value) => isText(value) && /^https?:\/\//i.test(value);
const integer = (value) => (Number.isInteger(value) ? value : null);
const texts = (value) => Object.fromEntries(Object.entries(value ?? {}).filter(([, text]) => isText(text)));
const list = (value) => (Array.isArray(value) ? value : []);
const text = (value, limit) => (isText(value) ? value.slice(0, limit) : null);
const image = (value) => (isText(value) && /^https:\/\//i.test(value) ? value : null);
const cleanName = (name) => (name ?? "").trim().slice(0, MAX_NAME);

function readFile(data) {
  if (!isText(data)) return null;
  try {
    return toSrt(Uint8Array.from(atob(data), (char) => char.charCodeAt(0)));
  } catch {
    return null;
  }
}

function cleanSubtitles(value) {
  return list(value)
    .filter((s) => isText(s?.label) && isLink(s.url))
    .map(({ label, url }) => ({ label, url }));
}

/** Shown to browser guests. The page inserts it as text, and loads the pictures itself. */
function cleanAbout(about) {
  if (typeof about !== "object" || about === null) return null;
  const episode = about.episode;
  return {
    overview: text(about.overview, 2_000),
    tagline: text(about.tagline, 300),
    certification: text(about.certification, 20),
    rating: Number.isFinite(about.rating) && about.rating > 0 ? about.rating : null,
    runtime: integer(about.runtime),
    genres: list(about.genres).filter(isText).slice(0, 8),
    poster: image(about.poster),
    backdrop: image(about.backdrop),
    logo: image(about.logo),
    cast: list(about.cast)
      .filter((person) => isText(person?.name))
      .slice(0, 12)
      .map((person) => ({ name: text(person.name, 100), character: text(person.character, 100), image: image(person.image) })),
    episode: episode
      ? { title: text(episode.title, 200), overview: text(episode.overview, 1_000), image: image(episode.image), runtime: integer(episode.runtime) }
      : null,
  };
}

function cleanMedia(media) {
  if (!isText(media?.title) || !["MOVIE", "SHOW"].includes(media.type)) return null;
  return {
    type: media.type,
    title: media.title.slice(0, 200),
    year: integer(media.year),
    season: integer(media.season),
    episode: integer(media.episode),
    durationMs: isPosition(media.durationMs) ? media.durationMs : 0,
    ids: Object.fromEntries(Object.entries(texts(media.ids)).slice(0, 10)),
    mediaId: isText(media.mediaId) ? media.mediaId.slice(0, 200) : null,
    providerId: isText(media.providerId) ? media.providerId.slice(0, 100) : null,
  };
}

export const isEmoji = (value) => typeof value === "string" && ONE_EMOJI.test(value);
