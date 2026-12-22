import { useEffect, useRef, useState } from "react";
import { Alert, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, LinearProgress, Stack, Typography } from "@mui/material";
import { api } from "../services/api";
import { readPunchLocation } from "../utils/punchLocation";

type Action = "PUNCH_IN" | "PUNCH_OUT";
type Turn = "LEFT" | "RIGHT";
type Result = { passed: boolean; reason: string; message: string; turn: Turn; match?: number | null; lowestMatch?: number | null; turnSeen?: number | null; antiSpoof?: number | null };

type Props = {
  open: boolean;
  /** Punch in or out. Leave out for practice: nothing is recorded. */
  action?: Action;
  workMode?: string;
  /** Send the device location with a punch-in (Work From Office when the location check is on). */
  locate?: boolean;
  onClose: () => void;
  onDone?: () => void;
};

const wait = (ms: number) => new Promise(resolve => window.setTimeout(resolve, ms));
const score = (value?: number | null) => typeof value === "number" ? value.toFixed(2) : "-";
const arrow = (turn: Turn) => turn === "LEFT" ? "\u2190" : "\u2192";

/** Camera check with a head turn chosen by the server. The preview is mirrored, so "your left" is on the left of the screen. */
export default function FacePunchDialog({ open, action, workMode, locate, onClose, onDone }: Props) {
  const practice = !action;
  const video = useRef<HTMLVideoElement>(null);
  const stream = useRef<MediaStream | null>(null);
  const [ready, setReady] = useState(false);
  const [busy, setBusy] = useState(false);
  const [step, setStep] = useState("");
  const [progress, setProgress] = useState(0);
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState("");

  const stop = () => { stream.current?.getTracks().forEach(track => track.stop()); stream.current = null; setReady(false); };

  useEffect(() => {
    if (!open) return;
    let active = true;
    setResult(null); setError(""); setStep(""); setProgress(0);
    (async () => {
      try {
        if (!navigator.mediaDevices?.getUserMedia) throw new Error("The camera needs a secure (HTTPS) address and a supported browser.");
        const media = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "user", width: { ideal: 640 }, height: { ideal: 480 } }, audio: false });
        if (!active) { media.getTracks().forEach(track => track.stop()); return; }
        stream.current = media;
        if (video.current) { video.current.srcObject = media; await video.current.play(); }
        setReady(true);
      } catch (e: any) {
        setError(e?.name === "NotAllowedError" ? "Camera permission was refused. Allow the camera for this site, then try again." : e?.message || "The camera could not be started.");
      }
    })();
    return () => { active = false; stop(); };
  }, [open]);

  const photo = () => new Promise<Blob>((resolve, reject) => {
    const source = video.current;
    if (!source?.videoWidth) { reject(new Error("Camera is not ready")); return; }
    const canvas = document.createElement("canvas");
    canvas.width = source.videoWidth; canvas.height = source.videoHeight;
    canvas.getContext("2d")!.drawImage(source, 0, 0);
    canvas.toBlob(blob => blob ? resolve(blob) : reject(new Error("Photo failed")), "image/jpeg", 0.9);
  });

  /** 2 photos looking straight, 3 while turning, 2 back in the centre: about 3.5 seconds. */
  const capture = async (turn: Turn, form: FormData) => {
    const plan: [string, number][] = [["Look straight at the camera", 2], [`Slowly turn your head to your ${turn.toLowerCase()} ${arrow(turn)}`, 3], ["Back to the centre", 2]];
    let taken = 0;
    for (const [text, count] of plan) {
      setStep(text);
      await wait(text.startsWith("Look") ? 300 : 700);
      for (let i = 0; i < count; i++) {
        form.append("photo", await photo(), `face-${taken + 1}.jpg`);
        taken++; setProgress(Math.round(taken / 7 * 100));
        await wait(400);
      }
    }
    setStep("Checking...");
  };

  const start = async () => {
    setBusy(true); setResult(null); setError(""); setProgress(0);
    try {
      const form = new FormData();
      if (practice) {
        const turn: Turn = Math.random() < 0.5 ? "LEFT" : "RIGHT";
        await capture(turn, form);
        form.append("turn", turn);
        const { data } = await api.post<Result>("/face-attendance/practice", form, { headers: { "Content-Type": "multipart/form-data" } });
        setResult(data);
      } else {
        let where: { latitude: number; longitude: number; accuracy: number } | null = null;
        if (locate && action === "PUNCH_IN") { setStep("Checking your location..."); where = await readPunchLocation(); }
        const { data: challenge } = await api.post<{ token: string; turn: Turn }>("/face-attendance/punch-challenge", { action });
        await capture(challenge.turn, form);
        form.append("action", action!); form.append("token", challenge.token);
        if (workMode) form.append("workMode", workMode);
        if (where) { form.append("latitude", String(where.latitude)); form.append("longitude", String(where.longitude)); form.append("accuracy", String(where.accuracy)); }
        const { data } = await api.post<Result>("/face-attendance/punch", form, { headers: { "Content-Type": "multipart/form-data" } });
        setResult(data);
        if (data.passed) { stop(); onDone?.(); }
      }
    } catch (e: any) {
      const data = e?.response?.data;
      if (data && typeof data.passed === "boolean") setResult(data);
      else setError(data?.message || e?.message || "The face check could not be completed.");
    } finally { setBusy(false); setStep(""); }
  };

  const title = practice ? "Practice face punch" : action === "PUNCH_IN" ? "Punch In with face" : "Punch Out with face";
  return <Dialog open={open} onClose={busy ? undefined : () => { stop(); onClose(); }} maxWidth="sm" fullWidth>
    <DialogTitle>{title}</DialogTitle>
    <DialogContent>
      <Stack spacing={2}>
        <Typography color="text.secondary">{practice ? "This runs the same checks as a real punch but records nothing. It shows the scores." : "Look at the camera, then turn your head the way the screen tells you. Photos are checked and then discarded."}</Typography>
        {error && <Alert severity="error">{error}</Alert>}
        <Box sx={{ position: "relative" }}>
          <Box component="video" ref={video} muted playsInline aria-label="Camera preview" sx={{ width: "100%", borderRadius: 2, transform: "scaleX(-1)", background: "#111", minHeight: 240 }} />
          {step && <Typography sx={{ position: "absolute", left: 0, right: 0, bottom: 12, textAlign: "center", color: "#fff", fontWeight: 800, fontSize: 20, textShadow: "0 1px 4px #000" }}>{step}</Typography>}
        </Box>
        {busy && <LinearProgress variant="determinate" value={progress} />}
        {result && <Alert severity={result.passed ? "success" : "warning"}>
          <strong>{result.passed ? (practice ? "Check passed." : "Done. Your attendance is recorded.") : result.message}</strong>
          <div>Match {score(result.match)} | lowest {score(result.lowestMatch)} | turn {score(result.turnSeen)} ({result.turn?.toLowerCase()}) | real-face {score(result.antiSpoof)}</div>
        </Alert>}
        {!practice && <Typography variant="caption" color="text.secondary">Camera not working? Close this and request an attendance correction instead.</Typography>}
      </Stack>
    </DialogContent>
    <DialogActions>
      <Button disabled={busy} onClick={() => { stop(); onClose(); }}>{result?.passed && !practice ? "Close" : "Cancel"}</Button>
      {!(result?.passed && !practice) && <Button variant="contained" disabled={!ready || busy} onClick={() => void start()}>{busy ? "Checking..." : result ? "Try again" : "Start"}</Button>}
    </DialogActions>
  </Dialog>;
}
