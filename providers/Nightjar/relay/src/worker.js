import { DurableObject } from "cloudflare:workers";
import { Room } from "./room.js";

const PATH = /^\/rooms\/([A-HJ-NP-Z2-9]{6})$/;
const KEY = /^[0-9a-f-]{36}$/;
const MAX_MESSAGE = 32_768; // A stream link can come with many subtitles.
const BURST = 30;
const PER_SECOND = 5;

// The app stops reconnecting on these.
const CLOSE = { missing: 4001, full: 4002, kicked: 4003, taken: 4004 };
const REPLACED = 4000;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/") return Response.json({ service: "nightjar", version: 1 });

    const code = PATH.exec(url.pathname)?.[1];
    if (!code || !KEY.test(url.searchParams.get("key") ?? "")) return new Response("Not found", { status: 404 });
    if (request.headers.get("Upgrade") !== "websocket") return new Response("Expected a WebSocket", { status: 426 });
    return env.ROOMS.get(env.ROOMS.idFromName(code)).fetch(request);
  },
};

export class RoomObject extends DurableObject {
  #room = null;
  #budgets = new WeakMap();

  constructor(ctx, env) {
    super(ctx, env);
    ctx.blockConcurrencyWhile(async () => {
      const saved = await ctx.storage.get("room");
      if (saved) this.#room = new Room(saved);
    });
  }

  async fetch(request) {
    const query = new URL(request.url).searchParams;
    const id = await memberId(query.get("key"));
    const now = Date.now();
    const { 0: client, 1: server } = new WebSocketPair();

    const refusal = this.#admit(id, query, now);
    if (refusal) {
      server.accept();
      server.close(CLOSE[refusal], refusal);
      return new Response(null, { status: 101, webSocket: client });
    }

    const previous = this.ctx.getWebSockets(id);
    this.ctx.acceptWebSocket(server, [id]);
    previous.forEach((socket) => socket.close(REPLACED, "replaced"));

    const { name } = this.#room.snapshot(now).members.find((m) => m.id === id);
    await this.#save();
    this.#broadcast(now, previous.length ? undefined : { kind: "joined", memberId: id, name });
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(socket, text) {
    if (!this.#room) return;
    if (typeof text !== "string" || text.length > MAX_MESSAGE || !this.#spend(socket)) {
      return socket.close(1008, "too much");
    }

    const [id] = this.ctx.getTags(socket);
    const now = Date.now();
    const result = this.#room.apply(id, parse(text), now);
    if (!result) return;
    if (result.event) return this.#send(result.event, result.to);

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
      await this.ctx.storage.deleteAll();
      return;
    }
    const hasChanged = this.#room.tick(now);
    await this.#save();
    if (hasChanged) this.#broadcast(now);
  }

  #admit(id, query, now) {
    if (this.#room?.isExpired(now)) this.#room = null;
    const isCreating = query.get("create") === "1";
    if (!this.#room && !isCreating) return "missing";
    if (this.#room && isCreating && !this.#room.has(id)) return "taken";
    this.#room ??= new Room();
    return this.#room.join(id, query.get("name"), now);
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
      if (this.#room.has(you)) deliver(socket, { ...state, you, notice });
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
