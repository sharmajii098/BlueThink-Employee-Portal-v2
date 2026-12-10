/**
 * Explicitly user-triggered, local-only form suggestions. Not an LLM action dispatcher.
 * Only extracts recognizable information from ONE user message; never guesses identities,
 * roles, record IDs or review decisions. All fields remain editable and server-validated.
 */
export type HintAction = "SUPPORT_TICKET" | "LEAVE_REQUEST" | "TIMESHEET_ENTRY" | "EXPENSE_CLAIM" |
  "REVIEW_LEAVE" | "REVIEW_TIMESHEET" | "HR_SERVICE_REQUEST" | "OVERTIME_REQUEST";

const date = String.raw`\d{4}-\d{2}-\d{2}`;
const field = (note: string, labels: string[], max = 900): string => {
  const label = labels.map(x => x.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")).join("|");
  const m = note.match(new RegExp(`(?:^|[\\n.;])\\s*(?:${label})\\s*[:=]\\s*([^\\n]+)`, "i"));
  const value = m?.[1]?.split(/[.;]\s+(?=(?:start date|end date|duration|leave type|leave category|reason|work date|date|hours worked|hours|work summary|work mode|mode|subject|title|description|details|issue|purpose|priority|category|amount|expense date|receipt reference|project|compensation)\s*[:=])/i)[0]?.trim() || "";
  return value.length <= max ? value : "";
};
const firstLine = (note: string, max: number) => note.split(/[\r\n.!?]/)[0]?.trim().slice(0, max) || "";
const matches = (note: string, pattern: RegExp) => note.match(pattern)?.[1]?.trim() || "";
const expenseCats = ["Travel", "Food", "Accommodation", "Medical", "Office Supplies", "Internet/Phone", "Other"];
const ticketCats = ["IT SUPPORT", "ACCESS & ACCOUNTS", "HARDWARE", "SOFTWARE", "NETWORK", "HR / PAYROLL", "OTHER"];

// Shared explicit date normalization; never infer a year or resolve ambiguous dates.
const explicitMonths = ['january','february','march','april','may','june','july','august','september','october','november','december'];
const explicitMonthPattern = explicitMonths.map(m=>m.length>3?`(?:${m}|${m.slice(0,3)})`:m).join('|');
const explicitDate = `(?:${date}|\\d{1,2}\\s+(?:${explicitMonthPattern})\\s+\\d{4})`;
function normalizeExplicitDate(value: string): string {
  const m = value.match(new RegExp(`^(\\d{1,2})\\s+(${explicitMonthPattern})\\s+(\\d{4})$`,'i'));
  const v = m ? `${m[3]}-${String(explicitMonths.findIndex(x=>x.startsWith(m[2].toLowerCase()))+1).padStart(2,'0')}-${m[1].padStart(2,'0')}` : value;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(v)) return '';
  const d = new Date(v+'T00:00:00Z');
  return Number.isFinite(d.getTime()) && d.toISOString().slice(0,10)===v ? v : '';
}
function singleWorkDate(note: string, labels: string[]): string {
  const labelled = field(note,labels,25);
  if (labelled) return normalizeExplicitDate(labelled);
  const all = [...note.matchAll(new RegExp(`\\b(?:${explicitDate})\\b`,'gi'))];
  // Multiple explicit dates are ambiguous for single-day actions.
  if (all.length !== 1) return '';
  return normalizeExplicitDate(matches(note,new RegExp(`\\bon\\s+(${explicitDate})\\b`,'i')));
}

