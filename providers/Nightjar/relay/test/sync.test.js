import assert from "node:assert/strict";
import { beforeEach, test } from "node:test";
import { after, positionAt, SyncEngine, waitingNames } from "../public/sync.js";

// The same cases as SyncEngineTest.kt.
let engine;
beforeEach(() => (engine = new SyncEngine()));

const local = (changes) => ({ positionMs: 100_000, isPlaying: true, speed: 1, isReady: true, canSeek: true, durationMs: 3_000_000, ...changes });
const room = ({ isWatched = true, ...changes } = {}) => ({
  you: "me",
  hostId: "ana",
  isLocked: false,
  media: { title: "Dark", durationMs: 3_000_000 },
  playing: true,
  positionMs: 100_000,
  speed: 1,
  waiting: [],
  members: [
    { id: "ana", name: "Ana", isWatching: isWatched },
    { id: "me", name: "Me", isWatching: false },
  ],
  receivedAt: 0,
  ...changes,
});
const control = (changes) => ({ type: "control", ...changes });

test("publishes what the user changed", () => {
  assert.deepEqual(engine.toPublish("playPause", local({ isPlaying: false }), room(), 0), control({ playing: false, positionMs: 100_000 }));
  assert.deepEqual(engine.toPublish("playPause", local(), room({ playing: false }), 0), control({ playing: true }));
  assert.deepEqual(engine.toPublish("seek", local({ positionMs: 500_000 }), room(), 0), control({ positionMs: 500_000 }));
  assert.deepEqual(engine.toPublish("speed", local({ speed: 1.5 }), room(), 0), control({ speed: 1.5 }));
});

test("never echoes a change that came from the room", () => {
  const state = { positionMs: 700_000, speed: 2 };
  for (const change of ["playPause", "seek", "speed"]) {
    assert.equal(engine.toPublish(change, local({ ...state, isPlaying: false }), room({ ...state, playing: false }), 0), null);
  }
});

test("the clock starts once someone's video does", () => {
  const loading = room({ isWatched: false });
  assert.equal(positionAt(loading, 30_000), 100_000);
  assert.deepEqual(engine.reconcile(local(), loading, 30_000), {});
  const started = after(loading, { type: "presence", isWatching: true, isBuffering: false }, 30_000);
  assert.equal(positionAt(started, 31_000), 101_000);
});

test("my own stall holds the clock, not my player", () => {
  const waiting = room({ waiting: ["me"] });
  assert.equal(positionAt(waiting, 5_000), 100_000);
  assert.deepEqual(engine.reconcile(local({ isReady: false }), waiting, 5_000), {});
  const paused = engine.toPublish("playPause", local({ isPlaying: false, isReady: false }), waiting, 5_000);
  assert.deepEqual(paused, control({ playing: false, positionMs: 100_000 }));
});

test("waiting for someone is not a pause, and cannot be skipped", () => {
  const waiting = room({ waiting: ["ana"] });
  assert.equal(engine.toPublish("playPause", local({ isPlaying: false }), waiting, 0), null);
  assert.equal(engine.toPublish("playPause", local(), waiting, 0), null);
  assert.deepEqual(engine.reconcile(local(), waiting, 0), { isPlaying: false });
  assert.deepEqual(waitingNames(waiting), ["Ana"]);
});

test("leaves a player in sync alone", () => {
  assert.deepEqual(engine.reconcile(local({ positionMs: 108_500 }), room(), 10_000), {});
  assert.deepEqual(engine.reconcile(local({ positionMs: 120_000, speed: 2 }), room({ speed: 2 }), 10_000), {});
});

test("brings a player back to the room", () => {
  const actions = engine.reconcile(local({ positionMs: 0, isPlaying: false }), room({ speed: 1.5 }), 10_000);
  assert.deepEqual(actions, { speed: 1.5, isPlaying: true, positionMs: 115_000 });
});

test("spaces out corrections unless the room moved", () => {
  const behind = local({ positionMs: 0 });
  assert.deepEqual(engine.reconcile(behind, room(), 0), { positionMs: 100_000 });
  assert.deepEqual(engine.reconcile(behind, room(), 4_000), {});
  engine.allowCorrection();
  assert.deepEqual(engine.reconcile(behind, room(), 4_000), { positionMs: 104_000 });
  assert.deepEqual(engine.reconcile(behind, room(), 9_000), { positionMs: 109_000 });
});

test("does not seek a player that cannot", () => {
  assert.deepEqual(engine.reconcile(local({ positionMs: 0, isReady: false }), room(), 0), {});
  assert.deepEqual(engine.reconcile(local({ positionMs: 0, canSeek: false }), room(), 0), {});
  assert.deepEqual(engine.reconcile(local({ positionMs: 0, durationMs: 90_000 }), room(), 0), {});
});
