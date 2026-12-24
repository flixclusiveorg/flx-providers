import { relayPath } from "../public/route.js";
import { toSrt } from "./subtitles.js";

const PASS_LIFE_MS = 12 * 60 * 60_000;
const PATH = /^\/(stream|subtitle)\/([^/]+)\/(https?)\/([^/]+)(\/.*)$/;
const KEPT = ["accept-ranges", "content-disposition", "content-length", "content-range", "content-type", "etag", "last-modified"];
const OURS = ["accept-encoding", "connection", "content-length", "host", "range", "transfer-encoding"];
const KEYS_KEPT = 100;
const MAX_SUBTITLE = 5_000_000;

const encoder = new TextEncoder();
const keys = new Map();

export const newKey = () => toBase64(crypto.getRandomValues(new Uint8Array(32)));

/** Lets one browser fetch through the relay, with the headers the host's link came with. */
export async function createPass(code, key, headers, now) {
  const body = `${code}.${toBase64(encoder.encode(JSON.stringify({ headers, until: now + PASS_LIFE_MS })))}`;
  const signature = await crypto.subtle.sign("HMAC", await importKey(key), encoder.encode(body));
  return `${body}.${toBase64(new Uint8Array(signature))}`;
}

/** What a subtitle site may see of the stream's headers. The others can hold an account, which is none of its business. */
export const subtitleHeaders = (headers) =>
  Object.fromEntries(Object.entries(headers).filter(([name]) => ["origin", "referer", "user-agent"].includes(name.toLowerCase())));

/** Returns the headers in the pass, or null when it is forged, expired or its room is gone. */
export async function readPass(pass, loadKey, now) {
  const [code, claims, signature, ...rest] = pass.split(".");
  if (!code || !claims || !signature || rest.length) return null;

  // Asking the room for every segment would double the requests.
  const isValid = (key) => key !== undefined && verify(key, `${code}.${claims}`, signature);
  if (!(await isValid(keys.get(code)))) {
    const key = await loadKey(code);
    if (!key || !(await isValid(key))) return null;
    if (keys.size >= KEYS_KEPT) keys.clear();
    keys.set(code, key);
  }
  const { headers, until } = JSON.parse(new TextDecoder().decode(fromBase64(claims)));
  return now < until ? headers : null;
}

export async function stream(request, loadKey, now = Date.now()) {
  if (!["GET", "HEAD"].includes(request.method)) return refuse(405);
  const url = new URL(request.url);
  const [, kind, pass, scheme, host, path] = PATH.exec(url.pathname) ?? [];
  if (!pass || host === url.host) return refuse(404);
  const headers = await readPass(pass, loadKey, now);
  if (!headers) return refuse(403);

  const target = `${scheme}://${host}${path}${url.search}`;
  const range = request.headers.get("Range");
  const agent = request.headers.get("User-Agent");
  const get = async (extra) => fetch(target, { method: request.method, headers: outgoing(headers, agent, extra) });

  try {
    if (kind === "subtitle") return await subtitle(await get());
    let response = await get(range && { Range: range });
    if (!isPlaylist(response, target)) return new Response(response.body, { status: response.status, headers: incoming(response) });

    if (response.status === 206) response = await get();
    const reply = incoming(response);
    reply.delete("Content-Length");
    if (!response.ok || request.method === "HEAD") return new Response(null, { status: response.status, headers: reply });
    return new Response(rewritePlaylist(await response.text(), response.url || target, pass), { headers: reply });
  } catch {
    return refuse(502);
  }
}

async function subtitle(response) {
  const length = Number(response.headers.get("Content-Length"));
  if (!response.ok || length > MAX_SUBTITLE) return refuse(response.ok ? 413 : response.status);
  const headers = incoming(response);
  headers.delete("Content-Length");
  headers.set("Content-Type", "text/plain; charset=utf-8");
  return new Response(toSrt(new Uint8Array(await response.arrayBuffer())), { headers });
}

/** Points every address in an HLS playlist back at the relay. */
export function rewritePlaylist(text, base, pass) {
  const through = (address) => {
    const url = URL.canParse(address, base) ? new URL(address, base) : null;
    return url && /^https?:$/.test(url.protocol) ? relayPath(pass, url) : address;
  };
  return text
    .split(/\r?\n/)
    .map((line) => {
      if (line.startsWith("#")) return line.replace(/\bURI="([^"]+)"/g, (_, address) => `URI="${through(address)}"`);
      return line.trim() ? through(line.trim()) : line;
    })
    .join("\n");
}

function isPlaylist(response, target) {
  if (/mpegurl/i.test(response.headers.get("Content-Type") ?? "")) return true;
  return [target, response.url].some((address) => address && /\.m3u8?$/i.test(new URL(address).pathname));
}

function outgoing(headers, agent, extra) {
  const result = new Headers(agent ? { "User-Agent": agent } : {});
  for (const [name, value] of Object.entries(headers)) {
    if (OURS.includes(name.toLowerCase())) continue;
    try {
      result.set(name, value);
    } catch {
      // Not a header at all. The link may work without it.
    }
  }
  for (const [name, value] of Object.entries(extra ?? {})) result.set(name, value);
  return result;
}

// The file comes from anywhere, but is served from the relay's own address. It must never run there as a page.
function incoming(response) {
  const result = new Headers({ "Content-Security-Policy": "sandbox; default-src 'none'", "X-Content-Type-Options": "nosniff" });
  for (const name of KEPT) if (response.headers.has(name)) result.set(name, response.headers.get(name));
  // It arrives unpacked, so its length no longer fits.
  if (response.headers.has("Content-Encoding")) result.delete("Content-Length");
  return result;
}

const refuse = (status) => new Response(null, { status });

async function verify(key, body, signature) {
  try {
    return await crypto.subtle.verify("HMAC", await importKey(key), fromBase64(signature), encoder.encode(body));
  } catch {
    return false;
  }
}

const importKey = (key) =>
  crypto.subtle.importKey("raw", fromBase64(key), { name: "HMAC", hash: "SHA-256" }, false, ["sign", "verify"]);

function toBase64(bytes) {
  return btoa(String.fromCharCode(...bytes)).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
}

function fromBase64(text) {
  return Uint8Array.from(atob(text.replaceAll("-", "+").replaceAll("_", "/")), (char) => char.charCodeAt(0));
}