export function suggestActionFields(message: string, type: HintAction): Record<string, string> {
  const note = message.trim().slice(0, 2000);
  if (!note || type.startsWith("REVIEW_")) return {}; // Reviewer must choose records/decisions manually.
  const suggested: Record<string, string> = {};
  const description = field(note, ["description", "details", "issue", "reason", "task", "summary"], 900);
  if (type === "HR_SERVICE_REQUEST") {
    suggested.subject = (field(note, ["subject", "title"], 160) || firstLine(note, 100)).slice(0, 160);
    suggested.description = (field(note, ["description", "details"], 2000) || note).slice(0, 2000);
    const category = field(note, ["category"], 30).toUpperCase();
    if (["PAYROLL","BENEFITS","DOCUMENTS","ATTENDANCE","OTHER"].includes(category)) suggested.category=category;
    const priority = field(note, ["priority"], 12).toUpperCase();
    if (["LOW","MEDIUM","HIGH","URGENT"].includes(priority)) suggested.priority=priority;
  }
  if (type === "OVERTIME_REQUEST") {
    const d = singleWorkDate(note, ["work date", "date"]);
    if (new RegExp(`^${date}$`).test(d)) suggested.workDate=d;
    const hours = field(note, ["overtime hours", "hours"], 8) || matches(note, /\b(\d+(?:\.\d{1,2})?)\s*(?:hours|hrs)\b/i);
    if (/^\d+(?:\.\d{1,2})?$/.test(hours)) suggested.hours=hours;
    const project = field(note, ["project"], 100); if (project) suggested.project=project;
    const reason = field(note, ["reason"], 1200); if (reason) suggested.reason=reason;
    const mode = field(note, ["compensation"], 25).toUpperCase().replace(/\s+/g,"_");
    if (["PAYMENT","COMP_OFF"].includes(mode)) suggested.compensationMode=mode;
  }
  if (type === "SUPPORT_TICKET") {
    suggested.description = (field(note, ["description", "details", "issue"], 2000) || note).slice(0, 2000);
    suggested.subject = (field(note, ["subject", "title"], 160) || firstLine(note, 100)).slice(0, 160);
    const category = field(note, ["category"], 35).toUpperCase();
    if (ticketCats.includes(category)) suggested.category = category;
    const priority = field(note, ["priority"], 15).toUpperCase();
    if (["LOW", "MEDIUM", "HIGH", "URGENT"].includes(priority)) suggested.priority = priority;
  }
  if (type === "EXPENSE_CLAIM") {
    const category = field(note, ["category"], 35);
    const selected = expenseCats.find(c => c.toLowerCase() === category.toLowerCase());
    if (selected) suggested.category = selected;
    const rawAmount = field(note, ["amount"], 25) || matches(note, /(?:₹|\bINR\s*)([\d,]+(?:\.\d{1,2})?)/i);
    if (/^[\d,]+(?:\.\d{1,2})?$/.test(rawAmount)) suggested.amount = rawAmount.replaceAll(",", "");
    const d = singleWorkDate(note, ["expense date", "date"]);
    if (new RegExp(`^${date}$`).test(d)) suggested.expenseDate = d;
    suggested.description = (field(note, ["description", "details", "purpose"], 1000) || note).slice(0, 1000);
    const receipt = field(note, ["receipt reference", "receipt name"], 160);
    if (receipt) suggested.receiptName = receipt;
  }
  if (type === "LEAVE_REQUEST") {
    const months = ['january','february','march','april','may','june','july','august','september','october','november','december'];
    const monthPattern = months.map(m => m.length > 3 ? `(?:${m}|${m.slice(0,3)})` : m).join('|');
    const fullDate = `(?:${date}|\\d{1,2}\\s+(?:${monthPattern})\\s+\\d{4})`;
    const iso = (value: string): string => {
      const m = value.match(new RegExp(`^(\\d{1,2})\\s+(${monthPattern})\\s+(\\d{4})$`, 'i'));
      const v = m ? `${m[3]}-${String(months.findIndex(x=>x.startsWith(m[2].toLowerCase()))+1).padStart(2,'0')}-${m[1].padStart(2,'0')}` : value;
      if (!/^\d{4}-\d{2}-\d{2}$/.test(v)) return '';
      const parsed = new Date(v+'T00:00:00Z');
      return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0,10) === v ? v : '';
    };
    const range = note.match(new RegExp(`\\bfrom\\s+(${fullDate})\\s+to\\s+(${fullDate})\\b`, 'i'));
    const shared = note.match(new RegExp(`\\bfrom\\s+(\\d{1,2})\\s+to\\s+(\\d{1,2})\\s+(${monthPattern})\\s+(\\d{4})\\b`, 'i'));
    const start = iso(field(note, ['start date','from'], 25) || range?.[1] || (shared ? `${shared[1]} ${shared[3]} ${shared[4]}` : ''));
    const end = iso(field(note, ['end date','to'], 25) || range?.[2] || (shared ? `${shared[2]} ${shared[3]} ${shared[4]}` : ''));
    if (start) suggested.startDate = start;
    if (end && (!start || end >= start)) suggested.endDate = end;
    const labelledCategory = field(note, ['leave type','leave category'], 100);
    const category = matches(note, /^(?:(?:please |i want to |i need to |can you )*(?:apply(?: for)?|request|create|submit|prepare|take) (?:a |my )?|(?:i need|i want) (?:a |some )?)(casual|sick|annual|earned|paid|unpaid) leave\b/i);
    if (labelledCategory) suggested.leaveType = labelledCategory;
    else if (category) suggested.leaveType = `${category[0].toUpperCase()}${category.slice(1).toLowerCase()} leave`;
    const duration = field(note, ['duration'], 25).toUpperCase().replace(/\s+/g, '_');
    const durationTail = (range ? note.slice((range.index ?? 0)+range[0].length) : shared ? note.slice((shared.index ?? 0)+shared[0].length) : '');
    const explicitFull = /(?:^|[.!?]\s*|;\s*)(?:both days are |all days are )?full days?[.!]?\s*$/i.test(durationTail.trim());
    if (['FULL_DAY','FIRST_HALF','SECOND_HALF'].includes(duration)) suggested.leaveDurationType = duration;
    else if (!duration && explicitFull) suggested.leaveDurationType = 'FULL_DAY';
    const reason = field(note, ['reason'], 900) || matches(durationTail, /^\s+for\s+([^\r\n.!?;]{1,900})/i);
    if (reason) suggested.reason = reason;
  }
  if (type === "TIMESHEET_ENTRY") {
    const d = singleWorkDate(note, ["work date", "date"]);
    if (new RegExp(`^${date}$`).test(d)) suggested.date = d;
    const hours = field(note, ["hours", "hours worked"], 10) || matches(note, /\b(?:worked\s+)?(\d+(?:\.\d+)?)\s*(?:hours|hrs)\b/i);
    if (/^\d+(?:\.\d+)?$/.test(hours)) suggested.hoursWorked = hours;
    const mode = field(note, ["work mode", "mode"], 40).replace(/[.!?]+$/, "").trim().toUpperCase();
    const canonicalMode = ({"WORK FROM HOME":"WFH", "WORKING FROM HOME":"WFH", "WORKING FROM OFFICE":"OFFICE", "WORK FROM OFFICE":"OFFICE", "HYBRID WORKING":"HYBRID"} as Record<string,string>)[mode] || mode;
    if (["OFFICE", "HYBRID", "WFH"].includes(canonicalMode)) suggested.workMode = canonicalMode;
    const summary = field(note, ["work summary", "task", "summary"], 900) || description;
    if (summary) suggested.taskDescription = summary;
  }
  return suggested;
}

