import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useSelector } from "react-redux";
import { useSearchParams } from "react-router-dom";
import {
  Alert, Autocomplete, Avatar, Box, Button, CircularProgress, Dialog, DialogActions, DialogContent,
  DialogTitle, IconButton, LinearProgress, Menu, MenuItem, Snackbar, TextField, Tooltip,
} from "@mui/material";
import FavoriteRoundedIcon from "@mui/icons-material/FavoriteRounded";
import FavoriteBorderRoundedIcon from "@mui/icons-material/FavoriteBorderRounded";
import ChatBubbleOutlineRoundedIcon from "@mui/icons-material/ChatBubbleOutlineRounded";
import ShareRoundedIcon from "@mui/icons-material/ShareRounded";
import PhotoLibraryRoundedIcon from "@mui/icons-material/PhotoLibraryRounded";
import VideocamRoundedIcon from "@mui/icons-material/VideocamRounded";
import PollRoundedIcon from "@mui/icons-material/PollRounded";
import MoreHorizRoundedIcon from "@mui/icons-material/MoreHorizRounded";
import CloseRoundedIcon from "@mui/icons-material/CloseRounded";
import ChevronLeftRoundedIcon from "@mui/icons-material/ChevronLeftRounded";
import ChevronRightRoundedIcon from "@mui/icons-material/ChevronRightRounded";
import CakeRoundedIcon from "@mui/icons-material/CakeRounded";
import WorkspacePremiumRoundedIcon from "@mui/icons-material/WorkspacePremiumRounded";
import WavingHandRoundedIcon from "@mui/icons-material/WavingHandRounded";
import PlayArrowRoundedIcon from "@mui/icons-material/PlayArrowRounded";
import SendRoundedIcon from "@mui/icons-material/SendRounded";
import FlagRoundedIcon from "@mui/icons-material/FlagRounded";
import VisibilityOffRoundedIcon from "@mui/icons-material/VisibilityOffRounded";
import DeleteOutlineRoundedIcon from "@mui/icons-material/DeleteOutlineRounded";
import RepeatRoundedIcon from "@mui/icons-material/RepeatRounded";
import ForumRoundedIcon from "@mui/icons-material/ForumRounded";
import GridViewRoundedIcon from "@mui/icons-material/GridViewRounded";
import type { RootState } from "../store";
import { api } from "../services/api";
import "./company-feed.css";

/* ---------- Types shared with /api/feed ---------- */
export type FeedAuthor = { username: string; name: string; designation?: string | null; department?: string | null; role?: string | null };
export type FeedMedia = { id: number; kind: "IMAGE" | "VIDEO"; contentType: string; durationSeconds?: number | null; hasPoster?: boolean };
export type FeedPollOption = { id: number; label: string; votes: number };
export type FeedPoll = { options: FeedPollOption[]; myVoteOptionId?: number | null; totalVotes: number; closesAt: string; closed: boolean };
export type FeedCelebration = { type: "BIRTHDAY" | "WORK_ANNIVERSARY" | "NEW_JOINER"; subjectName: string; subjectUsername?: string | null; years?: number | null; department?: string | null; designation?: string | null };
export type FeedComment = { id: number; author: FeedAuthor; body: string; createdAt: string; canDelete: boolean };
export type FeedPost = {
  id: number; kind: "TEXT" | "MEDIA" | "POLL" | "CELEBRATION" | "SHARE"; author: FeedAuthor | null; body: string; createdAt: string;
  media: FeedMedia[]; poll?: FeedPoll | null; celebration?: FeedCelebration | null; shared?: FeedPost | null; sharedUnavailable?: boolean;
  likeCount: number; likedByMe: boolean; likers: string[]; commentCount: number; shareCount: number; comments: FeedComment[];
  canDelete: boolean; canModerate: boolean; reportedByMe: boolean; hidden: boolean;
};
type FeedPage = { items: FeedPost[]; nextBefore: number | null };
type FeedConfig = { maxImages: number; maxImageBytes: number; maxVideoBytes: number; maxVideoSeconds: number; maxBodyChars: number };
type FeedReport = { id: number; post: FeedPost; reporterName: string; reason: string; createdAt: string };
type Milestone = { userId?: string | null; employeeName?: string; department?: string | null; type: "BIRTHDAY" | "WORK_ANNIVERSARY"; date: string; daysUntil: number; yearsCompleted?: number };
type ChatPerson = { username: string; name: string; designation?: string };
type Filter = "ALL" | "MEDIA" | "POLLS" | "CELEBRATIONS" | "REPORTED";
type Draft = { file: File; preview: string; kind: "IMAGE" | "VIDEO"; seconds?: number; poster?: Blob | null };

const DEFAULT_CONFIG: FeedConfig = { maxImages: 10, maxImageBytes: 10 * 1024 * 1024, maxVideoBytes: 19 * 1024 * 1024, maxVideoSeconds: 120, maxBodyChars: 3000 };
const IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp"];
const VIDEO_TYPES = ["video/mp4", "video/quicktime"];

/* ---------- Small helpers ---------- */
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
const sizeText = (b: number) => b >= 1024 * 1024 ? `${Math.round(b / 1024 / 1024)} MB` : `${Math.round(b / 1024)} KB`;
const errorText = (e: any, fallback: string) => typeof e?.response?.data?.message === "string" ? e.response.data.message : fallback;
/** Splits text into plain parts and https links; React escapes the text itself. */
export function linkParts(text: string): { text: string; href?: string }[] {
  const out: { text: string; href?: string }[] = []; const re = /https:\/\/[^\s<>"']+/g; let last = 0; let m: RegExpExecArray | null;
  while ((m = re.exec(text))) { if (m.index > last) out.push({ text: text.slice(last, m.index) }); const href = m[0].replace(/[.,!?)]+$/, ""); out.push({ text: href, href }); last = m.index + href.length; re.lastIndex = last; }
  if (last < text.length) out.push({ text: text.slice(last) }); return out;
}
export const pollPercent = (votes: number, total: number) => total > 0 ? Math.round((votes / total) * 100) : 0;

/* Media files need the sign-in token, so they are fetched as blobs and cached for the page. */
const mediaCache = new Map<string, Promise<string>>();
function mediaUrl(path: string) {
  let p = mediaCache.get(path);
  if (!p) { p = api.get(path, { responseType: "blob" }).then(r => URL.createObjectURL(r.data as Blob)); p.catch(() => mediaCache.delete(path)); mediaCache.set(path, p); }
  return p;
}
function useMedia(path: string | null) {
  const [url, setUrl] = useState(""); const ref = useRef<HTMLDivElement | null>(null);
  useEffect(() => {
    if (!path) return; let live = true; const el = ref.current;
    const load = () => mediaUrl(path).then(u => { if (live) setUrl(u); }).catch(() => undefined);
    if (!el || typeof IntersectionObserver === "undefined") { void load(); return () => { live = false; }; }
    const io = new IntersectionObserver(es => { if (es.some(e => e.isIntersecting)) { io.disconnect(); void load(); } }, { rootMargin: "400px" });
    io.observe(el); return () => { live = false; io.disconnect(); };
  }, [path]);
  return { url, ref };
}

