// The app's rules for staying in step, from RoomState.kt and SyncEngine.kt. Change both together.
const SEEK_TOLERANCE_MS = 1_000;
const DRIFT_TOLERANCE_MS = 2_000;
const CORRECTION_GAP_MS = 5_000;

export const isHost = (room) => room.hostId === room.you;
export const canControl = (room) => isHost(room) || !room.isLocked;
export const host = (room) => room.members.find((m) => m.id === room.hostId);
export const waitingNames = (room) => room.members.filter((m) => m.id !== room.you && room.waiting.includes(m.id)).map((m) => m.name);

// A stalled player already stands still. Pausing it as well would only delay it.
export const shouldPlay = (room) => room.playing && room.waiting.every((id) => id === room.you);

export function positionAt(room, now) {
  const isMoving = room.playing && !room.waiting.length && room.members.some((m) => m.isWatching);
  const elapsed = isMoving ? (now - room.receivedAt) * room.speed : 0;
  return Math.min(room.positionMs + elapsed, room.media?.durationMs || Infinity);
}

/** The room as it will be once the relay has seen my message. Until then the player must not be pulled back. */
export function after(room, message, now) {
  switch (message.type) {
    case "control":
      return {
        ...room,
        playing: message.playing ?? room.playing,
        positionMs: message.positionMs ?? positionAt(room, now),
        speed: message.speed ?? room.speed,
        receivedAt: now,
      };
    case "presence":
      return {
        ...room,
        positionMs: positionAt(room, now),
        members: room.members.map((m) => (m.id === room.you ? { ...m, isWatching: message.isWatching } : m)),
        receivedAt: now,
      };
    default:
      return room;
  }
}

export class SyncEngine {
  #correctedAt = null;

  /** Compared with the room rather than timed, so applying a remote change never sends it back. */
  toPublish(change, local, room, now) {
    switch (change) {
      case "playPause":
        if (local.isPlaying === room.playing || local.isPlaying === shouldPlay(room)) return null;
        return local.isPlaying
          ? { type: "control", playing: true }
          : { type: "control", playing: false, positionMs: local.positionMs };
      case "seek":
        return Math.abs(local.positionMs - positionAt(room, now)) > SEEK_TOLERANCE_MS
          ? { type: "control", positionMs: local.positionMs }
          : null;
      case "speed":
        return local.speed === room.speed ? null : { type: "control", speed: local.speed };
    }
  }

  /** Returns what to change on the player: any of `speed`, `isPlaying` and `positionMs`. */
  reconcile(local, room, now) {
    const actions = {};
    if (local.speed !== room.speed) actions.speed = room.speed;
    if (local.isPlaying !== shouldPlay(room)) actions.isPlaying = shouldPlay(room);

    const target = positionAt(room, now);
    const tolerance = shouldPlay(room) ? DRIFT_TOLERANCE_MS : SEEK_TOLERANCE_MS;
    const isOff = Math.abs(local.positionMs - target) > tolerance;
    const isDue = this.#correctedAt === null || now - this.#correctedAt >= CORRECTION_GAP_MS;
    if (isOff && isDue && local.isReady && local.canSeek && target < local.durationMs) {
      this.#correctedAt = now;
      actions.positionMs = target;
    }
    return actions;
  }

  allowCorrection() {
    this.#correctedAt = null;
  }
}
