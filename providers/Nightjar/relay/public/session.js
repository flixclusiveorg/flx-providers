import { after } from "./sync.js";

const PING_MS = 20_000;
const SILENCE_LIMIT_MS = 45_000;
const CONFIRM_LIMIT_MS = 3_000;
const KINDS = ["speed", "seeked", "paused", "resumed"];

const END_REASONS = {
  4000: "You opened this party in another tab.",
  4001: "This party does not exist, or it has ended.",
  4002: "This party is full.",
  4003: "The host removed you from the party.",
};

export const retryDelay = (failures) => Math.min(1_000 * 2 ** Math.min(failures, 4), 15_000);

/** My place in a room. Fires `room`, `chat`, `react`, `offer`, `subtitle` and `end`. */
export class Session extends EventTarget {
  room = null;
  isConnected = false;
  #socket = null;
  #unconfirmed = [];
  #failures = 0;
  #heardAt = 0;
  #timers = [];
  #isOver = false;
  #open;
  #now;

  constructor(open, now = () => performance.now()) {
    super();
    this.#open = open;
    this.#now = now;
    this.#connect();
    this.#timers.push(setInterval(() => this.#ping(), PING_MS));
  }

  send(message) {
    if (this.#socket?.readyState !== 1) return;
    if (this.room) this.room = after(this.room, message, this.#now());
    if (message.type === "control") this.#unconfirmed.push({ message, sentAt: this.#now() });
    this.#socket.send(JSON.stringify(message));
  }

  leave() {
    this.send({ type: "leave" });
    this.#end(null);
  }

  #connect() {
    const socket = this.#open();
    this.#socket = socket;
    this.#heardAt = this.#now();
    const isCurrent = () => socket === this.#socket && !this.#isOver;
    socket.addEventListener("open", () => {
      if (!isCurrent()) return;
      this.#unconfirmed = [];
      this.#failures = 0;
    });
    socket.addEventListener("message", ({ data }) => {
      if (!isCurrent()) return;
      this.#heardAt = this.#now();
      if (data !== "pong") this.#receive(JSON.parse(data));
    });
    socket.addEventListener("close", ({ code }) => isCurrent() && this.#onClose(code));
  }

  #onClose(code) {
    if (END_REASONS[code]) return this.#end(END_REASONS[code]);
    this.#socket = null;
    this.isConnected = false;
    this.#fire("room");
    this.#timers.push(setTimeout(() => this.#connect(), retryDelay(this.#failures++)));
  }

  #ping() {
    const socket = this.#socket;
    if (socket?.readyState !== 1) return;
    if (this.#now() - this.#heardAt < SILENCE_LIMIT_MS) return socket.send("ping");
    // A dead network can take minutes to report its close.
    socket.close();
    this.#onClose(null);
  }

  #end(reason) {
    this.#isOver = true;
    this.#timers.forEach(clearTimeout);
    this.#socket?.close(1000);
    this.isConnected = false;
    this.#fire("end", reason);
  }

  #receive(message) {
    if (message.type !== "state") return this.#fire(message.type, message);
    this.#confirm(message);
    // This reply may have left the relay before my latest changes reached it.
    const state = { ...message, receivedAt: this.#now() };
    this.room = this.#unconfirmed.reduce((room, mine) => after(room, mine.message, this.#now()), state);
    this.isConnected = true;
    this.#fire("room", message.notice);
  }

  #confirm({ notice, you }) {
    this.#unconfirmed = this.#unconfirmed.filter((mine) => this.#now() - mine.sentAt <= CONFIRM_LIMIT_MS);
    if (notice?.memberId === you && KINDS.includes(notice.kind)) this.#unconfirmed.shift();
  }

  #fire(type, detail) {
    this.dispatchEvent(new CustomEvent(type, { detail }));
  }
}