function PersonAvatar({ name, username, size = 42 }: { name?: string | null; username?: string | null; size?: number }) {
  return <Avatar className="bt-feed-avatar" sx={{ width: size, height: size, bgcolor: avatarTone(username || name), fontSize: size * 0.38 }}>{initials(name)}</Avatar>;
}
function RichText({ text, clamp }: { text: string; clamp?: boolean }) {
  const [open, setOpen] = useState(false); const long = clamp && (text.length > 420 || text.split("\n").length > 6);
  return <div className="bt-feed-text-wrap"><p className={`bt-feed-text${long && !open ? " is-clamped" : ""}`}>{linkParts(text).map((p, i) => p.href ? <a key={i} href={p.href} target="_blank" rel="noopener noreferrer">{p.text}</a> : <span key={i}>{p.text}</span>)}</p>{long && <button type="button" className="bt-feed-more" onClick={() => setOpen(v => !v)}>{open ? "Show less" : "See more"}</button>}</div>;
}

/* ---------- Media ---------- */
function MediaTile({ m, onOpen, extra }: { m: FeedMedia; onOpen: () => void; extra?: number }) {
  const { url, ref } = useMedia(m.kind === "IMAGE" ? `/feed/media/${m.id}` : m.hasPoster ? `/feed/media/${m.id}/poster` : null);
  return <div ref={ref} className={`bt-feed-tile${m.kind === "VIDEO" ? " is-video" : ""}`} role="button" tabIndex={0} aria-label={m.kind === "VIDEO" ? "Play video" : "Open photo"} onClick={onOpen} onKeyDown={e => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onOpen(); } }}>
    {url ? <img src={url} alt="" loading="lazy" /> : <span className="bt-feed-tile-wait" />}
    {m.kind === "VIDEO" && <span className="bt-feed-play"><PlayArrowRoundedIcon />{m.durationSeconds ? <em>{Math.floor(m.durationSeconds / 60)}:{String(Math.round(m.durationSeconds % 60)).padStart(2, "0")}</em> : null}</span>}
    {extra ? <span className="bt-feed-tile-more">+{extra}</span> : null}
  </div>;
}
function MediaGrid({ media, onOpen }: { media: FeedMedia[]; onOpen: (i: number) => void }) {
  if (!media.length) return null; const shown = media.slice(0, 4); const extra = media.length - shown.length;
  return <div className={`bt-feed-media n${shown.length}`}>{shown.map((m, i) => <MediaTile key={m.id} m={m} onOpen={() => onOpen(i)} extra={i === shown.length - 1 && extra > 0 ? extra : undefined} />)}</div>;
}
function Lightbox({ media, start, onClose }: { media: FeedMedia[]; start: number; onClose: () => void }) {
  const [i, setI] = useState(start); const m = media[i];
  const [url, setUrl] = useState(""); const [failed, setFailed] = useState(false);
  useEffect(() => { if (!m) return; let live = true; setUrl(""); setFailed(false); mediaUrl(`/feed/media/${m.id}`).then(u => { if (live) setUrl(u); }).catch(() => { if (live) setFailed(true); }); return () => { live = false; }; }, [m]);
  useEffect(() => { const k = (e: KeyboardEvent) => { if (e.key === "ArrowRight") setI(v => Math.min(media.length - 1, v + 1)); if (e.key === "ArrowLeft") setI(v => Math.max(0, v - 1)); }; window.addEventListener("keydown", k); return () => window.removeEventListener("keydown", k); }, [media.length]);
  if (!m) return null;
  return <Dialog open onClose={onClose} fullScreen PaperProps={{ className: "bt-feed-lightbox" }}>
    <IconButton className="bt-feed-lb-close" aria-label="Close" onClick={onClose}><CloseRoundedIcon /></IconButton>
    {media.length > 1 && <span className="bt-feed-lb-count">{i + 1} / {media.length}</span>}
    <div className="bt-feed-lb-stage">
      {failed ? <p className="bt-feed-lb-msg">This file could not be loaded.</p> : !url ? <CircularProgress sx={{ color: "#fff" }} /> : m.kind === "VIDEO" ? <video src={url} controls autoPlay playsInline /> : <img src={url} alt="" />}
    </div>
    {i > 0 && <IconButton className="bt-feed-lb-nav prev" aria-label="Previous" onClick={() => setI(i - 1)}><ChevronLeftRoundedIcon /></IconButton>}
    {i < media.length - 1 && <IconButton className="bt-feed-lb-nav next" aria-label="Next" onClick={() => setI(i + 1)}><ChevronRightRoundedIcon /></IconButton>}
  </Dialog>;
}

/* ---------- Poll ---------- */
function PollBlock({ post, onVote }: { post: FeedPost; onVote: (optionId: number) => void }) {
  const p = post.poll; if (!p) return null; const voted = p.myVoteOptionId != null; const showResults = voted || p.closed;
  const ends = new Date(p.closesAt); const left = Math.ceil((ends.getTime() - Date.now()) / 86400000);
  return <div className="bt-feed-poll">
    {p.options.map(o => { const pct = pollPercent(o.votes, p.totalVotes); const mine = p.myVoteOptionId === o.id;
      return showResults
        ? <div key={o.id} className={`bt-feed-poll-row result${mine ? " mine" : ""}`}><span className="bar" style={{ width: `${pct}%` }} /><span className="label">{o.label}</span><strong>{pct}%</strong></div>
        : <button key={o.id} type="button" className="bt-feed-poll-row" onClick={() => onVote(o.id)}><span className="label">{o.label}</span></button>; })}
    <div className="bt-feed-poll-meta">{p.totalVotes} {p.totalVotes === 1 ? "vote" : "votes"} · {p.closed ? "Poll closed" : left <= 1 ? "Ends today" : `${left} days left`}{voted && !p.closed ? " · You voted" : ""}</div>
  </div>;
}

/* ---------- Celebration banner ---------- */
function CelebrationBanner({ c }: { c: FeedCelebration }) {
  const icon = c.type === "BIRTHDAY" ? <CakeRoundedIcon /> : c.type === "WORK_ANNIVERSARY" ? <WorkspacePremiumRoundedIcon /> : <WavingHandRoundedIcon />;
  const title = c.type === "BIRTHDAY" ? `Happy birthday, ${c.subjectName}!` : c.type === "WORK_ANNIVERSARY" ? `${c.years || ""} ${c.years === 1 ? "year" : "years"} at BlueThink` : `Welcome to BlueThink, ${c.subjectName}!`;
  const sub = c.type === "WORK_ANNIVERSARY" ? `Congratulations, ${c.subjectName}` : [c.designation, c.department].filter(Boolean).join(" · ");
  return <div className={`bt-feed-celebration t-${c.type.toLowerCase()}`}>
    <span className="bt-feed-confetti" aria-hidden="true" />
    <div className="bt-feed-cel-icon">{icon}</div>
    <div><h3>{title}</h3>{sub && <p>{sub}</p>}</div>
  </div>;
}

