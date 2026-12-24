import assert from "node:assert/strict";
import { test } from "node:test";
import { EMPTY_ROOM_MS, MAX_MEMBERS, OFFLINE_MS, Room, STALL_MS } from "../src/room.js";

const EPISODE = { type: "SHOW", title: "Dark", season: 1, episode: 2, durationMs: 3_000_000, ids: { TMDB: "70523" } };

function party(...ids) {
  const room = new Room();
  ids.forEach((id) => room.join(id, id, 0));
  return room;
}

function watching(...ids) {
  const room = party(...ids);
  room.apply(ids[0], { type: "media", media: EPISODE, playing: true, positionMs: 1000 }, 0);
  ids.forEach((id) => room.apply(id, { type: "presence", isWatching: true, isBuffering: false }, 0));
  return room;
}

test("the first member hosts", () => {
  assert.equal(party("ana", "ben").snapshot(0).hostId, "ana");
});

test("a full room refuses new members but lets known ones back in", () => {
  const ids = Array.from({ length: MAX_MEMBERS }, (_, i) => `m${i}`);
  const room = party(...ids);
  assert.equal(room.join("late", "late", 0), "full");
  assert.equal(room.join("m3", "m3", 0), null);
});

test("names are trimmed and capped", () => {
  const room = new Room();
  room.join("a", "  ana ", 0);
  room.join("b", "x".repeat(100), 0);
  const names = room.snapshot(0).members.map((m) => m.name);
  assert.equal(names[0], "ana");
  assert.equal(names[1].length, 24);
});

test("position advances with time and speed", () => {
  const room = watching("ana", "ben");
  assert.equal(room.snapshot(5000).positionMs, 6000);
  room.apply("ben", { type: "control", speed: 2 }, 5000);
  assert.equal(room.snapshot(6000).positionMs, 8000);
});

test("position stops at the end of the media", () => {
  assert.equal(watching("ana").snapshot(9_000_000).positionMs, EPISODE.durationMs);
});

test("pausing keeps the position and names who paused", () => {
  const room = watching("ana", "ben");
  const result = room.apply("ben", { type: "control", playing: false, positionMs: 4000 }, 3000);
  assert.deepEqual(result.notice, { kind: "paused", memberId: "ben", name: "ben" });
  assert.equal(room.snapshot(60_000).positionMs, 4000);
});

test("a seek is reported as a seek", () => {
  const room = watching("ana");
  assert.equal(room.apply("ana", { type: "control", positionMs: 90_000 }, 0).notice.kind, "seeked");
  assert.equal(room.snapshot(0).positionMs, 90_000);
});

test("invalid values are ignored", () => {
  const room = watching("ana");
  for (const bad of [{ positionMs: -5 }, { positionMs: "9" }, { speed: 0 }, { speed: 99 }, { playing: "no" }, {}]) {
    assert.equal(room.apply("ana", { type: "control", ...bad }, 0), null);
  }
  assert.equal(room.apply("ana", { type: "media", media: { title: 4 } }, 0), null);
  assert.equal(room.apply("ana", { type: "nonsense" }, 0), null);
  assert.equal(room.apply("ana", null, 0), null);
  assert.equal(room.apply("stranger", { type: "control", playing: false }, 0), null);
});

test("unknown media fields are dropped", () => {
  const room = party("ana");
  room.apply("ana", { type: "media", media: { ...EPISODE, junk: "x" }, playing: false, positionMs: 0 }, 0);
  assert.equal("junk" in room.snapshot(0).media, false);
});

test("only the host controls a locked room", () => {
  const room = watching("ana", "ben");
  assert.equal(room.apply("ben", { type: "lock", isLocked: true }, 0), null);
  room.apply("ana", { type: "lock", isLocked: true }, 0);
  assert.equal(room.apply("ben", { type: "control", playing: false }, 0), null);
  assert.equal(room.apply("ben", { type: "media", media: EPISODE, playing: true, positionMs: 0 }, 0), null);
  assert.ok(room.apply("ana", { type: "control", playing: false }, 0));
});

test("the host can hand over", () => {
  const room = party("ana", "ben");
  assert.equal(room.apply("ben", { type: "host", memberId: "ben" }, 0), null);
  assert.equal(room.apply("ana", { type: "host", memberId: "nobody" }, 0), null);
  room.apply("ana", { type: "host", memberId: "ben" }, 0);
  assert.equal(room.snapshot(0).hostId, "ben");
});

