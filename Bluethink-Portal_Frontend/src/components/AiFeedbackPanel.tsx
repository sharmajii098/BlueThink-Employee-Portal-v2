import { useState } from "react";
import { Alert, Box, Button, Paper, Stack, Typography } from "@mui/material";
import { api } from "../services/api";

type BadAnswer = { id: number; at: string; question: string; answer: string; comment?: string | null };
type Summary = { days: number; helpful: number; notHelpful: number; recentNotHelpful: BadAnswer[] };

/** HR and Admin: how people rate BlueThink AI answers, and the answers marked not helpful (without who asked). */
export default function AiFeedbackPanel() {
  const [summary, setSummary] = useState<Summary | null>(null);
  const [days, setDays] = useState(30);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function load(window = days) {
    setBusy(true); setError("");
    try { setSummary((await api.get("/ai/feedback/summary", { params: { days: window } })).data); setDays(window); }
    catch { setError("AI answer ratings are not available."); }
    finally { setBusy(false); }
  }
  const total = summary ? summary.helpful + summary.notHelpful : 0;
  return <Paper elevation={0} className="th-card bt-ai-ratings" sx={{ p: 2, mb: 2 }}>
    <Stack direction={{ xs: "column", sm: "row" }} spacing={1} alignItems={{ sm: "center" }} justifyContent="space-between">
      <div>
        <Typography fontWeight={700}>AI answer ratings</Typography>
        <Typography variant="caption" color="text.secondary">👍 and 👎 from employees. Names are not shown.</Typography>
      </div>
      <Stack direction="row" spacing={1}>
        {[7, 30, 90].map(d => <Button key={d} size="small" variant={summary && days === d ? "contained" : "outlined"} disabled={busy} onClick={() => void load(d)}>{d} days</Button>)}
      </Stack>
    </Stack>
    {error && <Alert severity="error" sx={{ mt: 1 }}>{error}</Alert>}
    {summary && <Box sx={{ mt: 1.5 }}>
      <Typography variant="body2">
        {total === 0 ? "No ratings yet in this period." : <>👍 <strong>{summary.helpful}</strong> helpful · 👎 <strong>{summary.notHelpful}</strong> not helpful · <strong>{Math.round(summary.helpful * 100 / total)}%</strong> helpful</>}
      </Typography>
      {summary.recentNotHelpful.length > 0 && <Stack spacing={1} sx={{ mt: 1.5, maxHeight: 320, overflowY: "auto" }}>
        {summary.recentNotHelpful.map(item => <Box key={item.id} sx={{ border: "1px solid", borderColor: "divider", borderRadius: 2, p: 1.25 }}>
          <Typography variant="caption" color="text.secondary">{new Date(item.at).toLocaleString()}</Typography>
          <Typography variant="body2" fontWeight={700} sx={{ overflowWrap: "anywhere" }}>Q: {item.question}</Typography>
          <Typography variant="body2" sx={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere", color: "text.secondary" }}>A: {item.answer}</Typography>
          {item.comment && <Typography variant="body2" sx={{ mt: .5 }}>Note: {item.comment}</Typography>}
        </Box>)}
      </Stack>}
    </Box>}
  </Paper>;
}