/* ---------- Comments ---------- */
function Comments({ post, me, onChanged }: { post: FeedPost; me: string; onChanged: (p: Partial<FeedPost>) => void }) {
  const [all, setAll] = useState<FeedComment[] | null>(null); const [text, setText] = useState(""); const [busy, setBusy] = useState(false); const [err, setErr] = useState("");
  const list = all || post.comments;
  async function loadAll() { try { const r = await api.get<FeedComment[]>(`/feed/posts/${post.id}/comments`); setAll(Array.isArray(r.data) ? r.data : []); } catch (e) { setErr(errorText(e, "Could not load comments.")); } }
  async function send() { const body = text.trim(); if (!body || busy) return; setBusy(true); setErr(""); try { const r = await api.post<FeedComment>(`/feed/posts/${post.id}/comments`, { body }); setText(""); const next = [...list, r.data]; setAll(next); onChanged({ commentCount: post.commentCount + 1, comments: next.slice(-2) }); } catch (e) { setErr(errorText(e, "Could not post your comment.")); } finally { setBusy(false); } }
  async function remove(c: FeedComment) { if (!window.confirm("Delete this comment?")) return; try { await api.delete(`/feed/comments/${c.id}`); const next = list.filter(x => x.id !== c.id); setAll(next); onChanged({ commentCount: Math.max(0, post.commentCount - 1), comments: next.slice(-2) }); } catch (e) { setErr(errorText(e, "Could not delete the comment.")); } }
  return <div className="bt-feed-comments">
    {!all && post.commentCount > list.length && <button type="button" className="bt-feed-link" onClick={() => void loadAll()}>View all {post.commentCount} comments</button>}
    {list.map(c => <div key={c.id} className="bt-feed-comment"><PersonAvatar name={c.author.name} username={c.author.username} size={30} /><div className="bubble"><div className="head"><strong>{c.author.name}</strong><span>{timeAgo(c.createdAt)}</span>{c.canDelete && <IconButton size="small" aria-label="Delete comment" onClick={() => void remove(c)}><DeleteOutlineRoundedIcon fontSize="inherit" /></IconButton>}</div><RichText text={c.body} /></div></div>)}
    {err && <Alert severity="error" onClose={() => setErr("")}>{err}</Alert>}
    <div className="bt-feed-comment-box"><PersonAvatar name={me} username={me} size={30} /><TextField size="small" fullWidth placeholder="Write a comment…" value={text} inputProps={{ maxLength: 1000, "aria-label": "Write a comment" }} onChange={e => setText(e.target.value)} onKeyDown={e => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); void send(); } }} /><IconButton aria-label="Post comment" disabled={!text.trim() || busy} onClick={() => void send()}><SendRoundedIcon /></IconButton></div>
  </div>;
}

