import assert from "node:assert/strict";
import { test } from "node:test";
import { parseSrt, pickTrack, shift } from "../public/subtitles.js";
import { toSrt } from "../src/subtitles.js";

const bytes = (text) => new TextEncoder().encode(text);

test("Windows line endings become plain ones", () => {
  const srt = "1\r\n00:00:01,000 --> 00:00:02,000\r\nHi\r\n\r\n2\r\n00:00:03,000 --> 00:00:04,000\r\nYou\r\n";
  assert.equal(toSrt(bytes(srt)), srt.replaceAll("\r", ""));
});

test("short times are written out, and only in times", () => {
  assert.equal(toSrt(bytes("WEBVTT\n\n00:01.000 --> 1:02:03.45 line:0\nAt 10:30.500")), "WEBVTT\n\n00:00:01,000 --> 01:02:03,450 line:0\nAt 10:30.500");
});

test("old encodings are read", () => {
  assert.equal(toSrt(Uint8Array.from([0x63, 0x61, 0x66, 0xe9])), "café");
  assert.equal(toSrt(Uint8Array.from([0xff, 0xfe, 0x68, 0x00, 0x69, 0x00])), "hi");
});

test("ASS becomes plain text", () => {
  const ass = [
    "[Script Info]",
    "[V4+ Styles]",
    "Format: Name, Fontname",
    "[Events]",
    "Format: Layer, Start, End, Style, Text",
    "Dialogue: 0,0:00:01.50,0:00:02.00,Default,{\\b1}Hello,{\\b0} you\\Nthere",
    "Dialogue: 0,0:00:03.00,0:00:04.00,Default,{\\p1}",
  ].join("\r\n");
  assert.equal(toSrt(bytes(ass)), "1\n00:00:01,500 --> 00:00:02,000\nHello, you\nthere\n");
});

test("the page starts with the viewer's language, else the first track", () => {
  const tracks = ["French", "eng - OpenSubtitles", "Dutch"].map((label) => ({ label }));
  assert.equal(pickTrack(tracks, "en-US").label, "eng - OpenSubtitles");
  assert.equal(pickTrack(tracks, "nl").label, "Dutch");
  assert.equal(pickTrack(tracks, "ja").label, "French");
  assert.equal(pickTrack([], "en"), null);
});

test("the page reads what the relay hands out", () => {
  const text = "1\n00:00:01,500 --> 00:00:02,000\n<i>Hi</i>\nyou\n\n2\n01:00:00,000 --> 01:00:01,000\n\n";
  assert.deepEqual(parseSrt(text), [{ start: 1.5, end: 2, text: "Hi\nyou" }]);
});

test("the page puts lines in order and moves them", () => {
  const cues = parseSrt("1\n00:00:05,000 --> 00:00:06,000\nB\n\n2\n00:00:01,000 --> 00:00:02,000\nA");
  assert.deepEqual(cues.map(({ text }) => text), ["A", "B"]);
  assert.deepEqual(shift(cues, -0.5)[0], { start: 0.5, end: 1.5, text: "A" });
  assert.equal(shift(cues, 0), cues);
});
