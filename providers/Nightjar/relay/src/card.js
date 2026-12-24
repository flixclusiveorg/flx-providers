import { label } from "../public/party.js";

const ESCAPES = { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" };
const escape = (text) => text.replace(/[&<>"]/g, (c) => ESCAPES[c]);

/** Adds what chat apps show under an invite. Names the party when there is one. */
export function withCard(html, url, party) {
  const card = describe(party);
  const tags = {
    "og:site_name": "Nightjar",
    "og:type": "website",
    "og:url": url.origin + url.pathname,
    "og:title": card.title,
    "og:description": card.detail,
    "og:image": `${url.origin}/icon.png`,
    "og:image:width": "512",
    "og:image:height": "512",
  };
  const meta = Object.entries(tags).map(([name, value]) => `<meta property="${name}" content="${escape(value)}" />`);
  return html.replace("</head>", () => `${meta.join("\n    ")}\n  </head>`);
}

function describe(party) {
  if (!party?.host) return { title: "Nightjar watch party", detail: "Watch together, in sync, with chat." };
  const others = party.members - 1;
  return {
    title: party.media ? `${party.host} is watching ${label(party.media)}` : `${party.host} is starting a watch party`,
    detail: party.isFull
      ? "This party is full."
      : others > 0
        ? `With ${others} other${others > 1 ? "s" : ""}. Open the link to join.`
        : "Open the link to join.",
  };
}