test("a kicked member stays out", () => {
  const room = party("ana", "ben");
  assert.equal(room.apply("ben", { type: "kick", memberId: "ana" }, 0), null);
  assert.equal(room.apply("ana", { type: "kick", memberId: "ana" }, 0), null);
  assert.equal(room.apply("ana", { type: "kick", memberId: "ben" }, 0).kicked, "ben");
  assert.equal(room.join("ben", "ben", 0), "kicked");
});

test("when the host leaves, the longest-present member takes over", () => {
  const room = party("ana", "ben", "cat");
  room.apply("ana", { type: "leave" }, 0);
  assert.equal(room.snapshot(0).hostId, "ben");
});

test("a dropped host keeps the role for a short while", () => {
  const room = party("ana", "ben");
  room.disconnect("ana", 0);
  assert.equal(room.snapshot(0).hostId, "ana");
  room.join("ana", "ana", 5000);
  room.tick(OFFLINE_MS + 1);
  assert.equal(room.snapshot(0).hostId, "ana");

  room.disconnect("ana", 100_000);
  assert.equal(room.nextAlarm(), 100_000 + OFFLINE_MS);
  room.tick(100_000 + OFFLINE_MS);
  assert.equal(room.snapshot(0).hostId, "ben");
});

test("a host who dropped out gets the role back", () => {
  const room = party("ana", "ben", "cy");
  const drop = (id, now) => (room.disconnect(id, now), room.tick(now + OFFLINE_MS));
  drop("ana", 0);
  drop("ben", 100_000);
  assert.equal(room.snapshot(0).hostId, "cy");
  room.join("ben", "ben", 200_000);
  assert.equal(room.snapshot(0).hostId, "cy");
  const saved = new Room(JSON.parse(JSON.stringify(room)));
  saved.join("ana", "ana", 200_000);
  assert.equal(saved.snapshot(0).hostId, "ana");
});

test("a dropped host does not get back a role that was given away or left", () => {
  const given = party("ana", "ben", "cy");
  given.disconnect("ana", 0);
  given.tick(OFFLINE_MS);
  given.apply("ben", { type: "host", memberId: "cy" }, OFFLINE_MS);
  given.join("ana", "ana", 60_000);
  assert.equal(given.snapshot(0).hostId, "cy");

  const left = party("ana", "ben");
  left.apply("ana", { type: "leave" }, 0);
  left.join("ana", "ana", 1000);
  assert.equal(left.snapshot(0).hostId, "ben");
});

test("a full room still lets its dropped host in", () => {
  const room = party(...Array.from({ length: MAX_MEMBERS }, (_, i) => `m${i}`));
  room.disconnect("m0", 0);
  room.tick(OFFLINE_MS);
  assert.equal(room.join("new", "new", 60_000), null);
  assert.equal(room.join("other", "other", 60_000), "full");
  assert.equal(room.join("m0", "m0", 60_000), null);
  assert.equal(room.snapshot(0).hostId, "m0");
});

test("the room waits for a buffering member, then resumes", () => {
  const room = watching("ana", "ben");
  room.apply("ben", { type: "presence", isWatching: true, isBuffering: true }, 2000);
  assert.deepEqual(room.snapshot(9000).waiting, ["ben"]);
  assert.equal(room.snapshot(9000).positionMs, 3000);
  room.apply("ben", { type: "presence", isWatching: true, isBuffering: false }, 9000);
  assert.equal(room.snapshot(10_000).positionMs, 4000);
});

test("a stall releases the room after the limit, until that member recovers", () => {
  const room = watching("ana", "ben");
  const stall = { type: "presence", isWatching: true, isBuffering: true };
  room.apply("ben", stall, 0);
  assert.equal(room.nextAlarm(), STALL_MS);
  assert.equal(room.tick(STALL_MS), true);
  assert.deepEqual(room.snapshot(STALL_MS).waiting, []);
  assert.equal(room.snapshot(STALL_MS + 1000).positionMs, 2000);

  room.apply("ben", { ...stall, isBuffering: false }, STALL_MS + 2000);
  room.apply("ben", stall, STALL_MS + 3000);
  assert.deepEqual(room.snapshot(STALL_MS + 3000).waiting, ["ben"]);
});

test("the room does not wait for someone who left the player or dropped", () => {
  const room = watching("ana", "ben");
  room.apply("ben", { type: "presence", isWatching: true, isBuffering: true }, 0);
  room.disconnect("ben", 1000);
  assert.deepEqual(room.snapshot(1000).waiting, []);
  room.join("ben", "ben", 2000);
  room.apply("ben", { type: "presence", isWatching: false, isBuffering: false }, 2000);
  assert.deepEqual(room.snapshot(2000).waiting, []);
});

