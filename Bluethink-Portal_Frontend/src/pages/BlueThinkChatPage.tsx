import KnowledgePanel from "../components/KnowledgePanel";
import "../styles/ai-v22.css";
import AiActionLauncher from "../components/AiActionLauncher";
import { AiAnswerExtras, AiText } from "../components/AiAnswerParts";
import { AiAttachmentChips, AiComposerButtons } from "../components/AiComposerTools";
import AiFeedbackPanel from "../components/AiFeedbackPanel";
import AiInsightsPanel from "../components/AiInsightsPanel";
import { useAiChat } from "../contexts/AiChatContext";
import { localDate, recentReportStart } from "../utils/reportDates";
import { useEffect, useRef, useState } from "react";
import { useSelector } from "react-redux";
import { AddRounded, ArrowBackRounded, AutoAwesomeRounded, SendRounded, SmartToyRounded } from "@mui/icons-material";
import { Alert, Button, Chip, CircularProgress, IconButton, Paper, Stack, TextField, Typography } from "@mui/material";
import { useNavigate } from "react-router-dom";
import type { RootState } from "../store";
import { api } from "../services/api";

export default function BlueThinkChatPage() {
  const session = useSelector((s: RootState) => s.auth.session);
  const navigate = useNavigate();
  const { streamStatus, updateMessage, messages, setMessages, prompt, setPrompt, busy, cooldownSeconds, error, elapsedSeconds, setError, sendMessage, resetChat, cancelMessage } = useAiChat();
  const [historyOpen, setHistoryOpen] = useState(false);
  const [history, setHistory] = useState<Array<{id:number;createdAt:string;question:string;answer:string}>>([]);
  const [exportBusy, setExportBusy] = useState(false);
  const [reportScope, setReportScope] = useState<"self" | "team">("self");
  const [reportFrom, setReportFrom] = useState(recentReportStart);
  const [reportTo, setReportTo] = useState(() => localDate());
  const [analytics, setAnalytics] = useState<{attendanceEntries:number;timesheetEntries:number;loggedHours:number;attendanceStatuses:Record<string,number>;timesheetStatuses:Record<string,number>} | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const threadEnd = useRef<HTMLDivElement>(null);
  // Keep the newest answer in view while it streams in.
  useEffect(() => { threadEnd.current?.scrollIntoView({ block: "nearest" }); }, [messages, busy]);
  const analyticsPending = useRef(false);
  // Prevent rapid repeat clicks even when the backend responds in milliseconds.
  const lastAnalyticsRequest = useRef<{ key: string; at: number } | null>(null);
  const [analyticsBusy, setAnalyticsBusy] = useState(false);
  const role = String(session?.role || "EMPLOYEE").replace(/^ROLE_/i, "").toUpperCase();
  const newChat = () => { resetChat(); setHistoryOpen(false); window.setTimeout(() => inputRef.current?.focus(), 0); };

  async function loadHistory() {
    try {
      const result = await api.get("/ai/history?limit=30");
      setHistory(result.data || []);
      setHistoryOpen(true);
    } catch { setError("Could not load chat history."); }
  }

  async function exportReport(format: "pdf" | "xlsx") {
    setExportBusy(true);
    try {
      const result = await api.get(`/ai/reports/overview.${format}`, { responseType: "blob" });
      const link = document.createElement("a");
      const url = URL.createObjectURL(new Blob([result.data]));
      link.href = url;
      link.download = `Bluethink-HRMS-Overview.${format}`;
      link.click();
      URL.revokeObjectURL(url);
    } catch { setError("Report export failed. Check your session and backend logs."); }
    finally { setExportBusy(false); }
  }

  async function loadAnalytics() {
    if (analyticsPending.current) return;
    const key = JSON.stringify([reportFrom, reportTo, reportScope, session?.token]);
    const now = Date.now();
    if (lastAnalyticsRequest.current?.key === key && now - lastAnalyticsRequest.current.at < 1500) return;
    lastAnalyticsRequest.current = { key, at: now };
    analyticsPending.current = true;
    setAnalyticsBusy(true);
    try {
      const params = {from: reportFrom,to: reportTo,scope:reportScope};
      const response = await api.get("/ai/v10/analytics", { params });
      setAnalytics(response.data);setError("");
    } catch {setAnalytics(null);setError("Analytics unavailable or access denied. Check dates (maximum 31 days) and permissions.");}
    finally { analyticsPending.current = false; setAnalyticsBusy(false); }
  }
  async function exportDetailed(format: "pdf" | "xlsx") {
    setExportBusy(true);
    try {
      const result=await api.get(`/ai/v10/reports/detailed.${format}`,{params:{from:reportFrom,to:reportTo,scope:reportScope},responseType:"blob"});
      const url=URL.createObjectURL(new Blob([result.data]));const link=document.createElement("a");
      link.href=url;link.download=`Bluethink-HRMS-Detailed.${format}`;link.click();URL.revokeObjectURL(url);
    } catch {setError("Detailed report unavailable or access denied.");}
    finally {setExportBusy(false);}
  }

  async function clearHistory() {
    if (!window.confirm("Delete all your saved AI messages?")) return;
    try { await api.delete("/ai/history"); setHistory([]); }
    catch { setError("Could not clear history."); }
  }


  return <div className="bt-ai-page">
    <div className="th-page-header">
      <div>
        <h1>BlueThink AI Assistant</h1>
        <div className="th-breadcrumb">BlueThink Portal <span>›</span> AI Assistant</div>
      </div>
      <div className="th-header-actions">
        <button className="th-outline" onClick={() => navigate(`/${role.toLowerCase()}/dashboard`)}><ArrowBackRounded fontSize="small" /> Dashboard</button>
        <button className="th-outline" onClick={() => navigate(`/${role.toLowerCase()}/policies`)}>Policies</button>
        <AiActionLauncher />
        <button className="th-outline" disabled={busy} onClick={() => void loadHistory()}>History</button>
        <button className="th-outline" disabled={exportBusy} onClick={() => void exportReport("pdf")}>PDF report</button>
        <button className="th-outline" disabled={exportBusy} onClick={() => void exportReport("xlsx")}>Excel report</button>
        <button className="th-primary" disabled={busy} onClick={newChat}><AddRounded fontSize="small" /> New Chat</button>
      </div>
    </div>

    <Paper elevation={0} className="th-card bt-ai-analytics" sx={{ p: 2, mb: 2 }}>
      <Typography fontWeight={700} sx={{mb:1}}>Analytics · Attendance and timesheet reports</Typography>
      <Stack direction={{xs:"column",md:"row"}} spacing={1} alignItems="center">
        <TextField label="From" type="date" size="small" InputLabelProps={{shrink:true}} value={reportFrom} disabled={analyticsBusy} onChange={e=>{setReportFrom(e.target.value);setAnalytics(null);}}/>
        <TextField label="To" type="date" size="small" InputLabelProps={{shrink:true}} value={reportTo} disabled={analyticsBusy} onChange={e=>{setReportTo(e.target.value);setAnalytics(null);}}/>
        {role==="MANAGER" && <select aria-label="Report scope" value={reportScope} disabled={analyticsBusy} onChange={e=>{setReportScope(e.target.value as "self" | "team");setAnalytics(null);}}><option value="self">My records</option><option value="team">Direct reports</option></select>}
        <button className="th-outline" disabled={analyticsBusy} onClick={()=>void loadAnalytics()}>{analyticsBusy ? "Loading analytics…" : "Load analytics"}</button>
        <button className="th-outline" disabled={exportBusy} onClick={()=>void exportDetailed("pdf")}>Detailed PDF</button>
        <button className="th-outline" disabled={exportBusy} onClick={()=>void exportDetailed("xlsx")}>Detailed Excel</button>
      </Stack>
      {analytics && <Typography sx={{mt:1}}>Attendance: {analytics.attendanceEntries} · Timesheets: {analytics.timesheetEntries} · Hours: {analytics.loggedHours} · Attendance status: {JSON.stringify(analytics.attendanceStatuses)} · Timesheet status: {JSON.stringify(analytics.timesheetStatuses)}</Typography>}
    </Paper>
    {(role === "HR" || role === "ADMIN" || role === "MANAGER") && <AiInsightsPanel role={role} />}
    {(role === "HR" || role === "ADMIN") && <AiFeedbackPanel />}
    <KnowledgePanel role={role} onSearch={()=>{setPrompt("Search company knowledge: ");inputRef.current?.focus()}} />
    <Paper elevation={0} className="th-card bt-ai-copilot" sx={{ overflow: "hidden", minHeight: "68vh", display: "flex", flexDirection: "column", borderRadius: 3 }}>
      <Stack className="bt-ai-copilot-head" direction="row" alignItems="center" spacing={1.5} sx={{ p: 2, borderBottom: "1px solid rgba(120,130,150,.18)" }}>
        <Stack className="bt-ai-orb" alignItems="center" justifyContent="center" sx={{ width: 42, height: 42, borderRadius: 2, bgcolor: "primary.main", color: "white" }}><AutoAwesomeRounded /></Stack>
        <div style={{ flex: 1 }}>
          <Typography fontWeight={800}>BlueThink Portal Copilot</Typography>
          <Typography variant="caption" color="text.secondary">Verified portal records · Role-aware · Confirmed self-service actions</Typography>
        </div>
        <Chip size="small" icon={<SmartToyRounded />} label={role} variant="outlined" />
      </Stack>

      {historyOpen && <Paper variant="outlined" sx={{ p: 2, m: 2, maxHeight: 260, overflowY: "auto" }}>
        <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
          <Typography fontWeight={700}>Saved AI messages (your account only)</Typography>
          <Stack direction="row" spacing={1}><button onClick={() => void clearHistory()}>Clear</button><button onClick={() => setHistoryOpen(false)}>Close</button></Stack>
        </Stack>
        {history.length === 0 && <Typography variant="body2">No saved messages.</Typography>}
        {history.map(entry => <div key={entry.id} style={{ padding: 8, borderBottom: "1px solid #ddd" }}>
          <button disabled={busy} onClick={() => { setMessages([{ id: `${entry.id}-q`, role: "user", text: entry.question }, { id: `${entry.id}-a`, role: "assistant", text: entry.answer }]); setHistoryOpen(false); }}>
            {new Date(entry.createdAt).toLocaleString()} — {entry.question.slice(0,120)}
          </button>
        </div>)}
      </Paper>}
      {error && <Alert severity="error" sx={{ m: 2, mb: 0 }} onClose={() => setError("")}>{error}</Alert>}
      <div className="bt-ai-thread" style={{ flex: 1, overflowY: "auto", padding: 20 }}>
        <Stack spacing={2} sx={{ maxWidth: 900, mx: "auto" }}>
          {messages.map((message) => <div key={message.id} style={{ display: "flex", justifyContent: message.role === "user" ? "flex-end" : "flex-start" }}>
            <div className={`bt-ai-msg ${message.role}`} style={{ maxWidth: "88%", whiteSpace: "pre-wrap", overflowWrap: "anywhere", padding: "13px 16px", borderRadius: 16, background: message.role === "user" ? "var(--bt-accent, #204d75)" : "var(--bt-tint, #f2f4f8)", color: message.role === "user" ? "#fff" : "inherit", border: message.role === "assistant" ? "1px solid rgba(120,130,150,.18)" : "none", lineHeight: 1.6 }}>
              {message.role === "assistant" ? <AiText text={message.text} /> : message.text}
              {!!message.files?.length && <div style={{ marginTop: 4, fontSize: 12, opacity: .85 }}>📎 {message.files.join(", ")}</div>}
              <AiAnswerExtras message={message} onUpdate={change => updateMessage(message.id, change)} />
            </div>
          </div>)}
          {busy && <Stack direction="row" spacing={1.2} alignItems="center" color="text.secondary"><CircularProgress size={18} /><Typography variant="body2">{streamStatus || (messages.some(m => m.streaming && m.text) ? "Writing the answer…" : elapsedSeconds < 8 ? "Checking your question…" : `Still working · ${elapsedSeconds}s. You can stop and retry.`)}</Typography></Stack>}
          <div ref={threadEnd} />
        </Stack>
      </div>
      <div className="bt-ai-composer" style={{ borderTop: "1px solid rgba(120,130,150,.18)", padding: 14 }}>
        <div style={{ maxWidth: 900, margin: "0 auto" }}><AiAttachmentChips /></div>
        <Stack direction="row" spacing={1} alignItems="flex-start" sx={{ maxWidth: 900, mx: "auto" }}>
          <AiComposerButtons disabled={busy} />
          <TextField fullWidth inputRef={inputRef} value={prompt} onChange={(e) => setPrompt(e.target.value)}
            onKeyDown={(e) => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); void sendMessage(); } }}
            placeholder={cooldownSeconds > 0 ? `Retry in ${cooldownSeconds}s. Your draft is preserved.` : "Ask BlueThink AI about your portal records…"} multiline maxRows={5} disabled={busy}
            inputProps={{ maxLength: 2000 }} helperText={`${prompt.length}/2000`} />
          {busy && <Button size="small" color="inherit" onClick={cancelMessage} sx={{ flexShrink: 0, minWidth: 120, height: 48, whiteSpace: "nowrap", textTransform: "none", alignSelf: "flex-start" }}>Stop request</Button>}
          <IconButton color="primary" onClick={() => void sendMessage()} disabled={busy || cooldownSeconds > 0 || !prompt.trim()} aria-label="Send message" className="bt-ai-send" sx={{ flexShrink: 0, width: 48, height: 48, alignSelf: "flex-start", bgcolor: "action.hover" }}><SendRounded /></IconButton>
        </Stack>
        <Typography variant="caption" color="text.secondary" display="block" textAlign="center" sx={{ mt: 1 }}>Portal record answers use permission-checked database queries. General AI explanations may be inaccurate. Requests are only submitted when you press Confirm on their card or in the Actions panel. Approvals remain with authorized reviewers.</Typography>
      </div>
    </Paper>
  </div>;
}
