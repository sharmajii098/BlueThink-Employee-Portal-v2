import { useEffect, useRef, useState } from "react";
import { api } from "../../services/api";

/* Feed files need the sign-in token, so they are fetched as blobs and cached for the page. */
const mediaCache = new Map<string, Promise<string>>();
export function mediaUrl(path: string) {
  let p = mediaCache.get(path);
  if (!p) { p = api.get(path, { responseType: "blob" }).then(r => URL.createObjectURL(r.data as Blob)); p.catch(() => mediaCache.delete(path)); mediaCache.set(path, p); }
  return p;
}
/** Loads the file when its element comes near the screen. */
export function useMedia(path: string | null, eager = false) {
  const [url, setUrl] = useState(""); const ref = useRef<HTMLDivElement | null>(null);
  useEffect(() => {
    if (!path) { setUrl(""); return; } let live = true; const el = ref.current;
    const load = () => mediaUrl(path).then(u => { if (live) setUrl(u); }).catch(() => undefined);
    if (eager || !el || typeof IntersectionObserver === "undefined") { void load(); return () => { live = false; }; }
    const io = new IntersectionObserver(es => { if (es.some(e => e.isIntersecting)) { io.disconnect(); void load(); } }, { rootMargin: "400px" });
    io.observe(el); return () => { live = false; io.disconnect(); };
  }, [path, eager]);
  return { url, ref };
}

/** Reads a video's length and makes a still picture from it, in the browser. */
export async function videoInfo(file: File): Promise<{ seconds: number; poster: Blob | null }> {
  return new Promise(resolve => {
    const url = URL.createObjectURL(file); const v = document.createElement("video"); v.preload = "metadata"; v.muted = true; v.playsInline = true; v.src = url;
    const done = (seconds: number, poster: Blob | null) => { URL.revokeObjectURL(url); resolve({ seconds, poster }); };
    v.onerror = () => done(NaN, null);
    v.onloadedmetadata = () => { const s = v.duration; v.currentTime = Math.min(1, s / 2 || 0); v.onseeked = () => { try { const c = document.createElement("canvas"); const w = Math.min(960, v.videoWidth || 960); c.width = w; c.height = Math.round(w * ((v.videoHeight || 540) / (v.videoWidth || 960))); c.getContext("2d")?.drawImage(v, 0, 0, c.width, c.height); c.toBlob(b => done(s, b), "image/jpeg", 0.82); } catch { done(s, null); } }; };
  });
}

/** Sends one photo or video to the server and returns its id. */
export async function uploadMedia(file: File, poster: Blob | null | undefined, onProgress?: (loaded: number) => void) {
  const form = new FormData(); form.append("file", file); if (poster) form.append("poster", poster, "poster.jpg");
  const r = await api.post<{ id: number }>("/feed/media", form, { headers: { "Content-Type": "multipart/form-data" }, timeout: 180000, onUploadProgress: ev => onProgress?.(ev.loaded || 0) });
  return r.data.id;
}

export const errorText = (e: any, fallback: string) => typeof e?.response?.data?.message === "string" ? e.response.data.message : fallback;
export const IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp"];
export const VIDEO_TYPES = ["video/mp4", "video/quicktime"];
export const clock = (s?: number | null) => `${Math.floor((s || 0) / 60)}:${String(Math.round((s || 0) % 60)).padStart(2, "0")}`;