test("the clock stops while nobody is watching", () => {
  const room = watching("ana");
  room.apply("ana", { type: "presence", isWatching: false, isBuffering: false }, 1000);
  assert.equal(room.snapshot(60_000).positionMs, 2000);
  room.apply("ana", { type: "presence", isWatching: true, isBuffering: false }, 60_000);
  assert.equal(room.snapshot(61_000).positionMs, 3000);
});

const opening = { type: "presence", isWatching: false, isBuffering: true };
const ready = { type: "presence", isWatching: true, isBuffering: false };
const put = { type: "media", media: EPISODE, playing: true, positionMs: 1000 };

test("a new title starts once the host and the browsers have it open", () => {
  const room = party("ana");
  room.join("web", "web", 0, true);
  room.apply("ana", put, 0);
  assert.deepEqual(room.snapshot(0).waiting, ["ana", "web"]);
  room.apply("web", opening, 100);
  room.apply("web", ready, 2000);
  assert.equal(room.snapshot(5000).positionMs, 1000);
  room.apply("ana", ready, 6000);
  assert.equal(room.snapshot(7000).positionMs, 2000);
});

test("a new title waits for an app guest who is opening it, up to the limit", () => {
  const room = party("ana", "ben");
  room.apply("ana", put, 0);
  room.apply("ben", opening, 200);
  room.apply("ana", ready, 300);
  assert.equal(room.snapshot(9000).positionMs, 1000);
  room.tick(200 + STALL_MS);
  assert.equal(room.snapshot(1200 + STALL_MS).positionMs, 2000);
});

test("nobody waits for a browser without a link, or for someone who joins later", () => {
  const room = party("ana");
  room.join("web", "web", 0, true);
  room.apply("ana", put, 0);
  room.apply("web", { ...opening, isBuffering: false }, 100);
  room.apply("ana", ready, 200);
  assert.deepEqual(room.snapshot(200).waiting, []);
  room.join("late", "late", STALL_MS + 1000, true);
  room.apply("late", opening, STALL_MS + 1000);
  assert.deepEqual(room.snapshot(STALL_MS + 1000).waiting, []);
});

test("an unchanged presence is not broadcast", () => {
  assert.equal(watching("ana").apply("ana", { type: "presence", isWatching: true, isBuffering: false }, 0), null);
});

test("an empty room expires", () => {
  const room = party("ana");
  room.disconnect("ana", 0);
  room.tick(OFFLINE_MS);
  assert.equal(room.isExpired(EMPTY_ROOM_MS - 1), false);
  assert.equal(room.nextAlarm(), EMPTY_ROOM_MS);
  assert.equal(room.isExpired(EMPTY_ROOM_MS), true);

  room.join("ben", "ben", EMPTY_ROOM_MS - 1);
  assert.equal(room.isExpired(EMPTY_ROOM_MS), false);
  assert.equal(room.snapshot(0).hostId, "ben");
});

test("chat and reactions are relayed, capped and not kept", () => {
  const room = party("ana");
  const { event } = room.apply("ana", { type: "chat", text: ` ${"x".repeat(900)} ` }, 0);
  assert.equal(event.text.length, 300);
  assert.equal(event.name, "ana");
  assert.equal(room.apply("ana", { type: "chat", text: "  " }, 0), null);
  assert.equal(room.apply("ana", { type: "react", emoji: "🔥" }, 0).event.emoji, "🔥");
  assert.equal(room.apply("ana", { type: "react", emoji: "<b>" }, 0), null);
  assert.equal(JSON.stringify(room).includes("xxx"), false);
});

test("a room survives storage", () => {
  const room = watching("ana", "ben");
  const copy = new Room(JSON.parse(JSON.stringify(room)));
  assert.deepEqual(copy.snapshot(7000), room.snapshot(7000));
});

test("only the host is asked for a link, and only the asker gets it", () => {
  const room = watching("ana", "ben", "cy");
  const ask = room.apply("ben", { type: "ask", season: 1, episode: 2 }, 0);
  assert.deepEqual(ask, { to: "ana", event: { type: "ask", memberId: "ben", season: 1, episode: 2 } });
  assert.equal(room.apply("ana", { type: "ask", season: 1, episode: 2 }, 0), null);

  const offer = { type: "offer", memberId: "ben", season: 1, episode: 2, url: "https://a.b/c.mkv", headers: { Referer: "x", bad: 1 } };
  const subtitles = [{ label: "English", url: "https://a.b/en.vtt", junk: 1 }, { label: "Bad", url: "file:///x" }, null];
  assert.deepEqual(room.apply("ana", { ...offer, subtitles }, 0), {
    to: "ben",
    event: {
      type: "offer",
      season: 1,
      episode: 2,
      url: "https://a.b/c.mkv",
      headers: { Referer: "x" },
      subtitles: [{ label: "English", url: "https://a.b/en.vtt" }],
      about: null,
    },
  });
  assert.equal(room.apply("cy", offer, 0), null);
  assert.equal(room.apply("ana", { ...offer, memberId: "gone" }, 0), null);
  assert.equal(room.apply("ana", { ...offer, url: "file:///x" }, 0).event.url, null);
  assert.deepEqual(room.apply("ana", offer, 0).event.subtitles, []);
  assert.equal(JSON.stringify(room).includes("a.b"), false);
});

