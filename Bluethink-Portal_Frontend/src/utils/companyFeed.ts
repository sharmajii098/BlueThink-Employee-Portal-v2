/** Pure helpers for the Company Feed page (no React), kept apart so they can be unit tested. */
export const initials = (name?: string | null) => String(name || "?").split(/[\s@._-]+/).filter(Boolean).slice(0, 2).map(s => s[0]!.toUpperCase()).join("") || "?";
const AVATAR_TONES = ["#0b4aae", "#0f766e", "#6d3fd6", "#b4233c", "#b45309", "#0e7490", "#4d7c0f", "#be185d"];
export const avatarTone = (key?: string | null) => { let h = 0; for (const c of String(key || "")) h = (h * 31 + c.charCodeAt(0)) >>> 0; return AVATAR_TONES[h % AVATAR_TONES.length]; };
export function timeAgo(iso: string, now = Date.now()) {
  const t = new Date(iso).getTime(); if (!Number.isFinite(t)) return "";
  const s = Math.max(0, Math.round((now - t) / 1000));
  if (s < 60) return "just now"; if (s < 3600) return `${Math.floor(s / 60)} min`; if (s < 86400) return `${Math.floor(s / 3600)} h`;
  if (s < 7 * 86400) return `${Math.floor(s / 86400)} d`;
  return new Date(t).toLocaleDateString("en-IN", { day: "numeric", month: "short", year: new Date(t).getFullYear() === new Date(now).getFullYear() ? undefined : "numeric" });
}
export const sizeText = (b: number) => b >= 1024 * 1024 ? `${Math.round(b / 1024 / 1024)} MB` : `${Math.round(b / 1024)} KB`;
/** Splits text into plain parts and https links; React escapes the text itself. */
export function linkParts(text: string): { text: string; href?: string }[] {
  const out: { text: string; href?: string }[] = []; const re = /https:\/\/[^\s<>"']+/g; let last = 0; let m: RegExpExecArray | null;
  while ((m = re.exec(text))) { if (m.index > last) out.push({ text: text.slice(last, m.index) }); const href = m[0].replace(/[.,!?)]+$/, ""); out.push({ text: href, href }); last = m.index + href.length; re.lastIndex = last; }
  if (last < text.length) out.push({ text: text.slice(last) }); return out;
}
export const pollPercent = (votes: number, total: number) => total > 0 ? Math.round((votes / total) * 100) : 0;

/* ---------- Instagram-style helpers ---------- */

