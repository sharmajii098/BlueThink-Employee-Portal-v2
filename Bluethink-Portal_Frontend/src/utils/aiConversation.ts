// Only fixed intent markers are retained; no answer or transcript is sent to providers.
export type ChatIntent = { kind: "personal" | "team" | "company" | "approvals" | "annual" | "report" | "public"; from?: string; to?: string; topic?: string };
export const normalizeIntent = (q: string) => q.trim().toLowerCase().replace(/\s+/g, " ").replace(/[?!.]+$/, "").trim();
export function resolveFollowUp(text: string, previous: ChatIntent | null): string {
  const q = normalizeIntent(text);
  const period = /^(?:(?:what about|and) )?(today|yesterday|this week|this month)$/.exec(q)?.[1];
  if (period && previous) {
    if (previous.kind === "personal") return `my attendance ${period}`;
    if (previous.kind === "team") return `my team attendance ${period}`;
    if (previous.kind === "company") return `company attendance ${period}`;
    if (previous.kind === "report") return `attendance report ${period}`;
  }
  if (previous?.kind === "approvals") {
    if (/^(only |just )?leave requests$/.test(q)) return "show pending leave requests";
    if (/^(only |just )?timesheet requests$/.test(q)) return "show pending timesheet requests";
  }
  if (previous?.kind === "public" && previous.topic) {
    if (/^(?:give|show|provide) (?:me )?(?:an? )?(?:practical |real-world |simple )?example(?: of (?:it|that))?$/.test(q)) return `Give an example of ${previous.topic}.`;
    if (/^(?:explain (?:it|that) again|explain again)$/.test(q)) return `Explain ${previous.topic}.`;
  }
  if (previous?.kind === "annual") {
    if (/^(how much advance notice (is required|do i need)|how many days in advance|what about advance notice)$/.test(q)) return "How much advance notice is required for annual leave?";
    if (/^(does it require (manager )?approval|is manager approval required)$/.test(q)) return "Does annual leave require manager approval?";
  }
  // Exact read-only aliases. The server determines report scope from authentication.
  if (/^how many employees (?:have )?checked in today$/.test(q)) return "company attendance today";
  if (/^how many employees in my team (?:have )?checked in today$/.test(q)) return "my team attendance today";
  if (/^how many employees are (?:currently )?checked in(?: today)?$/.test(q)) return "how many employees are checked in today";
  if (/^(?:show|generate|prepare) (?:me )?(?:today['’]s attendance report|(?:the )?attendance report (?:for )?today)$/.test(q)) return "attendance report today";
  const reportPeriod = /^(?:show|generate|prepare) (?:me )?(?:the )?attendance report (?:for )?(yesterday|this week|this month)$/.exec(q)?.[1];
  if (reportPeriod) return `attendance report ${reportPeriod}`;
  // Canonical read-only personal queries already supported by the authenticated backend.
  if (/^(?:what is |show (?:me )?)?my (?:remaining |available )leave balance$/.test(q)) return "my leave balance";
  const personalPeriod = /^(?:show (?:me )?|what is )?my attendance for (today|yesterday|this week|this month)$/.exec(q)?.[1];
  if (personalPeriod) return `my attendance ${personalPeriod}`;
  if (q === "show today's attendance" || q === "show today’s attendance") return "my attendance today";
  if (q === "show pending approvals") return "show my pending approvals";
  return text;
}
export function completedIntent(query: string, answer: string): ChatIntent | null {
  const q = normalizeIntent(query);
  // The service emits this header itself, outside generated model content.
  // Only a topic marker is retained; the backend independently allowlists it.
  const publicTopic = /^General knowledge \(not company policy\): ([a-z -]{1,60})\n/.exec(answer)?.[1];
  if (publicTopic && /^(what is |explain |tell me about |give an example of )/.test(q)) return {kind:"public",topic:publicTopic};
  if (/^(Attendance tracking for |No attendance tracking record was found for )/.test(answer)) return {kind:"personal"};
  if (/^(Items in your authorized leave\/timesheet review queue:|No pending items requiring your approval were found)/.test(answer)) return {kind:"approvals"};
  const range = /^(?:Company|Direct team|Personal) recorded attendance (\d{4}-\d{2}-\d{2})(?: to (\d{4}-\d{2}-\d{2}))?:/.exec(answer);
  if (range && (q.includes("report") || q.includes("download"))) return {kind:"report",from:range[1],to:range[2] || range[1]};
  if (answer.startsWith("Direct reports with recorded attendance intervals today:") || (range && answer.startsWith("Direct team recorded attendance "))) return {kind:"team"};
  if (answer.startsWith("Company recorded attendance ") || answer.startsWith("Linked employee accounts with an open attendance interval today:")) return {kind:"company"};
  if (/^(what is (?:our company['’]s|our|the) annual leave policy|what is (?:the|our) company leave policy|how much advance notice is required for annual leave|does annual leave require manager approval|company policy: annual leave)$/.test(q) && !/not in my database|not supported|unavailable|disabled/i.test(answer)) return {kind:"annual"};
  return null;
}
export function reportDownload(text: string, previous: ChatIntent | null): {format:"pdf"|"xlsx";from:string;to:string} | null {
  if (previous?.kind !== "report" || !previous.from || !previous.to) return null;
  const match = /^download (?:it|this|the report) (?:in|as) (excel|xlsx|pdf)$/.exec(normalizeIntent(text));
  return match ? {format:match[1] === "pdf" ? "pdf" : "xlsx",from:previous.from,to:previous.to} : null;
}
