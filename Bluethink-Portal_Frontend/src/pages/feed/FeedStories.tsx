import { useCallback, useEffect, useRef, useState } from "react";
import { Alert, Avatar, Button, CircularProgress, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, LinearProgress, Menu, MenuItem, TextField } from "@mui/material";
import AddRoundedIcon from "@mui/icons-material/AddRounded";
import CloseRoundedIcon from "@mui/icons-material/CloseRounded";
import MoreHorizRoundedIcon from "@mui/icons-material/MoreHorizRounded";
import VisibilityRoundedIcon from "@mui/icons-material/VisibilityRounded";
import VolumeOffRoundedIcon from "@mui/icons-material/VolumeOffRounded";
import VolumeUpRoundedIcon from "@mui/icons-material/VolumeUpRounded";
import DeleteOutlineRoundedIcon from "@mui/icons-material/DeleteOutlineRounded";
import TuneRoundedIcon from "@mui/icons-material/TuneRounded";
import { api } from "../../services/api";
import { avatarTone, initials, sizeText, timeAgo } from "../../utils/companyFeed";
import { errorText, IMAGE_TYPES, mediaUrl, uploadMedia, VIDEO_TYPES, videoInfo } from "./media";
import PhotoEditor, { preparePhoto } from "./PhotoEditor";

type Person = { username: string; name: string; designation?: string | null; department?: string | null };
export type StoryItem = { id: number; mediaId: number; kind: "IMAGE" | "VIDEO"; hasPoster: boolean; durationSeconds?: number | null; caption?: string | null; createdAt: string; expiresAt: string; seen: boolean; viewCount?: number | null; canDelete: boolean };
export type StoryGroup = { author: Person; stories: StoryItem[]; allSeen: boolean; mine: boolean };
type Viewer = { person: Person; viewedAt: string };

const PHOTO_SECONDS = 5;

function Face({ p, size }: { p: { name?: string | null; username?: string | null }; size: number }) {
  return <Avatar sx={{ width: size, height: size, bgcolor: avatarTone(p.username || p.name), fontSize: size * 0.36 }}>{initials(p.name)}</Avatar>;
}

/** The circles at the top of the feed: your story first, then colleagues with stories you have not seen. */
export default function StoriesBar({ me, myName, maxVideoBytes, maxVideoSeconds, onToast, onOpenProfile, after }: {
  me: string; myName: string; maxVideoBytes: number; maxVideoSeconds: number; onToast: (s: string) => void; onOpenProfile: (u: string) => void; after?: React.ReactNode;
}) {
  const [groups, setGroups] = useState<StoryGroup[]>([]); const [open, setOpen] = useState<number | null>(null); const [adding, setAdding] = useState(false);
  const load = useCallback(() => api.get<StoryGroup[]>("/feed/stories").then(r => setGroups(Array.isArray(r.data) ? r.data : [])).catch(() => undefined), []);
  useEffect(() => { void load(); const t = window.setInterval(() => void load(), 120000); return () => window.clearInterval(t); }, [load]);
  const mine = groups.find(g => g.mine);
  const others = groups.filter(g => !g.mine);
  const markSeen = (id: number) => setGroups(gs => gs.map(g => { const stories = g.stories.map(s => s.id === id ? { ...s, seen: true } : s); return { ...g, stories, allSeen: stories.every(s => s.seen) }; }));
  const removed = (id: number) => setGroups(gs => gs.map(g => ({ ...g, stories: g.stories.filter(s => s.id !== id) })).filter(g => g.stories.length));
  return <div className="bt-feed-card bt-feed-storybar" aria-label="Stories">
    <div className="bt-feed-story-item">
      <span className="face-wrap">
        <button type="button" className={`ring${mine ? (mine.allSeen ? " seen" : "") : " none"}`} aria-label={mine ? "Open your story" : "Add to your story"}
          onClick={() => mine ? setOpen(groups.indexOf(mine)) : setAdding(true)}>
          <Face p={{ name: myName, username: me }} size={58} />
        </button>
        <button type="button" className="plus" aria-label="Add to your story" onClick={() => setAdding(true)}><AddRoundedIcon /></button>
      </span>
      <span className="name">Your story</span>
    </div>
    {others.map(g => <div key={g.author.username} className="bt-feed-story-item">
      <button type="button" className={`ring${g.allSeen ? " seen" : ""}`} aria-label={`Open ${g.author.name}'s story`} onClick={() => setOpen(groups.indexOf(g))}><Face p={g.author} size={58} /></button>
      <span className="name">{g.author.name.split(" ")[0]}</span>
    </div>)}
    {!others.length && !after && <p className="bt-feed-story-empty">Stories from colleagues appear here for 24 hours.</p>}
    {after && <><span className="bt-feed-story-divider" aria-hidden="true" />{after}</>}
    {open !== null && groups[open] && <StoryViewer groups={groups} start={open} me={me} onClose={() => { setOpen(null); void load(); }} onSeen={markSeen} onDeleted={id => { removed(id); onToast("Story deleted."); }} onOpenProfile={u => { setOpen(null); onOpenProfile(u); }} />}
    {adding && <StoryComposer maxVideoBytes={maxVideoBytes} maxVideoSeconds={maxVideoSeconds} onClose={() => setAdding(false)} onAdded={() => { setAdding(false); onToast("Added to your story for 24 hours."); void load(); }} />}
  </div>;
}

