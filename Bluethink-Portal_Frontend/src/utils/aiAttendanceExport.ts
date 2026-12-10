import { api } from "../services/api";
export async function downloadAiAttendance(format: "pdf" | "xlsx", from: string, to: string, signal?: AbortSignal) {
  const result = await api.get(`/ai/reports/attendance.${format}`, { params: { from, to }, responseType: "blob", signal });
  const expected = format === "pdf" ? "application/pdf" : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
  if (!String(result.headers["content-type"] || "").includes(expected)) throw new Error("Unexpected report format");
  const url = URL.createObjectURL(new Blob([result.data], { type: expected }));
  const link = document.createElement("a"); link.href = url; link.download = `BlueThink-attendance-${from}-${to}.${format}`;
  document.body.appendChild(link); link.click(); link.remove(); window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