// Chat drafts only: preserve actual descriptions, not a bare action command.
export function suggestDraftFields(message: string, type: HintAction): Record<string,string> {
  const hints = suggestActionFields(message,type);
  if (!["HR_SERVICE_REQUEST","SUPPORT_TICKET","EXPENSE_CLAIM"].includes(type)) return hints;
  const explicitSubject = field(message,["subject","title"],160);
  const explicitDescription = field(message,["description","details","issue","purpose"],type === "EXPENSE_CLAIM" ? 255 : 2000);
  delete hints.subject;
  delete hints.description;
  if (explicitSubject && type !== "EXPENSE_CLAIM") hints.subject = explicitSubject;
  if (explicitDescription) hints.description = explicitDescription;
  if (type === "EXPENSE_CLAIM") {
    const purpose = matches(message,/\b(?:claim|request reimbursement (?:of|for))\s+(?:INR\s*|₹)[\d,]+(?:\.\d{1,2})?\s+for\s+([^\r\n;.!?]+?)(?=\s+on\s+|[.!?;]|$)/i);
    if (purpose && purpose.length<=255 && !hints.description) hints.description=purpose;
    if (!hints.category && /^(?:office |business |work )?travel$/i.test(purpose)) hints.category='Travel';
  }
  if (type === "SUPPORT_TICKET") {
    const issue = matches(message,/\bticket\s+(?:because|for|about)\s+([^\r\n]{1,2000})$/i);
    if (issue && !hints.description) hints.description=issue;
    if (issue && !hints.subject) hints.subject=issue.slice(0,160);
  }
  if (type === "HR_SERVICE_REQUEST") {
    const doc = matches(message,/\brequest\s+(?:an? |my )?((?:employment verification|employment confirmation|experience|employment|salary) (?:letter|certificate)) from HR\b/i);
    if (doc) {
      if (!hints.subject) hints.subject=doc;
      if (!hints.description) hints.description=`Request for ${doc}`;
      if (!hints.category) hints.category='DOCUMENTS';
    }
  }
  return hints;
}
