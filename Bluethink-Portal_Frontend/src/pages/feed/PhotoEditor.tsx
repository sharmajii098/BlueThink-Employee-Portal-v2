import { useEffect, useMemo, useRef, useState } from "react";
import { Button, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, Slider, Tooltip } from "@mui/material";
import RotateRightRoundedIcon from "@mui/icons-material/RotateRightRounded";
import { applyFilter, cropRect, fitInside, PHOTO_FILTERS, type PhotoFilter } from "../../utils/companyFeed";

/** Long edge of photos sent to the server. Sharp on any screen, small to upload. */
export const PHOTO_MAX_EDGE = 2048;
const SOURCE_MAX_EDGE = 3072;

type Source = HTMLCanvasElement;
async function decode(file: Blob): Promise<CanvasImageSource & { width: number; height: number }> {
  if (typeof createImageBitmap === "function") { try { return await createImageBitmap(file); } catch { /* fall back below */ } }
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file); const img = new Image();
    img.onload = () => { URL.revokeObjectURL(url); resolve(Object.assign(img, { width: img.naturalWidth, height: img.naturalHeight })); };
    img.onerror = () => { URL.revokeObjectURL(url); reject(new Error("unreadable")); };
    img.src = url;
  });
}
/** Draws the photo onto a canvas, at most SOURCE_MAX_EDGE wide, on white (for PNGs with see-through parts). */
async function sourceCanvas(file: Blob, quarterTurns = 0): Promise<Source> {
  const img = await decode(file); const { w, h } = fitInside(img.width, img.height, SOURCE_MAX_EDGE);
  const turn = ((quarterTurns % 4) + 4) % 4; const c = document.createElement("canvas");
  c.width = turn % 2 ? h : w; c.height = turn % 2 ? w : h;
  const ctx = c.getContext("2d")!; ctx.fillStyle = "#fff"; ctx.fillRect(0, 0, c.width, c.height);
  ctx.translate(c.width / 2, c.height / 2); ctx.rotate(turn * Math.PI / 2); ctx.drawImage(img, -w / 2, -h / 2, w, h);
  return c;
}
function render(src: Source, ratio: number | null, zoom: number, ox: number, oy: number, filter: PhotoFilter, maxEdge: number) {
  const r = cropRect(src.width, src.height, ratio, zoom, ox, oy); const out = fitInside(r.sw, r.sh, maxEdge);
  const c = document.createElement("canvas"); c.width = out.w; c.height = out.h; const ctx = c.getContext("2d")!;
  ctx.imageSmoothingQuality = "high"; ctx.drawImage(src, r.sx, r.sy, r.sw, r.sh, 0, 0, out.w, out.h);
  if (filter.key !== "normal") { const d = ctx.getImageData(0, 0, out.w, out.h); applyFilter(d.data, filter); ctx.putImageData(d, 0, 0); }
  return c;
}
const toJpeg = (c: HTMLCanvasElement, name: string) => new Promise<File>((resolve, reject) =>
  c.toBlob(b => b ? resolve(new File([b], name.replace(/\.[^.]+$/, "") + ".jpg", { type: "image/jpeg" })) : reject(new Error("encode")), "image/jpeg", 0.9));

/** Big phone photos are made smaller before upload (same look, much smaller file). Small photos are left as they are. */
export async function preparePhoto(file: File): Promise<File> {
  try {
    const img = await decode(file);
    if (file.size <= 3 * 1024 * 1024 && Math.max(img.width, img.height) <= SOURCE_MAX_EDGE) return file;
    const src = await sourceCanvas(file); return await toJpeg(render(src, null, 1, 0, 0, PHOTO_FILTERS[0]!, PHOTO_MAX_EDGE), file.name);
  } catch { return file; }
}

const SHAPES: { key: string; label: string; ratio: number | null }[] = [
  { key: "original", label: "Original", ratio: null }, { key: "square", label: "Square", ratio: 1 },
  { key: "portrait", label: "Portrait 4:5", ratio: 0.8 }, { key: "landscape", label: "Wide 16:9", ratio: 16 / 9 },
];

