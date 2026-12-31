/** BlueThink AI answers streamed as server-sent events: text as it is written, plus sources, cards and report buttons. */

export type AiSource = { title: string; detail: string };
export type AiActionCard = { token: string; type: string; summary: string; fields: Record<string, string>; expiresAt: string;
  state?: "open" | "busy" | "done" | "cancelled" | "failed"; result?: string };
export type AiDownload = { path: string; label: string; filename: string; from?: string; to?: string; scope?: string };
export type AiStreamEvent =
  | { event: "status"; data: { text: string } }
  | { event: "token"; data: { text: string } }
  | { event: "reset"; data: Record<string, never> }
  | { event: "source"; data: AiSource }
  | { event: "action"; data: AiActionCard }
  | { event: "download"; data: AiDownload }
  | { event: "done"; data: { entryId?: number; aiVersion?: string } }
  | { event: "error"; data: { status: number; message: string; code?: string; retryAfter?: number } };

const KNOWN = new Set(["status", "token", "reset", "source", "action", "download", "done", "error"]);

/** Splits received text into complete events; the unfinished tail is returned to be joined with the next piece. */
export function parseSse(buffer: string): { events: AiStreamEvent[]; rest: string } {
  const events: AiStreamEvent[] = [];
  const normalized = buffer.replace(/\r\n/g, "\n");
  const blocks = normalized.split("\n\n");
  const rest = blocks.pop() ?? "";
  for (const block of blocks) {
    let name = "message";
    const data: string[] = [];
    for (const line of block.split("\n")) {
      if (line.startsWith("event:")) name = line.slice(6).trim();
      else if (line.startsWith("data:")) data.push(line.slice(5).replace(/^ /, ""));
    }
    if (!KNOWN.has(name) || data.length === 0) continue;
    try {
      events.push({ event: name, data: JSON.parse(data.join("\n")) } as AiStreamEvent);
    } catch {
      // A damaged event is skipped; the rest of the answer still arrives.
    }
  }
  return { events, rest };
}

/** Only the portal's own report pages may be offered as downloads. */
export const ALLOWED_DOWNLOADS = [/^\/ai\/reports\/attendance\.(pdf|xlsx)$/, /^\/ai\/v10\/reports\/detailed\.(pdf|xlsx)$/, /^\/ai\/reports\/overview\.(pdf|xlsx)$/];
export function allowedDownload(path: string): boolean {
  return ALLOWED_DOWNLOADS.some(rule => rule.test(path));
}

/** A failure shaped like an axios error, so the existing retry and message handling keep working. */
export type StreamFailure = Error & { code?: string; response?: { status?: number; headers?: Record<string, string>; data?: { code?: unknown; message?: string } } };
export function streamFailure(status: number, code?: string, retryAfter?: number, message?: string): StreamFailure {
  const failure = new Error("AI stream failed") as StreamFailure;
  failure.response = { status, headers: retryAfter ? { "retry-after": String(retryAfter) } : {}, data: { code, message } };
  return failure;
}

/**
 * Sends one question and calls onEvent for every event until the answer is complete.
 * Resolves false when the server has no streaming endpoint (an older backend), so the caller can use the plain one.
 */
export async function streamAiChat(baseUrl: string, token: string, message: string, signal: AbortSignal,
                                   onEvent: (event: AiStreamEvent) => void, attachmentIds: string[] = [],
                                   history: Array<{ role: "user" | "assistant"; text: string }> = []): Promise<boolean> {
  const response = await fetch(`${baseUrl.replace(/\/$/, "")}/ai/chat/stream`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "text/event-stream", Authorization: `Bearer ${token}` },
    body: JSON.stringify({ message, ...(attachmentIds.length ? { attachmentIds } : {}), ...(history.length ? { history } : {}) }),
    signal,
    cache: "no-store",
  });
  if (response.status === 404 || response.status === 405) return false;
  if (!response.ok || !response.body) {
    const retry = Number(response.headers.get("retry-after") || 0);
    throw streamFailure(response.status, undefined, Number.isFinite(retry) && retry > 0 ? retry : undefined);
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  let finished = false;
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    const parsed = parseSse(buffer);
    buffer = parsed.rest;
    for (const item of parsed.events) {
      if (item.event === "error") throw streamFailure(item.data.status || 500, item.data.code, item.data.retryAfter, item.data.message);
      onEvent(item);
      if (item.event === "done") finished = true;
    }
  }
  const tail = parseSse(buffer + "\n\n");
  for (const item of tail.events) {
    if (item.event === "error") throw streamFailure(item.data.status || 500, item.data.code, item.data.retryAfter, item.data.message);
    onEvent(item);
    if (item.event === "done") finished = true;
  }
  if (!finished) throw Object.assign(new Error("The answer was cut off"), { code: "AI_INVALID_RESPONSE" });
  return true;
}

