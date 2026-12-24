const SETTING = "nightjar-sound";
const GAP_MS = 1_000;

/** Two knocks for a message. Make it on a click, because browsers keep a page silent until then. */
export class MessageSound {
  #context = new AudioContext();
  #buffer = null;
  #playedAt = -Infinity;

  constructor() {
    this.#load().catch((error) => console.warn("No message sound", error));
  }

  get isOn() {
    return localStorage.getItem(SETTING) !== "off";
  }

  toggle() {
    localStorage.setItem(SETTING, this.isOn ? "off" : "on");
    this.play();
  }

  // Several messages at once make one sound.
  play(volume = 1) {
    if (!this.isOn || !this.#buffer || performance.now() - this.#playedAt < GAP_MS) return;
    this.#playedAt = performance.now();
    this.#context.resume();
    const source = new AudioBufferSourceNode(this.#context, { buffer: this.#buffer });
    source.connect(new GainNode(this.#context, { gain: volume })).connect(this.#context.destination);
    source.start();
  }

  async #load() {
    const file = await fetch("/message.wav");
    this.#buffer = await this.#context.decodeAudioData(await file.arrayBuffer());
  }
}
