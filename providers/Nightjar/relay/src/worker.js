import { DurableObject } from "cloudflare:workers";
import { withCard } from "./card.js";
import { Room } from "./room.js";
import { createPass, newKey, stream, subtitleHeaders } from "./stream.js";

const PATH = /^\/rooms\/([A-HJ-NP-Z2-9]{6})$/;
const PAGE = /^\/([A-HJ-NP-Z2-9]{6})$/i;
// Chat apps that fetch a card do not all ask for a page.
const CRAWLER = /bot\b|facebookexternalhit|whatsapp/i;
const KEY = /^[0-9a-f-]{36}$/;
const MAX_MESSAGE = 32_768; // A stream link can come with many subtitles.
const MAX_FILE = 1_000_000; // The host can send a guest a subtitle file.
const BURST = 30;
const PER_SECOND = 5;

// The app stops reconnecting on these.
const CLOSE = { missing: 4001, full: 4002, kicked: 4003, taken: 4004 };
const REPLACED = 4000;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const room = (code) => env.ROOMS.get(env.ROOMS.idFromName(code));

    // The app asks the same address whether this is a relay.
    if (url.pathname === "/") {
      const isPage = request.headers.get("Accept")?.includes("text/html") || CRAWLER.test(request.headers.get("User-Agent"));
      return isPage ? page(env, url, null) : Response.json({ service: "nightjar", version: 2 });
    }
    const invited = PAGE.exec(url.pathname)?.[1].toUpperCase();
    if (invited) return page(env, url, await room(invited).preview());
    if (/^\/(stream|subtitle)\//.test(url.pathname)) return stream(request, (code) => room(code).streamKey());

    const code = PATH.exec(url.pathname)?.[1];
    if (!code) return new Response("Not found", { status: 404 });
    if (request.headers.get("Upgrade") !== "websocket") {
      const preview = await room(code).preview();
      return preview ? Response.json(preview) : new Response("Not found", { status: 404 });
    }
    if (!KEY.test(url.searchParams.get("key") ?? "")) return new Response("Not found", { status: 404 });
    if (!url.searchParams.get("name")?.trim()) return new Response("A name is needed", { status: 400 });
    return room(code).fetch(request);
  },
};

async function page(env, url, party) {
  const html = await (await env.ASSETS.fetch(new URL("/", url))).text();
  return new Response(withCard(html, url, party), {
    headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" },
  });
}

export class RoomObject extends DurableObject {
  #room = null;
  #stream = null;
  #budgets = new WeakMap();

