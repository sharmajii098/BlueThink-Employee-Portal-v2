import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import { useSelector } from "react-redux";
import { useSearchParams } from "react-router-dom";
import {
  Alert, Autocomplete, Avatar, Box, Button, CircularProgress, Dialog, DialogActions, DialogContent,
  DialogTitle, IconButton, LinearProgress, Menu, MenuItem, Popover, Snackbar, TextField, Tooltip,
} from "@mui/material";
import FavoriteRoundedIcon from "@mui/icons-material/FavoriteRounded";
import FavoriteBorderRoundedIcon from "@mui/icons-material/FavoriteBorderRounded";
import ChatBubbleOutlineRoundedIcon from "@mui/icons-material/ChatBubbleOutlineRounded";
import ShareRoundedIcon from "@mui/icons-material/ShareRounded";
import BookmarkBorderRoundedIcon from "@mui/icons-material/BookmarkBorderRounded";
import BookmarkRoundedIcon from "@mui/icons-material/BookmarkRounded";
import PhotoLibraryRoundedIcon from "@mui/icons-material/PhotoLibraryRounded";
import VideocamRoundedIcon from "@mui/icons-material/VideocamRounded";
import PollRoundedIcon from "@mui/icons-material/PollRounded";
import MoreHorizRoundedIcon from "@mui/icons-material/MoreHorizRounded";
import CloseRoundedIcon from "@mui/icons-material/CloseRounded";
import ChevronLeftRoundedIcon from "@mui/icons-material/ChevronLeftRounded";
import ChevronRightRoundedIcon from "@mui/icons-material/ChevronRightRounded";
import ArrowBackRoundedIcon from "@mui/icons-material/ArrowBackRounded";
import CakeRoundedIcon from "@mui/icons-material/CakeRounded";
import WorkspacePremiumRoundedIcon from "@mui/icons-material/WorkspacePremiumRounded";
import WavingHandRoundedIcon from "@mui/icons-material/WavingHandRounded";
import PlayArrowRoundedIcon from "@mui/icons-material/PlayArrowRounded";
import VolumeOffRoundedIcon from "@mui/icons-material/VolumeOffRounded";
import VolumeUpRoundedIcon from "@mui/icons-material/VolumeUpRounded";
import SendRoundedIcon from "@mui/icons-material/SendRounded";
import FlagRoundedIcon from "@mui/icons-material/FlagRounded";
import VisibilityOffRoundedIcon from "@mui/icons-material/VisibilityOffRounded";
import DeleteOutlineRoundedIcon from "@mui/icons-material/DeleteOutlineRounded";
import RepeatRoundedIcon from "@mui/icons-material/RepeatRounded";
import ForumRoundedIcon from "@mui/icons-material/ForumRounded";
import GridViewRoundedIcon from "@mui/icons-material/GridViewRounded";
import TuneRoundedIcon from "@mui/icons-material/TuneRounded";
import TagRoundedIcon from "@mui/icons-material/TagRounded";
import type { RootState } from "../store";
import { api } from "../services/api";
import { avatarTone, fitRatio, initials, pollPercent, reactionEmoji, REACTIONS, richParts, sizeText, timeAgo, type ReactionKey } from "../utils/companyFeed";
import { clock, errorText, IMAGE_TYPES, mediaUrl, uploadMedia, useMedia, VIDEO_TYPES, videoInfo } from "./feed/media";
import MentionField from "./feed/MentionField";
import PhotoEditor, { preparePhoto } from "./feed/PhotoEditor";
import StoriesBar from "./feed/FeedStories";
import "./company-feed.css";

/* ---------- Types shared with /api/feed ---------- */
export type FeedAuthor = { username: string; name: string; designation?: string | null; department?: string | null; role?: string | null };
export type FeedMedia = { id: number; kind: "IMAGE" | "VIDEO"; contentType: string; durationSeconds?: number | null; hasPoster?: boolean };
export type FeedPollOption = { id: number; label: string; votes: number };
export type FeedPoll = { options: FeedPollOption[]; myVoteOptionId?: number | null; totalVotes: number; closesAt: string; closed: boolean };
export type FeedCelebration = { type: "BIRTHDAY" | "WORK_ANNIVERSARY" | "NEW_JOINER"; subjectName: string; subjectUsername?: string | null; years?: number | null; department?: string | null; designation?: string | null };
export type FeedComment = { id: number; author: FeedAuthor; body: string; createdAt: string; canDelete: boolean; parentId?: number | null; replyCount?: number; likeCount?: number; likedByMe?: boolean; mentions?: Record<string, string> };
export type FeedPost = {
  id: number; kind: "TEXT" | "MEDIA" | "POLL" | "CELEBRATION" | "SHARE"; author: FeedAuthor | null; body: string; createdAt: string;
  media: FeedMedia[]; poll?: FeedPoll | null; celebration?: FeedCelebration | null; shared?: FeedPost | null; sharedUnavailable?: boolean;
  likeCount: number; likedByMe: boolean; likers: string[]; commentCount: number; shareCount: number; comments: FeedComment[];
  canDelete: boolean; canModerate: boolean; reportedByMe: boolean; hidden: boolean; hiddenReason?: string | null;
  myReaction?: ReactionKey | null; topReactions?: string[]; savedByMe?: boolean; mentions?: Record<string, string>;
};
type FeedPage = { items: FeedPost[]; nextBefore: number | null };
type FeedConfig = { maxImages: number; maxImageBytes: number; maxVideoBytes: number; maxVideoSeconds: number; maxBodyChars: number; openReports?: number };
type FeedReport = { id: number; post: FeedPost; reporterName: string; reason: string; createdAt: string };
type FeedModeration = { open: FeedReport[]; hidden: FeedPost[] };
type Milestone = { userId?: string | null; employeeName?: string; department?: string | null; type: "BIRTHDAY" | "WORK_ANNIVERSARY"; date: string; daysUntil: number; yearsCompleted?: number };
type ChatPerson = { username: string; name: string; designation?: string };
type Profile = { person: FeedAuthor; posts: number; likesReceived: number; me: boolean };
type Tag = { tag: string; posts: number };
type Filter = "ALL" | "MEDIA" | "POLLS" | "CELEBRATIONS" | "SAVED" | "REPORTED";
type View = { type: "tag"; value: string } | { type: "profile"; value: string } | null;
type Draft = { file: File; preview: string; kind: "IMAGE" | "VIDEO"; seconds?: number; poster?: Blob | null };

const DEFAULT_CONFIG: FeedConfig = { maxImages: 10, maxImageBytes: 10 * 1024 * 1024, maxVideoBytes: 18 * 1024 * 1024, maxVideoSeconds: 120, maxBodyChars: 3000 };

/* Clicking a name or a #tag anywhere in the feed opens that person's page or that tag's posts. */
const FeedNav = createContext<{ openProfile: (u: string) => void; openTag: (t: string) => void }>({ openProfile: () => undefined, openTag: () => undefined });

function PersonAvatar({ name, username, size = 42 }: { name?: string | null; username?: string | null; size?: number }) {
  return <Avatar className="bt-feed-avatar" sx={{ width: size, height: size, bgcolor: avatarTone(username || name), fontSize: size * 0.38 }}>{initials(name)}</Avatar>;
}
function RichText({ text, mentions, clamp }: { text: string; mentions?: Record<string, string>; clamp?: boolean }) {
  const nav = useContext(FeedNav);
  const [open, setOpen] = useState(false); const long = clamp && (text.length > 420 || text.split("\n").length > 6);
  return <div className="bt-feed-text-wrap"><p className={`bt-feed-text${long && !open ? " is-clamped" : ""}`}>{richParts(text, mentions).map((p, i) =>
    p.href ? <a key={i} href={p.href} target="_blank" rel="noopener noreferrer">{p.text}</a>
      : p.mention ? <button key={i} type="button" className="bt-feed-mention-link" onClick={() => nav.openProfile(p.mention!)}>{p.text}</button>
      : p.tag ? <button key={i} type="button" className="bt-feed-tag-link" onClick={() => nav.openTag(p.tag!)}>{p.text}</button>
      : <span key={i}>{p.text}</span>)}</p>{long && <button type="button" className="bt-feed-more" onClick={() => setOpen(v => !v)}>{open ? "Show less" : "See more"}</button>}</div>;
}

