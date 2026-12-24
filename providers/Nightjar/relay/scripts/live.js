// Checks a running relay: node scripts/live.js [ws://localhost:8787]
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { createServer } from "node:http";
import { relayPath } from "../public/route.js";

const base = process.argv[2] ?? "ws://localhost:8787";
const site = base.replace(/^ws/, "http");
const isLocal = new URL(site).hostname === "localhost";
const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const newCode = () => Array.from({ length: 6 }, () => ALPHABET[Math.floor(Math.random() * ALPHABET.length)]).join("");

function connect(code, name, { key = randomUUID(), create = false, web = false } = {}) {
  const socket = new WebSocket(`${base}/rooms/${code}?key=${key}&name=${name}${create ? "&create=1" : ""}${web ? "&web=1" : ""}`);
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

assert.equal((await (await fetch(site)).json()).service, "nightjar");
assert.match(await (await fetch(site, { headers: { Accept: "text/html" } })).text(), /<!doctype html>/i);

const preview = async () => fetch(`${site}/rooms/${code}`);
assert.equal((await preview()).status, 404);
assert.equal(await connect(code, "early").closed, 4001);
assert.notEqual(await connect(code, "%20", { create: true }).closed, 4001);
assert.equal((await preview()).status, 404);
assert.equal(await connect(code, "early", { create: true, web: true }).closed, 4001);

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
assert.equal(offer.pass, undefined);
ana.send({ type: "chat", text: "after" });
assert.notEqual((await ben.next((m) => m.type === "offer" || m.text === "after")).type, "offer");
cy.send({ type: "leave" });
cy.close();

assert.deepEqual(await (await preview()).json(), {
  host: "ana",
  media: { title: media.title, year: null, season: null, episode: null },
  members: 2,
  isFull: false,
});

const card = await (await fetch(`${site}/${code}`, { headers: { "User-Agent": "Discordbot/2.0" } })).text();
assert.ok(card.includes(`content="ana is watching ${media.title}"`));
const general = await (await fetch(site, { headers: { "User-Agent": "facebookexternalhit/1.1" } })).text();
assert.ok(general.includes('content="Nightjar watch party"'));

const web = connect(code, "web", { web: true });
const { you: webId } = await web.next((m) => m.type === "state");
web.send({ type: "ask", season: null, episode: null });
await ana.next((m) => m.type === "ask");
// A deployed relay cannot reach this machine, so it only shows there that the pass is accepted.
const server = createServer((request, response) => {
  if (request.headers.referer !== "https://streamsite.com/") return response.writeHead(403).end();
  response.writeHead(200, { "Content-Type": "application/x-mpegurl" }).end("#EXTM3U\nnext.ts");
}).listen(0);
const file = isLocal ? `http://localhost:${server.address().port}/index.m3u8` : "https://example.com/";
ana.send({ type: "offer", memberId: webId, url: file, headers: { Referer: "https://streamsite.com/" }, subtitles: [] });
const { pass } = await web.next((m) => m.type === "offer");
const relayed = await fetch(site + relayPath(pass, file));
assert.equal(relayed.status, 200);
if (isLocal) assert.equal(await relayed.text(), `#EXTM3U\n${relayPath(pass, new URL("next.ts", file))}`);
assert.equal((await fetch(site + relayPath(`${pass}x`, file))).status, 403);
server.close();
web.send({ type: "leave" });
web.close();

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
