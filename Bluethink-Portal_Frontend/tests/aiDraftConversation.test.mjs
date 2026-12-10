import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import ts from 'typescript';
const src=readFileSync(new URL('../src/utils/aiDraftConversation.ts',import.meta.url),'utf8');
const js=ts.transpileModule(src,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const {newDraft,updateDraft,nextField,draftPrompt}=await import(`data:text/javascript;base64,${Buffer.from(js).toString('base64')}`);
const fill=(d,...answers)=>answers.reduce((draft,a)=>{const r=updateDraft(draft,a);assert.ok(r,a);return r.draft;},d);
test('leave conversation retains explicit fields across turns',()=>{
  const d=fill(newDraft('LEAVE_REQUEST',{}),'2026-12-07','2026-12-08','full day','leave category: Casual Leave','reason: Family event');
  assert.equal(nextField(d),undefined);assert.equal(d.fields.reason,'Family event');assert.match(draftPrompt(d),/Nothing has been submitted/);
});
test('half-day category not required',()=>{const d=fill(newDraft('LEAVE_REQUEST',{}),'2026-12-07','2026-12-07','FIRST_HALF','reason: Appointment');assert.equal(nextField(d),undefined);});
test('invalid calendar date and inverted ranges cannot complete',()=>{const d=newDraft('LEAVE_REQUEST',{startDate:'2026-12-07',endDate:'2026-12-06'});assert.equal(nextField(d).key,'endDate');assert.equal(updateDraft(d,'2026-02-30'),null);assert.equal(updateDraft(d,'end date: 2026-12-05').draft,d);});
test('timesheet fields accumulate without guessing',()=>{const d=fill(newDraft('TIMESHEET_ENTRY',{}),'2026-12-04','7.5','WFH','work summary: Reports');assert.equal(nextField(d),undefined);assert.equal(d.fields.hoursWorked,'7.5');});
test('expense fields accumulate',()=>{const d=fill(newDraft('EXPENSE_CLAIM',{}),'Travel','250.50','2026-12-04','purpose: Taxi');assert.equal(nextField(d),undefined);});
test('HR fields accumulate',()=>{const d=fill(newDraft('HR_SERVICE_REQUEST',{}),'DOCUMENTS','subject: Letter','details: Request letter','HIGH');assert.equal(nextField(d),undefined);});
test('support fields accumulate',()=>{const d=fill(newDraft('SUPPORT_TICKET',{}),'subject: Laptop','issue: Display is blank','HARDWARE','MEDIUM');assert.equal(nextField(d),undefined);});
test('overtime fields accumulate',()=>{const d=fill(newDraft('OVERTIME_REQUEST',{}),'2026-12-04','2','comp off','reason: Release');assert.equal(nextField(d),undefined);});
test('review decisions and identities cannot be collected',()=>{for(const t of ['REVIEW_LEAVE','REVIEW_TIMESHEET']) {const d=newDraft(t,{recordId:'1',decision:'APPROVED'});assert.deepEqual(d.fields,{});assert.equal(updateDraft(d,'decision: APPROVED'),null);}});
test('unrelated questions are not silently captured as free text',()=>{const d=newDraft('SUPPORT_TICKET',{});assert.equal(updateDraft(d,'What is my attendance today?'),null);assert.equal(updateDraft(d,'role: ADMIN'),null);});
test('invalid numbers and categories are not stored',()=>{const d=newDraft('EXPENSE_CLAIM',{category:'wrong',amount:'-1'});assert.deepEqual(d.fields,{});assert.equal(updateDraft(d,'expense category: wrong').draft,d);});
test('explicit correction replaces only one field',()=>{const d=newDraft('TIMESHEET_ENTRY',{date:'2026-12-04',hoursWorked:'8',workMode:'OFFICE'});const r=updateDraft(d,'hours worked: 6');assert.equal(r.draft.fields.hoursWorked,'6');assert.equal(r.draft.fields.date,d.fields.date);assert.equal(d.fields.hoursWorked,'8');});

const intentSrc=readFileSync(new URL('../src/utils/aiActionIntent.ts',import.meta.url),'utf8');
const intentJs=ts.transpileModule(intentSrc,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const {actionIntent,actionPermissionMessage}=await import(`data:text/javascript;base64,${Buffer.from(intentJs).toString('base64')}`);
test('role-aware draft routing is retained for all four roles',()=>{
  for(const role of ['ADMIN','HR','MANAGER','EMPLOYEE']) assert.equal(actionIntent('I need leave',role),'LEAVE_REQUEST');
  assert.equal(actionIntent('submit timesheet','ADMIN'),null);
  assert.match(actionPermissionMessage('submit timesheet','ADMIN'),/cannot submit/);
  assert.equal(actionIntent('approve leave requests','EMPLOYEE'),null);
  assert.equal(actionIntent('approve leave requests','MANAGER'),'REVIEW_LEAVE');
  assert.equal(actionIntent('apply for leave','UNKNOWN'),null);
});
test('natural leave phrases do not turn policy or negation into a draft',()=>{
  for(const q of ['I want to apply leave','I want to take leave','I need leave','please apply for leave']) assert.equal(actionIntent(q,'EMPLOYEE'),'LEAVE_REQUEST');
  for(const q of ['I do not want to apply for leave','what is the leave policy','leave balance','how many leave days']) assert.equal(actionIntent(q,'EMPLOYEE'),null);
});
test('optional references can be collected without becoming required',()=>{
  const d=newDraft('OVERTIME_REQUEST',{project:'Portal'});assert.equal(d.fields.project,'Portal');
  const r=updateDraft(d,'project: New portal');assert.equal(r.draft.fields.project,'New portal');
});

test('leave type alias and plain category work',()=>{
 const d=newDraft('LEAVE_REQUEST',{startDate:'2026-12-07',endDate:'2026-12-08',leaveDurationType:'FULL_DAY'});
 for(const answer of ['leave type: Casual leave','Casual leave']) assert.equal(updateDraft(d,answer).draft.fields.leaveType,'Casual leave');
 assert.equal(updateDraft(d,'What is SEO?'),null);
});
test('labelled batch retains all fields, rejects invalid batch atomically',()=>{
 const d=newDraft('LEAVE_REQUEST',{});
 const r=updateDraft(d,'start date: 2026-12-07\nend date: 2026-12-08\nduration: Full day\nleave type: Casual leave\nreason: Family function');
 assert.equal(nextField(r.draft),undefined);assert.match(r.reply,/Family function/);
 assert.equal(updateDraft(d,'start date: 2026-12-07\nend date: 2026-02-30').draft,d);
});
test('natural leave request is routed without broadening permissions',()=>{
 assert.equal(actionIntent('I need casual leave from 7 to 8 December 2026 for a family function','EMPLOYEE'),'LEAVE_REQUEST');
 assert.equal(actionIntent('I do not need casual leave','EMPLOYEE'),null);
});

test('natural date replies and explicit duration remain in draft',()=>{
 const d=fill(newDraft('LEAVE_REQUEST',{}),'start date: 10 December 2026','11 Dec 2026','duration: FULL_DAY','leave type: Casual leave','reason: Family function');
 assert.equal(nextField(d),undefined); assert.equal(d.fields.startDate,'2026-12-10'); assert.equal(d.fields.endDate,'2026-12-11');
});

const hintSrc=readFileSync(new URL('../src/utils/aiActionHints.ts',import.meta.url),'utf8');
const hintJs=ts.transpileModule(hintSrc,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const {suggestActionFields}=await import(`data:text/javascript;base64,${Buffer.from(hintJs).toString('base64')}`);
test('exact live request flows through intent, extraction and completed draft',()=>{
 for(const message of [
 'I want to apply for casual leave from 10 December 2026 to 11 December 2026 for a family function. Both days are full days.',
 'I want to apply for Casual Leave from 2026-12-10 to 2026-12-11. Duration: Full day. Reason: Family function.'
 ]) {
  const type=actionIntent(message,'EMPLOYEE'); assert.equal(type,'LEAVE_REQUEST');
  const d=newDraft(type,suggestActionFields(message,type)); assert.equal(nextField(d),undefined); assert.match(draftPrompt(d),/ready for review/);
 }
});
test('partial natural request accepts duration follow-up without losing dates',()=>{
 const message='I want to apply for casual leave from 10 Dec 2026 to 11 Dec 2026 for a family function';
 const type=actionIntent(message,'EMPLOYEE'); const d=newDraft(type,suggestActionFields(message,type));
 assert.equal(nextField(d).key,'leaveDurationType');
 for(const answer of ['duration: FULL_DAY','FULL_DAY','full day']) {
  const r=updateDraft(d,answer); assert.equal(nextField(r.draft),undefined); assert.equal(r.draft.fields.startDate,'2026-12-10');
 }
});

test('live employee requests route and retain explicit business details',async()=>{
 const {suggestDraftFields}=await import(`data:text/javascript;base64,${Buffer.from(hintJs).toString('base64')}`);
 const cases=[
 ['I want to submit a timesheet for 8 hours on 7 December 2026.','TIMESHEET_ENTRY',{date:'2026-12-07',hoursWorked:'8'},'workMode'],
 ['I want to claim INR 1500 for office travel on 7 December 2026.','EXPENSE_CLAIM',{amount:'1500',expenseDate:'2026-12-07',category:'Travel',description:'office travel'},undefined],
 ['I want to raise a support ticket because my office laptop is not working.','SUPPORT_TICKET',{description:'my office laptop is not working.',subject:'my office laptop is not working.'},'category'],
 ['I want to request an employment verification letter from HR.','HR_SERVICE_REQUEST',{category:'DOCUMENTS',subject:'employment verification letter'},'priority'],
 ['I want to request overtime for 2 hours on 7 December 2026.','OVERTIME_REQUEST',{workDate:'2026-12-07',hours:'2'},'compensationMode']
 ];
 for(const [message,expected,fields,next] of cases){
  const type=actionIntent(message,'EMPLOYEE');assert.equal(type,expected);
  const d=newDraft(type,suggestDraftFields(message,type));
  for(const [key,value] of Object.entries(fields)) assert.equal(d.fields[key],value,key);
  assert.equal(nextField(d)?.key,next);
  assert.match(draftPrompt(d),/Nothing has been submitted/);
 }
});
test('expanded requests preserve negation, read-only intent and role guards',()=>{
 for(const q of ['I do not want to raise a support ticket because my laptop is not working','I want to claim INR 1500 but do not submit','What is the expense policy?','I already submitted my expense','I want to cancel a support ticket']) assert.equal(actionIntent(q,'EMPLOYEE'),null,q);
 assert.equal(actionIntent('I want to claim INR 1500 for office travel','UNKNOWN'),null);
 assert.equal(actionIntent('I want to submit a timesheet for 8 hours on 7 December 2026.','ADMIN'),null);
 assert.equal(actionIntent('approve leave requests','EMPLOYEE'),null);
});
test('shared dates reject invalid or ambiguous work dates',()=>{
 for(const [type,key] of [['TIMESHEET_ENTRY','date'],['OVERTIME_REQUEST','workDate'],['EXPENSE_CLAIM','expenseDate']]) {
  assert.equal(suggestActionFields('on 30 February 2026',type)[key],undefined);
  assert.equal(suggestActionFields('on 7 December 2026 or 8 December 2026',type)[key],undefined);
  assert.equal(suggestActionFields('on 7 Dec 2026',type)[key],'2026-12-07');
 }
});
test('bare draft commands do not invent business descriptions',async()=>{
 const {suggestDraftFields}=await import(`data:text/javascript;base64,${Buffer.from(hintJs).toString('base64')}`);
 for(const [type,message] of [['EXPENSE_CLAIM','claim expense'],['HR_SERVICE_REQUEST','create HR request'],['SUPPORT_TICKET','raise support ticket']]) assert.deepEqual(suggestDraftFields(message,type),{});
});

test('exact inline timesheet mode and summary survive punctuation',()=>{
 const q='I want to submit a timesheet for 8 hours on 7 December 2026. Work mode: OFFICE. Work summary: Project work.';
 const d=newDraft('TIMESHEET_ENTRY',suggestActionFields(q,'TIMESHEET_ENTRY'));
 assert.equal(d.fields.workMode,'OFFICE'); assert.equal(d.fields.taskDescription,'Project work.'); assert.equal(nextField(d),undefined);
});
test('standalone and labelled work modes normalize only within the active draft',()=>{
 const d=newDraft('TIMESHEET_ENTRY',{date:'2026-12-07',hoursWorked:'8'});
 for(const [input,expected] of [['office','OFFICE'],['work mode: OFFICE.','OFFICE'],['work from home','WFH'],['working from home','WFH'],['work from office','OFFICE'],['working from office','OFFICE'],['hybrid working','HYBRID']]) {
  const r=updateDraft(d,input); assert.equal(r.draft.fields.workMode,expected); assert.equal(nextField(r.draft).key,'taskDescription');
 }
 assert.equal(updateDraft(d,'not office'),null);
});