/* ---------- Post card ---------- */
function PostCard({ post, me, myName, onChange, onRemove, onShare, onToast, compact }: {
  post: FeedPost; me: string; myName: string; onChange: (id: number, p: Partial<FeedPost>) => void; onRemove: (id: number) => void;
  onShare: (p: FeedPost, how: "FEED" | "CHAT") => void; onToast: (s: string) => void; compact?: boolean;
}) {
  const [menu, setMenu] = useState<HTMLElement | null>(null); const [shareMenu, setShareMenu] = useState<HTMLElement | null>(null);
  const [lightbox, setLightbox] = useState<number | null>(null); const [showComments, setShowComments] = useState(post.comments.length > 0);
  const [report, setReport] = useState(false); const [reason, setReason] = useState(""); const [hideOpen, setHideOpen] = useState(false); const [hideReason, setHideReason] = useState("");
  const likeBusy = useRef(false);
  async function toggleLike() {
    if (likeBusy.current) return; likeBusy.current = true; const was = post.likedByMe;
    onChange(post.id, { likedByMe: !was, likeCount: Math.max(0, post.likeCount + (was ? -1 : 1)), likers: was ? post.likers.filter(n => n !== myName) : [myName, ...post.likers].slice(0, 3) });
    try { if (was) await api.delete(`/feed/posts/${post.id}/like`); else await api.post(`/feed/posts/${post.id}/like`); }
    catch (e) { onChange(post.id, { likedByMe: was, likeCount: post.likeCount, likers: post.likers }); onToast(errorText(e, "Could not save your like.")); }
    finally { likeBusy.current = false; }
  }
  async function vote(optionId: number) {
    const before = post.poll; if (!before || before.closed || before.myVoteOptionId != null) return;
    onChange(post.id, { poll: { ...before, myVoteOptionId: optionId, totalVotes: before.totalVotes + 1, options: before.options.map(o => o.id === optionId ? { ...o, votes: o.votes + 1 } : o) } });
    try { const r = await api.post<FeedPost>(`/feed/posts/${post.id}/vote`, { optionId }); if (r.data?.poll) onChange(post.id, { poll: r.data.poll }); }
    catch (e) { onChange(post.id, { poll: before }); onToast(errorText(e, "Could not save your vote.")); }
  }
  async function remove() { setMenu(null); if (!window.confirm("Delete this post for everyone?")) return; try { await api.delete(`/feed/posts/${post.id}`); onRemove(post.id); onToast("Post deleted."); } catch (e) { onToast(errorText(e, "Could not delete the post.")); } }
  async function sendReport() { const r = reason.trim(); if (r.length < 3) return; try { await api.post(`/feed/posts/${post.id}/report`, { reason: r }); setReport(false); setReason(""); onChange(post.id, { reportedByMe: true }); onToast("Thank you. HR will review this post."); } catch (e) { onToast(errorText(e, "Could not send the report.")); } }
  async function hide() { const r = hideReason.trim(); if (r.length < 3) return; try { await api.post(`/feed/posts/${post.id}/hide`, { reason: r }); setHideOpen(false); setHideReason(""); onRemove(post.id); onToast("Post hidden from the feed."); } catch (e) { onToast(errorText(e, "Could not hide the post.")); } }
  const a = post.author; const isCelebration = post.kind === "CELEBRATION";
  return <article className={`bt-feed-card${isCelebration ? " is-celebration" : ""}${compact ? " is-compact" : ""}`} id={`post-${post.id}`}>
    <header className="bt-feed-head">
      {isCelebration || !a ? <Avatar className="bt-feed-avatar bt-feed-avatar-brand" sx={{ width: 42, height: 42 }}>B</Avatar> : <PersonAvatar name={a.name} username={a.username} />}
      <div className="who">
        <strong>{isCelebration || !a ? "BlueThink" : a.name}{post.kind === "SHARE" && <span className="bt-feed-shared-tag"><RepeatRoundedIcon fontSize="inherit" /> shared a post</span>}</strong>
        <span>{[isCelebration ? "Celebration" : a ? [a.designation, a.department].filter(Boolean).join(" · ") : "", timeAgo(post.createdAt)].filter(Boolean).join(" · ")}</span>
      </div>
      {!compact && <IconButton aria-label="Post options" onClick={e => setMenu(e.currentTarget)}><MoreHorizRoundedIcon /></IconButton>}
      <Menu anchorEl={menu} open={!!menu} onClose={() => setMenu(null)}>
        {!post.canDelete && !isCelebration && <MenuItem disabled={post.reportedByMe} onClick={() => { setMenu(null); setReport(true); }}><FlagRoundedIcon fontSize="small" />&nbsp;{post.reportedByMe ? "Reported" : "Report to HR"}</MenuItem>}
        {post.canModerate && <MenuItem onClick={() => { setMenu(null); setHideOpen(true); }}><VisibilityOffRoundedIcon fontSize="small" />&nbsp;Hide from feed</MenuItem>}
        {post.canDelete && <MenuItem onClick={() => void remove()} sx={{ color: "error.main" }}><DeleteOutlineRoundedIcon fontSize="small" />&nbsp;Delete post</MenuItem>}
        {!post.canDelete && !post.canModerate && isCelebration && <MenuItem disabled>No actions</MenuItem>}
      </Menu>
    </header>
    {post.celebration && <CelebrationBanner c={post.celebration} />}
    {post.body && <RichText text={post.body} clamp />}
    <MediaGrid media={post.media} onOpen={setLightbox} />
    {post.poll && <PollBlock post={post} onVote={o => void vote(o)} />}
    {post.kind === "SHARE" && (post.shared ? <div className="bt-feed-embedded"><PostCard post={post.shared} me={me} myName={myName} onChange={() => undefined} onRemove={() => undefined} onShare={onShare} onToast={onToast} compact /></div> : <div className="bt-feed-embedded is-gone">The original post is no longer available.</div>)}
    {!compact && <>
      {(post.likeCount > 0 || post.commentCount > 0 || post.shareCount > 0) && <div className="bt-feed-counts">
        {post.likeCount > 0 ? <span className="likes"><span className="heart"><FavoriteRoundedIcon fontSize="inherit" /></span>{post.likedByMe ? (post.likeCount === 1 ? "You" : `You and ${post.likeCount - 1} ${post.likeCount - 1 === 1 ? "other" : "others"}`) : post.likers[0] ? (post.likeCount === 1 ? post.likers[0] : `${post.likers[0]} and ${post.likeCount - 1} ${post.likeCount - 1 === 1 ? "other" : "others"}`) : `${post.likeCount}`}</span> : <span />}
        <span className="rest">{post.commentCount > 0 && <button type="button" onClick={() => setShowComments(true)}>{post.commentCount} {post.commentCount === 1 ? "comment" : "comments"}</button>}{post.shareCount > 0 && <span>{post.shareCount} {post.shareCount === 1 ? "share" : "shares"}</span>}</span>
      </div>}
      <div className="bt-feed-actions">
        <button type="button" className={post.likedByMe ? "is-on" : ""} aria-pressed={post.likedByMe} onClick={() => void toggleLike()}>{post.likedByMe ? <FavoriteRoundedIcon /> : <FavoriteBorderRoundedIcon />}<span>Like</span></button>
        <button type="button" onClick={() => setShowComments(v => !v)}><ChatBubbleOutlineRoundedIcon /><span>Comment</span></button>
        <button type="button" onClick={e => setShareMenu(e.currentTarget)}><ShareRoundedIcon /><span>Share</span></button>
        <Menu anchorEl={shareMenu} open={!!shareMenu} onClose={() => setShareMenu(null)}>
          <MenuItem onClick={() => { setShareMenu(null); onShare(post.kind === "SHARE" && post.shared ? post.shared : post, "FEED"); }}><RepeatRoundedIcon fontSize="small" />&nbsp;Share to the feed</MenuItem>
          <MenuItem onClick={() => { setShareMenu(null); onShare(post, "CHAT"); }}><ForumRoundedIcon fontSize="small" />&nbsp;Send in Team Chat</MenuItem>
        </Menu>
      </div>
      {showComments && <Comments post={post} me={myName} onChanged={p => onChange(post.id, p)} />}
    </>}
    {lightbox !== null && <Lightbox media={post.media} start={lightbox} onClose={() => setLightbox(null)} />}
    <Dialog open={report} onClose={() => setReport(false)} fullWidth maxWidth="xs" PaperProps={{ className: "bt-feed-page bt-feed-in-dialog" }}><DialogTitle>Report this post to HR</DialogTitle><DialogContent><p className="bt-feed-dialog-note">Only HR sees your report. The author is not told who reported it.</p><TextField autoFocus fullWidth multiline minRows={3} label="What is wrong with this post?" value={reason} inputProps={{ maxLength: 500 }} onChange={e => setReason(e.target.value)} /></DialogContent><DialogActions><Button onClick={() => setReport(false)}>Cancel</Button><Button variant="contained" disabled={reason.trim().length < 3} onClick={() => void sendReport()}>Send report</Button></DialogActions></Dialog>
    <Dialog open={hideOpen} onClose={() => setHideOpen(false)} fullWidth maxWidth="xs" PaperProps={{ className: "bt-feed-page bt-feed-in-dialog" }}><DialogTitle>Hide this post</DialogTitle><DialogContent><p className="bt-feed-dialog-note">The post disappears for everyone. The author sees your reason. You can show it again from the Reported tab.</p><TextField autoFocus fullWidth multiline minRows={2} label="Reason" value={hideReason} inputProps={{ maxLength: 300 }} onChange={e => setHideReason(e.target.value)} /></DialogContent><DialogActions><Button onClick={() => setHideOpen(false)}>Cancel</Button><Button variant="contained" className="bt-feed-danger" disabled={hideReason.trim().length < 3} onClick={() => void hide()}>Hide post</Button></DialogActions></Dialog>
  </article>;
}

