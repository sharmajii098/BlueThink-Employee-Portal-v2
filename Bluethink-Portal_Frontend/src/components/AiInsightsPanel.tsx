import { useState } from "react";
import { Alert, Box, Button, Chip, CircularProgress, Paper, Stack, Typography } from "@mui/material";
import { InsightsRounded } from "@mui/icons-material";
import { api } from "../services/api";
import { AiText } from "./AiAnswerParts";

type InsightAlert = { userId: string; name: string; department?: string | null; kind: string; severity: "HIGH" | "MEDIUM" | "INFO"; title: string; reasons: string[] };
type Report = { scope: string; days: number; people: number; counts: Record<string, number>; alerts: InsightAlert[]; note: string };
type Today = { date: string; people: number; present: number; late: number; absent: number; onLeave: number; notMarked: number;
  lateNames: string[]; onLeaveNames: string[]; pendingLeaves: number; pendingTimesheets: number };

const KIND_LABELS: Record<string, string> = { LATE_PATTERN: "Often late", ABSENCES: "Absent without leave", UNUSED_LEAVE: "Leave unused",
  LOW_LEAVE: "Low leave", EARLY_SIGNS: "Friendly check-in" };
const SEVERITY_COLOR: Record<string, "error" | "warning" | "info"> = { HIGH: "error", MEDIUM: "warning", INFO: "info" };

/** HR insights: today's team picture, patterns with their reasons, and an AI-written briefing. HR, Admin and managers. */
export default function AiInsightsPanel({ role }: { role: string }) {
  const [today, setToday] = useState<Today | null>(null);
  const [report, setReport] = useState<Report | null>(null);
  const [summary, setSummary] = useState("");
  const [busy, setBusy] = useState<"" | "load" | "summary">("");
  const [error, setError] = useState("");
  const [filter, setFilter] = useState("");
  const team = role === "MANAGER";

  async function load() {
    setBusy("load"); setError("");
    try {
      const [t, r] = await Promise.all([api.get("/ai/insights/today"), api.get("/ai/insights", { params: { days: 30 } })]);
      setToday(t.data); setReport(r.data);
    } catch { setError("Insights are not available right now."); }
    finally { setBusy(""); }
  }
  async function brief() {
    setBusy("summary"); setError("");
    try { setSummary(String((await api.post("/ai/insights/summary", {}, { timeout: 90000 })).data?.text || "")); }
    catch (failure: unknown) {
      const problem = failure as { response?: { data?: { message?: string } } };
      setError(problem.response?.data?.message || "The AI briefing is not available right now. The figures are still correct.");
    } finally { setBusy(""); }
  }
  const alerts = (report?.alerts || []).filter(a => !filter || a.kind === filter);

  return <Paper elevation={0} className="th-card bt-ai-insights" sx={{ p: 2, mb: 2 }}>
    <Stack direction={{ xs: "column", sm: "row" }} spacing={1} alignItems={{ sm: "center" }} justifyContent="space-between">
      <Stack direction="row" spacing={1} alignItems="center">
        <InsightsRounded color="primary" />
        <div>
          <Typography fontWeight={700}>HR insights {team ? "· my team" : "· whole company"}</Typography>
          <Typography variant="caption" color="text.secondary">From attendance, leave and timesheet records. Each item shows why it is listed.</Typography>
        </div>
      </Stack>
      <Stack direction="row" spacing={1}>
        <Button size="small" variant={report ? "outlined" : "contained"} disabled={!!busy} onClick={() => void load()}
          startIcon={busy === "load" ? <CircularProgress size={14} /> : undefined}>{report ? "Refresh" : "Show insights"}</Button>
        {report && <Button size="small" variant="contained" disabled={!!busy} onClick={() => void brief()}
          startIcon={busy === "summary" ? <CircularProgress size={14} color="inherit" /> : undefined}>Morning briefing (AI)</Button>}
      </Stack>
    </Stack>
    {error && <Alert severity="warning" sx={{ mt: 1.5 }} onClose={() => setError("")}>{error}</Alert>}
    {today && <Box sx={{ mt: 1.5 }}>
      <Typography variant="subtitle2" sx={{ mb: .75 }}>Today · {new Date(today.date + "T00:00:00").toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "short" })} · {today.people} people</Typography>
      <Stack direction="row" flexWrap="wrap" gap={1}>
        <Chip color="success" variant="outlined" label={`Present ${today.present}`} />
        <Chip color="warning" variant="outlined" label={`Late ${today.late}`} />
        <Chip color="info" variant="outlined" label={`On leave ${today.onLeave}`} />
        <Chip color="error" variant="outlined" label={`Absent ${today.absent}`} />
        <Chip variant="outlined" label={`Not marked yet ${today.notMarked}`} />
        <Chip variant="outlined" label={`Waiting approval: ${today.pendingLeaves} leave · ${today.pendingTimesheets} timesheets`} />
      </Stack>
      {(today.lateNames.length > 0 || today.onLeaveNames.length > 0) && <Typography variant="body2" color="text.secondary" sx={{ mt: .75 }}>
        {today.lateNames.length > 0 && <>Late: {today.lateNames.join(", ")}. </>}
        {today.onLeaveNames.length > 0 && <>On leave: {today.onLeaveNames.join(", ")}.</>}
      </Typography>}
    </Box>}
    {summary && <Box sx={{ mt: 1.5, p: 1.5, borderRadius: 2, bgcolor: "rgba(32,77,117,.05)", border: "1px solid", borderColor: "divider" }}>
      <Typography variant="subtitle2" sx={{ mb: .5 }}>Morning briefing</Typography>
      <AiText text={summary} />
    </Box>}
    {report && <Box sx={{ mt: 1.5 }}>
      <Stack direction="row" flexWrap="wrap" gap={.75} alignItems="center" sx={{ mb: 1 }}>
        <Typography variant="subtitle2">Last {report.days} days:</Typography>
        <Chip size="small" label={`All ${report.alerts.length}`} variant={filter ? "outlined" : "filled"} onClick={() => setFilter("")} />
        {Object.entries(report.counts).map(([kind, n]) => <Chip key={kind} size="small" label={`${KIND_LABELS[kind] || kind} ${n}`}
          variant={filter === kind ? "filled" : "outlined"} onClick={() => setFilter(filter === kind ? "" : kind)} />)}
      </Stack>
      {alerts.length === 0 && <Typography variant="body2" color="text.secondary">Nothing needs attention. 🎉</Typography>}
      <Stack spacing={1} sx={{ maxHeight: 420, overflowY: "auto" }}>
        {alerts.map(a => <Box key={a.userId + a.kind} sx={{ border: "1px solid", borderColor: "divider", borderLeft: "4px solid",
          borderLeftColor: `${SEVERITY_COLOR[a.severity] || "info"}.main`, borderRadius: 2, p: 1.25 }}>
          <Stack direction="row" justifyContent="space-between" alignItems="center" gap={1} flexWrap="wrap">
            <Typography variant="body2" fontWeight={700}>{a.name}{a.department ? ` · ${a.department}` : ""}</Typography>
            <Chip size="small" color={SEVERITY_COLOR[a.severity] || "info"} label={KIND_LABELS[a.kind] || a.title} />
          </Stack>
          <Box component="ul" sx={{ m: 0, mt: .5, pl: 2.5 }}>{a.reasons.map(r => <li key={r}><Typography variant="body2">{r}</Typography></li>)}</Box>
        </Box>)}
      </Stack>
      <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>{report.note}</Typography>
    </Box>}
  </Paper>;
}
