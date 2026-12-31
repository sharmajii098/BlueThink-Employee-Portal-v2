import { useEffect, useRef, useState } from "react";
import { Chip, CircularProgress, IconButton, Stack, Tooltip, Typography } from "@mui/material";
import { AttachFileRounded, ImageRounded, InsertDriveFileRounded, MicRounded, StopRounded } from "@mui/icons-material";
import { api } from "../services/api";
import { useAiChat } from "../contexts/AiChatContext";
import { ATTACH_ACCEPT } from "../utils/aiStream";

const MAX_SECONDS = 120;

/** Paper-clip and microphone buttons beside the question box. */
export function AiComposerButtons({ disabled }: { disabled?: boolean }) {
  const { attachFile, attachBusy, setPrompt, setError } = useAiChat();
  const picker = useRef<HTMLInputElement>(null);
  const recorder = useRef<MediaRecorder | null>(null);
  const chunks = useRef<Blob[]>([]);
  const timer = useRef<number | null>(null);
  const [seconds, setSeconds] = useState(0);
  const [state, setState] = useState<"idle" | "recording" | "working">("idle");
  // Which language you speak; telling the speech service gives much better Hindi than letting it guess.
  const [lang, setLang] = useState<"hi" | "en">(() => { try { return localStorage.getItem("bt-ai-voice-lang") === "en" ? "en" : "hi"; } catch { return "hi"; } });
  function switchLang() { const next = lang === "hi" ? "en" : "hi"; setLang(next); try { localStorage.setItem("bt-ai-voice-lang", next); } catch { /* remembered for this visit only */ } }

  useEffect(() => () => { stopTimer(); recorder.current?.stream.getTracks().forEach(t => t.stop()); }, []);
  function stopTimer() { if (timer.current !== null) { window.clearInterval(timer.current); timer.current = null; } }

  async function startRecording() {
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
      setError("Voice input needs a secure (https) connection or localhost, and a browser with microphone support.");
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const type = ["audio/webm;codecs=opus", "audio/webm", "audio/mp4", "audio/ogg"].find(t => MediaRecorder.isTypeSupported(t)) || "";
      const media = new MediaRecorder(stream, type ? { mimeType: type } : undefined);
      chunks.current = [];
      media.ondataavailable = e => { if (e.data.size) chunks.current.push(e.data); };
      media.onstop = () => { stream.getTracks().forEach(t => t.stop()); void sendRecording(media.mimeType || type || "audio/webm"); };
      recorder.current = media;
      media.start(1000);
      setSeconds(0); setState("recording"); setError("");
      const started = Date.now();
      timer.current = window.setInterval(() => {
        const s = Math.floor((Date.now() - started) / 1000);
        setSeconds(s);
        if (s >= MAX_SECONDS) stopRecording();
      }, 250);
    } catch {
      setError("The microphone could not be used. Allow microphone access for this site and try again.");
    }
  }

  function stopRecording() {
    stopTimer();
    if (recorder.current && recorder.current.state !== "inactive") { setState("working"); recorder.current.stop(); }
  }

  async function sendRecording(mime: string) {
    const blob = new Blob(chunks.current, { type: mime.split(";")[0] });
    chunks.current = [];
    if (blob.size < 1200) { setState("idle"); setError("Nothing was heard. Hold the button a little longer and speak clearly."); return; }
    const ext = mime.includes("mp4") ? "m4a" : mime.includes("ogg") ? "ogg" : "webm";
    const form = new FormData();
    form.append("audio", blob, `speech.${ext}`);
    try {
      const result = await api.post(`/ai/transcribe?language=${lang}`, form, { headers: { "Content-Type": "multipart/form-data" }, timeout: 60000 });
      const text = String(result.data?.text || "").trim();
      if (!text) setError("Nothing was heard. Please try again.");
      else setPrompt(current => (current.trim() ? current.trimEnd() + " " : "") + text);
    } catch (failure: unknown) {
      const problem = failure as { response?: { data?: { message?: string } } };
      setError(problem.response?.data?.message || "Voice could not be turned into text right now. Please type your question.");
    } finally { setState("idle"); }
  }

  return <Stack direction="row" alignItems="center" sx={{ flexShrink: 0, alignSelf: "flex-start" }}>
    <input ref={picker} type="file" hidden accept={ATTACH_ACCEPT}
      onChange={e => { const f = e.target.files?.[0]; e.target.value = ""; if (f) void attachFile(f); }} />
    <Tooltip title="Attach a file or photo (PDF, Word, Excel, CSV, text, JPG, PNG)">
      <span><IconButton aria-label="Attach a file" disabled={disabled || attachBusy || state !== "idle"} onClick={() => picker.current?.click()}>
        {attachBusy ? <CircularProgress size={20} /> : <AttachFileRounded />}
      </IconButton></span>
    </Tooltip>
    {state === "recording"
      ? <Tooltip title="Stop and turn into text"><IconButton color="error" aria-label="Stop recording" onClick={stopRecording} className="bt-ai-mic-live">
          <StopRounded />
        </IconButton></Tooltip>
      : <Tooltip title="Speak your question (Hindi or English)"><span>
          <IconButton aria-label="Speak your question" disabled={disabled || state === "working"} onClick={() => void startRecording()}>
            {state === "working" ? <CircularProgress size={20} /> : <MicRounded />}
          </IconButton></span></Tooltip>}
    {state !== "recording" && <Tooltip title={lang === "hi" ? "You speak Hindi (or Hinglish). Click for English." : "You speak English. Click for Hindi."}>
      <Chip size="small" variant="outlined" label={lang === "hi" ? "हिं" : "EN"} onClick={switchLang} aria-label="Voice language" sx={{ ml: -.5, height: 22, fontSize: 11 }} />
    </Tooltip>}
    {state === "recording" && <Typography variant="caption" color="error" sx={{ minWidth: 38 }} aria-live="polite">
      {Math.floor(seconds / 60)}:{String(seconds % 60).padStart(2, "0")}
    </Typography>}
  </Stack>;
}

/** The files attached for the next questions, each with a remove button. */
export function AiAttachmentChips() {
  const { attachments, removeAttachment, busy } = useAiChat();
  if (!attachments.length) return null;
  return <Stack direction="row" flexWrap="wrap" gap={0.75} sx={{ mb: 1 }} aria-label="Attached files">
    {attachments.map(a => <Tooltip key={a.id} title={a.note || (a.kind === "image" ? "Photo" : `${a.characters.toLocaleString()} characters of text`)}>
      <Chip size="small" icon={a.kind === "image" ? <ImageRounded /> : <InsertDriveFileRounded />} label={a.name}
        onDelete={busy ? undefined : () => removeAttachment(a.id)} sx={{ maxWidth: 260 }} />
    </Tooltip>)}
    <Typography variant="caption" color="text.secondary" sx={{ alignSelf: "center" }}>Your next questions will use these files.</Typography>
  </Stack>;
}