test("the host can send a browser guest a subtitle that refuses the relay", () => {
  const room = watching("ana", "ben");
  room.join("web", "web", 0, true);
  const url = "https://a.b/en.vtt";
  assert.deepEqual(room.apply("web", { type: "askSubtitle", url }, 0), { to: "ana", event: { type: "askSubtitle", memberId: "web", url } });
  assert.equal(room.apply("web", { type: "askSubtitle", url: "file:///x" }, 0), null);
  assert.equal(room.apply("ben", { type: "askSubtitle", url }, 0), null);

  const file = { type: "subtitle", memberId: "web", url, data: btoa("WEBVTT\r\n\r\n00:01.000 --> 00:02.000\r\nHi") };
  const sent = room.apply("ana", file, 0);
  assert.deepEqual(sent, { to: "web", event: { type: "subtitle", url, text: "WEBVTT\n\n00:00:01,000 --> 00:00:02,000\nHi" } });
  assert.equal(room.apply("ana", { ...file, data: null }, 0).event.text, null);
  assert.equal(room.apply("ana", { ...file, data: "%" }, 0).event.text, null);
  assert.equal(room.apply("ben", file, 0), null);
  assert.equal(JSON.stringify(room).includes("a.b"), false);
});

test("the room remembers which provider the title came from", () => {
  const room = party("ana");
  room.apply("ana", { type: "media", media: { ...EPISODE, mediaId: "70523", providerId: "tmdb" }, playing: true }, 0);
  const { mediaId, providerId } = room.snapshot(0).media;
  assert.deepEqual([mediaId, providerId], ["70523", "tmdb"]);
});

test("a browser never takes over while someone on the app is left", () => {
  const room = party("ana");
  room.join("web", "web", 0, true);
  room.join("ben", "ben", 0);
  assert.equal(room.apply("ana", { type: "host", memberId: "web" }, 0), null);
  room.disconnect("ben", 0);
  room.apply("ana", { type: "leave" }, 0);
  assert.equal(room.snapshot(0).hostId, "ben");
});

test("someone on the app takes over from a browser that was left alone", () => {
  const room = party("ana");
  room.join("web", "web", 0, true);
  room.apply("ana", { type: "leave" }, 0);
  assert.equal(room.snapshot(0).hostId, "web");
  room.join("ben", "ben", 0);
  assert.equal(room.snapshot(0).hostId, "ben");
});

test("members say whether they are in a browser", () => {
  const room = party("ana");
  room.join("web", "web", 0, true);
  assert.deepEqual(room.snapshot(0).members.map((m) => m.isWeb), [false, true]);
});

test("a preview names only the host", () => {
  const room = watching("ana", "ben");
  room.disconnect("ben", 0);
  assert.deepEqual(room.preview(), {
    host: "ana",
    media: { title: "Dark", year: null, season: 1, episode: 2 },
    members: 1,
    isFull: false,
  });
});

test("a link comes with the title's details, without anything the page must not load", () => {
  const room = party("ana", "ben");
  const about = {
    overview: "x".repeat(3000),
    rating: 8.4,
    genres: ["Drama", 3],
    poster: "https://a.b/p.jpg",
    logo: "javascript:alert(1)",
    cast: [{ name: "Louis", character: "Jonas" }, { character: "nobody" }],
    episode: { title: "Lies", image: "http://a.b/e.jpg" },
  };
  const { event } = room.apply("ana", { type: "offer", memberId: "ben", about }, 0);
  assert.equal(event.url, null);
  assert.equal(event.about.overview.length, 2000);
  assert.deepEqual(
    { ...event.about, overview: null },
    {
      overview: null,
      tagline: null,
      certification: null,
      rating: 8.4,
      runtime: null,
      genres: ["Drama"],
      poster: "https://a.b/p.jpg",
      backdrop: null,
      logo: null,
      cast: [{ name: "Louis", character: "Jonas", image: null }],
      episode: { title: "Lies", overview: null, image: null, runtime: null },
    },
  );
});