/* ---------- Composer ---------- */
async function videoInfo(file: File): Promise<{ seconds: number; poster: Blob | null }> {
  return new Promise(resolve => {
    const url = URL.createObjectURL(file); const v = document.createElement("video"); v.preload = "metadata"; v.muted = true; v.playsInline = true; v.src = url;
    const done = (seconds: number, poster: Blob | null) => { URL.revokeObjectURL(url); resolve({ seconds, poster }); };
    v.onerror = () => done(NaN, null);
    v.onloadedmetadata = () => { const s = v.duration; v.currentTime = Math.min(1, s / 2 || 0); v.onseeked = () => { try { const c = document.createElement("canvas"); const w = Math.min(960, v.videoWidth || 960); c.width = w; c.height = Math.round(w * ((v.videoHeight || 540) / (v.videoWidth || 960))); c.getContext("2d")?.drawImage(v, 0, 0, c.width, c.height); c.toBlob(b => done(s, b), "image/jpeg", 0.82); } catch { done(s, null); } }; };
  });
}
function Composer({ myName, me, config, onPosted }: { myName: string; me: string; config: FeedConfig; onPosted: (p: FeedPost) => void }) {
  const [body, setBody] = useState(""); const [drafts, setDrafts] = useState<Draft[]>([]); const [pollOn, setPollOn] = useState(false);
  const [options, setOptions] = useState(["", ""]); const [days, setDays] = useState(3); const [busy, setBusy] = useState(false); const [progress, setProgress] = useState(0); const [err, setErr] = useState("");
  const photoInput = useRef<HTMLInputElement>(null); const videoInput = useRef<HTMLInputElement>(null);
  useEffect(() => () => drafts.forEach(d => URL.revokeObjectURL(d.preview)), []); // eslint-disable-line react-hooks/exhaustive-deps
  const hasVideo = drafts.some(d => d.kind === "VIDEO");
  function addPhotos(files: FileList | null) {
    setErr(""); if (!files) return; const list = Array.from(files);
    if (hasVideo) { setErr("A post can have photos or one video, not both."); return; }
    if (drafts.length + list.length > config.maxImages) { setErr(`You can add up to ${config.maxImages} photos to one post.`); return; }
    const bad = list.find(f => !IMAGE_TYPES.includes(f.type)); if (bad) { setErr(`${bad.name}: only JPG, PNG or WebP photos can be added.`); return; }
    const big = list.find(f => f.size > config.maxImageBytes); if (big) { setErr(`${big.name} is ${sizeText(big.size)}. Photos must be ${sizeText(config.maxImageBytes)} or smaller.`); return; }
    setDrafts(d => [...d, ...list.map(f => ({ file: f, preview: URL.createObjectURL(f), kind: "IMAGE" as const }))]); setPollOn(false);
  }
  async function addVideo(files: FileList | null) {
    setErr(""); const f = files?.[0]; if (!f) return;
    if (drafts.length) { setErr("A post can have photos or one video, not both."); return; }
    if (!VIDEO_TYPES.includes(f.type)) { setErr("Only MP4 or MOV videos can be added."); return; }
    if (f.size > config.maxVideoBytes) { setErr(`This video is ${sizeText(f.size)}. Videos must be ${sizeText(config.maxVideoBytes)} or smaller. Trim it, or record at a lower quality.`); return; }
    const info = await videoInfo(f);
    if (!Number.isFinite(info.seconds)) { setErr("This video could not be read. Try an MP4 file."); return; }
    if (info.seconds > config.maxVideoSeconds + 0.5) { setErr(`This video is ${Math.round(info.seconds)} seconds long. Videos can be up to ${config.maxVideoSeconds / 60} minutes.`); return; }
    setDrafts([{ file: f, preview: info.poster ? URL.createObjectURL(info.poster) : "", kind: "VIDEO", seconds: info.seconds, poster: info.poster }]); setPollOn(false);
  }
  function removeDraft(i: number) { setDrafts(d => { URL.revokeObjectURL(d[i]!.preview); return d.filter((_, j) => j !== i); }); }
  const cleanOptions = options.map(o => o.trim()).filter(Boolean);
  const canPost = !busy && (pollOn ? body.trim().length > 0 && cleanOptions.length >= 2 && new Set(cleanOptions.map(o => o.toLowerCase())).size === cleanOptions.length : body.trim().length > 0 || drafts.length > 0);
  async function submit() {
    if (!canPost) return; setBusy(true); setErr(""); setProgress(0);
    try {
      const ids: number[] = []; const total = drafts.reduce((n, d) => n + d.file.size, 0) || 1; let sent = 0;
      for (const d of drafts) {
        const form = new FormData(); form.append("file", d.file); if (d.poster) form.append("poster", d.poster, "poster.jpg"); if (d.seconds) form.append("durationSeconds", String(Math.round(d.seconds)));
        const r = await api.post<{ id: number }>("/feed/media", form, { onUploadProgress: ev => setProgress(Math.round(((sent + (ev.loaded || 0)) / total) * 100)) });
        sent += d.file.size; ids.push(r.data.id);
      }
      const r = await api.post<FeedPost>("/feed/posts", { body: body.trim(), mediaIds: ids, pollOptions: pollOn ? cleanOptions : undefined, pollDays: pollOn ? days : undefined });
      onPosted(r.data); drafts.forEach(d => URL.revokeObjectURL(d.preview)); setBody(""); setDrafts([]); setPollOn(false); setOptions(["", ""]);
    } catch (e) { setErr(errorText(e, "Your post could not be shared. Please try again.")); }
    finally { setBusy(false); setProgress(0); }
  }
  return <section className="bt-feed-card bt-feed-composer" aria-label="Create a post">
    <div className="bt-feed-compose-row"><PersonAvatar name={myName} username={me} />
      <TextField multiline minRows={pollOn ? 1 : 2} maxRows={10} fullWidth placeholder={pollOn ? "Ask a question…" : `Share a moment with BlueThink, ${myName.split(" ")[0] || ""}…`} value={body} onChange={e => setBody(e.target.value)} inputProps={{ maxLength: config.maxBodyChars, "aria-label": pollOn ? "Poll question" : "Post text" }} />
    </div>
    {drafts.length > 0 && <div className={`bt-feed-drafts${drafts[0]!.kind === "VIDEO" ? " is-video" : ""}`}>{drafts.map((d, i) => <div key={i} className="bt-feed-draft">{d.preview ? <img src={d.preview} alt="" /> : <span className="bt-feed-tile-wait" />}{d.kind === "VIDEO" && <span className="bt-feed-play"><PlayArrowRoundedIcon /><em>{Math.floor((d.seconds || 0) / 60)}:{String(Math.round((d.seconds || 0) % 60)).padStart(2, "0")}</em></span>}<IconButton size="small" aria-label="Remove" onClick={() => removeDraft(i)} disabled={busy}><CloseRoundedIcon fontSize="small" /></IconButton></div>)}</div>}
    {pollOn && <div className="bt-feed-poll-edit">
      {options.map((o, i) => <div key={i} className="opt"><TextField size="small" fullWidth label={`Option ${i + 1}`} value={o} inputProps={{ maxLength: 80 }} onChange={e => setOptions(v => v.map((x, j) => j === i ? e.target.value : x))} />{options.length > 2 && <IconButton size="small" aria-label="Remove option" onClick={() => setOptions(v => v.filter((_, j) => j !== i))}><CloseRoundedIcon fontSize="small" /></IconButton>}</div>)}
      <div className="row">{options.length < 4 && <Button size="small" onClick={() => setOptions(v => [...v, ""])}>+ Add option</Button>}<TextField select size="small" label="Poll runs for" value={days} onChange={e => setDays(Number(e.target.value))} sx={{ minWidth: 150, ml: "auto" }}>{[1, 3, 7].map(d => <MenuItem key={d} value={d}>{d === 1 ? "1 day" : `${d} days`}</MenuItem>)}</TextField></div>
    </div>}
    {busy && drafts.length > 0 && <LinearProgress variant="determinate" value={progress} className="bt-feed-progress" />}
    {err && <Alert severity="warning" onClose={() => setErr("")}>{err}</Alert>}
    <div className="bt-feed-compose-bar">
      <input ref={photoInput} type="file" hidden multiple accept={IMAGE_TYPES.join(",")} onChange={e => { addPhotos(e.target.files); e.target.value = ""; }} />
      <input ref={videoInput} type="file" hidden accept={VIDEO_TYPES.join(",")} onChange={e => { void addVideo(e.target.files); e.target.value = ""; }} />
      <button type="button" className="tool t-photo" disabled={busy || pollOn} onClick={() => photoInput.current?.click()}><PhotoLibraryRoundedIcon /><span>Photos</span></button>
      <button type="button" className="tool t-video" disabled={busy || pollOn} onClick={() => videoInput.current?.click()}><VideocamRoundedIcon /><span>Video</span></button>
      <button type="button" className={`tool t-poll${pollOn ? " is-on" : ""}`} disabled={busy || drafts.length > 0} onClick={() => setPollOn(v => !v)}><PollRoundedIcon /><span>Poll</span></button>
      <span className="count">{body.length > config.maxBodyChars * 0.8 ? `${body.length}/${config.maxBodyChars}` : ""}</span>
      <Button variant="contained" disabled={!canPost} onClick={() => void submit()} className="bt-feed-post-btn">{busy ? "Sharing…" : "Post"}</Button>
    </div>
  </section>;
}

