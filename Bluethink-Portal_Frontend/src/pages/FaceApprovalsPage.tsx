import { useEffect, useState } from "react";
import { Alert, Box, Button, Card, CardContent, Chip, CircularProgress, Stack, Typography } from "@mui/material";
import { api } from "../services/api";

type Registration = { id: number; employeeCode?: string | null; name?: string | null; department?: string | null; registeredAt?: string | null; status: "WAITING" | "APPROVED"; approvedBy?: string | null; approvedAt?: string | null };
const when = (value?: string | null) => value ? new Date(value).toLocaleString() : "-";

/** HR confirms that each face registration belongs to the right employee before face punch is required for them. */
export default function FaceApprovalsPage() {
  const [rows, setRows] = useState<Registration[] | null>(null);
  const [busy, setBusy] = useState<number | null>(null);
  const [notice, setNotice] = useState<{ type: "success" | "error"; text: string } | null>(null);

  const load = async () => {
    try { const { data } = await api.get<Registration[]>("/face-attendance/registrations"); setRows(data); }
    catch (e: any) { setRows([]); setNotice({ type: "error", text: e?.response?.data?.message || "Face registrations could not be loaded." }); }
  };
  useEffect(() => { void load(); }, []);

  const act = async (row: Registration, approve: boolean) => {
    const who = row.name || row.employeeCode || "this employee";
    if (!approve && !window.confirm(`Reject and delete the face registration of ${who}? They will need to register again.`)) return;
    setBusy(row.id); setNotice(null);
    try {
      if (approve) await api.post(`/face-attendance/registrations/${row.id}/approve`);
      else await api.delete(`/face-attendance/registrations/${row.id}`);
      setNotice({ type: "success", text: approve ? `Approved: ${who} must now punch with face.` : `Rejected: the registration of ${who} was deleted.` });
      await load();
    } catch (e: any) { setNotice({ type: "error", text: e?.response?.data?.message || "The change could not be saved." }); }
    finally { setBusy(null); }
  };

  const waiting = rows?.filter(r => r.status === "WAITING").length ?? 0;
  return <Box maxWidth={900}>
    <Typography variant="h4" fontWeight={800}>Face approvals</Typography>
    <Typography color="text.secondary" mb={3}>Check that each registration belongs to the named employee, for example by asking them in person, before approving. Face punch becomes required for an employee once approved. You cannot approve your own registration.</Typography>
    {notice && <Alert severity={notice.type} sx={{ mb: 2 }}>{notice.text}</Alert>}
    {!rows && <CircularProgress />}
    {rows && rows.length === 0 && !notice && <Alert severity="info">No face registrations yet.</Alert>}
    {rows && rows.length > 0 && <Typography fontWeight={700} mb={1}>{waiting} waiting for approval</Typography>}
    <Stack spacing={1.5}>
      {rows?.map(row => <Card key={row.id} variant="outlined"><CardContent>
        <Stack direction={{ xs: "column", sm: "row" }} spacing={2} justifyContent="space-between" alignItems={{ sm: "center" }}>
          <Box>
            <Typography fontWeight={800}>{row.name || "Unknown employee"} <Typography component="span" color="text.secondary">{row.employeeCode || ""}{row.department ? ` | ${row.department}` : ""}</Typography></Typography>
            <Typography variant="body2" color="text.secondary">Registered {when(row.registeredAt)}{row.status === "APPROVED" ? ` | approved by ${row.approvedBy || "-"} on ${when(row.approvedAt)}` : ""}</Typography>
          </Box>
          <Stack direction="row" spacing={1} alignItems="center">
            <Chip label={row.status === "APPROVED" ? "Approved" : "Waiting"} color={row.status === "APPROVED" ? "success" : "warning"} size="small" />
            {row.status === "WAITING" && <Button variant="contained" disabled={busy !== null} onClick={() => void act(row, true)}>{busy === row.id ? "Saving..." : "Approve"}</Button>}
            <Button color="error" variant="outlined" disabled={busy !== null} onClick={() => void act(row, false)}>Reject</Button>
          </Stack>
        </Stack>
      </CardContent></Card>)}
    </Stack>
  </Box>;
}
