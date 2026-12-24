import { label } from "./party.js";

const element = (tag, className, text) => Object.assign(document.createElement(tag), { className, textContent: text ?? "" });

export function icon(name) {
  const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  svg.append(document.createElementNS("http://www.w3.org/2000/svg", "use"));
  svg.firstChild.setAttribute("href", `#i-${name}`);
  svg.setAttribute("aria-hidden", "true");
  return svg;
}

/** Fills the dialog with what the host's app knows of the title. Anything may be missing. */
export function fillAbout(dialog, media, about) {
  const art = element("div", "art");
  const heading = element("h2", "", media.title);
  heading.id = "about-title";
  const wide = about.backdrop ?? about.episode?.image;
  if (wide ?? about.poster) art.append(picture(wide ?? about.poster, wide ? "backdrop" : "backdrop blurred", () => art.classList.add("bare")));
  else art.classList.add("bare");
  if (!wide && about.poster) art.append(picture(about.poster, "poster"));
  if (about.logo) {
    const logo = picture(about.logo, "logo", () => heading.classList.remove("unseen"));
    heading.classList.add("unseen");
    art.append(logo);
  }
  art.append(heading);

  const body = element("div", "body");
  body.append(facts(media, about));
  if (about.tagline) body.append(element("p", "tagline", about.tagline));
  if (about.overview) body.append(element("p", "overview", about.overview));
  if (about.genres.length) body.append(list("genres", about.genres, (name) => element("li", "", name)));
  if (about.episode && media.episode !== null) body.append(episode(media, about.episode));
  if (about.cast.length) {
    body.append(element("h3", "", "Cast"));
    body.append(list("cast", about.cast, person));
  }
  dialog.querySelector(".sheet").replaceChildren(art, body);
  dialog.querySelector(".sheet").scrollTop = 0;
}

function facts(media, about) {
  const row = element("p", "facts");
  const add = (text, className = "") => text && row.append(element("span", className, text));
  if (about.rating) {
    const rating = element("span", "rating", about.rating.toFixed(1));
    rating.prepend(icon("star"));
    row.append(rating);
  }
  add(media.year);
  add(about.certification, "certification");
  add(length(about.episode?.runtime ?? about.runtime ?? Math.round(media.durationMs / 60_000)));
  return row;
}

function length(minutes) {
  if (!minutes) return "";
  const [h, m] = [Math.floor(minutes / 60), minutes % 60];
  return [h && `${h} h`, m && `${m} min`].filter(Boolean).join(" ");
}

function episode(media, { title, overview, image }) {
  const card = element("section", "episode");
  if (image) card.append(picture(image, ""));
  const text = element("div");
  text.append(element("h3", "", [`S${media.season}E${media.episode}`, title].filter(Boolean).join(" ")));
  if (overview) text.append(element("p", "", overview));
  card.append(text);
  return card;
}

function person({ name, character, image }) {
  const row = element("li");
  const face = element("span", "face", name.slice(0, 1).toUpperCase());
  if (image) face.append(picture(image, ""));
  row.append(face, element("span", "name", name));
  if (character) row.append(element("span", "character", character));
  return row;
}

function list(className, items, build) {
  const parent = element("ul", className);
  parent.append(...items.map(build));
  return parent;
}

function picture(src, className, onMissing) {
  const image = Object.assign(document.createElement("img"), { alt: "", className, decoding: "async" });
  image.addEventListener("error", () => {
    image.remove();
    onMissing?.();
  });
  image.src = src;
  return image;
}

export const tabTitle = (media) => (media ? `Nightjar - ${label(media)}` : "Nightjar");