/* ---------- Media ---------- */
function MediaTile({ m, onOpen, extra }: { m: FeedMedia; onOpen: () => void; extra?: number }) {
  const { url, ref } = useMedia(m.kind === "IMAGE" ? `/feed/media/${m.id}` : m.hasPoster ? `/feed/media/${m.id}/poster` : null);
  return <div ref={ref} className={`bt-feed-tile${m.kind === "VIDEO" ? " is-video" : ""}`} role="button" tabIndex={0} aria-label={m.kind === "VIDEO" ? "Play video" : "Open photo"} onClick={onOpen} onKeyDown={e => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onOpen(); } }}>
    {url ? <img src={url} alt="" loading="lazy" /> : <span className="bt-feed-tile-wait" />}
    {m.kind === "VIDEO" && <span className="bt-feed-play"><PlayArrowRoundedIcon />{m.durationSeconds ? <em>{clock(m.durationSeconds)}</em> : null}</span>}
    {extra ? <span className="bt-feed-tile-more">+{extra}</span> : null}
  </div>;
}

/* Sound stays on for every video once you turn it on, like Reels. */
let feedSound = false; const soundListeners = new Set<(on: boolean) => void>();
function useFeedSound(): [boolean, (on: boolean) => void] {
  const [on, setOn] = useState(feedSound);
  useEffect(() => { soundListeners.add(setOn); return () => { soundListeners.delete(setOn); }; }, []);
  return [on, (v: boolean) => { feedSound = v; soundListeners.forEach(f => f(v)); }];
}

function ImageSlide({ m, onRatio }: { m: FeedMedia; onRatio: (r: number) => void }) {
  const { url, ref } = useMedia(`/feed/media/${m.id}`);
  return <div ref={ref} className="bt-feed-slide">{url ? <img src={url} alt="" draggable={false} onLoad={e => onRatio(fitRatio(e.currentTarget.naturalWidth, e.currentTarget.naturalHeight))} /> : <span className="bt-feed-tile-wait" />}</div>;
}
/** Plays without sound while it is on screen, pauses when you scroll past. Tap for sound. */
function VideoSlide({ m, current, onRatio }: { m: FeedMedia; current: boolean; onRatio: (r: number) => void }) {
  const box = useRef<HTMLDivElement>(null); const video = useRef<HTMLVideoElement>(null);
  const [visible, setVisible] = useState(false); const [url, setUrl] = useState(""); const [sound, setSound] = useFeedSound();
  const poster = useMedia(m.hasPoster ? `/feed/media/${m.id}/poster` : null, true).url;
  useEffect(() => {
    const el = box.current; if (!el || typeof IntersectionObserver === "undefined") { setVisible(true); return; }
    const io = new IntersectionObserver(es => setVisible(es.some(e => e.intersectionRatio >= 0.6)), { threshold: [0, 0.6, 1] });
    io.observe(el); return () => io.disconnect();
  }, []);
  useEffect(() => { if (visible && current && !url) mediaUrl(`/feed/media/${m.id}`).then(setUrl).catch(() => undefined); }, [visible, current, url, m.id]);
  useEffect(() => { const v = video.current; if (!v || !url) return; if (visible && current) void v.play().catch(() => undefined); else v.pause(); }, [visible, current, url]);
  return <div ref={box} className="bt-feed-slide is-video">
    {url ? <video ref={video} src={url} poster={poster || undefined} muted={!sound} loop playsInline preload="metadata" onLoadedMetadata={e => onRatio(fitRatio(e.currentTarget.videoWidth, e.currentTarget.videoHeight))} />
      : poster ? <img src={poster} alt="" draggable={false} onLoad={e => onRatio(fitRatio(e.currentTarget.naturalWidth, e.currentTarget.naturalHeight))} /> : <span className="bt-feed-tile-wait" />}
    {!url && <span className="bt-feed-play"><PlayArrowRoundedIcon />{m.durationSeconds ? <em>{clock(m.durationSeconds)}</em> : null}</span>}
    <button type="button" className="bt-feed-sound" aria-label={sound ? "Turn sound off" : "Turn sound on"} onClick={e => { e.stopPropagation(); setSound(!sound); }}>{sound ? <VolumeUpRoundedIcon /> : <VolumeOffRoundedIcon />}</button>
  </div>;
}

/** Photos and videos, one at a time: swipe or use the arrows, double-tap to like, tap to open full screen. */
function MediaCarousel({ media, onOpen, onDoubleTap }: { media: FeedMedia[]; onOpen: (i: number) => void; onDoubleTap?: () => void }) {
  const [i, setI] = useState(0); const [ratio, setRatio] = useState(1); const [dx, setDx] = useState(0); const [heart, setHeart] = useState(0);
  const start = useRef<{ x: number; y: number; t: number } | null>(null); const lastTap = useRef(0); const tapTimer = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(tapTimer.current), []);
  if (!media.length) return null;
  const n = media.length; const go = (k: number) => setI(Math.max(0, Math.min(n - 1, k)));
  function up(e: React.PointerEvent) {
    const s = start.current; start.current = null; if (!s) return;
    const moved = e.clientX - s.x; setDx(0);
    if (Math.abs(moved) > 45) { go(moved < 0 ? i + 1 : i - 1); return; }
    if (Math.abs(moved) > 8 || Math.abs(e.clientY - s.y) > 8) return;
    if ((e.target as HTMLElement).closest(".bt-feed-sound, .bt-feed-car-nav")) return;
    const now = Date.now();
    if (now - lastTap.current < 300) { window.clearTimeout(tapTimer.current); lastTap.current = 0; setHeart(h => h + 1); onDoubleTap?.(); return; }
    lastTap.current = now; const at = i;
    tapTimer.current = window.setTimeout(() => { if (media[at]?.kind === "IMAGE") onOpen(at); else { feedSound = !feedSound; soundListeners.forEach(f => f(feedSound)); } }, 300);
  }
  return <div className="bt-feed-carousel" style={{ aspectRatio: String(ratio) }}
    onPointerDown={e => { start.current = { x: e.clientX, y: e.clientY, t: Date.now() }; }}
    onPointerMove={e => { if (start.current && n > 1) setDx(e.clientX - start.current.x); }}
    onPointerUp={up} onPointerCancel={() => { start.current = null; setDx(0); }}
    onKeyDown={e => { if (e.key === "ArrowRight") go(i + 1); if (e.key === "ArrowLeft") go(i - 1); }} tabIndex={0} aria-label={n > 1 ? `Photo ${i + 1} of ${n}` : "Photo"} aria-roledescription="carousel">
    <div className="bt-feed-track" style={{ transform: `translateX(calc(${-i * 100}% + ${dx}px))`, transition: dx ? "none" : undefined }}>
      {media.map((m, k) => m.kind === "VIDEO"
        ? <VideoSlide key={m.id} m={m} current={k === i} onRatio={r => { if (k === 0) setRatio(r); }} />
        : <ImageSlide key={m.id} m={m} onRatio={r => { if (k === 0) setRatio(r); }} />)}
    </div>
    {n > 1 && <span className="bt-feed-car-count">{i + 1}/{n}</span>}
    {n > 1 && i > 0 && <button type="button" className="bt-feed-car-nav prev" aria-label="Previous photo" onClick={() => go(i - 1)}><ChevronLeftRoundedIcon /></button>}
    {n > 1 && i < n - 1 && <button type="button" className="bt-feed-car-nav next" aria-label="Next photo" onClick={() => go(i + 1)}><ChevronRightRoundedIcon /></button>}
    {heart > 0 && <span key={heart} className="bt-feed-heart-burst" aria-hidden="true"><FavoriteRoundedIcon /></span>}
    {n > 1 && <div className="bt-feed-dots" aria-hidden="true">{media.map((m, k) => <i key={m.id} className={k === i ? "is-on" : ""} />)}</div>}
  </div>;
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