export type RichPart = { text: string; href?: string; mention?: string; tag?: string };
const MENTION_RE = /(?<![\p{L}\p{N}_.@])@([A-Za-z0-9][A-Za-z0-9._-]{1,59})/gu;
const TAG_RE = /(?<![\p{L}\p{M}\p{N}_/&#])#([\p{L}\p{M}\p{N}_]{2,40})(?![\p{L}\p{M}\p{N}_])/gu;

/** Splits text into plain text, https links, @mentions of real people (shown by name) and #hashtags. */
export function richParts(text: string, mentions: Record<string, string> = {}): RichPart[] {
  const out: RichPart[] = [];
  for (const part of linkParts(text)) {
    if (part.href) { out.push(part); continue; }
    const s = part.text; const hits: { at: number; end: number; part: RichPart }[] = [];
    for (const m of s.matchAll(MENTION_RE)) {
      const id = m[1]!.replace(/[.-]+$/, ""); const name = mentions[id];
      if (name) hits.push({ at: m.index!, end: m.index! + 1 + id.length, part: { text: `@${name}`, mention: id } });
    }
    for (const m of s.matchAll(TAG_RE)) hits.push({ at: m.index!, end: m.index! + m[0].length, part: { text: m[0], tag: m[1]!.toLowerCase() } });
    hits.sort((a, b) => a.at - b.at); let last = 0;
    for (const h of hits) { if (h.at < last) continue; if (h.at > last) out.push({ text: s.slice(last, h.at) }); out.push(h.part); last = h.end; }
    if (last < s.length) out.push({ text: s.slice(last) });
  }
  return out;
}

export const REACTIONS = [
  { key: "LIKE", emoji: "❤️", label: "Love" },
  { key: "CLAP", emoji: "👏", label: "Clap" },
  { key: "LAUGH", emoji: "😂", label: "Haha" },
  { key: "CELEBRATE", emoji: "🎉", label: "Celebrate" },
  { key: "WOW", emoji: "😮", label: "Wow" },
] as const;
export type ReactionKey = typeof REACTIONS[number]["key"];
export const reactionEmoji = (key?: string | null) => REACTIONS.find(r => r.key === key)?.emoji || "❤️";

/** Shape of a post's photo frame, like Instagram: between 4:5 (tall) and 1.91:1 (wide). Width ÷ height. */
export function fitRatio(width?: number, height?: number) {
  if (!width || !height || !Number.isFinite(width / height)) return 1;
  return Math.min(1.91, Math.max(0.8, width / height));
}

/** The @word being typed at the caret, for mention suggestions. */
export function mentionQuery(text: string, caret: number): { start: number; query: string } | null {
  const before = text.slice(0, caret); const m = /(^|[\s(])@([A-Za-z0-9._-]{0,40})$/.exec(before);
  return m ? { start: caret - m[2]!.length - 1, query: m[2]! } : null;
}
export function insertMention(text: string, start: number, caret: number, username: string) {
  const insert = `@${username} `; const next = text.slice(0, start) + insert + text.slice(caret).replace(/^\s+/, "");
  return { text: next, caret: start + insert.length };
}

/** The part of a photo to keep: ratio is width ÷ height (null keeps the photo's own shape), zoom ≥ 1, ox/oy from -1 to 1. */
export function cropRect(w: number, h: number, ratio: number | null, zoom = 1, ox = 0, oy = 0) {
  const r = ratio ?? w / h; let cw = w, ch = w / r; if (ch > h) { ch = h; cw = h * r; }
  const z = Math.max(1, zoom); cw /= z; ch /= z;
  const clamp = (v: number) => Math.max(-1, Math.min(1, v));
  const sx = (w - cw) / 2 * (1 + clamp(ox)); const sy = (h - ch) / 2 * (1 + clamp(oy));
  return { sx: Math.round(sx), sy: Math.round(sy), sw: Math.round(cw), sh: Math.round(ch) };
}
/** Size that fits inside max × max without making the photo bigger. */
export function fitInside(w: number, h: number, max: number) {
  const s = Math.min(1, max / Math.max(w, h)); return { w: Math.max(1, Math.round(w * s)), h: Math.max(1, Math.round(h * s)) };
}

export type PhotoFilter = { key: string; label: string; brightness: number; contrast: number; saturate: number; warmth: number; sepia: number };
export const PHOTO_FILTERS: PhotoFilter[] = [
  { key: "normal", label: "Normal", brightness: 1, contrast: 1, saturate: 1, warmth: 0, sepia: 0 },
  { key: "bright", label: "Bright", brightness: 1.15, contrast: 1.05, saturate: 1.05, warmth: 0, sepia: 0 },
  { key: "vivid", label: "Vivid", brightness: 1.03, contrast: 1.12, saturate: 1.4, warmth: 0, sepia: 0 },
  { key: "warm", label: "Warm", brightness: 1.04, contrast: 1, saturate: 1.1, warmth: 18, sepia: 0 },
  { key: "cool", label: "Cool", brightness: 1.02, contrast: 1.02, saturate: 0.95, warmth: -18, sepia: 0 },
  { key: "mono", label: "Black & white", brightness: 1.02, contrast: 1.1, saturate: 0, warmth: 0, sepia: 0 },
  { key: "vintage", label: "Vintage", brightness: 1.05, contrast: 0.92, saturate: 0.85, warmth: 6, sepia: 0.35 },
];
/** Applies a filter to RGBA pixels in place. Works in every browser (no canvas filter support needed). */
export function applyFilter(px: Uint8ClampedArray, f: PhotoFilter) {
  if (f.key === "normal") return;
  for (let i = 0; i < px.length; i += 4) {
    let r = px[i]!, g = px[i + 1]!, b = px[i + 2]!;
    r *= f.brightness; g *= f.brightness; b *= f.brightness;
    r = (r - 128) * f.contrast + 128; g = (g - 128) * f.contrast + 128; b = (b - 128) * f.contrast + 128;
    const grey = 0.299 * r + 0.587 * g + 0.114 * b;
    r = grey + (r - grey) * f.saturate; g = grey + (g - grey) * f.saturate; b = grey + (b - grey) * f.saturate;
    if (f.sepia) { const sr = 0.393 * r + 0.769 * g + 0.189 * b, sg = 0.349 * r + 0.686 * g + 0.168 * b, sb = 0.272 * r + 0.534 * g + 0.131 * b; r += (sr - r) * f.sepia; g += (sg - g) * f.sepia; b += (sb - b) * f.sepia; }
    r += f.warmth; b -= f.warmth;
    px[i] = r; px[i + 1] = g; px[i + 2] = b;
  }
}
