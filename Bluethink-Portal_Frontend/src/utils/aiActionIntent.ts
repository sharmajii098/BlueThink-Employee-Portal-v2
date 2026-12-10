import type { HintAction } from "./aiActionHints";

// Local draft routing only. No network requests, IDs, decisions or confirmation.
function detectAction(text: string): HintAction | null {
  const q = text.trim().toLowerCase().replace(/\s+/g, " ");
  if (!q || q.length > 2000 || /\b(?:don't|do not|never|cancel|already|status|history|balance|policy|how many|how to|what is)\b/.test(q)) return null;
  // Negated commands must not become drafts. A support problem may itself contain "not".
  if (/\bnot\b/.test(q) && !/^(?:(?:please |i want to |i need to |can you )*(?:raise|create|open|submit|prepare) (?:a |my )?(?:support |it )?ticket)\s+(?:because|for|about)\s+/.test(q)) return null;
  const rules: [HintAction, RegExp][] = [
    ["LEAVE_REQUEST", /^(?:(?:please |i want to |i need to |can you )*(?:apply(?: for)?|request|create|submit|prepare|take) (?:a |my )?(?:(?:casual|sick|annual|earned|paid|unpaid) )?leave(?:\b|$)|(?:i need|i want) (?:a |some )?(?:(?:casual|sick|annual|earned|paid|unpaid) )?leave\b|mujhe chutti chahiye|chutti apply karni hai|छुट्टी के लिए आवेदन)/u],
    ["TIMESHEET_ENTRY", /^(?:(?:please |i want to |i need to |can you )*(?:submit|create|prepare|add|log) (?:a |my )?timesheet\b|timesheet submit karna hai)/u],
    ["EXPENSE_CLAIM", /^(?:(?:please |i want to |i need to |can you )*(?:submit|create|prepare|file|claim) (?:an? |my )?expense\b|(?:please |i want to |i need to |can you )*(?:claim|request reimbursement of|request reimbursement for) (?:inr\s*|₹)\d|expense claim karna hai)/u],
    ["HR_SERVICE_REQUEST", /^(?:(?:please |i want to |i need to |can you )*(?:raise|create|submit|prepare) (?:an? |my )?hr (?:service )?request\b|(?:please |i want to |i need to |can you )*request (?:an? |my )?(?:employment verification|employment confirmation|experience|employment|salary) (?:letter|certificate) from hr\b|hr request banana hai)/u],
    ["OVERTIME_REQUEST", /^(?:(?:please |i want to |i need to |can you )*(?:request|submit|create|prepare|apply for) (?:an? |my )?overtime\b|overtime request karna hai)/u],
    ["SUPPORT_TICKET", /^(?:(?:please |i want to |i need to |can you )*(?:raise|create|open|submit|prepare) (?:a |my )?(?:support |it )?ticket\b|support ticket banana hai)/u],
    ["REVIEW_LEAVE", /^(?:please )?(?:review|approve|reject) (?:a |the |pending )?leave (?:request|requests)\b/u],
    ["REVIEW_TIMESHEET", /^(?:please )?(?:review|approve|reject) (?:a |the |pending )?timesheet(?:s| request| requests)?\b/u],
  ];
  return rules.find(([,pattern])=>pattern.test(q))?.[0] ?? null;
}
export function actionPermissionMessage(text: string, role: string): string | null {
  const type = detectAction(text);
  if (!type) return null;
  const actor = role.replace(/^ROLE_/i, "").toUpperCase();
  if (!["ADMIN", "HR", "MANAGER", "EMPLOYEE"].includes(actor)) return "Your current role could not be verified for AI Actions. Sign in again. Nothing has been submitted.";
  if (type === "TIMESHEET_ENTRY" && actor === "ADMIN") return "Administrator accounts cannot submit timesheets. You can review authorized timesheet requests instead. Nothing has been submitted.";
  if (type.startsWith("REVIEW_") && actor === "EMPLOYEE") return "Your employee role cannot approve or reject other employees' requests. You can prepare your own requests. Nothing has been submitted.";
  return null;
}
export function actionIntent(text: string, role: string): HintAction | null {
  return actionPermissionMessage(text, role) ? null : detectAction(text);
}
export const actionLabel: Record<HintAction,string> = {
  LEAVE_REQUEST:"leave request", TIMESHEET_ENTRY:"timesheet", EXPENSE_CLAIM:"expense claim", HR_SERVICE_REQUEST:"HR request", OVERTIME_REQUEST:"overtime request", SUPPORT_TICKET:"support ticket", REVIEW_LEAVE:"leave review", REVIEW_TIMESHEET:"timesheet review",
};