  constructor(ctx, env) {
    super(ctx, env);
    ctx.blockConcurrencyWhile(async () => {
      const saved = await ctx.storage.get("room");
      if (saved) this.#room = new Room(saved);
      this.#stream = (await ctx.storage.get("stream")) ?? null;
    });
    // Browsers cannot send pings of their own, and this does not wake the room.
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  preview() {
    return this.#room && !this.#room.isExpired(Date.now()) ? this.#room.preview() : null;
  }

  streamKey() {
    return this.#stream?.key ?? null;
  }

  async fetch(request) {
    const { pathname, searchParams: query } = new URL(request.url);
    const id = await memberId(query.get("key"));
    const now = Date.now();
    const { 0: client, 1: server } = new WebSocketPair();

    const hostBefore = this.#room?.hostId;
    const refusal = this.#admit(id, query, now);
    if (refusal) {
      server.accept();
      server.close(CLOSE[refusal], refusal);
      return new Response(null, { status: 101, webSocket: client });
    }

    if (!this.#stream && this.#room.isWeb(id)) {
      this.#stream = { code: PATH.exec(pathname)[1], key: newKey() };
      await this.ctx.storage.put("stream", this.#stream);
    }

    const previous = this.ctx.getWebSockets(id);
    this.ctx.acceptWebSocket(server, [id]);
    previous.forEach((socket) => socket.close(REPLACED, "replaced"));

    const { name } = this.#room.snapshot(now).members.find((m) => m.id === id);
    const kind = hostBefore && hostBefore !== this.#room.hostId ? "host" : "joined";
    await this.#save();
    this.#broadcast(now, previous.length ? undefined : { kind, memberId: id, name });
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(socket, text) {
    if (!this.#room) return;
    const [id] = this.ctx.getTags(socket);
    const limit = id === this.#room.hostId ? MAX_FILE : MAX_MESSAGE;
    if (typeof text !== "string" || text.length > limit || !this.#spend(socket)) {
      return socket.close(1008, "too much");
    }

    const now = Date.now();
    const result = this.#room.apply(id, parse(text), now);
    if (!result) return;
    if (result.event) return this.#send(await this.#withPass(result, now), result.to);

    if (result.kicked) this.ctx.getWebSockets(result.kicked).forEach((s) => s.close(CLOSE.kicked, "kicked"));
    await this.#save();
    this.#broadcast(now, result.notice);
  }

  async webSocketClose(socket) {
    socket.close();
    const [id] = this.ctx.getTags(socket);
    const isReplaced = this.ctx.getWebSockets(id).some((s) => s !== socket && s.readyState === WebSocket.OPEN);
    if (!this.#room?.has(id) || isReplaced) return;

    const now = Date.now();
    this.#room.disconnect(id, now);
    await this.#save();
    this.#broadcast(now);
  }

  async webSocketError(socket) {
    await this.webSocketClose(socket);
  }

  async alarm() {
    if (!this.#room) return;
    const now = Date.now();
    if (this.#room.isExpired(now)) {
      this.#room = null;
      this.#stream = null;
      await this.ctx.storage.deleteAll();
      return;
    }
    const hasChanged = this.#room.tick(now);
    await this.#save();
    if (hasChanged) this.#broadcast(now);
  }

  #admit(id, query, now) {
    if (this.#room?.isExpired(now)) this.#room = null;
    const isWeb = query.get("web") === "1";
    const isCreating = query.get("create") === "1" && !isWeb;
    if (!this.#room && !isCreating) return "missing";
    if (this.#room && isCreating && !this.#room.has(id)) return "taken";
    this.#room ??= new Room();
    return this.#room.join(id, query.get("name"), now, isWeb);
  }

  // Browsers may not send a stream's headers themselves, or read it from another site.
  async #withPass({ event, to }, now) {
    if (event.type !== "offer" || !event.url || !this.#stream || !this.#room.isWeb(to)) return event;
    const { code, key } = this.#stream;
    return {
      ...event,
      pass: await createPass(code, key, event.headers, now),
      subtitlePass: await createPass(code, key, subtitleHeaders(event.headers), now),
    };
  }

  async #save() {
    await this.ctx.storage.put("room", JSON.parse(JSON.stringify(this.#room)));
    const due = this.#room.nextAlarm();
    if (due === null) await this.ctx.storage.deleteAlarm();
    else await this.ctx.storage.setAlarm(due);
  }

  #broadcast(now, notice) {
    const state = this.#room.snapshot(now);
    for (const socket of this.ctx.getWebSockets()) {
      const [you] = this.ctx.getTags(socket);
      if (this.#room.has(you)) deliver(socket, { ...state, you, notice, hasPartyPage: true });
    }
  }

  #send(event, to) {
    this.ctx.getWebSockets(to).forEach((socket) => deliver(socket, event));
  }

  #spend(socket) {
    const now = Date.now();
    const { left, at } = this.#budgets.get(socket) ?? { left: BURST, at: now };
    const budget = Math.min(BURST, left + ((now - at) / 1000) * PER_SECOND);
    this.#budgets.set(socket, { left: budget - 1, at: now });
    return budget >= 1;
  }
}

function deliver(socket, message) {
  try {
    socket.send(JSON.stringify(message));
  } catch {
    // Already closing. Its close event updates the room.
  }
}

function parse(text) {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

async function memberId(key) {
  const hash = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(key)));
  return [...hash.slice(0, 6)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}