/* ---------- Share dialogs ---------- */
function ShareDialog({ target, how, onClose, onShared, onToast }: { target: FeedPost; how: "FEED" | "CHAT"; onClose: () => void; onShared: (p: FeedPost) => void; onToast: (s: string) => void }) {
  const [note, setNote] = useState(""); const [people, setPeople] = useState<ChatPerson[]>([]); const [person, setPerson] = useState<ChatPerson | null>(null); const [busy, setBusy] = useState(false); const [err, setErr] = useState("");
  const session = useSelector((s: RootState) => s.auth.session);
  useEffect(() => { if (how !== "CHAT") return; api.get<ChatPerson[]>("/team-chat/people").then(r => setPeople(Array.isArray(r.data) ? r.data : [])).catch(() => setErr("Could not load colleagues.")); }, [how]);
  const link = `${window.location.origin}/${String(session?.role || "employee").toLowerCase()}/company-feed?post=${target.id}`;
  async function go() {
    setBusy(true); setErr("");
    try {
      if (how === "FEED") { const r = await api.post<FeedPost>(`/feed/posts/${target.id}/share`, { note: note.trim() }); onShared(r.data); onToast("Shared to the feed."); }
      else {
        if (!person) return; const list = await api.get<{ id: number; type: string; members: string[] }[]>("/team-chat/conversations");
        const me = String(session?.userId || ""); const same = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();
        let conv = (Array.isArray(list.data) ? list.data : []).find(c => c.type === "DIRECT" && c.members.some(m => same(m, person.username)) && c.members.some(m => same(m, me)));
        if (!conv) { const r = await api.post<{ id: number; type: string; members: string[] }>("/team-chat/conversations", { title: person.name, type: "DIRECT", usernames: [person.username] }); conv = r.data; }
        await api.post(`/team-chat/conversations/${conv.id}/messages`, { content: `${note.trim() ? note.trim() + "\n" : ""}Shared a post from Company Feed: ${link}` });
        onToast(`Sent to ${person.name} in Team Chat.`);
      }
      onClose();
    } catch (e) { setErr(errorText(e, "Could not share this post.")); } finally { setBusy(false); }
  }
  return <Dialog open onClose={onClose} fullWidth maxWidth="sm" PaperProps={{ className: "bt-feed-page bt-feed-in-dialog" }}><DialogTitle>{how === "FEED" ? "Share to the feed" : "Send in Team Chat"}</DialogTitle>
    <DialogContent>
      {how === "CHAT" && <Autocomplete options={people} value={person} onChange={(_, v) => setPerson(v)} getOptionLabel={p => p.name} isOptionEqualToValue={(a, b) => a.username === b.username} renderOption={(props, p) => <li {...props} key={p.username}><PersonAvatar name={p.name} username={p.username} size={28} />&nbsp;&nbsp;{p.name}{p.designation ? <span className="bt-feed-muted">&nbsp;· {p.designation}</span> : null}</li>} renderInput={p => <TextField {...p} label="Send to" sx={{ mt: 1 }} />} />}
      <TextField fullWidth multiline minRows={2} label="Add a note (optional)" value={note} onChange={e => setNote(e.target.value)} inputProps={{ maxLength: 500 }} sx={{ mt: 2 }} />
      <div className="bt-feed-share-preview"><PostCard post={target} me="" myName="" onChange={() => undefined} onRemove={() => undefined} onShare={() => undefined} onToast={() => undefined} compact /></div>
      {err && <Alert severity="error" sx={{ mt: 1 }}>{err}</Alert>}
    </DialogContent>
    <DialogActions><Button onClick={onClose}>Cancel</Button><Button variant="contained" disabled={busy || (how === "CHAT" && !person)} onClick={() => void go()}>{how === "FEED" ? "Share" : "Send"}</Button></DialogActions>
  </Dialog>;
}

