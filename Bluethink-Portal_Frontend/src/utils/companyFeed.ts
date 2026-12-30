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