/* ---------- Comments with replies ---------- */
function CommentRow({ c, onReply, onLike, onDelete, small }: { c: FeedComment; onReply: (c: FeedComment) => void; onLike: (c: FeedComment) => void; onDelete: (c: FeedComment) => void; small?: boolean }) {
  const nav = useContext(FeedNav);
  return <div className={`bt-feed-comment${small ? " is-reply" : ""}`}>
    <button type="button" className="bt-feed-face" onClick={() => nav.openProfile(c.author.username)} aria-label={`Open ${c.author.name}'s page`}><PersonAvatar name={c.author.name} username={c.author.username} size={small ? 26 : 30} /></button>
    <div className="bt-feed-comment-main">
      <div className="bubble"><div className="head"><button type="button" className="bt-feed-name-link" onClick={() => nav.openProfile(c.author.username)}>{c.author.name}</button></div><RichText text={c.body} mentions={c.mentions} /></div>
      <div className="bt-feed-comment-acts"><span>{timeAgo(c.createdAt)}</span>{(c.likeCount || 0) > 0 && <span>{c.likeCount} {c.likeCount === 1 ? "like" : "likes"}</span>}<button type="button" onClick={() => onReply(c)}>Reply</button>{c.canDelete && <button type="button" onClick={() => onDelete(c)}>Delete</button>}</div>
    </div>
    <IconButton size="small" className={`bt-feed-comment-like${c.likedByMe ? " is-on" : ""}`} aria-pressed={!!c.likedByMe} aria-label={c.likedByMe ? "Unlike comment" : "Like comment"} onClick={() => onLike(c)}>{c.likedByMe ? <FavoriteRoundedIcon fontSize="inherit" /> : <FavoriteBorderRoundedIcon fontSize="inherit" />}</IconButton>
  </div>;
}
function Comments({ post, me, myName, onChanged }: { post: FeedPost; me: string; myName: string; onChanged: (p: Partial<FeedPost>) => void }) {
  const [all, setAll] = useState<FeedComment[] | null>(null); const [text, setText] = useState(""); const [busy, setBusy] = useState(false); const [err, setErr] = useState("");
  const [replyTo, setReplyTo] = useState<FeedComment | null>(null); const [openThreads, setOpenThreads] = useState<Set<number>>(new Set());
  const list = all || post.comments;
  const tops = list.filter(c => !c.parentId); const repliesOf = (id: number) => list.filter(c => c.parentId === id);
  async function loadAll() { try { const r = await api.get<FeedComment[]>(`/feed/posts/${post.id}/comments`); const l = Array.isArray(r.data) ? r.data : []; setAll(l); return l; } catch (e) { setErr(errorText(e, "Could not load comments.")); return null; } }
  const preview = (l: FeedComment[]) => l.filter(c => !c.parentId).slice(-2);
  async function send() {
    const body = text.trim(); if (!body || busy) return; setBusy(true); setErr("");
    try {
      const parent = replyTo ? (replyTo.parentId || replyTo.id) : null;
      const r = await api.post<FeedComment>(`/feed/posts/${post.id}/comments`, { body, parentId: parent });
      setText(""); setReplyTo(null);
      const base = all || (parent ? (await loadAll()) || list : list);
      const next = base.some(c => c.id === r.data.id) ? base : [...base.map(c => c.id === parent ? { ...c, replyCount: (c.replyCount || 0) + 1 } : c), r.data];
      setAll(next); if (parent) setOpenThreads(s => new Set(s).add(parent));
      onChanged({ commentCount: post.commentCount + 1, comments: preview(next) });
    } catch (e) { setErr(errorText(e, "Could not post your comment.")); } finally { setBusy(false); }
  }
  async function remove(c: FeedComment) {
    if (!window.confirm(c.parentId ? "Delete this reply?" : "Delete this comment and its replies?")) return;
    try {
      await api.delete(`/feed/comments/${c.id}`);
      const gone = new Set([c.id, ...(c.parentId ? [] : list.filter(x => x.parentId === c.id).map(x => x.id))]);
      const next = list.filter(x => !gone.has(x.id)).map(x => x.id === c.parentId ? { ...x, replyCount: Math.max(0, (x.replyCount || 1) - 1) } : x);
      const removedCount = c.parentId ? 1 : 1 + Math.max(c.replyCount || 0, gone.size - 1);
      setAll(next); onChanged({ commentCount: Math.max(0, post.commentCount - removedCount), comments: preview(next) });
    } catch (e) { setErr(errorText(e, "Could not delete the comment.")); }
  }
  async function like(c: FeedComment) {
    const was = !!c.likedByMe; const flip = (x: FeedComment) => x.id === c.id ? { ...x, likedByMe: !was, likeCount: Math.max(0, (x.likeCount || 0) + (was ? -1 : 1)) } : x;
    const before = list; const next = list.map(flip); setAll(next); onChanged({ comments: preview(next) });
    try { if (was) await api.delete(`/feed/comments/${c.id}/like`); else await api.post(`/feed/comments/${c.id}/like`); }
    catch (e) { setAll(before); setErr(errorText(e, "Could not save your like.")); }
  }
  function reply(c: FeedComment) { setReplyTo(c); if (c.author.username !== me && !text.includes(`@${c.author.username}`)) setText(`@${c.author.username} ${text}`.trimEnd() + " "); }
  async function toggleThread(id: number) {
    if (openThreads.has(id)) { setOpenThreads(s => { const n = new Set(s); n.delete(id); return n; }); return; }
    if (!all) await loadAll(); setOpenThreads(s => new Set(s).add(id));
  }
  return <div className="bt-feed-comments">
    {!all && post.commentCount > list.length && <button type="button" className="bt-feed-link" onClick={() => void loadAll()}>View all {post.commentCount} comments</button>}
    {tops.map(c => { const replies = repliesOf(c.id); const count = Math.max(c.replyCount || 0, replies.length); const shown = openThreads.has(c.id);
      return <div key={c.id} className="bt-feed-thread">
        <CommentRow c={c} onReply={reply} onLike={x => void like(x)} onDelete={x => void remove(x)} />
        {count > 0 && <button type="button" className="bt-feed-replies-toggle" onClick={() => void toggleThread(c.id)}><span />{shown ? "Hide replies" : `View ${count} ${count === 1 ? "reply" : "replies"}`}</button>}
        {shown && replies.map(r => <CommentRow key={r.id} c={r} small onReply={reply} onLike={x => void like(x)} onDelete={x => void remove(x)} />)}
      </div>; })}
    {err && <Alert severity="error" onClose={() => setErr("")}>{err}</Alert>}
    {replyTo && <div className="bt-feed-replying">Replying to <strong>{replyTo.author.name}</strong><IconButton size="small" aria-label="Cancel reply" onClick={() => setReplyTo(null)}><CloseRoundedIcon fontSize="inherit" /></IconButton></div>}
    <div className="bt-feed-comment-box"><PersonAvatar name={myName} username={me} size={30} />
      <MentionField size="small" fullWidth placeholder={replyTo ? "Write a reply…" : "Write a comment… (type @ to mention)"} value={text} onChange={setText} onSubmit={() => void send()} inputProps={{ maxLength: 1000, "aria-label": "Write a comment" }} />
      <IconButton aria-label="Post comment" disabled={!text.trim() || busy} onClick={() => void send()}><SendRoundedIcon /></IconButton></div>
  </div>;
}

