import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import ts from 'typescript';
const src=readFileSync(new URL('../src/utils/aiConversation.ts',import.meta.url),'utf8');
const js=ts.transpileModule(src,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const {completedIntent,resolveFollowUp,reportDownload}=await import(`data:text/javascript;base64,${Buffer.from(js).toString('base64')}`);
test('public example follow-up carries topic only, never answer',()=>{
 const p=completedIntent('What is AI?','General knowledge (not company policy): artificial intelligence\nSynthetic response');
 assert.deepEqual(p,{kind:'public',topic:'artificial intelligence'});
 assert.equal(resolveFollowUp('Give me an example',p),'Give an example of artificial intelligence.');
 assert.equal(resolveFollowUp('Explain it again',p),'Explain artificial intelligence.');
 assert.equal(resolveFollowUp('Show my attendance today',p),'Show my attendance today');
 assert.equal(reportDownload('Download it as PDF',p),null);
});
test('unexpected headers and unavailable answers do not create public context',()=>{
 assert.equal(completedIntent('What is AI?','General knowledge (not company policy): topic: secret\nanything'),null);
 assert.equal(completedIntent('What is AI?','The general knowledge answer could not be displayed safely.'),null);
});
test('existing report and policy followups remain intact',()=>{
 assert.equal(resolveFollowUp('Yesterday',{kind:'company'}),'company attendance yesterday');
 assert.equal(resolveFollowUp('Does it require approval?',{kind:'annual'}),'Does annual leave require manager approval?');
 assert.deepEqual(reportDownload('Download it as PDF',{kind:'report',from:'2026-12-01',to:'2026-12-04'}),{format:'pdf',from:'2026-12-01',to:'2026-12-04'});
});

test('reported practical examples retain only the previous public topic',()=>{
 for(const topic of ['digital marketing','search engine optimization']) {
  const p=completedIntent('What is '+topic+'?','General knowledge (not company policy): '+topic+'\nAnswer');
  assert.equal(resolveFollowUp('Give me a practical example.',p),'Give an example of '+topic+'.');
 }
 assert.equal(resolveFollowUp('Give me a practical example.',null),'Give me a practical example.');
});
test('personal read-only queries normalize without changing scope',()=>{
 assert.equal(resolveFollowUp('What is my remaining leave balance?',null),'my leave balance');
 assert.equal(resolveFollowUp('Show my attendance for today.',null),'my attendance today');
 assert.equal(resolveFollowUp('Show another employee attendance for today.',null),'Show another employee attendance for today.');
});

test('live attendance aliases retain server scope and distinguish daily from open intervals',()=>{
 for(const q of ["Show today's attendance report.","Show today’s attendance report.","Generate attendance report for today."]) assert.equal(resolveFollowUp(q,null),'attendance report today');
 assert.equal(resolveFollowUp('How many employees checked in today?',null),'company attendance today');
 assert.equal(resolveFollowUp('How many employees in my team checked in today?',null),'my team attendance today');
 assert.equal(resolveFollowUp('How many employees are currently checked in?',null),'how many employees are checked in today');
 assert.equal(resolveFollowUp('Show attendance report for this week',null),'attendance report this week');
 assert.equal(resolveFollowUp('Show another employee attendance report',null),'Show another employee attendance report');
 for(const scope of ['Company','Direct team','Personal']) {
  const p=completedIntent('attendance report today',scope+' recorded attendance 2026-12-07 to 2026-12-07:\nPRESENT: 1');
  assert.deepEqual(reportDownload('Download it as PDF',p),{format:'pdf',from:'2026-12-07',to:'2026-12-07'});
  assert.deepEqual(reportDownload('Download it in Excel',p),{format:'xlsx',from:'2026-12-07',to:'2026-12-07'});
 }
 assert.equal(completedIntent('attendance report today','You are not authorized for this summary.'),null);
});


test('team attendance followups retain team scope',()=>{
 const context=completedIntent(
  'my team attendance today',
  'Direct reports with recorded attendance intervals today: 3'
 );
 assert.deepEqual(context,{kind:'team'});
 for(const period of ['today','yesterday','this week','this month']){
  assert.equal(
   resolveFollowUp('What about '+period+'?',context),
   'my team attendance '+period
  );
 }
 const followup=completedIntent(
  'my team attendance yesterday',
  'Direct team recorded attendance 2026-12-06:\nPRESENT: 3'
 );
 assert.deepEqual(followup,{kind:'team'});
 assert.equal(
  resolveFollowUp('And this week?',followup),
  'my team attendance this week'
 );
 assert.equal(
  completedIntent('my team attendance today','You are not authorized for this summary.'),
  null
 );
});
