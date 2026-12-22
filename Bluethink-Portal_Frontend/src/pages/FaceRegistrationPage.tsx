import { useEffect, useRef, useState } from "react";
import { Alert, Box, Button, Card, CardContent, Checkbox, CircularProgress, FormControlLabel, Stack, Typography } from "@mui/material";
import { api } from "../services/api";
import FacePunchDialog from "../components/FacePunchDialog";

type Status = { available: boolean; registered: boolean; policyVersion: string };
const PHOTOS = 3;
const errorMessage = (error: any, fallback: string) => error?.response?.data?.message || fallback;

function cameraMessage(error: any) {
  if (error?.name === "NotAllowedError") return "Camera permission was refused. Allow the camera for this site, then try again.";
  if (error?.name === "NotFoundError") return "No camera was found on this device.";
  if (error?.name === "NotReadableError") return "The camera is being used by another app. Close that app and try again.";
  return "The camera could not be started.";
}

export default function FaceRegistrationPage() {
  const [status, setStatus] = useState<Status | null>(null);
  const [agreed, setAgreed] = useState(false);
  const [cameraOn, setCameraOn] = useState(false);
  const [practiceOpen, setPracticeOpen] = useState(false);
  const [approval, setApproval] = useState<{ approved: boolean; enabled: boolean } | null>(null);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ type: "success" | "error" | "info"; text: string } | null>(null);
  const video = useRef<HTMLVideoElement>(null);
  const stream = useRef<MediaStream | null>(null);
  const mounted = useRef(true);

  const stopCamera = () => {
    stream.current?.getTracks().forEach(track => track.stop());
    stream.current = null;
    if (mounted.current) setCameraOn(false);
  };

  const load = async () => {
    try {
      const response = await api.get<Status>("/face-attendance/status");
      if (mounted.current) setStatus(response.data);
      api.get("/face-attendance/punch-status").then(({ data }) => { if (mounted.current) setApproval({ approved: data?.approved === true, enabled: data?.enabled === true }); }).catch(() => undefined);
    } catch (error) {
      if (mounted.current) setNotice({ type: "error", text: errorMessage(error, "Face registration status could not be loaded.") });
    }
  };

  useEffect(() => {
    mounted.current = true;
    void load();
    return () => { mounted.current = false; stopCamera(); };
  }, []);

  const startCamera = async () => {
    setNotice(null);
    if (!navigator.mediaDevices?.getUserMedia) {
      setNotice({ type: "error", text: "The camera needs a secure (HTTPS) address and a supported browser." });
      return;
    }
    try {
      const media = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "user", width: { ideal: 640 }, height: { ideal: 480 } }, audio: false });
      if (!mounted.current) { media.getTracks().forEach(track => track.stop()); return; }
      stream.current = media;
      if (video.current) { video.current.srcObject = media; await video.current.play(); }
      setCameraOn(true);
    } catch (error) {
      stopCamera();
      setNotice({ type: "error", text: cameraMessage(error) });
    }
  };

  const takePhoto = () => new Promise<Blob>((resolve, reject) => {
    const source = video.current;
    if (!source?.videoWidth) { reject(new Error("Camera is not ready")); return; }
    const canvas = document.createElement("canvas");
    canvas.width = source.videoWidth; canvas.height = source.videoHeight;
    canvas.getContext("2d")!.drawImage(source, 0, 0);
    canvas.toBlob(blob => blob ? resolve(blob) : reject(new Error("Photo failed")), "image/jpeg", 0.9);
  });

  const run = async (work: () => Promise<void>, fallback: string) => {
    setBusy(true); setNotice(null);
    try { await work(); }
    catch (error) { if (mounted.current) setNotice({ type: "error", text: errorMessage(error, fallback) }); }
    finally { if (mounted.current) setBusy(false); }
  };

  const register = () => run(async () => {
    const form = new FormData();
    for (let i = 0; i < PHOTOS; i++) {
      form.append("photos", await takePhoto(), `photo-${i + 1}.jpg`);
      if (i < PHOTOS - 1) await new Promise(resolve => window.setTimeout(resolve, 700));
    }
    form.append("agreed", String(agreed));
    form.append("policyVersion", status!.policyVersion);
    await api.post("/face-attendance/registration", form, { headers: { "Content-Type": "multipart/form-data" } });
    stopCamera(); setAgreed(false); await load();
    setNotice({ type: "success", text: "Your face is registered. The photos were not kept." });
  }, "Your face could not be registered.");

  const test = () => run(async () => {
    const form = new FormData();
    for (let i = 0; i < PHOTOS; i++) {
      form.append("photo", await takePhoto(), `test-${i + 1}.jpg`);
      if (i < PHOTOS - 1) await new Promise(resolve => window.setTimeout(resolve, 500));
    }
    const response = await api.post<{ matched: boolean; score?: number; threshold?: number }>("/face-attendance/test", form, { headers: { "Content-Type": "multipart/form-data" } });
    const { matched, score, threshold } = response.data;
    const detail = typeof score === "number" && typeof threshold === "number" ? ` Score ${score.toFixed(2)} (needs ${threshold.toFixed(2)} on all ${PHOTOS} photos).` : "";
    setNotice(matched ? { type: "success", text: `Your face matched.${detail}` } : { type: "info", text: `No match.${detail} Face the camera in good light and try again.` });
  
  }, "The face test could not be completed.");

  const remove = () => {
    if (!window.confirm("Delete your registered face data?")) return;
    void run(async () => {
      await api.delete("/face-attendance/registration");
      stopCamera(); await load();
      setNotice({ type: "success", text: "Your face data was deleted from the portal." });
    }, "Your face data could not be deleted.");
  };

  return <Box maxWidth={760}>
    <Typography variant="h4" fontWeight={800}>Face Registration</Typography>
    <Typography color="text.secondary" mb={3}>Register your face and check that it is recognised. This does not record attendance.</Typography>
    {notice && <Alert severity={notice.type} sx={{ mb: 2 }}>{notice.text}</Alert>}
    {!status && !notice && <CircularProgress />}
    {status && !status.available && <Alert severity="info">Face registration is not switched on.</Alert>}
    {status?.available && <Card><CardContent><Stack spacing={2}>
      <Typography variant="h6" fontWeight={800}>{status.registered ? "Your face is registered" : "Before you register"}</Typography>
      {status.registered && approval && <Alert severity={approval.approved ? "success" : "info"}>{approval.approved ? (approval.enabled ? "HR has approved your face. Use Punch In with face on the Attendance page." : "HR has approved your face. Punch with face is not switched on yet.") : "Waiting for HR to confirm your face registration. Until then, punch in and out as usual."}</Alert>}
      {!status.registered && <>
        <Typography component="ul" sx={{ pl: 3, m: 0 }}>
          <li>Your photos are turned into a coded face pattern, then discarded.</li>
          <li>The pattern is encrypted and used only to recognise you for attendance.</li>
          <li>You can delete it here at any time. Database backups may keep it until they expire.</li>
          <li>Registering is your choice. The normal punch buttons and HR corrections still work.</li>
        </Typography>
        <FormControlLabel control={<Checkbox checked={agreed} disabled={busy} onChange={event => setAgreed(event.target.checked)} />} label="I have read this and agree to register my face." />
      </>}
      <Box component="video" ref={video} muted playsInline aria-label="Camera preview" sx={{ display: cameraOn ? "block" : "none", width: "100%", maxWidth: 480, borderRadius: 2, transform: "scaleX(-1)" }} />
      <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap>
        {!cameraOn && <Button variant="contained" disabled={busy || (!status.registered && !agreed)} onClick={() => void startCamera()}>Start camera</Button>}
        {cameraOn && !status.registered && <Button variant="contained" disabled={busy || !agreed} onClick={() => void register()}>{busy ? "Registering…" : "Register my face"}</Button>}
        {cameraOn && status.registered && <Button variant="contained" disabled={busy} onClick={() => void test()}>{busy ? "Checking…" : "Test my face"}</Button>}
        {status.registered && <Button variant="outlined" disabled={busy} onClick={() => { stopCamera(); setPracticeOpen(true); }}>Practice face punch</Button>}
        {practiceOpen && <FacePunchDialog open onClose={() => setPracticeOpen(false)} />}
        {cameraOn && <Button variant="outlined" disabled={busy} onClick={stopCamera}>Stop camera</Button>}
        {status.registered && <Button color="error" variant="outlined" disabled={busy} onClick={remove}>Delete my face data</Button>}
      </Stack>
    </Stack></CardContent></Card>}
  </Box>;
}