/* ---------- Reactions ---------- */
function ReactionButton({ post, onReact }: { post: FeedPost; onReact: (r: ReactionKey | null) => void }) {
  const [anchor, setAnchor] = useState<HTMLElement | null>(null); const btn = useRef<HTMLButtonElement>(null);
  const press = useRef<number | undefined>(undefined); const longPressed = useRef(false); const hover = useRef<number | undefined>(undefined);
  useEffect(() => () => { window.clearTimeout(press.current); window.clearTimeout(hover.current); }, []);
  const mine = post.likedByMe ? (post.myReaction || "LIKE") : null; const label = REACTIONS.find(r => r.key === mine)?.label || "Like";
  return <>
    <button ref={btn} type="button" className={`bt-feed-react${mine ? " is-on" : ""}${mine && mine !== "LIKE" ? " is-emoji" : ""}`} aria-pressed={!!mine} aria-haspopup="true"
      aria-label={mine ? `${label}. Press and hold for other reactions` : "Like. Press and hold for other reactions"}
      onPointerDown={e => { if (e.pointerType === "mouse" && e.button !== 0) return; longPressed.current = false; press.current = window.setTimeout(() => { longPressed.current = true; setAnchor(btn.current); }, 450); }}
      onPointerUp={() => window.clearTimeout(press.current)} onPointerLeave={() => { window.clearTimeout(press.current); window.clearTimeout(hover.current); }}
      onPointerEnter={e => { if (e.pointerType === "mouse") hover.current = window.setTimeout(() => setAnchor(btn.current), 650); }}
      onContextMenu={e => e.preventDefault()}
      onClick={() => { window.clearTimeout(hover.current); if (longPressed.current) { longPressed.current = false; return; } onReact(mine ? null : "LIKE"); }}>
      {!mine ? <FavoriteBorderRoundedIcon /> : mine === "LIKE" ? <FavoriteRoundedIcon /> : <span className="emoji" aria-hidden="true">{reactionEmoji(mine)}</span>}<span>{label}</span>
    </button>
    <Popover open={!!anchor} anchorEl={anchor} onClose={() => setAnchor(null)} anchorOrigin={{ vertical: "top", horizontal: "left" }} transformOrigin={{ vertical: "bottom", horizontal: "left" }} PaperProps={{ className: "bt-feed-reaction-pick", onMouseLeave: () => setAnchor(null) }} disableRestoreFocus>
      {REACTIONS.map(r => <Tooltip key={r.key} title={r.label} placement="top"><button type="button" aria-label={r.label} className={mine === r.key ? "is-on" : ""} onClick={() => { setAnchor(null); onReact(mine === r.key ? null : r.key); }}>{r.emoji}</button></Tooltip>)}
    </Popover>
  </>;
}

