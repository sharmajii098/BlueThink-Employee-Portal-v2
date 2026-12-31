import { useState } from "react";
import { Box, Button, Chip, Stack, TextField, Tooltip, Typography } from "@mui/material";
import { DescriptionRounded, DownloadRounded, StopCircleRounded, VolumeUpRounded, ThumbDownAltOutlined, ThumbDownAltRounded, ThumbUpAltOutlined, ThumbUpAltRounded } from "@mui/icons-material";
import { api } from "../services/api";
import "../styles/ai-answers.css";
import { ACTION_TITLES, FIELD_LABELS, VALUE_LABELS, orderedFields, speechText, allowedDownload, boldParts, textBlocks, type AiActionCard, type AiDownload } from "../utils/aiStream";
import type { AiMessage } from "../contexts/AiChatContext";

/** Answer text with **bold** and simple lists; everything is shown as text, never as HTML. */
export function AiText({ text }: { text: string }) {
  const line = (value: string, key: number) => <span key={key}>{boldParts(value).map((part, i) => part.bold ? <strong key={i}>{part.text}</strong> : <span key={i}>{part.text}</span>)}</span>;
  return <div className="bt-ai-text">
    {textBlocks(text).map((block, b) => block.kind === "table"
      ? <div key={b} className="bt-ai-table-wrap"><table className="bt-ai-table">
          <thead><tr>{block.rows![0].map((c, i) => <th key={i}>{line(c, i)}</th>)}</tr></thead>
          <tbody>{block.rows!.slice(1).map((r, ri) => <tr key={ri}>{r.map((c, i) => <td key={i}>{line(c, i)}</td>)}</tr>)}</tbody>
        </table></div>
      : block.kind === "p"
      ? <p key={b}>{block.lines.map((value, i) => <span key={i}>{i > 0 && <br />}{line(value, i)}</span>)}</p>
      : block.kind === "ul"
        ? <ul key={b}>{block.lines.map((value, i) => <li key={i}>{line(value, i)}</li>)}</ul>
        : <ol key={b}>{block.lines.map((value, i) => <li key={i}>{line(value, i)}</li>)}</ol>)}
  </div>;
}

type Props = { message: AiMessage; onUpdate: (change: Partial<AiMessage>) => void };

/** Sources, confirm cards, report buttons and the rating thumbs under one AI answer. */
export function AiAnswerExtras({ message, onUpdate }: Props) {
  if (message.role !== "assistant") return null;
  return <Stack spacing={1} sx={{ mt: 1 }} className="bt-ai-extras">
    {!!message.actions?.length && message.actions.map(card => <ActionCard key={card.token} card={card}
      onChange={next => onUpdate({ actions: message.actions!.map(c => c.token === card.token ? next : c) })} />)}
    {!!message.downloads?.length && <Stack direction="row" flexWrap="wrap" gap={1}>
      {message.downloads.map(d => <DownloadButton key={d.label} download={d} />)}
    </Stack>}
    {!!message.sources?.length && <Stack direction="row" flexWrap="wrap" gap={0.75} alignItems="center" aria-label="Sources">
      <Typography variant="caption" color="text.secondary">Sources:</Typography>
      {message.sources.map(s => <Chip key={s.title + s.detail} size="small" variant="outlined" icon={<DescriptionRounded />}
        label={s.detail ? `${s.title} · ${s.detail}` : s.title} sx={{ maxWidth: 320 }} />)}
    </Stack>}
    {!message.streaming && message.text.trim() && <Stack direction="row" alignItems="center" spacing={1} flexWrap="wrap">
      <ReadAloud text={message.text} />
      {message.entryId && <Rating message={message} onUpdate={onUpdate} />}
    </Stack>}
  </Stack>;
}

function ActionCard({ card, onChange }: { card: AiActionCard; onChange: (card: AiActionCard) => void }) {
  const state = card.state ?? "open";
  const expired = state === "open" && new Date(card.expiresAt).getTime() < Date.now();
  async function confirm() {
    onChange({ ...card, state: "busy" });
    try {
      const result = await api.post("/ai/actions/confirm", { token: card.token, confirmed: true });
      const ref = result.data?.reference ? ` Reference: ${result.data.reference}.` : "";
      onChange({ ...card, state: "done", result: `${result.data?.message || "Submitted."}${ref}` });
    } catch (failure: unknown) {
      const problem = failure as { response?: { status?: number; data?: { message?: string; error?: string } } };
      const reason = problem.response?.data?.message || problem.response?.data?.error;
      onChange({ ...card, state: "failed", result: problem.response?.status === 409
        ? "This preview expired or was already used. Ask again to prepare a new one."
        : reason ? `Not submitted: ${reason}` : "Not submitted. Please try again or use the Actions panel." });
    }
  }
  async function cancel() {
    onChange({ ...card, state: "cancelled", result: "Cancelled. Nothing was submitted." });
    try { await api.post("/ai/actions/cancel", { token: card.token }); } catch { /* an unused preview expires by itself */ }
  }
  return <Box className={`bt-ai-action-card ${state}`} sx={{ border: "1px solid", borderColor: state === "done" ? "success.main" : "divider", borderRadius: 2, p: 1.5, bgcolor: "background.paper" }}>
    <Typography variant="subtitle2" fontWeight={800}>{ACTION_TITLES[card.type] || "Request"} · {state === "done" ? "done" : state === "cancelled" ? "cancelled" : "check and confirm"}</Typography>
    <Box component="dl" sx={{ m: 0, mt: .75, display: "grid", gridTemplateColumns: "max-content 1fr", columnGap: 1.5, rowGap: .25, fontSize: 13 }}>
      {orderedFields(card.fields).map(([k, v]) => <FieldRow key={k} name={FIELD_LABELS[k] || k} value={VALUE_LABELS[v] || v} />)}
    </Box>
    {state === "open" && !expired && <Stack direction="row" spacing={1} sx={{ mt: 1.25 }}>
      <Button size="small" variant="contained" onClick={() => void confirm()}>Confirm</Button>
      <Button size="small" color="inherit" onClick={() => void cancel()}>Cancel</Button>
      <Typography variant="caption" color="text.secondary" sx={{ alignSelf: "center" }}>Nothing is submitted until you press Confirm.</Typography>
    </Stack>}
    {expired && <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>This preview expired. Ask again to prepare a new one.</Typography>}
    {state === "busy" && <Typography variant="caption" display="block" sx={{ mt: 1 }}>Submitting…</Typography>}
    {card.result && <Typography variant="body2" sx={{ mt: 1 }} color={state === "done" ? "success.main" : state === "failed" ? "error" : "text.secondary"}>{card.result}</Typography>}
  </Box>;
}