/** Light formatting for answers: **bold**, and lines starting with "- ", "* " or "1. " as list items. */
export type AiTextBlock = { kind: "p" | "ul" | "ol" | "table"; lines: string[]; rows?: string[][] };
const tableRow = (line: string) => /^\s*\|.*\|\s*$/.test(line);
const tableRule = (line: string) => /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$/.test(line);
export function textBlocks(text: string): AiTextBlock[] {
  const blocks: AiTextBlock[] = [];
  for (const raw of text.split("\n")) {
    if (tableRow(raw) || (tableRule(raw) && blocks[blocks.length - 1]?.kind === "table")) {
      const last = blocks[blocks.length - 1];
      const cells = raw.trim().replace(/^\|/, "").replace(/\|$/, "").split("|").map(c => c.trim());
      if (tableRule(raw)) continue;
      if (last && last.kind === "table") last.rows!.push(cells);
      else blocks.push({ kind: "table", lines: [raw], rows: [cells] });
      continue;
    }
    const bullet = raw.match(/^\s*[-*•]\s+(.*)$/);
    const number = raw.match(/^\s*\d+[.)]\s+(.*)$/);
    const kind: AiTextBlock["kind"] = bullet ? "ul" : number ? "ol" : "p";
    const line = bullet ? bullet[1] : number ? number[1] : raw;
    const last = blocks[blocks.length - 1];
    if (kind !== "p" && last && last.kind === kind) last.lines.push(line);
    else if (kind === "p" && last && last.kind === "p" && line.trim() !== "") last.lines.push(line);
    else if (kind === "p" && line.trim() === "") blocks.push({ kind: "p", lines: [] });
    else blocks.push({ kind, lines: [line] });
  }
  return blocks.filter(b => b.lines.length > 0 && (b.kind !== "table" || (b.rows?.length ?? 0) > 0));
}
export function boldParts(line: string): Array<{ text: string; bold: boolean }> {
  const parts: Array<{ text: string; bold: boolean }> = [];
  const pattern = /\*\*([^*\n]+)\*\*/g;
  let last = 0;
  for (let m = pattern.exec(line); m; m = pattern.exec(line)) {
    if (m.index > last) parts.push({ text: line.slice(last, m.index), bold: false });
    parts.push({ text: m[1], bold: true });
    last = m.index + m[0].length;
  }
  if (last < line.length) parts.push({ text: line.slice(last), bold: false });
  return parts.length ? parts : [{ text: line, bold: false }];
}

/** Labels for confirm cards: field names in plain words. */
export const FIELD_LABELS: Record<string, string> = {
  startDate: "From", endDate: "To", leaveType: "Leave type", leaveDurationType: "Duration", reason: "Reason",
  date: "Date", hoursWorked: "Hours", taskDescription: "Work done", workMode: "Work mode",
  subject: "Subject", description: "Details", category: "Category", priority: "Priority",
  amount: "Amount (₹)", expenseDate: "Expense date", receiptName: "Receipt",
  workDate: "Date", hours: "Hours", project: "Project", compensationMode: "Paid as", text: "Post",
};
export const ACTION_TITLES: Record<string, string> = {
  LEAVE_REQUEST: "Leave request", TIMESHEET_ENTRY: "Timesheet", SUPPORT_TICKET: "Support ticket",
  HR_SERVICE_REQUEST: "HR request", EXPENSE_CLAIM: "Expense claim", OVERTIME_REQUEST: "Overtime request", FEED_POST: "Company Feed post",
};

/** Plain words for coded values on confirm cards. */
export const VALUE_LABELS: Record<string, string> = {
  FULL_DAY: "Full day", FIRST_HALF: "First half", SECOND_HALF: "Second half", OFFICE: "Office", HYBRID: "Hybrid", WFH: "Work from home",
  PAYMENT: "Payment", COMP_OFF: "Comp-off", LOW: "Low", MEDIUM: "Medium", HIGH: "High", URGENT: "Urgent",
};

/** Card fields in a natural reading order; anything else follows. */
export const FIELD_ORDER = ["startDate", "endDate", "date", "workDate", "expenseDate", "leaveType", "leaveDurationType", "category", "priority",
  "subject", "amount", "hours", "hoursWorked", "workMode", "project", "compensationMode", "taskDescription", "description", "reason", "receiptName", "text"];
export function orderedFields(fields: Record<string, string>): Array<[string, string]> {
  const rank = (k: string) => { const i = FIELD_ORDER.indexOf(k); return i < 0 ? 999 : i; };
  return Object.entries(fields).filter(([, v]) => v !== "").sort((a, b) => rank(a[0]) - rank(b[0]));
}

/** Text to read aloud: no ** marks or list bullets; Hindi voice when the answer is in Devanagari. */
export function speechText(text: string): { text: string; lang: string } {
  const plain = text.replace(/\*\*/g, "").replace(/^\s*[-*•]\s+/gm, "").replace(/^\s*(\d+)[.)]\s+/gm, "$1. ").replace(/#(\w)/g, "$1");
  return { text: plain, lang: /[\u0900-\u097F]/.test(plain) ? "hi-IN" : "en-IN" };
}

/** Files the chat accepts, matching the server's check. */
export const ATTACH_ACCEPT = ".pdf,.docx,.xlsx,.csv,.txt,.md,.jpg,.jpeg,.png,.webp";
export const ATTACH_MAX_BYTES = 10 * 1024 * 1024;
export type AiAttachment = { id: string; name: string; kind: "text" | "image"; characters: number; note?: string | null; expiresAt: string };

/** The chat so far, for the AI to follow up: the last 8 finished messages, each shortened. */
export function chatHistory(messages: Array<{ role: "user" | "assistant"; text: string; streaming?: boolean }>) {
  return messages.filter(m => !m.streaming && m.text.trim()).slice(-8).map(m => ({ role: m.role, text: m.text.slice(0, 1500) }));
}