/* ---------- Side panels ---------- */
function CelebrationStrip({ items, onPick }: { items: Milestone[]; onPick: () => void }) {
  if (!items.length) return null;
  return <div className="bt-feed-card bt-feed-stories" aria-label="Celebrations">
    {items.slice(0, 12).map((m, i) => <button key={i} type="button" className={`story${m.daysUntil === 0 ? " is-today" : ""}`} onClick={onPick}>
      <span className="ring"><PersonAvatar name={m.employeeName} username={m.userId} size={54} /><span className="badge">{m.type === "BIRTHDAY" ? <CakeRoundedIcon /> : <WorkspacePremiumRoundedIcon />}</span></span>
      <span className="name">{String(m.employeeName || "").split(" ")[0]}</span>
      <span className="when">{m.daysUntil === 0 ? "Today" : m.daysUntil === 1 ? "Tomorrow" : new Date(m.date).toLocaleDateString("en-IN", { day: "numeric", month: "short" })}</span>
    </button>)}
  </div>;
}
function Sidebar({ upcoming, highlights, onOpen }: { upcoming: Milestone[]; highlights: FeedPost[]; onOpen: (id: number) => void }) {
  return <aside className="bt-feed-side">
    <section className="bt-feed-card bt-feed-panel"><h2>Celebrations this week</h2>
      {upcoming.length === 0 ? <p className="bt-feed-muted">No birthdays or work anniversaries in the next 7 days.</p> : upcoming.slice(0, 6).map((m, i) => <div key={i} className="bt-feed-panel-row"><PersonAvatar name={m.employeeName} username={m.userId} size={36} /><div><strong>{m.employeeName}</strong><span>{m.type === "BIRTHDAY" ? "Birthday" : `${m.yearsCompleted || ""} ${m.yearsCompleted === 1 ? "year" : "years"} at BlueThink`}</span></div><em className={m.daysUntil === 0 ? "is-today" : ""}>{m.daysUntil === 0 ? "Today" : m.daysUntil === 1 ? "Tomorrow" : new Date(m.date).toLocaleDateString("en-IN", { day: "numeric", month: "short" })}</em></div>)}
    </section>
    <section className="bt-feed-card bt-feed-panel"><h2>Most liked this week</h2>
      {highlights.length === 0 ? <p className="bt-feed-muted">Posts with the most likes this week appear here.</p> : highlights.slice(0, 3).map(p => <button key={p.id} type="button" className="bt-feed-panel-row is-link" onClick={() => onOpen(p.id)}><PersonAvatar name={p.author?.name || "BlueThink"} username={p.author?.username} size={36} /><div><strong>{p.kind === "CELEBRATION" ? p.celebration?.subjectName : p.author?.name}</strong><span className="clip">{p.body || (p.media.length ? `${p.media.length} ${p.media[0]!.kind === "VIDEO" ? "video" : p.media.length === 1 ? "photo" : "photos"}` : p.kind === "CELEBRATION" ? "Celebration" : "Post")}</span></div><em><FavoriteRoundedIcon fontSize="inherit" /> {p.likeCount}</em></button>)}
    </section>
    <section className="bt-feed-card bt-feed-panel bt-feed-rules"><h2>Feed guidelines</h2><ul><li>Everyone at BlueThink can see your posts.</li><li>Keep it friendly and respectful. Don't share confidential work or other people's personal details.</li><li>See something wrong? Use “Report to HR” on the post.</li></ul></section>
  </aside>;
}
function MediaWall({ posts, onOpen }: { posts: FeedPost[]; onOpen: (id: number) => void }) {
  const tiles = posts.flatMap(p => p.media.slice(0, 1).map(m => ({ p, m })));
  if (!tiles.length) return <div className="bt-feed-card bt-feed-empty"><GridViewRoundedIcon /><h3>No photos or videos yet</h3><p>Photos and videos shared on the feed appear here.</p></div>;
  return <div className="bt-feed-wall">{tiles.map(({ p, m }) => <div key={p.id} className="bt-feed-wall-item"><MediaTile m={m} onOpen={() => onOpen(p.id)} extra={p.media.length > 1 ? p.media.length - 1 : undefined} /><div className="cap"><span><FavoriteRoundedIcon fontSize="inherit" /> {p.likeCount}</span><span><ChatBubbleOutlineRoundedIcon fontSize="inherit" /> {p.commentCount}</span></div></div>)}</div>;
}

