import assert from "node:assert/strict";
import { test } from "node:test";
import { PALETTE, toggled } from "../public/reactions.js";
import { isEmoji } from "../src/room.js";

test("a reaction is added, removed, and never the fifth", () => {
  assert.deepEqual(toggled(["🔥"], "👏"), ["🔥", "👏"]);
  assert.deepEqual(toggled(["🔥", "👏"], "🔥"), ["👏"]);
  const full = PALETTE.slice(0, 4);
  assert.deepEqual(toggled(full, "🍿"), full);
});

test("the relay passes on every reaction the page offers, and nothing but one emoji", () => {
  assert.deepEqual(PALETTE.filter((emoji) => !isEmoji(emoji)), []);
  for (const other of ["", "a", "1", "🔥🔥", "🔥 ", "<b>", null, 5, ["🔥"]]) assert.equal(isEmoji(other), false);
});
