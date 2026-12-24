import assert from "node:assert/strict";
import { test } from "node:test";
import { withCard } from "../src/card.js";

const PAGE = "<html><head>\n  </head><body></body></html>";
const media = { title: "Big Buck Bunny", year: 2008, season: null, episode: null };
const party = { host: "Ana", media, members: 3, isFull: false };

function card(preview) {
  const html = withCard(PAGE, new URL("https://relay.dev/ABC234?x=1"), preview);
  return Object.fromEntries([...html.matchAll(/<meta property="og:([^"]+)" content="([^"]*)" \/>/g)].map((m) => [m[1], m[2]]));
}

test("a card names the host and the title", () => {
  const { title, description, url, image } = card(party);
  assert.equal(title, "Ana is watching Big Buck Bunny (2008)");
  assert.equal(description, "With 2 others. Open the link to join.");
  assert.equal(url, "https://relay.dev/ABC234");
  assert.equal(image, "https://relay.dev/icon.png");
  assert.equal(card({ ...party, media: { ...media, season: 1, episode: 2 } }).title, "Ana is watching Big Buck Bunny S1E2");
  assert.equal(card({ ...party, media: null }).title, "Ana is starting a watch party");
  assert.equal(card({ ...party, isFull: true }).description, "This party is full.");
  assert.equal(card({ ...party, members: 1 }).description, "Open the link to join.");
});

test("a card is general without a party or a host", () => {
  assert.equal(card(null).title, "Nightjar watch party");
  assert.equal(card({ ...party, host: null }).title, "Nightjar watch party");
});

test("a name cannot add to the page", () => {
  const html = withCard(PAGE, new URL("https://relay.dev/"), { ...party, host: `"><script>$&$'` });
  assert.ok(!html.includes("<script>"));
  assert.ok(html.includes("&quot;&gt;&lt;script&gt;$&amp;$' is watching"));
});
