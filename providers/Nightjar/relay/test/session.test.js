import assert from "node:assert/strict";
import { test } from "node:test";
import { retryDelay, Session } from "../public/session.js";

class FakeSocket extends EventTarget {
  readyState = 1;
  sent = [];
  send(text) {
    this.sent.push(text);
  }
  close() {
    this.readyState = 3;
  }
  receive(message) {
    this.dispatchEvent(Object.assign(new Event("message"), { data: typeof message === "string" ? message : JSON.stringify(message) }));
  }
  drop(code) {
    this.readyState = 3;
    this.dispatchEvent(Object.assign(new Event("close"), { code }));
  }
}

const state = (changes) => ({ type: "state", you: "me", hostId: "ana", playing: true, positionMs: 0, speed: 1, waiting: [], members: [], media: null, ...changes });

function connect(t) {
  t.mock.timers.enable({ apis: ["setTimeout", "setInterval"] });
  const clock = { now: 0 };
  const sockets = [];
  const session = new Session(() => sockets[sockets.push(new FakeSocket()) - 1], () => clock.now);
  const ends = [];
  session.addEventListener("end", ({ detail }) => ends.push(detail));
  t.after(() => session.leave());
  return { session, sockets, ends, clock };
}

test("my change holds until the relay has confirmed it", (t) => {
  const { session, sockets } = connect(t);
  sockets[0].receive(state());
  session.send({ type: "control", playing: false, positionMs: 500 });
  sockets[0].receive(state({ positionMs: 400 }));
  assert.deepEqual([session.room.playing, session.room.positionMs], [false, 500]);

  sockets[0].receive(state({ playing: false, positionMs: 500, notice: { kind: "paused", memberId: "me" } }));
  sockets[0].receive(state({ playing: true, positionMs: 900 }));
  assert.equal(session.room.playing, true);
});

test("comes back after a lost connection, but not after the end", (t) => {
  const { session, sockets, ends } = connect(t);
  sockets[0].receive(state());
  sockets[0].drop(1006);
  assert.equal(session.isConnected, false);
  t.mock.timers.tick(1_000);
  assert.equal(sockets.length, 2);

  sockets[1].drop(4003);
  t.mock.timers.tick(60_000);
  assert.equal(sockets.length, 2);
  assert.match(ends[0], /removed you/);
});

test("two tabs do not keep replacing each other", (t) => {
  const { sockets, ends } = connect(t);
  sockets[0].drop(4000);
  t.mock.timers.tick(60_000);
  assert.equal(sockets.length, 1);
  assert.match(ends[0], /another tab/);
});

test("notices a connection that went silent", (t) => {
  const { sockets, clock } = connect(t);
  clock.now = 20_000;
  t.mock.timers.tick(20_000);
  assert.deepEqual(sockets[0].sent, ["ping"]);
  sockets[0].receive("pong");
  clock.now = 80_000;
  t.mock.timers.tick(20_000);
  t.mock.timers.tick(1_000);
  assert.equal(sockets.length, 2);
});

test("waits longer after each failure, up to a limit", () => {
  assert.deepEqual([0, 1, 4, 50].map(retryDelay), [1_000, 2_000, 15_000, 15_000]);
});
