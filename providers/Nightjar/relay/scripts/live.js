// Checks a running relay: node scripts/live.js [ws://localhost:8787]
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = process.argv[2] ?? "ws://localhost:8787";
const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const newCode = () => Array.from({ length: 6 }, () => ALPHABET[Math.floor(Math.random() * ALPHABET.length)]).join("");

function connect(code, name, { key = randomUUID(), create = false } = {}) {
  const socket = new WebSocket(`${base}/rooms/${code}?key=${key}&name=${name}${create ? "&create=1" : ""}`);
  const inbox = [];
  const waiters = [];
  const closed = new Promise((resolve) => socket.addEventListener("close", (e) => resolve(e.code)));
  socket.addEventListener("message", ({ data }) => {
    inbox.push(JSON.parse(data));
    waiters.splice(0).forEach((wake) => wake());
  });
  const next = async (matches) => {
    const deadline = Date.now() + 5000;
    while (true) {
      const index = inbox.findIndex(matches);
      if (index >= 0) return inbox.splice(0, index + 1).at(-1);
      assert.ok(Date.now() < deadline, `${name} timed out waiting for ${matches}`);
      await Promise.race([new Promise((r) => waiters.push(r)), new Promise((r) => setTimeout(r, 200))]);
    }
  };
  return { key, closed, next, send: (m) => socket.send(JSON.stringify(m)), close: () => socket.close(1000) };
}

const isNotice = (kind) => (m) => m.notice?.kind === kind;
const code = newCode();

assert.equal(await connect(code, "early").closed, 4001);

const ana = connect(code, "ana", { create: true });
const { you: anaId } = await ana.next(isNotice("joined"));
assert.equal(await connect(code, "thief", { create: true }).closed, 4004);

const ben = connect(code, "ben");
const joined = await ben.next(isNotice("joined"));
assert.equal(joined.hostId, anaId);
assert.equal(joined.members.length, 2);

const media = { type: "MOVIE", title: "Big Buck Bunny", durationMs: 600_000, ids: {} };
ana.send({ type: "media", media, playing: true, positionMs: 1000 });
ana.send({ type: "presence", isWatching: true, isBuffering: false });
assert.equal((await ben.next(isNotice("media"))).media.title, media.title);

ben.send({ type: "control", playing: false, positionMs: 5000 });
const paused = await ana.next(isNotice("paused"));
assert.deepEqual([paused.positionMs, paused.playing, paused.notice.name], [5000, false, "ben"]);

ben.send({ type: "chat", text: "hi" });
assert.equal((await ana.next((m) => m.type === "chat")).text, "hi");

const cy = connect(code, "cy");
const { you: cyId } = await cy.next((m) => m.type === "state");
cy.send({ type: "ask", season: 1, episode: 2 });
assert.equal((await ana.next((m) => m.type === "ask")).memberId, cyId);
const url = `https://example.com/${"x".repeat(4000)}`;
const subtitles = Array.from({ length: 100 }, (_, i) => ({ label: `Language ${i}`, url: `https://example.com/${"y".repeat(200)}` }));
ana.send({ type: "offer", memberId: cyId, season: 1, episode: 2, url, headers: {}, subtitles });
const offer = await cy.next((m) => m.type === "offer");
assert.deepEqual([offer.url, offer.subtitles], [url, subtitles]);
ana.send({ type: "chat", text: "after" });
assert.notEqual((await ben.next((m) => m.type === "offer" || m.text === "after")).type, "offer");
cy.send({ type: "leave" });
cy.close();

const again = connect(code, "ana", { key: ana.key, create: true });
assert.equal(await ana.closed, 4000);
assert.equal((await again.next((m) => m.type === "state")).hostId, anaId);

ben.close();
await again.next((m) => m.members?.some((x) => x.name === "ben" && !x.isOnline));
const benAgain = connect(code, "ben", { key: ben.key });
const { you: benId } = await benAgain.next((m) => m.type === "state");
again.send({ type: "kick", memberId: benId });
assert.equal(await benAgain.closed, 4003);
assert.equal(await connect(code, "ben", { key: ben.key }).closed, 4003);

const flood = connect(newCode(), "flood", { create: true });
await flood.next((m) => m.type === "state");
for (let i = 0; i < 40; i++) flood.send({ type: "chat", text: "x" });
assert.equal(await flood.closed, 1008);

again.send({ type: "leave" });
again.close();
console.log("relay ok");
process.exit(0);