function StoryViewer({ groups, start, me, onClose, onSeen, onDeleted, onOpenProfile }: {
  groups: StoryGroup[]; start: number; me: string; onClose: () => void; onSeen: (id: number) => void; onDeleted: (id: number) => void; onOpenProfile: (u: string) => void;
}) {
  const [gi, setGi] = useState(start); const [si, setSi] = useState(() => Math.max(0, groups[start]?.stories.findIndex(s => !s.seen) ?? 0));
  const [url, setUrl] = useState(""); const [progress, setProgress] = useState(0); const [paused, setPaused] = useState(false); const [muted, setMuted] = useState(true);
  const [viewers, setViewers] = useState<Viewer[] | null>(null); const [menu, setMenu] = useState<HTMLElement | null>(null);
  const video = useRef<HTMLVideoElement>(null); const sent = useRef(new Set<number>());
  const g = groups[gi]; const s = g?.stories[si];
  const next = useCallback(() => {
    if (!g) return onClose();
    if (si < g.stories.length - 1) { setSi(si + 1); return; }
    if (gi < groups.length - 1) { const ng = groups[gi + 1]!; setGi(gi + 1); setSi(Math.max(0, ng.stories.findIndex(x => !x.seen))); return; }
    onClose();
  }, [g, gi, si, groups, onClose]);
  const prev = () => { if (si > 0) setSi(si - 1); else if (gi > 0) { setGi(gi - 1); setSi(groups[gi - 1]!.stories.length - 1); } };
  useEffect(() => {
    if (!s) return; let live = true; setUrl(""); setProgress(0); setViewers(null);
    mediaUrl(`/feed/media/${s.mediaId}`).then(u => live && setUrl(u)).catch(() => live && next());
    if (!g!.mine && !s.seen && !sent.current.has(s.id)) { sent.current.add(s.id); api.post(`/feed/stories/${s.id}/view`).then(() => onSeen(s.id)).catch(() => undefined); }
    return () => { live = false; };
  }, [s?.id]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    if (!s || !url || s.kind === "VIDEO" || paused || viewers) return;
    const began = Date.now() - progress * PHOTO_SECONDS * 1000;
    const t = window.setInterval(() => { const p = (Date.now() - began) / (PHOTO_SECONDS * 1000); if (p >= 1) { window.clearInterval(t); next(); } else setProgress(p); }, 50);
    return () => window.clearInterval(t);
  }, [s, url, paused, viewers, next]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { const v = video.current; if (!v) return; if (paused || viewers) v.pause(); else void v.play().catch(() => undefined); }, [paused, viewers, url]);
  useEffect(() => {
    const k = (e: KeyboardEvent) => { if (e.key === "ArrowRight") next(); if (e.key === "ArrowLeft") prev(); if (e.key === " ") { e.preventDefault(); setPaused(p => !p); } };
    window.addEventListener("keydown", k); return () => window.removeEventListener("keydown", k);
  });
  async function showViewers() { if (!s) return; try { const r = await api.get<Viewer[]>(`/feed/stories/${s.id}/viewers`); setViewers(Array.isArray(r.data) ? r.data : []); } catch { setViewers([]); } }
  async function remove() { setMenu(null); if (!s || !window.confirm("Delete this story?")) return; try { await api.delete(`/feed/stories/${s.id}`); onDeleted(s.id); if (g!.stories.length <= 1) onClose(); else if (si >= g!.stories.length - 1) setSi(si - 1); } catch (e) { window.alert(errorText(e, "Could not delete the story.")); } }
  if (!g || !s) return null;
  const hold = { onPointerDown: () => setPaused(true), onPointerUp: () => setPaused(false), onPointerLeave: () => setPaused(false) };
  return <Dialog open fullScreen onClose={onClose} PaperProps={{ className: "bt-feed-storyview" }}>
    <div className="bt-feed-story-frame">
      <div className="bars">{g.stories.map((x, i) => <span key={x.id}><i style={{ width: `${i < si ? 100 : i === si ? Math.round(progress * 100) : 0}%` }} /></span>)}</div>
      <header>
        <button type="button" className="who" onClick={() => onOpenProfile(g.author.username)}><Face p={g.author} size={34} /><strong>{g.mine ? "Your story" : g.author.name}</strong><span>{timeAgo(s.createdAt)}</span></button>
        {s.kind === "VIDEO" && <IconButton aria-label={muted ? "Turn sound on" : "Turn sound off"} onClick={() => setMuted(m => !m)}>{muted ? <VolumeOffRoundedIcon /> : <VolumeUpRoundedIcon />}</IconButton>}
        {s.canDelete && <IconButton aria-label="Story options" onClick={e => { setPaused(true); setMenu(e.currentTarget); }}><MoreHorizRoundedIcon /></IconButton>}
        <IconButton aria-label="Close" onClick={onClose}><CloseRoundedIcon /></IconButton>
        <Menu anchorEl={menu} open={!!menu} onClose={() => { setMenu(null); setPaused(false); }}><MenuItem onClick={() => void remove()} sx={{ color: "error.main" }}><DeleteOutlineRoundedIcon fontSize="small" />&nbsp;Delete story</MenuItem></Menu>
      </header>
      <div className="stage" {...hold}>
        {!url ? <CircularProgress sx={{ color: "#fff" }} /> : s.kind === "VIDEO"
          ? <video ref={video} src={url} autoPlay playsInline muted={muted} onTimeUpdate={e => { const v = e.currentTarget; if (v.duration) setProgress(v.currentTime / v.duration); }} onEnded={next} />
          : <img src={url} alt="" />}
        <button type="button" className="tap prev" aria-label="Previous story" onClick={prev} />
        <button type="button" className="tap next" aria-label="Next story" onClick={next} />
      </div>
      {s.caption && <p className="caption">{s.caption}</p>}
      {s.viewCount != null && <button type="button" className="seenby" onClick={() => void showViewers()}><VisibilityRoundedIcon fontSize="small" /> {s.viewCount} {s.viewCount === 1 ? "view" : "views"}</button>}
      {viewers && <div className="viewers" role="dialog" aria-label="Seen by">
        <div className="vh"><strong>Seen by {viewers.length}</strong><IconButton size="small" aria-label="Close" onClick={() => setViewers(null)}><CloseRoundedIcon fontSize="small" /></IconButton></div>
        {viewers.length === 0 ? <p>No one has seen this story yet.</p> : viewers.map(v => <div key={v.person.username} className="row"><Face p={v.person} size={30} /><span><strong>{v.person.name}</strong><em>{timeAgo(v.viewedAt)}</em></span></div>)}
      </div>}
    </div>
  </Dialog>;
}