/* ---------- Post card ---------- */
function PostCard({ post, me, myName, onChange, onRemove, onShare, onToast, compact }: {
  post: FeedPost; me: string; myName: string; onChange: (id: number, p: Partial<FeedPost>) => void; onRemove: (id: number) => void;
  onShare: (p: FeedPost, how: "FEED" | "CHAT") => void; onToast: (s: string) => void; compact?: boolean;
}) {
  const nav = useContext(FeedNav);
  const [menu, setMenu] = useState<HTMLElement | null>(null); const [shareMenu, setShareMenu] = useState<HTMLElement | null>(null);
  const [lightbox, setLightbox] = useState<number | null>(null); const [showComments, setShowComments] = useState(post.comments.length > 0);
  const [report, setReport] = useState(false); const [reason, setReason] = useState(""); const [hideOpen, setHideOpen] = useState(false); const [hideReason, setHideReason] = useState("");
  const busy = useRef(false);
  async function react(r: ReactionKey | null) {
    if (busy.current) return; busy.current = true; const before = { likedByMe: post.likedByMe, likeCount: post.likeCount, likers: post.likers, myReaction: post.myReaction, topReactions: post.topReactions };
    const had = post.likedByMe; const top = post.topReactions || [];
    onChange(post.id, r
      ? { likedByMe: true, myReaction: r, likeCount: post.likeCount + (had ? 0 : 1), likers: had ? post.likers : [myName, ...post.likers].slice(0, 3), topReactions: top.includes(r) ? top : [r, ...top].slice(0, 3) }
      : { likedByMe: false, myReaction: null, likeCount: Math.max(0, post.likeCount - 1), likers: post.likers.filter(n => n !== myName), topReactions: post.likeCount <= 1 ? [] : top });
    try { if (r) await api.post(`/feed/posts/${post.id}/like`, { reaction: r }); else await api.delete(`/feed/posts/${post.id}/like`); }
    catch (e) { onChange(post.id, before); onToast(errorText(e, "Could not save your reaction.")); }
    finally { busy.current = false; }
  }
  async function toggleSave() {
    const was = !!post.savedByMe; onChange(post.id, { savedByMe: !was });
    try { if (was) await api.delete(`/feed/posts/${post.id}/save`); else { await api.post(`/feed/posts/${post.id}/save`); onToast("Saved. Find it in the Saved tab."); } }
    catch (e) { onChange(post.id, { savedByMe: was }); onToast(errorText(e, "Could not save the post.")); }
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
  const a = post.author; const isCelebration = post.kind === "CELEBRATION"; const top = post.topReactions?.length ? post.topReactions : ["LIKE"];
  return <article className={`bt-feed-card${isCelebration ? " is-celebration" : ""}${compact ? " is-compact" : ""}`} id={`post-${post.id}`}>
    <header className="bt-feed-head">
      {isCelebration || !a ? <Avatar className="bt-feed-avatar bt-feed-avatar-brand" sx={{ width: 42, height: 42 }}>B</Avatar> : <button type="button" className="bt-feed-face" aria-label={`Open ${a.name}'s page`} onClick={() => nav.openProfile(a.username)}><PersonAvatar name={a.name} username={a.username} /></button>}
      <div className="who">
        <strong>{isCelebration || !a ? "BlueThink" : <button type="button" className="bt-feed-name-link" onClick={() => nav.openProfile(a.username)}>{a.name}</button>}{post.kind === "SHARE" && <span className="bt-feed-shared-tag"><RepeatRoundedIcon fontSize="inherit" /> shared a post</span>}</strong>
        <span>{[isCelebration ? "Celebration" : a ? [a.designation, a.department].filter(Boolean).join(" · ") : "", timeAgo(post.createdAt)].filter(Boolean).join(" · ")}</span>
      </div>
      {!compact && <IconButton aria-label="Post options" onClick={e => setMenu(e.currentTarget)}><MoreHorizRoundedIcon /></IconButton>}
      <Menu anchorEl={menu} open={!!menu} onClose={() => setMenu(null)}>
        <MenuItem onClick={() => { setMenu(null); void toggleSave(); }}>{post.savedByMe ? <BookmarkRoundedIcon fontSize="small" /> : <BookmarkBorderRoundedIcon fontSize="small" />}&nbsp;{post.savedByMe ? "Remove from saved" : "Save post"}</MenuItem>
        {!post.canDelete && !isCelebration && <MenuItem disabled={post.reportedByMe} onClick={() => { setMenu(null); setReport(true); }}><FlagRoundedIcon fontSize="small" />&nbsp;{post.reportedByMe ? "Reported" : "Report to HR"}</MenuItem>}
        {post.canModerate && <MenuItem onClick={() => { setMenu(null); setHideOpen(true); }}><VisibilityOffRoundedIcon fontSize="small" />&nbsp;Hide from feed</MenuItem>}
        {post.canDelete && <MenuItem onClick={() => void remove()} sx={{ color: "error.main" }}><DeleteOutlineRoundedIcon fontSize="small" />&nbsp;Delete post</MenuItem>}
      </Menu>
    </header>
    {post.hidden && <Alert severity="warning" sx={{ mb: 1.5 }}>HR has hidden this post from the feed.{post.hiddenReason ? ` Reason: ${post.hiddenReason}` : ""}</Alert>}
    {post.celebration && <CelebrationBanner c={post.celebration} />}
    {post.body && <RichText text={post.body} mentions={post.mentions} clamp />}
    <MediaCarousel media={post.media} onOpen={setLightbox} onDoubleTap={compact ? undefined : () => { if (!post.likedByMe) void react("LIKE"); }} />
    {post.poll && <PollBlock post={post} onVote={o => void vote(o)} />}
    {post.kind === "SHARE" && (post.shared ? <div className="bt-feed-embedded"><PostCard post={post.shared} me={me} myName={myName} onChange={() => undefined} onRemove={() => undefined} onShare={onShare} onToast={onToast} compact /></div> : <div className="bt-feed-embedded is-gone">The original post is no longer available.</div>)}
    {!compact && <>
      {(post.likeCount > 0 || post.commentCount > 0 || post.shareCount > 0) && <div className="bt-feed-counts">
        {post.likeCount > 0 ? <span className="likes"><span className="emojis" aria-hidden="true">{top.map(k => <i key={k}>{reactionEmoji(k)}</i>)}</span>{post.likedByMe ? (post.likeCount === 1 ? "You" : `You and ${post.likeCount - 1} ${post.likeCount - 1 === 1 ? "other" : "others"}`) : post.likers[0] ? (post.likeCount === 1 ? post.likers[0] : `${post.likers[0]} and ${post.likeCount - 1} ${post.likeCount - 1 === 1 ? "other" : "others"}`) : `${post.likeCount}`}</span> : <span />}
        <span className="rest">{post.commentCount > 0 && <button type="button" onClick={() => setShowComments(true)}>{post.commentCount} {post.commentCount === 1 ? "comment" : "comments"}</button>}{post.shareCount > 0 && <span>{post.shareCount} {post.shareCount === 1 ? "share" : "shares"}</span>}</span>
      </div>}
      <div className="bt-feed-actions">
        <ReactionButton post={post} onReact={r => void react(r)} />
        <button type="button" onClick={() => setShowComments(v => !v)}><ChatBubbleOutlineRoundedIcon /><span>Comment</span></button>
        <button type="button" onClick={e => setShareMenu(e.currentTarget)}><ShareRoundedIcon /><span>Share</span></button>
        <button type="button" className={`bt-feed-save${post.savedByMe ? " is-on" : ""}`} aria-pressed={!!post.savedByMe} aria-label={post.savedByMe ? "Remove from saved" : "Save post"} onClick={() => void toggleSave()}>{post.savedByMe ? <BookmarkRoundedIcon /> : <BookmarkBorderRoundedIcon />}<span>Save</span></button>
        <Menu anchorEl={shareMenu} open={!!shareMenu} onClose={() => setShareMenu(null)}>
          <MenuItem onClick={() => { setShareMenu(null); onShare(post.kind === "SHARE" && post.shared ? post.shared : post, "FEED"); }}><RepeatRoundedIcon fontSize="small" />&nbsp;Share to the feed</MenuItem>
          <MenuItem onClick={() => { setShareMenu(null); onShare(post, "CHAT"); }}><ForumRoundedIcon fontSize="small" />&nbsp;Send in Team Chat</MenuItem>
        </Menu>
      </div>
      {showComments && <Comments post={post} me={me} myName={myName} onChanged={p => onChange(post.id, p)} />}
    </>}
    {lightbox !== null && <Lightbox media={post.media} start={lightbox} onClose={() => setLightbox(null)} />}
    <Dialog open={report} onClose={() => setReport(false)} fullWidth maxWidth="xs" PaperProps={{ className: "bt-feed-page bt-feed-in-dialog" }}><DialogTitle>Report this post to HR</DialogTitle><DialogContent><p className="bt-feed-dialog-note">Only HR sees your report. The author is not told who reported it.</p><TextField autoFocus fullWidth multiline minRows={3} label="What is wrong with this post?" value={reason} inputProps={{ maxLength: 500 }} onChange={e => setReason(e.target.value)} /></DialogContent><DialogActions><Button onClick={() => setReport(false)}>Cancel</Button><Button variant="contained" disabled={reason.trim().length < 3} onClick={() => void sendReport()}>Send report</Button></DialogActions></Dialog>
    <Dialog open={hideOpen} onClose={() => setHideOpen(false)} fullWidth maxWidth="xs" PaperProps={{ className: "bt-feed-page bt-feed-in-dialog" }}><DialogTitle>Hide this post</DialogTitle><DialogContent><p className="bt-feed-dialog-note">The post disappears for everyone. The author sees your reason. You can show it again from the Reported tab.</p><TextField autoFocus fullWidth multiline minRows={2} label="Reason" value={hideReason} inputProps={{ maxLength: 300 }} onChange={e => setHideReason(e.target.value)} /></DialogContent><DialogActions><Button onClick={() => setHideOpen(false)}>Cancel</Button><Button variant="contained" className="bt-feed-danger" disabled={hideReason.trim().length < 3} onClick={() => void hide()}>Hide post</Button></DialogActions></Dialog>
  </article>;
}

/* ---------- Composer ---------- */
function Composer({ myName, me, config, onPosted }: { myName: string; me: string; config: FeedConfig; onPosted: (p: FeedPost) => void }) {
  const [body, setBody] = useState(""); const [drafts, setDrafts] = useState<Draft[]>([]); const [pollOn, setPollOn] = useState(false);
  const [options, setOptions] = useState(["", ""]); const [days, setDays] = useState(3); const [busy, setBusy] = useState(false); const [progress, setProgress] = useState(0); const [err, setErr] = useState("");
  const [preparing, setPreparing] = useState(false); const [editing, setEditing] = useState<number | null>(null);
  const photoInput = useRef<HTMLInputElement>(null); const videoInput = useRef<HTMLInputElement>(null);
  useEffect(() => () => drafts.forEach(d => URL.revokeObjectURL(d.preview)), []); // eslint-disable-line react-hooks/exhaustive-deps
  const hasVideo = drafts.some(d => d.kind === "VIDEO");
  async function addPhotos(files: FileList | null) {
    setErr(""); if (!files) return; const list = Array.from(files);
    if (hasVideo) { setErr("A post can have photos or one video, not both."); return; }
    if (drafts.length + list.length > config.maxImages) { setErr(`You can add up to ${config.maxImages} photos to one post.`); return; }
    const bad = list.find(f => !IMAGE_TYPES.includes(f.type)); if (bad) { setErr(`${bad.name}: only JPG, PNG or WebP photos can be added.`); return; }
    setPreparing(true);
    try {
      const ready = await Promise.all(list.map(preparePhoto));
      const big = ready.find(f => f.size > config.maxImageBytes); if (big) { setErr(`${big.name} is ${sizeText(big.size)}. Photos must be ${sizeText(config.maxImageBytes)} or smaller.`); return; }
      setDrafts(d => [...d, ...ready.map(f => ({ file: f, preview: URL.createObjectURL(f), kind: "IMAGE" as const }))]); setPollOn(false);
    } finally { setPreparing(false); }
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
  function edited(i: number, f: File) { setDrafts(d => d.map((x, j) => { if (j !== i) return x; URL.revokeObjectURL(x.preview); return { ...x, file: f, preview: URL.createObjectURL(f) }; })); setEditing(null); }
  const cleanOptions = options.map(o => o.trim()).filter(Boolean);
  const canPost = !busy && !preparing && (pollOn ? body.trim().length > 0 && cleanOptions.length >= 2 && new Set(cleanOptions.map(o => o.toLowerCase())).size === cleanOptions.length : body.trim().length > 0 || drafts.length > 0);
  async function submit() {
    if (!canPost) return; setBusy(true); setErr(""); setProgress(0);
    try {
      const ids: number[] = []; const total = drafts.reduce((n, d) => n + d.file.size, 0) || 1; let sent = 0;
      for (const d of drafts) { ids.push(await uploadMedia(d.file, d.poster, loaded => setProgress(Math.round(((sent + loaded) / total) * 100)))); sent += d.file.size; }
      const r = await api.post<FeedPost>("/feed/posts", { body: body.trim(), mediaIds: ids, pollOptions: pollOn ? cleanOptions : undefined, pollDays: pollOn ? days : undefined });
      onPosted(r.data); drafts.forEach(d => URL.revokeObjectURL(d.preview)); setBody(""); setDrafts([]); setPollOn(false); setOptions(["", ""]);
    } catch (e) { setErr(errorText(e, "Your post could not be shared. Please try again.")); }
    finally { setBusy(false); setProgress(0); }
  }
  return <section className="bt-feed-card bt-feed-composer" aria-label="Create a post">
    <div className="bt-feed-compose-row"><PersonAvatar name={myName} username={me} />
      <MentionField multiline minRows={pollOn ? 1 : 2} maxRows={10} fullWidth placeholder={pollOn ? "Ask a question…" : `Share a moment with BlueThink, ${myName.split(" ")[0] || ""}… Use @ to tag and # for topics`} value={body} onChange={setBody} inputProps={{ maxLength: config.maxBodyChars, "aria-label": pollOn ? "Poll question" : "Post text" }} />
    </div>
    {drafts.length > 0 && <div className={`bt-feed-drafts${drafts[0]!.kind === "VIDEO" ? " is-video" : ""}`}>{drafts.map((d, i) => <div key={d.preview || i} className="bt-feed-draft">{d.preview ? <img src={d.preview} alt="" /> : <span className="bt-feed-tile-wait" />}{d.kind === "VIDEO" && <span className="bt-feed-play"><PlayArrowRoundedIcon /><em>{clock(d.seconds)}</em></span>}
      {d.kind === "IMAGE" && <IconButton size="small" className="edit" aria-label="Edit photo" onClick={() => setEditing(i)} disabled={busy}><TuneRoundedIcon fontSize="small" /></IconButton>}
      <IconButton size="small" aria-label="Remove" onClick={() => removeDraft(i)} disabled={busy}><CloseRoundedIcon fontSize="small" /></IconButton></div>)}</div>}
    {preparing && <p className="bt-feed-muted">Preparing photos…</p>}
    {pollOn && <div className="bt-feed-poll-edit">
      {options.map((o, i) => <div key={i} className="opt"><TextField size="small" fullWidth label={`Option ${i + 1}`} value={o} inputProps={{ maxLength: 80 }} onChange={e => setOptions(v => v.map((x, j) => j === i ? e.target.value : x))} />{options.length > 2 && <IconButton size="small" aria-label="Remove option" onClick={() => setOptions(v => v.filter((_, j) => j !== i))}><CloseRoundedIcon fontSize="small" /></IconButton>}</div>)}
      <div className="row">{options.length < 4 && <Button size="small" onClick={() => setOptions(v => [...v, ""])}>+ Add option</Button>}<TextField select size="small" label="Poll runs for" value={days} onChange={e => setDays(Number(e.target.value))} sx={{ minWidth: 150, ml: "auto" }}>{[1, 3, 7].map(d => <MenuItem key={d} value={d}>{d === 1 ? "1 day" : `${d} days`}</MenuItem>)}</TextField></div>
    </div>}
    {busy && drafts.length > 0 && <LinearProgress variant="determinate" value={progress} className="bt-feed-progress" />}
    {err && <Alert severity="warning" onClose={() => setErr("")}>{err}</Alert>}
    <div className="bt-feed-compose-bar">
      <input ref={photoInput} type="file" hidden multiple accept={IMAGE_TYPES.join(",")} onChange={e => { void addPhotos(e.target.files); e.target.value = ""; }} />
      <input ref={videoInput} type="file" hidden accept={VIDEO_TYPES.join(",")} onChange={e => { void addVideo(e.target.files); e.target.value = ""; }} />
      <button type="button" className="tool t-photo" disabled={busy || pollOn || preparing} onClick={() => photoInput.current?.click()}><PhotoLibraryRoundedIcon /><span>Photos</span></button>
      <button type="button" className="tool t-video" disabled={busy || pollOn} onClick={() => videoInput.current?.click()}><VideocamRoundedIcon /><span>Video</span></button>
      <button type="button" className={`tool t-poll${pollOn ? " is-on" : ""}`} disabled={busy || drafts.length > 0} onClick={() => setPollOn(v => !v)}><PollRoundedIcon /><span>Poll</span></button>
      <span className="count">{body.length > config.maxBodyChars * 0.8 ? `${body.length}/${config.maxBodyChars}` : ""}</span>
      <Button variant="contained" disabled={!canPost} onClick={() => void submit()} className="bt-feed-post-btn">{busy ? "Sharing…" : "Post"}</Button>
    </div>
    {editing !== null && drafts[editing] && <PhotoEditor file={drafts[editing]!.file} onCancel={() => setEditing(null)} onDone={f => edited(editing, f)} />}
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
  return <div className="bt-feed-stories is-inline" aria-label="Celebrations">
    {items.slice(0, 12).map((m, i) => <button key={i} type="button" className={`story${m.daysUntil === 0 ? " is-today" : ""}`} onClick={onPick}>
      <span className="ring"><PersonAvatar name={m.employeeName} username={m.userId} size={54} /><span className="badge">{m.type === "BIRTHDAY" ? <CakeRoundedIcon /> : <WorkspacePremiumRoundedIcon />}</span></span>
      <span className="name">{String(m.employeeName || "").split(" ")[0]}</span>
      <span className="when">{m.daysUntil === 0 ? "Today" : m.daysUntil === 1 ? "Tomorrow" : new Date(m.date).toLocaleDateString("en-IN", { day: "numeric", month: "short" })}</span>
    </button>)}
  </div>;
}
function Sidebar({ upcoming, highlights, tags, onOpen }: { upcoming: Milestone[]; highlights: FeedPost[]; tags: Tag[]; onOpen: (id: number) => void }) {
  const nav = useContext(FeedNav);
  return <aside className="bt-feed-side">
    <section className="bt-feed-card bt-feed-panel"><h2>Celebrations this week</h2>
      {upcoming.length === 0 ? <p className="bt-feed-muted">No birthdays or work anniversaries in the next 7 days.</p> : upcoming.slice(0, 6).map((m, i) => <div key={i} className="bt-feed-panel-row"><PersonAvatar name={m.employeeName} username={m.userId} size={36} /><div><strong>{m.employeeName}</strong><span>{m.type === "BIRTHDAY" ? "Birthday" : `${m.yearsCompleted || ""} ${m.yearsCompleted === 1 ? "year" : "years"} at BlueThink`}</span></div><em className={m.daysUntil === 0 ? "is-today" : ""}>{m.daysUntil === 0 ? "Today" : m.daysUntil === 1 ? "Tomorrow" : new Date(m.date).toLocaleDateString("en-IN", { day: "numeric", month: "short" })}</em></div>)}
    </section>
    <section className="bt-feed-card bt-feed-panel"><h2>Popular hashtags</h2>
      {tags.length === 0 ? <p className="bt-feed-muted">Add #topics to your posts, like #TeamLunch or #Diwali, and they appear here.</p> : <div className="bt-feed-tag-cloud">{tags.map(t => <button key={t.tag} type="button" onClick={() => nav.openTag(t.tag)}>#{t.tag}<span>{t.posts}</span></button>)}</div>}
    </section>
    <section className="bt-feed-card bt-feed-panel"><h2>Most liked this week</h2>
      {highlights.length === 0 ? <p className="bt-feed-muted">Posts with the most likes this week appear here.</p> : highlights.slice(0, 3).map(p => <button key={p.id} type="button" className="bt-feed-panel-row is-link" onClick={() => onOpen(p.id)}><PersonAvatar name={p.author?.name || "BlueThink"} username={p.author?.username} size={36} /><div><strong>{p.kind === "CELEBRATION" ? p.celebration?.subjectName : p.author?.name}</strong><span className="clip">{p.body || (p.media.length ? `${p.media.length} ${p.media[0]!.kind === "VIDEO" ? "video" : p.media.length === 1 ? "photo" : "photos"}` : p.kind === "CELEBRATION" ? "Celebration" : "Post")}</span></div><em><FavoriteRoundedIcon fontSize="inherit" /> {p.likeCount}</em></button>)}
    </section>
    <section className="bt-feed-card bt-feed-panel bt-feed-rules"><h2>Feed guidelines</h2><ul><li>Everyone at BlueThink can see your posts and stories.</li><li>Keep it friendly and respectful. Don't share confidential work or other people's personal details.</li><li>See something wrong? Use “Report to HR” on the post.</li></ul></section>
  </aside>;
}
function MediaWall({ posts, onOpen }: { posts: FeedPost[]; onOpen: (id: number) => void }) {
  const tiles = posts.flatMap(p => p.media.slice(0, 1).map(m => ({ p, m })));
  if (!tiles.length) return <div className="bt-feed-card bt-feed-empty"><GridViewRoundedIcon /><h3>No photos or videos yet</h3><p>Photos and videos shared on the feed appear here.</p></div>;
  return <div className="bt-feed-wall">{tiles.map(({ p, m }) => <div key={p.id} className="bt-feed-wall-item"><MediaTile m={m} onOpen={() => onOpen(p.id)} extra={p.media.length > 1 ? p.media.length - 1 : undefined} /><div className="cap"><span><FavoriteRoundedIcon fontSize="inherit" /> {p.likeCount}</span><span><ChatBubbleOutlineRoundedIcon fontSize="inherit" /> {p.commentCount}</span></div></div>)}</div>;
}
/** A person's page: their details and all their posts as a grid, like an Instagram profile. */
function ProfileGrid({ posts, onOpen }: { posts: FeedPost[]; onOpen: (id: number) => void }) {
  if (!posts.length) return <div className="bt-feed-card bt-feed-empty"><GridViewRoundedIcon /><h3>No posts yet</h3><p>Posts this person shares appear here.</p></div>;
  return <div className="bt-feed-wall is-profile">{posts.map(p => { const src = p.kind === "SHARE" && p.shared ? p.shared : p; const m = src.media[0];
    return <div key={p.id} className="bt-feed-wall-item">{m ? <MediaTile m={m} onOpen={() => onOpen(p.id)} extra={src.media.length > 1 ? src.media.length - 1 : undefined} />
      : <button type="button" className={`bt-feed-text-tile t-${src.kind.toLowerCase()}`} style={{ background: avatarTone(String(p.id)) }} onClick={() => onOpen(p.id)}>{src.kind === "POLL" ? <PollRoundedIcon /> : null}<span>{src.body || (src.celebration ? src.celebration.subjectName : "Post")}</span></button>}
      <div className="cap"><span><FavoriteRoundedIcon fontSize="inherit" /> {p.likeCount}</span><span><ChatBubbleOutlineRoundedIcon fontSize="inherit" /> {p.commentCount}</span></div></div>; })}</div>;
}

/* ---------- Page ---------- */
export default function CompanyFeedPage() {
  const session = useSelector((s: RootState) => s.auth.session);
  const me = String(session?.userId || ""); const myName = String((session as any)?.fullName || (session as any)?.name || me);
  const canModerate = session?.role === "HR" || session?.role === "ADMIN";
  const [params, setParams] = useSearchParams();
  const [filter, setFilter] = useState<Filter>("ALL"); const [view, setView] = useState<View>(null);
  const [posts, setPosts] = useState<FeedPost[]>([]); const [next, setNext] = useState<number | null>(null);
  const [loading, setLoading] = useState(true); const [more, setMore] = useState(false); const [error, setError] = useState(""); const [toast, setToast] = useState("");
  const [config, setConfig] = useState<FeedConfig>(DEFAULT_CONFIG); const [milestones, setMilestones] = useState<Milestone[]>([]); const [highlights, setHighlights] = useState<FeedPost[]>([]); const [tags, setTags] = useState<Tag[]>([]);
  const [reports, setReports] = useState<FeedReport[]>([]); const [hiddenPosts, setHiddenPosts] = useState<FeedPost[]>([]); const [sharing, setSharing] = useState<{ post: FeedPost; how: "FEED" | "CHAT" } | null>(null);
  const [single, setSingle] = useState<FeedPost | null>(null); const [profile, setProfile] = useState<Profile | null>(null);
  const load = useCallback(async (f: Filter, v: View, before?: number | null) => {
    if (!v && f === "REPORTED") { setLoading(true); try { const r = await api.get<FeedModeration>("/feed/reports"); setReports(Array.isArray(r.data?.open) ? r.data.open : []); setHiddenPosts(Array.isArray(r.data?.hidden) ? r.data.hidden : []); setError(""); } catch (e) { setError(errorText(e, "Could not load reports.")); } finally { setLoading(false); } return; }
    before ? setMore(true) : setLoading(true);
    const query = v?.type === "tag" ? { tag: v.value } : v?.type === "profile" ? { author: v.value } : { filter: f };
    const limit = v?.type === "profile" || (!v && f === "MEDIA") ? 24 : 10;
    try { const r = await api.get<FeedPage>("/feed/posts", { params: { ...query, before: before || undefined, limit } }); const items = Array.isArray(r.data?.items) ? r.data.items : []; setPosts(old => before ? [...old, ...items.filter(i => !old.some(o => o.id === i.id))] : items); setNext(r.data?.nextBefore ?? null); setError(""); }
    catch (e) { setError(errorText(e, "The feed could not be loaded. Check your connection and try again.")); }
    finally { setLoading(false); setMore(false); }
  }, []);
  useEffect(() => { if (!view) setPosts([]); void load(filter, view); }, [filter, view, load]);
  useEffect(() => {
    if (view?.type !== "profile") { setProfile(null); return; } setProfile(null);
    api.get<Profile>(`/feed/people/${encodeURIComponent(view.value)}`).then(r => setProfile(r.data)).catch(e => setError(errorText(e, "This person was not found.")));
  }, [view]);
  useEffect(() => {
    api.get<FeedConfig>("/feed/config").then(r => r.data && setConfig({ ...DEFAULT_CONFIG, ...r.data })).catch(() => undefined);
    api.get<Milestone[]>("/employee-milestones/upcoming", { params: { days: 7 } }).then(r => setMilestones((Array.isArray(r.data) ? r.data : []).sort((a, b) => a.daysUntil - b.daysUntil))).catch(() => undefined);
    api.get<FeedPost[]>("/feed/highlights").then(r => setHighlights(Array.isArray(r.data) ? r.data : [])).catch(() => undefined);
    api.get<Tag[]>("/feed/tags").then(r => setTags(Array.isArray(r.data) ? r.data : [])).catch(() => undefined);
  }, []);
  const openPost = useCallback(async (id: number) => { try { const r = await api.get<FeedPost>(`/feed/posts/${id}`); setSingle(r.data); } catch (e) { setToast(errorText(e, "This post is no longer available.")); } }, []);
  useEffect(() => { const id = Number(params.get("post")); if (Number.isInteger(id) && id > 0) void openPost(id); }, [params, openPost]);
  const nav = useMemo(() => ({
    openProfile: (u: string) => { setSingle(null); setView({ type: "profile", value: u }); window.scrollTo({ top: 0, behavior: "smooth" }); },
    openTag: (t: string) => { setSingle(null); setView({ type: "tag", value: t.toLowerCase() }); window.scrollTo({ top: 0, behavior: "smooth" }); },
  }), []);
  const sentinel = useRef<HTMLDivElement>(null);
  useEffect(() => { const el = sentinel.current; if (!el || !next || (!view && filter === "REPORTED") || typeof IntersectionObserver === "undefined") return; const io = new IntersectionObserver(es => { if (es.some(e => e.isIntersecting) && !more) void load(filter, view, next); }, { rootMargin: "600px" }); io.observe(el); return () => io.disconnect(); }, [next, filter, view, more, load]);
  const change = useCallback((id: number, p: Partial<FeedPost>) => {
    setPosts(list => (filter === "SAVED" && !view && p.savedByMe === false ? list.filter(x => x.id !== id) : list.map(x => x.id === id ? { ...x, ...p } : x)));
    setSingle(s => s && s.id === id ? { ...s, ...p } : s);
  }, [filter, view]);
  const remove = useCallback((id: number) => { setPosts(list => list.filter(x => x.id !== id)); setSingle(s => s && s.id === id ? null : s); }, []);
  async function resolveReport(r: FeedReport, action: "HIDE" | "DISMISS") {
    try { await api.post(`/feed/reports/${r.id}/resolve`, { action }); setReports(list => list.filter(x => x.post.id !== r.post.id)); if (action === "HIDE") setHiddenPosts(list => [{ ...r.post, hidden: true }, ...list.filter(p => p.id !== r.post.id)]); setConfig(c => ({ ...c, openReports: Math.max(0, (c.openReports || 1) - 1) })); setToast(action === "DISMISS" ? "Report dismissed." : "Post hidden from the feed."); }
    catch (e) { setToast(errorText(e, "Could not update the report.")); }
  }
  async function unhide(p: FeedPost) {
    try { await api.post(`/feed/posts/${p.id}/unhide`); setHiddenPosts(list => list.filter(x => x.id !== p.id)); setToast("Post shown on the feed again."); }
    catch (e) { setToast(errorText(e, "Could not show the post again.")); }
  }
  const tabs: { key: Filter; label: string }[] = useMemo(() => [{ key: "ALL", label: "All posts" }, { key: "MEDIA", label: "Photos & videos" }, { key: "POLLS", label: "Polls" }, { key: "CELEBRATIONS", label: "Celebrations" }, { key: "SAVED", label: "Saved" }, ...(canModerate ? [{ key: "REPORTED" as Filter, label: "Reported" }] : [])], [canModerate]);
  const card = (p: FeedPost) => <PostCard key={p.id} post={p} me={me} myName={myName} onChange={change} onRemove={remove} onShare={(post, how) => setSharing({ post, how })} onToast={setToast} />;
  const closeSingle = () => { setSingle(null); if (params.get("post")) { params.delete("post"); setParams(params, { replace: true }); } };
  const skeleton = <div className="bt-feed-loading">{[0, 1].map(i => <div key={i} className="bt-feed-card bt-feed-skeleton"><span className="a" /><span className="l1" /><span className="l2" /><span className="m" /></div>)}</div>;
  return <FeedNav.Provider value={nav}><div className="bt-feed-page">
    <div className="th-page-header bt-feed-header"><div><h1>Company Feed</h1><div className="th-breadcrumb">Dashboard <span>›</span> Company Feed</div><p>Photos, videos, stories and moments from everyone at BlueThink.</p></div></div>
    {!view && <div className="bt-feed-tabs" role="tablist">{tabs.map(t => <button key={t.key} type="button" role="tab" aria-selected={filter === t.key} className={filter === t.key ? "is-on" : ""} onClick={() => setFilter(t.key)}>{t.label}{t.key === "REPORTED" && (config.openReports || 0) > 0 && filter !== "REPORTED" ? <span className="dot" /> : null}</button>)}</div>}
    <div className="bt-feed-layout">
      <main className="bt-feed-main">
        {view && <div className="bt-feed-card bt-feed-viewhead">
          <IconButton aria-label="Back to the feed" onClick={() => setView(null)}><ArrowBackRoundedIcon /></IconButton>
          {view.type === "tag" ? <><span className="bt-feed-tag-badge"><TagRoundedIcon /></span><div><h2>#{view.value}</h2><span>{loading ? "Loading…" : `${posts.length}${next ? "+" : ""} ${posts.length === 1 ? "post" : "posts"}`}</span></div></>
            : profile ? <><PersonAvatar name={profile.person.name} username={profile.person.username} size={72} /><div className="bt-feed-profile-info"><h2>{profile.person.name}{profile.me ? <em> (you)</em> : null}</h2><span>{[profile.person.designation, profile.person.department].filter(Boolean).join(" · ") || profile.person.role || ""}</span>
              <div className="stats"><span><strong>{profile.posts}</strong> {profile.posts === 1 ? "post" : "posts"}</span><span><strong>{profile.likesReceived}</strong> {profile.likesReceived === 1 ? "like" : "likes"} received</span></div></div></>
            : <CircularProgress size={24} />}
        </div>}
        {!view && filter === "ALL" && <StoriesBar me={me} myName={myName} maxVideoBytes={config.maxVideoBytes} maxVideoSeconds={config.maxVideoSeconds} onToast={setToast} onOpenProfile={nav.openProfile} after={milestones.length ? <CelebrationStrip items={milestones} onPick={() => setFilter("CELEBRATIONS")} /> : undefined} />}
        {!view && (filter === "ALL" || filter === "POLLS") && <Composer myName={myName} me={me} config={config} onPosted={p => { setPosts(l => [p, ...l]); setToast("Your post is live."); }} />}
        {error && <Alert severity="error" action={<Button color="inherit" size="small" onClick={() => void load(filter, view)}>Retry</Button>}>{error}</Alert>}
        {loading ? skeleton
          : view?.type === "profile" ? <ProfileGrid posts={posts} onOpen={id => void openPost(id)} />
          : view?.type === "tag" ? (posts.length === 0 ? <div className="bt-feed-card bt-feed-empty"><TagRoundedIcon /><h3>No posts with #{view.value}</h3><p>Add #{view.value} to a post and it appears here.</p></div> : posts.map(card))
          : filter === "REPORTED" ? <>
            <h2 className="bt-feed-section">Open reports</h2>
            {reports.length === 0 ? <div className="bt-feed-card bt-feed-empty"><FlagRoundedIcon /><h3>No open reports</h3><p>Posts that employees report to HR appear here.</p></div> : reports.map(r => <div key={r.id} className="bt-feed-report"><div className="bt-feed-report-head"><FlagRoundedIcon /><div><strong>Reported by {r.reporterName}</strong><span>{timeAgo(r.createdAt)} · “{r.reason}”</span></div><div className="acts"><Button size="small" variant="contained" className="bt-feed-danger" onClick={() => void resolveReport(r, "HIDE")}>Hide post</Button><Button size="small" onClick={() => void resolveReport(r, "DISMISS")}>Dismiss</Button></div></div><PostCard post={r.post} me={me} myName={myName} onChange={() => undefined} onRemove={() => undefined} onShare={() => undefined} onToast={setToast} compact /></div>)}
            {hiddenPosts.length > 0 && <><h2 className="bt-feed-section">Hidden posts</h2>{hiddenPosts.map(p => <div key={p.id} className="bt-feed-report is-hidden"><div className="bt-feed-report-head"><VisibilityOffRoundedIcon /><div><strong>Hidden from the feed</strong><span>{p.hiddenReason || "No reason given"}</span></div><div className="acts"><Button size="small" onClick={() => void unhide(p)}>Show again</Button></div></div><PostCard post={p} me={me} myName={myName} onChange={() => undefined} onRemove={() => undefined} onShare={() => undefined} onToast={setToast} compact /></div>)}</>}
          </>
          : filter === "MEDIA" ? <MediaWall posts={posts} onOpen={id => void openPost(id)} />
          : posts.length === 0 ? <div className="bt-feed-card bt-feed-empty">{filter === "SAVED" ? <BookmarkBorderRoundedIcon /> : <PhotoLibraryRoundedIcon />}<h3>{filter === "POLLS" ? "No polls yet" : filter === "CELEBRATIONS" ? "No celebrations yet" : filter === "SAVED" ? "Nothing saved yet" : "Be the first to share"}</h3><p>{filter === "CELEBRATIONS" ? "Birthday, work anniversary and welcome posts are added here automatically." : filter === "SAVED" ? "Tap Save on any post to keep it here. Only you can see your saved posts." : "Share a photo, a video or a thought with everyone at BlueThink."}</p></div>
          : posts.map(card)}
        <div ref={sentinel} />{more && <div className="bt-feed-more-wait"><CircularProgress size={22} /></div>}
        {!loading && !next && posts.length > 4 && !view && filter !== "REPORTED" && <p className="bt-feed-end">You're all caught up.</p>}
      </main>
      <Sidebar upcoming={milestones} highlights={highlights} tags={tags} onOpen={id => void openPost(id)} />
    </div>
    {single && <Dialog open onClose={closeSingle} fullWidth maxWidth="sm" PaperProps={{ className: "bt-feed-single bt-feed-page bt-feed-in-dialog" }}><Box sx={{ position: "relative" }}><Tooltip title="Close"><IconButton className="bt-feed-single-close" aria-label="Close" onClick={closeSingle}><CloseRoundedIcon /></IconButton></Tooltip>{card(single)}</Box></Dialog>}
    {sharing && <ShareDialog target={sharing.post} how={sharing.how} onClose={() => setSharing(null)} onShared={p => { setPosts(l => [p, ...l]); change(sharing.post.id, { shareCount: sharing.post.shareCount + 1 }); }} onToast={setToast} />}
    <Snackbar open={!!toast} autoHideDuration={3500} onClose={() => setToast("")} message={toast} anchorOrigin={{ vertical: "bottom", horizontal: "center" }} />
  </div></FeedNav.Provider>;
}