function FieldRow({ name, value }: { name: string; value: string }) {
  return <>
    <Box component="dt" sx={{ color: "text.secondary" }}>{name}</Box>
    <Box component="dd" sx={{ m: 0, whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>{value}</Box>
  </>;
}

function DownloadButton({ download }: { download: AiDownload }) {
  const [state, setState] = useState<"idle" | "busy" | "failed">("idle");
  if (!allowedDownload(download.path)) return null;
  async function fetchFile() {
    setState("busy");
    try {
      const params: Record<string, string> = {};
      for (const key of ["from", "to", "scope"] as const) if (download[key]) params[key] = download[key]!;
      const result = await api.get(download.path, { params, responseType: "blob", timeout: 120000 });
      const url = URL.createObjectURL(new Blob([result.data]));
      const link = document.createElement("a");
      link.href = url; link.download = download.filename.replace(/[^\w.-]+/g, "-");
      document.body.appendChild(link); link.click(); link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
      setState("idle");
    } catch { setState("failed"); }
  }
  return <Tooltip title={state === "failed" ? "Download failed or not allowed for your role" : "Download"}>
    <Button size="small" variant="outlined" startIcon={<DownloadRounded />} disabled={state === "busy"} color={state === "failed" ? "error" : "primary"}
      onClick={() => void fetchFile()}>{state === "busy" ? "Preparing…" : download.label}</Button>
  </Tooltip>;
}

function Rating({ message, onUpdate }: Props) {
  const [note, setNote] = useState("");
  const [asking, setAsking] = useState(false);
  const [saving, setSaving] = useState(false);
  async function rate(rating: 1 | -1, comment?: string) {
    setSaving(true);
    try {
      await api.post("/ai/feedback", { entryId: message.entryId, rating, comment: comment || undefined });
      onUpdate({ rating });
      setAsking(rating === -1 && comment === undefined);
    } catch { /* rating is optional; leave it unrated */ }
    finally { setSaving(false); }
  }
  return <Stack spacing={.5}>
    <Stack direction="row" alignItems="center" spacing={.5}>
      <Typography variant="caption" color="text.secondary">Was this helpful?</Typography>
      <Button size="small" color={message.rating === 1 ? "success" : "inherit"} disabled={saving} aria-label="Helpful" aria-pressed={message.rating === 1}
        onClick={() => void rate(1)} sx={{ minWidth: 0 }}>{message.rating === 1 ? <ThumbUpAltRounded fontSize="small" /> : <ThumbUpAltOutlined fontSize="small" />}</Button>
      <Button size="small" color={message.rating === -1 ? "error" : "inherit"} disabled={saving} aria-label="Not helpful" aria-pressed={message.rating === -1}
        onClick={() => void rate(-1)} sx={{ minWidth: 0 }}>{message.rating === -1 ? <ThumbDownAltRounded fontSize="small" /> : <ThumbDownAltOutlined fontSize="small" />}</Button>
    </Stack>
    {asking && <Stack direction="row" spacing={1} alignItems="center">
      <TextField size="small" value={note} onChange={e => setNote(e.target.value)} placeholder="What was wrong? (optional)" inputProps={{ maxLength: 500 }} sx={{ flex: 1 }} />
      <Button size="small" disabled={saving || !note.trim()} onClick={() => void rate(-1, note.trim())}>Send</Button>
      <Button size="small" color="inherit" onClick={() => setAsking(false)}>Skip</Button>
    </Stack>}
  </Stack>;
}

/** Reads the answer aloud with the browser's own voice; nothing is sent anywhere. */
function ReadAloud({ text }: { text: string }) {
  const [speaking, setSpeaking] = useState(false);
  if (typeof window === "undefined" || !("speechSynthesis" in window)) return null;
  function toggle() {
    const synth = window.speechSynthesis;
    if (speaking) { synth.cancel(); setSpeaking(false); return; }
    synth.cancel();
    const { text: words, lang } = speechText(text);
    const utterance = new SpeechSynthesisUtterance(words);
    utterance.lang = lang;
    const voice = synth.getVoices().find(v => v.lang === lang && v.localService) || synth.getVoices().find(v => v.lang.startsWith(lang.slice(0, 2)));
    if (voice) utterance.voice = voice;
    utterance.rate = 1;
    utterance.onend = () => setSpeaking(false);
    utterance.onerror = () => setSpeaking(false);
    setSpeaking(true);
    synth.speak(utterance);
  }
  return <Tooltip title={speaking ? "Stop reading" : "Read aloud"}>
    <Button size="small" color="inherit" aria-label={speaking ? "Stop reading aloud" : "Read answer aloud"} onClick={toggle} sx={{ minWidth: 0 }}>
      {speaking ? <StopCircleRounded fontSize="small" /> : <VolumeUpRounded fontSize="small" />}
    </Button>
  </Tooltip>;
}
