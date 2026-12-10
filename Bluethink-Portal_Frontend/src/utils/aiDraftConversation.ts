import type { HintAction } from './aiActionHints';

export type ActionDraft = { type: HintAction; fields: Record<string, string> };
type Field = { key: string; label: string; max: number; options?: string[]; kind?: 'date' | 'number'; optional?: boolean };
const text = (key: string, label: string, max: number): Field => ({key,label,max});
const choice = (key: string, label: string, options: string[]): Field => ({key,label,max:100,options});
const date = (key: string,label: string): Field => ({key,label,max:10,kind:'date'});
const num = (key: string,label: string): Field => ({key,label,max:12,kind:'number'});
const priority = choice('priority','priority',['LOW','MEDIUM','HIGH','URGENT']);
const specs: Record<HintAction, Field[]> = {
  LEAVE_REQUEST: [date('startDate','start date'),date('endDate','end date'),choice('leaveDurationType','duration',['FULL_DAY','FIRST_HALF','SECOND_HALF']),text('leaveType','leave category',50),text('reason','reason',900)],
  TIMESHEET_ENTRY: [date('date','work date'),num('hoursWorked','hours worked'),choice('workMode','work mode',['OFFICE','WFH','HYBRID']),text('taskDescription','work summary',900)],
  EXPENSE_CLAIM: [choice('category','expense category',['Travel','Food','Accommodation','Medical','Office Supplies','Internet/Phone','Other']),num('amount','amount in INR'),date('expenseDate','expense date'),text('description','purpose',255),{...text('receiptName','receipt reference',160),optional:true}],
  HR_SERVICE_REQUEST: [choice('category','HR category',['PAYROLL','BENEFITS','DOCUMENTS','ATTENDANCE','OTHER']),text('subject','subject',160),text('description','details',2000),priority],
  SUPPORT_TICKET: [text('subject','subject',160),text('description','issue',2000),choice('category','ticket category',['IT SUPPORT','ACCESS & ACCOUNTS','HARDWARE','SOFTWARE','NETWORK','HR / PAYROLL','OTHER']),priority],
  OVERTIME_REQUEST: [date('workDate','work date'),num('hours','overtime hours'),choice('compensationMode','compensation',['PAYMENT','COMP_OFF']),text('reason','reason',1200),{...text('project','project',100),optional:true}],
  REVIEW_LEAVE: [], REVIEW_TIMESHEET: [],
};
function normalize(f: Field, input: string): string | null {
  let v = input.trim();
  if (f.kind === 'date') {
    const m = v.match(/^(\d{1,2})\s+([a-z]+)\s+(\d{4})$/i);
    const months = ['january','february','march','april','may','june','july','august','september','october','november','december'];
    if (m) {
      const month = months.findIndex(x=>x===m[2].toLowerCase() || x.slice(0,3)===m[2].toLowerCase());
      if (month >= 0) v = `${m[3]}-${String(month+1).padStart(2,'0')}-${m[1].padStart(2,'0')}`;
    }
  }
  if (f.options) {
    v = v.replace(/[.!?]+$/, '').trim();
    if (f.key === 'workMode') {
      const aliases: Record<string,string> = {'work from home':'WFH','working from home':'WFH','work from office':'OFFICE','working from office':'OFFICE','hybrid working':'HYBRID'};
      v = aliases[v.toLowerCase()] || v;
    }
  }
  if (!v || v.length > f.max || /[\r\n]/.test(v)) return null;
  if (f.options) return f.options.find(x=>x.toLowerCase().replace(/_/g,' ')===v.toLowerCase().replace(/_/g,' ')) ?? null;
  if (f.kind === 'date') {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(v)) return null;
    const d = new Date(v+'T00:00:00Z');
    if (!Number.isFinite(d.getTime()) || d.toISOString().slice(0,10)!==v) return null;
  }
  if (f.kind === 'number') {
    const n = Number(v);
    if (!/^\d+(?:\.\d{1,2})?$/.test(v) || n <= 0 || n > (f.key==='amount'?1000000:24)) return null;
  }
  return v;
}
function required(d: ActionDraft) {
  return specs[d.type].filter(f=>!f.optional && (f.key!=='leaveType' || !d.fields.leaveDurationType || d.fields.leaveDurationType==='FULL_DAY'));
}
export function newDraft(type: HintAction, hints: Record<string,string>): ActionDraft {
  const fields: Record<string,string> = {};
  for (const f of specs[type]) {
    const v = normalize(f,hints[f.key] ?? '');
    if (v !== null) fields[f.key]=v;
  }
  // Never retain an inverted date range as a completed draft.
  if (fields.startDate && fields.endDate && fields.endDate < fields.startDate) delete fields.endDate;
  return {type,fields};
}
export function nextField(d: ActionDraft) { return required(d).find(f=>!d.fields[f.key]); }
export function draftPrompt(d: ActionDraft): string {
  const f = nextField(d);
  if (!f) return ['Your draft is ready for review.', ...specs[d.type].filter(x=>d.fields[x.key]).map(x=>`${x.label}: ${d.fields[x.key]}`), 'Choose Prepare in AI Actions to review and preview. Nothing has been submitted.'].join('\n');
  const guidance = f.options ? ` Options: ${f.options.join(', ')}.` : f.kind==='date'?' Use YYYY-MM-DD.':'';
  return `What is the ${f.label}?${guidance} Reply with "${f.label}: your answer" or use the form. Type "cancel draft" to discard. Nothing has been submitted.`;
}
export function updateDraft(d: ActionDraft, message: string): {draft:ActionDraft; reply:string} | null {
  // Explicit labelled batches are atomic: reject unknown labels or invalid values.
  const lines = message.trim().split(/\r?\n/).filter(x=>x.trim());
  if (lines.length > 1) {
    let current = d;
    for (const line of lines) {
      if (!/^\s*[^:\n]{1,50}:/.test(line)) return null;
      const result = updateDraft(current, line.trim());
      if (!result || result.draft === current) return {draft:d,reply:'Check the supplied field names and values. No batch changes applied. Nothing has been submitted.'};
      current = result.draft;
    }
    return {draft:current,reply:draftPrompt(current)};
  }
  const m = message.match(/^([^:\n]{1,50}):\s*([^\r\n]+)$/);
  const next = nextField(d);
  // Plain replies are accepted only when they match the current structured field.
  // Free-text values require a label so unrelated questions are not captured.
  const label = m?.[1].trim().toLowerCase();
  const f = m ? specs[d.type].find(x=>x.label.toLowerCase()===label || (d.type==='LEAVE_REQUEST' && x.key==='leaveType' && label==='leave type')) : next;
  const plainLeave = !m && d.type==='LEAVE_REQUEST' && f?.key==='leaveType' && /^(?:casual|sick|annual|earned|paid|unpaid) leave$/i.test(message.trim());
  if (!f || (!m && !f.kind && !f.options && !plainLeave)) return null;
  const v = normalize(f,m ? m[2] : message);
  if (!m && v === null) return null;
  if (v===null) return {draft:d,reply:`Invalid ${f.label}. ${draftPrompt(d)}`};
  const fields = {...d.fields,[f.key]:v};
  if (fields.startDate && fields.endDate && fields.endDate < fields.startDate) return {draft:d,reply:'End date must be on or after start date. Please correct the date. Nothing has been submitted.'};
  const draft = {type:d.type,fields};
  return {draft,reply:draftPrompt(draft)};
}
