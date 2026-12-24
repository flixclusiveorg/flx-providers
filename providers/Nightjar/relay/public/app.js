import { fillAbout, icon, tabTitle } from "./about.js";
import { FullscreenChat } from "./fullscreen.js";
import { clock, label, Party } from "./party.js";
import { Player } from "./player.js";
import { Session } from "./session.js";
import { loadReactions, MAX_REACTIONS, PALETTE, saveReactions, toggled } from "./reactions.js";
import { MessageSound } from "./sound.js";
import { SubtitleSync } from "./subtitle-sync.js";
import { host } from "./sync.js";

const CODE = /^[#/]([A-HJ-NP-Z2-9]{6})$/i;
const NAME = "nightjar-name";
const PANEL = "nightjar-panel";
const NOTE_MS = 3_500;
const CONFIRM_MS = 3_000;
const OPEN_CHAT_VOLUME = 0.5;
const MAX_LINES = 200;

const INFO = `<svg viewBox="0 0 24 24" fill="currentColor">${document.getElementById("i-info").innerHTML}</svg>`;

const $ = (id) => document.getElementById(id);
const element = (tag, className, text) => Object.assign(document.createElement(tag), { className, textContent: text ?? "" });

let code = null;

openLobby();
window.addEventListener("hashchange", () => location.reload());

async function openLobby() {
  code = (CODE.exec(location.hash) ?? CODE.exec(location.pathname))?.[1].toUpperCase() ?? null;
  $("lobby").hidden = false;
  if (!code) {
    $("lobby-title").textContent = "Watch together, in sync";
    $("lobby-detail").textContent = "Enter the code of a party on this relay.";
    $("code").hidden = false;
    return;
  }

  const party = await preview();
  if (party === null) return refuse("This party has ended", "Ask the host for a new invite.");
  if (party?.isFull && !sessionStorage.getItem(code)) return refuse("This party is full", "Someone has to leave before you can join.");

  const others = (party?.members ?? 0) - 1;
  $("lobby-title").textContent = !party?.host
    ? "You're invited to a party"
    : party.media
      ? `${party.host} is watching ${label(party.media)}`
      : `${party.host} is about to pick something`;
  $("lobby-detail").textContent = others > 0 ? `with ${others} other${others > 1 ? "s" : ""}` : "";

  const isPhone = /Android/i.test(navigator.userAgent);
  $("handoff").hidden = !isPhone;
  $("join").hidden = isPhone;
  $("name").value = localStorage.getItem(NAME) ?? "";
  checkName();
  if (!isPhone) $("name").focus();
}

/** Null when there is no such party, undefined when the relay did not say. */
async function preview() {
  try {
    const response = await fetch(`/rooms/${code}`);
    return response.ok ? await response.json() : response.status === 404 ? null : undefined;
  } catch {
    return undefined;
  }
}

function refuse(title, detail) {
  $("lobby-title").textContent = title;
  $("lobby-detail").textContent = detail;
}

$("code").addEventListener("submit", (event) => {
  event.preventDefault();
  location.href = `/${$("code-input").value.toUpperCase()}`;
});

$("copy").addEventListener("click", async () => {
  // Version 0.0.2 of the app only reads this form.
  await navigator.clipboard.writeText(`${location.origin}/#${code}`);
  $("copy").lastElementChild.textContent = "Invite copied";
});

$("stay").addEventListener("click", () => {
  $("handoff").hidden = true;
  $("join").hidden = false;
  $("name").focus();
});

// Enter does not submit a form whose button is disabled.
function checkName() {
  const isMissing = !$("name").value.trim();
  $("join-button").disabled = isMissing;
  $("name-hint").hidden = !isMissing;
}
$("name").addEventListener("input", checkName);

$("join").addEventListener("submit", (event) => {
  event.preventDefault();
  const name = $("name").value.trim();
  localStorage.setItem(NAME, name);
  $("lobby").hidden = true;
  $("room").hidden = false;
  enter(name);
});

function enter(name) {
  // Kept for this tab, so a refresh comes back as the same person.
  const key = sessionStorage.getItem(code) ?? crypto.randomUUID();
  sessionStorage.setItem(code, key);

  const query = new URLSearchParams({ key, name, web: "1" });
  const address = `${location.origin.replace(/^http/, "ws")}/rooms/${code}?${query}`;
  const session = new Session(() => new WebSocket(address));
  const player = new Player($("player"));
  const party = new Party(session, player);
  const fullscreen = new FullscreenChat(player.element, (text) => session.send({ type: "chat", text }));
  const syncPanel = $("sync");
  const sync = new SubtitleSync(syncPanel, player);
  const sound = new MessageSound();
  let reactions = loadReactions();
  let isEditing = false;
  let unread = 0;
  let lastName = null;
  let noteTimer = null;
  let current = null;
  let leaveTimer = null;

  session.addEventListener("room", ({ detail: notice }) => {
    if (!session.room) return;
    showMembers(session.room);
    showTitle();
    if (notice) tell(describe(notice, session.room));
  });

  session.addEventListener("chat", ({ detail: { memberId, name, text } }) => {
    const isMine = memberId === session.room?.you;
    const line = element("li", isMine ? "mine" : "");
    if (!isMine && lastName !== memberId) line.append(element("span", "name", name));
    line.append(element("span", "text", text));
    lastName = memberId;
    addLine(line);
    fullscreen.add(name, text);
    if (isMine) return;
    if (document.hidden || $("party").hidden) showUnread(unread + 1);
    const isInSight = !document.hidden && !$("party").hidden && !player.element.isFullscreenActive();
    sound.play(isInSight ? OPEN_CHAT_VOLUME : 1);
  });

  session.addEventListener("react", ({ detail: { emoji, name } }) => float(`${emoji} ${name}`, player.element));

  session.addEventListener("end", ({ detail: reason }) => {
    party.stop();
    window.removeEventListener("keydown", onReactionKey, true);
    clearTimeout(leaveTimer);
    player.clear();
    sync.close();
    if (document.fullscreenElement) document.exitFullscreen();
    if (reason === null) sessionStorage.removeItem(code);
    $("room").hidden = true;
    $("lobby").hidden = false;
    $("join").hidden = true;
    $("about").close();
    document.title = "Nightjar";
    refuse(reason ?? "You left the party", "Reload the page to join again.");
  });

  player.addEventListener("nosubtitle", ({ detail: name }) => note(`${name ?? "The subtitles"} did not load. Try again, or pick others.`));
  party.addEventListener("announce", ({ detail }) => note(detail));
  party.addEventListener("status", ({ detail: status }) => {
    if (JSON.stringify(status) === JSON.stringify(current)) return;
    // Only worth saying once. The rest stay for as long as they hold.
    const isTold = status?.isCalm;
    current = status;
    if (isTold) note(status.text);
    showStatus(status);
  });

  $("status-action").addEventListener("click", () => {
    if (current?.action === "retry") party.ask();
    if (current?.action === "play") {
      player.isBlocked = false;
      party.step();
    }
  });
  // An icon next to others is easy to hit by mistake, so leaving takes a second tap.
  $("leave").addEventListener("click", () => {
    if (leaveTimer) return session.leave();
    leaveTimer = setTimeout(() => {
      leaveTimer = null;
      showTitle();
    }, CONFIRM_MS);
    showTitle();
  });
  $("share").addEventListener("click", async () => {
    try {
      if (navigator.share && matchMedia("(pointer: coarse)").matches) return await navigator.share({ url: location.href });
      await navigator.clipboard.writeText(location.href);
      note("Invite copied");
    } catch {
      // Closed without sharing.
    }
  });

  const openAbout = () => {
    if (!party.about || !session.room?.media) return;
    fillAbout($("about"), session.room.media, party.about);
    $("about").showModal();
  };
  $("title").addEventListener("click", openAbout);
  $("about-close").addEventListener("click", () => $("about").close());
  $("about").addEventListener("click", ({ target }) => target === $("about") && $("about").close());
  // Else the player takes them as its shortcuts.
  $("about").addEventListener("keydown", (event) => event.stopPropagation());
  party.addEventListener("about", () => {
    $("title").disabled = !party.about;
    if (!party.about) {
      $("about").close();
      player.element.removeControl("about");
    } else {
      player.element.addControl({ id: "about", label: "About this title", icon: INFO, onSelect: openAbout });
    }
  });

  $("write").addEventListener("submit", (event) => {
    event.preventDefault();
    const text = $("message").value.trim();
    if (text) session.send({ type: "chat", text });
    $("message").value = "";
    $("send").disabled = true;
  });
  $("message").addEventListener("input", () => ($("send").disabled = !$("message").value.trim()));
  // Keeps the keyboard of a phone open.
  $("send").addEventListener("pointerdown", (event) => event.preventDefault());
  $("send").addEventListener("mousedown", (event) => event.preventDefault());
  // Safari on a phone lays its keyboard over the page instead of making room.
  window.visualViewport?.addEventListener("resize", () => {
    if (visualViewport.scale !== 1) return;
    $("room").style.height = `${visualViewport.height}px`;
    window.scrollTo(0, 0);
  });
  showReactions();
  // Before the player, which has shortcuts of its own.
  window.addEventListener("keydown", onReactionKey, true);
  $("sound").addEventListener("click", () => {
    sound.toggle();
    showSound();
  });
  showSound();
  document.addEventListener("visibilitychange", () => !document.hidden && !$("party").hidden && showUnread(0));
  $("hide-party").addEventListener("click", () => showPanel(false));
  $("show-party").addEventListener("click", () => showPanel(true));
  showPanel(localStorage.getItem(PANEL) !== "hidden");

  player.addEventListener("sync", () => {
    // Upright, the panel would cover the picture.
    if (player.element.isFullscreenActive() && player.element.clientHeight > player.element.clientWidth) player.element.toggleFullscreen();
    sync.open();
  });
  sync.addEventListener("toggle", () => {
    layOut();
    if (!sync.isOpen) player.element.focus();
  });
  // Not on a fullscreen event, because an iPhone sends none. There the player fills the page itself.
  new ResizeObserver(placeSync).observe(player.element);

  /** In fullscreen only what is inside the player shows. */
  function placeSync() {
    const { element } = player;
    const isOver = element.isFullscreenActive();
    const parent = isOver ? element.shadowRoot : $("room");
    if (syncPanel.parentNode !== parent) parent.append(syncPanel);
    syncPanel.classList.toggle("over", isOver);
    player.keepClear(isOver ? syncPanel.offsetWidth : 0);
  }

  function layOut() {
    $("room").classList.toggle("wide", $("party").hidden && !sync.isOpen);
    $("room").classList.toggle("syncing", sync.isOpen);
    fullscreen.setPanelHidden($("party").hidden || sync.isOpen);
    placeSync();
  }

  function showPanel(isShown) {
    localStorage.setItem(PANEL, isShown ? "shown" : "hidden");
    const hadFocus = $("party").contains(document.activeElement) || document.activeElement === $("show-party");
    $("party").hidden = !isShown;
    $("show-party").hidden = isShown;
    sync.close();
    layOut();
    if (isShown) showUnread(0);
    // On a phone that would open the keyboard.
    if (hadFocus) $(!isShown ? "show-party" : matchMedia("(pointer: coarse)").matches ? "hide-party" : "message").focus();
  }

  function showTitle() {
    if (!session.room) return;
    const { media } = session.room;
    const isAsking = leaveTimer !== null;
    $("leave").classList.toggle("asking", isAsking);
    $("title").title = media ? label(media) : "";
    $("title-text").textContent = isAsking ? "Tap again to leave" : media ? label(media) : `${host(session.room)?.name ?? "The"} party`;
    document.title = `${unread ? `(${unread}) ` : ""}${tabTitle(media)}`;
  }

  function onReactionKey(event) {
    if (event.ctrlKey || event.metaKey || event.altKey || event.shiftKey || $("about").open) return;
    if (event.composedPath()[0].matches?.("input, textarea, select, [contenteditable]")) return;
    const number = Number(event.key);
    if (!(number >= 1 && number <= MAX_REACTIONS)) return;
    event.preventDefault();
    event.stopImmediatePropagation();
    const emoji = reactions[number - 1];
    if (emoji && !event.repeat) session.send({ type: "react", emoji });
  }

  function showReactions() {
    const button = (text, label, onClick) => {
      const made = Object.assign(element("button", "", text), { type: "button", ariaLabel: label, title: label });
      made.addEventListener("click", onClick);
      return made;
    };
    const change = (emoji) => {
      reactions = toggled(reactions, emoji);
      saveReactions(reactions);
      showReactions();
    };
    const edit = button("", isEditing ? "Done" : "Change reactions", () => {
      isEditing = !isEditing;
      showReactions();
      $("reactions").lastElementChild.focus();
    });
    edit.className = "icon edit";
    edit.append(icon(isEditing ? "check" : "edit"));

    $("reactions").replaceChildren(
      ...reactions.map((emoji, i) => {
        if (!isEditing) {
          const made = button(emoji, `React ${emoji}`, () => session.send({ type: "react", emoji }));
          made.title = `Press ${i + 1}`;
          made.append(element("kbd", "", i + 1));
          return made;
        }
        const made = button(emoji, `Remove ${emoji}`, () => change(emoji));
        const mark = element("span", "mark");
        mark.append(icon("close"));
        made.append(mark);
        return made;
      }),
      edit,
    );
    $("palette").hidden = !isEditing;
    $("palette").replaceChildren(
      element("p", "", reactions.length === MAX_REACTIONS ? "Remove one below to add another" : `Pick up to ${MAX_REACTIONS} reactions`),
      ...PALETTE.map((emoji) => {
        const made = button(emoji, `Add ${emoji}`, () => change(emoji));
        made.disabled = reactions.length === MAX_REACTIONS || reactions.includes(emoji);
        return made;
      }),
    );
  }

  function showSound() {
    const text = sound.isOn ? "Turn message sound off" : "Turn message sound on";
    Object.assign($("sound"), { title: text, ariaLabel: text });
    $("sound").replaceChildren(icon(sound.isOn ? "sound" : "silent"));
  }

  function tell(text) {
    lastName = null;
    addLine(element("li", "notice", text));
    fullscreen.add(null, text);
  }

  function note(text) {
    $("note").textContent = text;
    $("note").hidden = false;
    clearTimeout(noteTimer);
    noteTimer = setTimeout(() => ($("note").hidden = !current?.isQuiet || current.isCalm), NOTE_MS);
  }

  // Quiet ones sit in a corner, because there is a picture to look at.
  function showStatus(status) {
    const isFull = status !== null && !status.isQuiet;
    $("status").hidden = !isFull;
    if (isFull) {
      $("status").classList.toggle("busy", status.isBusy === true);
      $("status-text").textContent = status.text;
      $("status-hint").textContent = status.hint ?? "";
      $("status-action").hidden = !status.action;
      $("status-action").replaceChildren(...(status.action === "play" ? [icon("play"), "Play"] : ["Try again"]));
      $("note").hidden = true;
    } else if (status && !status.isCalm) {
      clearTimeout(noteTimer);
      $("note").textContent = status.text;
      $("note").hidden = false;
    } else if (!status) {
      $("note").hidden = true;
    }
  }

  function showUnread(count) {
    unread = count;
    $("unread").textContent = count;
    $("unread").hidden = !count;
    showTitle();
  }
}

function showMembers(room) {
  $("members").replaceChildren(
    ...room.members.map((member) => {
      const row = element("li", [member.isWatching && "watching", !member.isOnline && "offline"].filter(Boolean).join(" "));
      const isHost = member.id === room.hostId && !member.isWeb;
      const face = element("span", "face", member.name.slice(0, 1).toUpperCase());
      if (isHost) {
        const star = element("span", "star");
        star.append(icon("star"));
        face.append(star);
      }
      const state = !member.isOnline ? "offline" : member.isWatching ? "watching" : "not watching yet";
      row.title = [member.name, isHost && "host", member.isWeb && "in a browser", state].filter(Boolean).join(", ");
      row.append(face, element("span", "who", member.id === room.you ? "You" : member.name));
      if (member.isWeb) row.append(element("span", "role", "Browser"));
      return row;
    }),
  );
}

// Also when the keyboard or a new layout takes some of its height.
let isAtEnd = true;
const toEnd = () => isAtEnd && ($("chat").scrollTop = $("chat").scrollHeight);
new ResizeObserver(toEnd).observe($("chat"));
$("chat").addEventListener("scroll", ({ target }) => (isAtEnd = target.scrollHeight - target.scrollTop - target.clientHeight < 60));

function addLine(line) {
  const chat = $("chat");
  chat.append(line);
  if (chat.children.length > MAX_LINES) chat.firstElementChild.remove();
  toEnd();
  if (matchMedia("(prefers-reduced-motion: reduce)").matches) return;
  line.animate([{ opacity: 0, transform: "translateY(16px)" }, {}], { duration: 350, easing: "cubic-bezier(0.05, 0.7, 0.1, 1)" });
}

// The page is out of sight in fullscreen, but whatever is inside the fullscreen element is not.
function float(text, player) {
  const parent = document.fullscreenElement === null ? $("floats") : (player.shadowRoot ?? player);
  const area = $("stage").getBoundingClientRect();
  const width = document.fullscreenElement === null ? area.width : innerWidth;
  const bubble = element("div", "", text);
  Object.assign(bubble.style, {
    position: "fixed",
    left: `${area.left + width * (0.6 + Math.random() * 0.3)}px`,
    bottom: "90px",
    font: "600 22px system-ui, sans-serif",
    color: "#eae6f5",
    textShadow: "0 1px 6px rgb(0 0 0 / .8)",
    pointerEvents: "none",
    zIndex: 2147483647,
  });
  parent.append(bubble);
  const isCalm = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const frames = isCalm
    ? [{ opacity: 1 }, { opacity: 1, offset: 0.8 }, { opacity: 0 }]
    : [
        { transform: "scale(0)", opacity: 1 },
        { transform: "scale(1)", opacity: 1, offset: 0.1 },
        { transform: "translateY(-40vh)", opacity: 0 },
      ];
  bubble.animate(frames, { duration: 3_000, easing: "ease-out" }).finished.finally(() => bubble.remove());
}

function describe({ kind, memberId, name }, room) {
  switch (kind) {
    case "paused":
      return `${name} paused`;
    case "resumed":
      return `${name} pressed play`;
    case "seeked":
      return `${name} jumped to ${clock(room.positionMs)}`;
    case "speed":
      return `${name} set the speed to ${room.speed}x`;
    case "media":
      return `${name} put on ${label(room.media)}`;
    case "locked":
      return `${name} locked the controls`;
    case "unlocked":
      return `${name} unlocked the controls`;
    case "host":
      return memberId === room.you ? "You are the host now" : `${name} is the host now`;
    case "kicked":
      return `${name} was removed`;
    default:
      return `${name} ${kind}`;
  }
}
