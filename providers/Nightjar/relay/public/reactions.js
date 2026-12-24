const SETTING = "nightjar-reactions";
export const MAX_REACTIONS = 4;
// The same ones as in QuickReactions.kt.
export const PALETTE = ["❤️", "😂", "😮", "😢", "🔥", "👏", "👍", "👎", "😍", "🥰", "😭", "😱", "😡", "🤔", "🙄", "🤣", "😎", "🤯", "🥳", "💀", "👀", "🙏", "🎉", "🍿"];

export function loadReactions() {
  const saved = localStorage.getItem(SETTING);
  return saved === null ? PALETTE.slice(0, MAX_REACTIONS) : saved.split(" ").filter((emoji) => PALETTE.includes(emoji));
}

export const saveReactions = (chosen) => localStorage.setItem(SETTING, chosen.join(" "));

export function toggled(chosen, emoji) {
  if (chosen.includes(emoji)) return chosen.filter((other) => other !== emoji);
  return chosen.length < MAX_REACTIONS ? [...chosen, emoji] : chosen;
}
