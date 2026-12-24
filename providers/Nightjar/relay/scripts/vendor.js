// Puts the player next to the page, so that guests load nothing from other sites.
import { cp, mkdir } from "node:fs/promises";

const from = new URL("../node_modules/movi-player/", import.meta.url);
const to = new URL("../public/vendor/", import.meta.url);

await mkdir(to, { recursive: true });
await cp(new URL("dist/element.slim.js", from), new URL("movi.js", to));
await cp(new URL("dist/movi.wasm", from), new URL("movi.wasm", to));
await cp(new URL("LICENSE", from), new URL("LICENSE", to));