function StoryComposer({ maxVideoBytes, maxVideoSeconds, onClose, onAdded }: { maxVideoBytes: number; maxVideoSeconds: number; onClose: () => void; onAdded: () => void }) {
  const input = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null); const [poster, setPoster] = useState<Blob | null>(null); const [preview, setPreview] = useState("");
  const [caption, setCaption] = useState(""); const [busy, setBusy] = useState(false); const [err, setErr] = useState(""); const [editing, setEditing] = useState(false); const [progress, setProgress] = useState(0);
  useEffect(() => { input.current?.click(); }, []);
  useEffect(() => () => { if (preview) URL.revokeObjectURL(preview); }, [preview]);
  async function pick(f?: File) {
    setErr(""); if (!f) return;
    if (IMAGE_TYPES.includes(f.type)) { const ready = await preparePhoto(f); setPoster(null); setFile(ready); setPreview(URL.createObjectURL(ready)); return; }
    if (!VIDEO_TYPES.includes(f.type)) { setErr("Choose a JPG, PNG or WebP photo, or an MP4 or MOV video."); return; }
    if (f.size > maxVideoBytes) { setErr(`This video is ${sizeText(f.size)}. Videos must be ${sizeText(maxVideoBytes)} or smaller.`); return; }
    const info = await videoInfo(f);
    if (!Number.isFinite(info.seconds)) { setErr("This video could not be read. Try an MP4 file."); return; }
    if (info.seconds > maxVideoSeconds + 0.5) { setErr(`Videos can be up to ${maxVideoSeconds / 60} minutes long.`); return; }
    setFile(f); setPoster(info.poster); setPreview(URL.createObjectURL(f));
  }
  async function share() {
    if (!file) return; setBusy(true); setErr("");
    try { const id = await uploadMedia(file, poster, l => setProgress(Math.round(l / file.size * 100))); await api.post("/feed/stories", { mediaId: id, caption: caption.trim() }); onAdded(); }
    catch (e) { setErr(errorText(e, "Your story could not be added. Please try again.")); } finally { setBusy(false); }
  }
  const isVideo = !!file && VIDEO_TYPES.includes(file.type);
  return <Dialog open onClose={onClose} fullWidth maxWidth="xs" PaperProps={{ className: "bt-feed-page bt-feed-in-dialog" }}>
    <DialogTitle>Add to your story</DialogTitle>
    <DialogContent>
      <input ref={input} type="file" hidden accept={[...IMAGE_TYPES, ...VIDEO_TYPES].join(",")} onChange={e => { void pick(e.target.files?.[0]); e.target.value = ""; }} />
      <p className="bt-feed-dialog-note">Everyone at BlueThink can see your story for 24 hours. You can see who viewed it.</p>
      {preview ? <div className="bt-feed-story-preview">{isVideo ? <video src={preview} muted autoPlay loop playsInline /> : <img src={preview} alt="" />}
        {!isVideo && <Button size="small" startIcon={<TuneRoundedIcon />} className="edit" onClick={() => setEditing(true)}>Edit</Button>}</div>
        : <Button variant="outlined" fullWidth onClick={() => input.current?.click()} sx={{ py: 4 }}>Choose a photo or video</Button>}
      {preview && <TextField fullWidth size="small" label="Caption (optional)" value={caption} onChange={e => setCaption(e.target.value)} inputProps={{ maxLength: 200 }} sx={{ mt: 2 }} />}
      {busy && <LinearProgress variant="determinate" value={progress} sx={{ mt: 1.5 }} />}
      {err && <Alert severity="warning" sx={{ mt: 1.5 }}>{err}</Alert>}
    </DialogContent>
    <DialogActions>{preview && <Button onClick={() => input.current?.click()} disabled={busy}>Change</Button>}<Button onClick={onClose}>Cancel</Button><Button variant="contained" disabled={!file || busy} onClick={() => void share()}>{busy ? "Sharing…" : "Share to story"}</Button></DialogActions>
    {editing && file && <PhotoEditor file={file} onCancel={() => setEditing(false)} onDone={f => { setEditing(false); setFile(f); setPreview(URL.createObjectURL(f)); }} />}
  </Dialog>;
}
