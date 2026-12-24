import assert from "node:assert/strict";
import { afterEach, beforeEach, test } from "node:test";
import { relayPath } from "../public/route.js";
import { createPass, newKey, readPass, rewritePlaylist, stream, subtitleHeaders } from "../src/stream.js";

const HOUR = 60 * 60_000;
const HEADERS = { Referer: "https://streamsite.com/", Host: "evil.example" };
const realFetch = globalThis.fetch;

let key;
let code;
let sent;
let rooms = 0;

beforeEach(() => {
  key = newKey();
  code = `ROOM${rooms++}`;
  sent = [];
});
afterEach(() => (globalThis.fetch = realFetch));

const loadKey = async (wanted) => (wanted === code ? key : null);
const pass = () => createPass(code, key, HEADERS, 0);

function answer(body, init) {
  globalThis.fetch = async (url, options) => {
    sent.push({ url, ...options });
    return new Response(options.method === "HEAD" ? null : body, init);
  };
}

const ask = async (address, init, now = 0) =>
  stream(new Request(`https://relay.dev${relayPath(await pass(), address)}`, init), loadKey, now);

test("a pass carries the headers until it expires", async () => {
  assert.deepEqual(await readPass(await pass(), loadKey, HOUR), HEADERS);
  assert.equal(await readPass(await pass(), loadKey, 13 * HOUR), null);
});

test("forged passes and passes of other rooms are refused", async () => {
  const [room, claims, signature] = (await pass()).split(".");
  const other = btoa(JSON.stringify({ headers: {}, until: 9e15 })).replaceAll("=", "");
  for (const bad of ["", "x", "a.b.c", `${room}.${other}.${signature}`, `OTHER.${claims}.${signature}`, `${room}.${claims}.!!`]) {
    assert.equal(await readPass(bad, loadKey, 0), null, bad);
  }
});

test("a room that starts over makes old passes useless", async () => {
  const old = await pass();
  assert.ok(await readPass(old, loadKey, 0));
  key = newKey();
  assert.ok(await readPass(await pass(), loadKey, 0));
  assert.equal(await readPass(old, loadKey, 0), null);
});

test("passes a range on, with the host's headers", async () => {
  answer("ab", { status: 206, headers: { "Content-Range": "bytes 0-1/9", "Content-Type": "video/mp4", "Set-Cookie": "a=b" } });
  const response = await ask("http://cdn.example:8080/a%20b/film.mkv?t=1&u=%2F", { headers: { Range: "bytes=0-1", "User-Agent": "Browser" } });

  assert.equal(sent[0].url, "http://cdn.example:8080/a%20b/film.mkv?t=1&u=%2F");
  assert.deepEqual(Object.fromEntries(sent[0].headers), { range: "bytes=0-1", referer: "https://streamsite.com/", "user-agent": "Browser" });
  assert.equal(response.status, 206);
  assert.equal(response.headers.get("Content-Range"), "bytes 0-1/9");
  assert.equal(await response.text(), "ab");
  assert.equal(response.headers.get("Set-Cookie"), null);
  assert.match(response.headers.get("Content-Security-Policy"), /sandbox/);
});

test("fetches nothing without a valid pass, or from itself", async () => {
  answer("x");
  const url = "https://relay.dev/stream/a.b.c/https/cdn.example/film.mkv";
  assert.equal((await stream(new Request(url), loadKey, 0)).status, 403);
  assert.equal((await ask("https://cdn.example/film.mkv", {}, 13 * HOUR)).status, 403);
  assert.equal((await ask("https://relay.dev/rooms/ABC234")).status, 404);
  assert.equal((await ask("https://cdn.example/film.mkv", { method: "POST" })).status, 405);
  assert.equal(sent.length, 0);
});

test("subtitles come back as readable SRT", async () => {
  answer("1\r\n00:01.000 --> 00:02.000\r\nHi", { headers: { "Content-Type": "text/html" } });
  const url = `https://relay.dev${relayPath(await pass(), "https://subs.example/en", "subtitle")}`;
  const response = await stream(new Request(url), loadKey, 0);
  assert.equal(await response.text(), "1\n00:00:01,000 --> 00:00:02,000\nHi");
  assert.match(response.headers.get("Content-Type"), /^text\/plain/);
});

test("a subtitle site sees where the stream is from, but not its account", () => {
  const headers = { Referer: "https://site.example/", "user-agent": "App", Authorization: "secret", Cookie: "secret" };
  assert.deepEqual(subtitleHeaders(headers), { Referer: "https://site.example/", "user-agent": "App" });
});

test("a server that cannot be reached is a bad gateway", async () => {
  globalThis.fetch = async () => {
    throw new TypeError("network");
  };
  assert.equal((await ask("https://gone.example/film.mkv")).status, 502);
});

test("a playlist leads back to the relay, whatever form its addresses take", () => {
  const playlist = [
    "#EXTM3U",
    '#EXT-X-KEY:METHOD=AES-128,URI="/key.bin",IV=0x1',
    '#EXT-X-MEDIA:TYPE=AUDIO,URI="audio/en.m3u8",NAME="English"',
    '#EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://drm"',
    "#EXTINF:4,",
    "seg 1.ts?t=1",
    "",
    "http://other.example/2.ts",
    "//third.example/3.ts",
  ].join("\r\n");
  assert.deepEqual(rewritePlaylist(playlist, "https://cdn.example/show/index.m3u8", "P").split("\n"), [
    "#EXTM3U",
    '#EXT-X-KEY:METHOD=AES-128,URI="/stream/P/https/cdn.example/key.bin",IV=0x1',
    '#EXT-X-MEDIA:TYPE=AUDIO,URI="/stream/P/https/cdn.example/show/audio/en.m3u8",NAME="English"',
    '#EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://drm"',
    "#EXTINF:4,",
    "/stream/P/https/cdn.example/show/seg%201.ts?t=1",
    "",
    "/stream/P/http/other.example/2.ts",
    "/stream/P/https/third.example/3.ts",
  ]);
});

test("a playlist is fetched whole, even when a range was asked", async () => {
  globalThis.fetch = async (url, { headers }) => {
    sent.push(headers.get("Range"));
    const isPart = headers.has("Range");
    return new Response(isPart ? "#E" : "#EXTM3U\na.ts", { status: isPart ? 206 : 200, headers: { "Content-Type": "application/vnd.apple.mpegurl" } });
  };
  const response = await ask("https://cdn.example/live", { headers: { Range: "bytes=0-1" } });
  assert.equal(response.status, 200);
  assert.match(await response.text(), /\/https\/cdn\.example\/a\.ts$/);
  assert.deepEqual(sent, ["bytes=0-1", null]);
});
