const STAMP = /(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})/g;

/** Rewrites a subtitle file as the plain SRT the player can read. It knows only one line ending, encoding and time format. */
export function toSrt(bytes) {
  const text = decode(bytes).replace(/\r\n?/g, "\n");
  if (/^\[Script Info\]/im.test(text)) return fromAss(text);
  return text
    .split("\n")
    .map((line) => (line.includes("-->") ? line.replace(STAMP, stamp) : line))
    .join("\n");
}

const stamp = (_, h = "0", m, s, fraction) =>
  `${h.padStart(2, "0")}:${m.padStart(2, "0")}:${s},${fraction.padEnd(3, "0")}`;

function decode(bytes) {
  const [first, second] = bytes;
  if (first === 0xff && second === 0xfe) return new TextDecoder("utf-16le").decode(bytes);
  if (first === 0xfe && second === 0xff) return new TextDecoder("utf-16be").decode(bytes);
  try {
    return new TextDecoder("utf-8", { fatal: true }).decode(bytes);
  } catch {
    return new TextDecoder("windows-1252").decode(bytes);
  }
}

function fromAss(text) {
  const events = text.slice(text.search(/^\[Events\]/im));
  const fields = /^Format:(.*)$/im.exec(events)?.[1].split(",").map((f) => f.trim().toLowerCase()) ?? [];
  const [start, end] = [fields.indexOf("start"), fields.indexOf("end")];
  return [...events.matchAll(/^Dialogue:(.*)$/gim)]
    .map(([, line]) => line.split(","))
    .map((parts) => ({
      start: parts[start]?.trim() ?? "",
      end: parts[end]?.trim() ?? "",
      // The text comes last, and is the only field that may hold commas.
      text: parts.slice(fields.length - 1).join(",").replace(/\{[^}]*\}/g, "").replace(/\\[Nn]/g, "\n").replaceAll("\\h", " ").trim(),
    }))
    .filter((cue) => cue.text)
    .map((cue, i) => `${i + 1}\n${`${cue.start} --> ${cue.end}`.replace(STAMP, stamp)}\n${cue.text}\n`)
    .join("\n");
}