/* ---------- Page ---------- */
export default function CompanyFeedPage() {
  const session = useSelector((s: RootState) => s.auth.session);
  const me = String(session?.userId || ""); const myName = String((session as any)?.fullName || (session as any)?.name || me);
  const canModerate = session?.role === "HR" || session?.role === "ADMIN";
  const [params, setParams] = useSearchParams();
  const [filter, setFilter] = useState<Filter>("ALL"); const [posts, setPosts] = useState<FeedPost[]>([]); const [next, setNext] = useState<number | null>(null);
  const [loading, setLoading] = useState(true); const [more, setMore] = useState(false); const [error, setError] = useState(""); const [toast, setToast] = useState("");
  const [config, setConfig] = useState<FeedConfig>(DEFAULT_CONFIG); const [milestones, setMilestones] = useState<Milestone[]>([]); const [highlights, setHighlights] = useState<FeedPost[]>([]);
  const [reports, setReports] = useState<FeedReport[]>([]); const [sharing, setSharing] = useState<{ post: FeedPost; how: "FEED" | "CHAT" } | null>(null);
  const [single, setSingle] = useState<FeedPost | null>(null);
  const load = useCallback(async (f: Filter, before?: number | null) => {
    if (f === "REPORTED") { setLoading(true); try { const r = await api.get<FeedReport[]>("/feed/reports"); setReports(Array.isArray(r.data) ? r.data : []); setError(""); } catch (e) { setError(errorText(e, "Could not load reports.")); } finally { setLoading(false); } return; }
    before ? setMore(true) : setLoading(true);
    try { const r = await api.get<FeedPage>("/feed/posts", { params: { filter: f, before: before || undefined, limit: f === "MEDIA" ? 24 : 10 } }); const items = Array.isArray(r.data?.items) ? r.data.items : []; setPosts(old => before ? [...old, ...items.filter(i => !old.some(o => o.id === i.id))] : items); setNext(r.data?.nextBefore ?? null); setError(""); }
    catch (e) { setError(errorText(e, "The feed could not be loaded. Check your connection and try again.")); }
    finally { setLoading(false); setMore(false); }
  }, []);
  useEffect(() => { void load(filter); }, [filter, load]);
  useEffect(() => {
    api.get<FeedConfig>("/feed/config").then(r => r.data && setConfig({ ...DEFAULT_CONFIG, ...r.data })).catch(() => undefined);
    api.get<Milestone[]>("/employee-milestones/upcoming", { params: { days: 7 } }).then(r => setMilestones((Array.isArray(r.data) ? r.data : []).sort((a, b) => a.daysUntil - b.daysUntil))).catch(() => undefined);
    api.get<FeedPost[]>("/feed/highlights").then(r => setHighlights(Array.isArray(r.data) ? r.data : [])).catch(() => undefined);
  }, []);
  const openPost = useCallback(async (id: number) => { try { const r = await api.get<FeedPost>(`/feed/posts/${id}`); setSingle(r.data); } catch (e) { setToast(errorText(e, "This post is no longer available.")); } }, []);
  useEffect(() => { const id = Number(params.get("post")); if (Number.isInteger(id) && id > 0) void openPost(id); }, [params, openPost]);
  const sentinel = useRef<HTMLDivElement>(null);
  useEffect(() => { const el = sentinel.current; if (!el || !next || filter === "REPORTED" || typeof IntersectionObserver === "undefined") return; const io = new IntersectionObserver(es => { if (es.some(e => e.isIntersecting) && !more) void load(filter, next); }, { rootMargin: "600px" }); io.observe(el); return () => io.disconnect(); }, [next, filter, more, load]);
  const change = useCallback((id: number, p: Partial<FeedPost>) => { setPosts(list => list.map(x => x.id === id ? { ...x, ...p } : x)); setSingle(s => s && s.id === id ? { ...s, ...p } : s); }, []);
  const remove = useCallback((id: number) => { setPosts(list => list.filter(x => x.id !== id)); setSingle(s => s && s.id === id ? null : s); }, []);
  async function resolveReport(r: FeedReport, action: "HIDE" | "DISMISS" | "UNHIDE") {
    try { if (action === "HIDE") await api.post(`/feed/posts/${r.post.id}/hide`, { reason: `Reported: ${r.reason}`.slice(0, 300) }); else if (action === "UNHIDE") await api.post(`/feed/posts/${r.post.id}/unhide`); await api.post(`/feed/reports/${r.id}/resolve`, { action }); setReports(list => list.filter(x => x.id !== r.id)); setToast(action === "DISMISS" ? "Report dismissed." : action === "HIDE" ? "Post hidden." : "Post shown again."); }
    catch (e) { setToast(errorText(e, "Could not update the report.")); }
  }
  const tabs: { key: Filter; label: string }[] = useMemo(() => [{ key: "ALL", label: "All posts" }, { key: "MEDIA", label: "Photos & videos" }, { key: "POLLS", label: "Polls" }, { key: "CELEBRATIONS", label: "Celebrations" }, ...(canModerate ? [{ key: "REPORTED" as Filter, label: "Reported" }] : [])], [canModerate]);
  const card = (p: FeedPost) => <PostCard key={p.id} post={p} me={me} myName={myName} onChange={change} onRemove={remove} onShare={(post, how) => setSharing({ post, how })} onToast={setToast} />;
  return <div className="bt-feed-page">
    <div className="th-page-header bt-feed-header"><div><h1>Company Feed</h1><div className="th-breadcrumb">Dashboard <span>›</span> Company Feed</div><p>Photos, videos and moments from everyone at BlueThink.</p></div></div>
    <div className="bt-feed-tabs" role="tablist">{tabs.map(t => <button key={t.key} type="button" role="tab" aria-selected={filter === t.key} className={filter === t.key ? "is-on" : ""} onClick={() => setFilter(t.key)}>{t.label}{t.key === "REPORTED" && reports.length > 0 && filter !== "REPORTED" ? <span className="dot" /> : null}</button>)}</div>
    <div className="bt-feed-layout">
      <main className="bt-feed-main">
        {filter === "ALL" && <CelebrationStrip items={milestones} onPick={() => setFilter("CELEBRATIONS")} />}
        {(filter === "ALL" || filter === "POLLS") && <Composer myName={myName} me={me} config={config} onPosted={p => { setPosts(l => [p, ...l]); setToast("Your post is live."); }} />}
        {error && <Alert severity="error" action={<Button color="inherit" size="small" onClick={() => void load(filter)}>Retry</Button>}>{error}</Alert>}
        {loading ? <div className="bt-feed-loading">{[0, 1].map(i => <div key={i} className="bt-feed-card bt-feed-skeleton"><span className="a" /><span className="l1" /><span className="l2" /><span className="m" /></div>)}</div>
          : filter === "REPORTED" ? (reports.length === 0 ? <div className="bt-feed-card bt-feed-empty"><FlagRoundedIcon /><h3>No open reports</h3><p>Posts that employees report to HR appear here.</p></div> : reports.map(r => <div key={r.id} className="bt-feed-report"><div className="bt-feed-report-head"><FlagRoundedIcon /><div><strong>Reported by {r.reporterName}</strong><span>{timeAgo(r.createdAt)} · “{r.reason}”</span></div><div className="acts">{r.post.hidden ? <Button size="small" onClick={() => void resolveReport(r, "UNHIDE")}>Show again</Button> : <Button size="small" variant="contained" className="bt-feed-danger" onClick={() => void resolveReport(r, "HIDE")}>Hide post</Button>}<Button size="small" onClick={() => void resolveReport(r, "DISMISS")}>Dismiss</Button></div></div><PostCard post={r.post} me={me} myName={myName} onChange={() => undefined} onRemove={() => undefined} onShare={() => undefined} onToast={setToast} compact /></div>))
          : filter === "MEDIA" ? <MediaWall posts={posts} onOpen={id => void openPost(id)} />
          : posts.length === 0 ? <div className="bt-feed-card bt-feed-empty"><PhotoLibraryRoundedIcon /><h3>{filter === "POLLS" ? "No polls yet" : filter === "CELEBRATIONS" ? "No celebrations yet" : "Be the first to share"}</h3><p>{filter === "CELEBRATIONS" ? "Birthday, work anniversary and welcome posts are added here automatically." : "Share a photo, a video or a thought with everyone at BlueThink."}</p></div>
          : posts.map(card)}
        <div ref={sentinel} />{more && <div className="bt-feed-more-wait"><CircularProgress size={22} /></div>}
        {!loading && !next && posts.length > 4 && filter !== "REPORTED" && <p className="bt-feed-end">You're all caught up.</p>}
      </main>
      <Sidebar upcoming={milestones} highlights={highlights} onOpen={id => void openPost(id)} />
    </div>
    {single && <Dialog open onClose={() => { setSingle(null); if (params.get("post")) { params.delete("post"); setParams(params, { replace: true }); } }} fullWidth maxWidth="sm" PaperProps={{ className: "bt-feed-single bt-feed-page bt-feed-in-dialog" }}><Box sx={{ position: "relative" }}><Tooltip title="Close"><IconButton className="bt-feed-single-close" aria-label="Close" onClick={() => { setSingle(null); if (params.get("post")) { params.delete("post"); setParams(params, { replace: true }); } }}><CloseRoundedIcon /></IconButton></Tooltip>{card(single)}</Box></Dialog>}
    {sharing && <ShareDialog target={sharing.post} how={sharing.how} onClose={() => setSharing(null)} onShared={p => { setPosts(l => [p, ...l]); change(sharing.post.id, { shareCount: sharing.post.shareCount + 1 }); }} onToast={setToast} />}
    <Snackbar open={!!toast} autoHideDuration={3500} onClose={() => setToast("")} message={toast} anchorOrigin={{ vertical: "bottom", horizontal: "center" }} />
  </div>;
}