/** Crop, zoom, rotate and filter a photo before posting it. */
export default function PhotoEditor({ file, onCancel, onDone }: { file: File; onCancel: () => void; onDone: (f: File) => void }) {
  const [src, setSrc] = useState<Source | null>(null); const [turns, setTurns] = useState(0); const [failed, setFailed] = useState(false);
  const [shape, setShape] = useState(SHAPES[0]!); const [zoom, setZoom] = useState(1); const [off, setOff] = useState({ x: 0, y: 0 });
  const [filter, setFilter] = useState<PhotoFilter>(PHOTO_FILTERS[0]!); const [busy, setBusy] = useState(false);
  const preview = useRef<HTMLCanvasElement>(null); const drag = useRef<{ x: number; y: number; ox: number; oy: number } | null>(null);
  useEffect(() => { let live = true; setSrc(null); sourceCanvas(file, turns).then(c => live && setSrc(c)).catch(() => live && setFailed(true)); return () => { live = false; }; }, [file, turns]);
  useEffect(() => { setOff({ x: 0, y: 0 }); }, [shape, turns]);
  useEffect(() => {
    const el = preview.current; if (!src || !el) return;
    const c = render(src, shape.ratio, zoom, off.x, off.y, filter, 560); el.width = c.width; el.height = c.height; el.getContext("2d")!.drawImage(c, 0, 0);
  }, [src, shape, zoom, off, filter]);
  const thumbs = useMemo(() => src ? PHOTO_FILTERS.map(f => ({ f, url: render(src, 1, 1, 0, 0, f, 84).toDataURL("image/jpeg", 0.7) })) : [], [src]);
  const canMove = zoom > 1 || shape.ratio !== null;
  function move(e: React.PointerEvent) {
    const d = drag.current; const el = preview.current; if (!d || !el) return;
    const dx = (e.clientX - d.x) / el.clientWidth * 2, dy = (e.clientY - d.y) / el.clientHeight * 2;
    setOff({ x: Math.max(-1, Math.min(1, d.ox - dx)), y: Math.max(-1, Math.min(1, d.oy - dy)) });
  }
  async function done() {
    if (!src) return; setBusy(true);
    try { onDone(await toJpeg(render(src, shape.ratio, zoom, off.x, off.y, filter, PHOTO_MAX_EDGE), file.name)); } catch { setFailed(true); } finally { setBusy(false); }
  }
  return <Dialog open onClose={onCancel} fullWidth maxWidth="sm" PaperProps={{ className: "bt-feed-page bt-feed-in-dialog bt-feed-editor" }}>
    <DialogTitle>Edit photo</DialogTitle>
    <DialogContent>
      {failed ? <p className="bt-feed-muted">This photo could not be opened for editing. You can still post it as it is.</p> : <>
        <div className={`bt-feed-editor-stage${canMove ? " can-move" : ""}`}>
          {src ? <canvas ref={preview} aria-label="Photo preview" onPointerDown={e => { if (!canMove) return; (e.target as HTMLElement).setPointerCapture(e.pointerId); drag.current = { x: e.clientX, y: e.clientY, ox: off.x, oy: off.y }; }} onPointerMove={move} onPointerUp={() => { drag.current = null; }} /> : <span className="bt-feed-tile-wait" />}
        </div>
        {canMove && <p className="bt-feed-editor-hint">Drag the photo to choose what to keep.</p>}
        <div className="bt-feed-editor-row">
          <div className="bt-feed-chips" role="radiogroup" aria-label="Shape">{SHAPES.map(s => <button key={s.key} type="button" role="radio" aria-checked={shape.key === s.key} className={shape.key === s.key ? "is-on" : ""} onClick={() => setShape(s)}>{s.label}</button>)}</div>
          <Tooltip title="Rotate"><IconButton aria-label="Rotate" onClick={() => setTurns(t => t + 1)}><RotateRightRoundedIcon /></IconButton></Tooltip>
        </div>
        <div className="bt-feed-editor-zoom"><span>Zoom</span><Slider size="small" min={1} max={3} step={0.05} value={zoom} onChange={(_, v) => setZoom(v as number)} aria-label="Zoom" /></div>
        <div className="bt-feed-filters" role="radiogroup" aria-label="Filter">{thumbs.map(({ f, url }) => <button key={f.key} type="button" role="radio" aria-checked={filter.key === f.key} className={filter.key === f.key ? "is-on" : ""} onClick={() => setFilter(f)}><img src={url} alt="" /><span>{f.label}</span></button>)}</div>
      </>}
    </DialogContent>
    <DialogActions><Button onClick={onCancel}>Cancel</Button><Button variant="contained" disabled={busy || !src || failed} onClick={() => void done()}>{busy ? "Saving…" : "Done"}</Button></DialogActions>
  </Dialog>;
}
