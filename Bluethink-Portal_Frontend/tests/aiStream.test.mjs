import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import ts from 'typescript';
const code=readFileSync(new URL('../src/utils/aiStream.ts',import.meta.url),'utf8');
const js=ts.transpileModule(code,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const { parseSse, allowedDownload, textBlocks, boldParts, streamFailure, orderedFields, speechText, ATTACH_ACCEPT, chatHistory }=await import(`data:text/javascript;base64,${Buffer.from(js).toString('base64')}`);
const context=readFileSync(new URL('../src/contexts/AiChatContext.tsx',import.meta.url),'utf8');
const parts=readFileSync(new URL('../src/components/AiAnswerParts.tsx',import.meta.url),'utf8');

test('events are read only when complete and split pieces are joined',()=>{
  const first=parseSse('event: status\ndata: {"text":"Thinking…"}\n\nevent: token\ndata: {"te');
  assert.deepEqual(first.events,[{event:'status',data:{text:'Thinking…'}}]);
  const second=parseSse(first.rest+'xt":"Hi"}\n\nevent: done\ndata: {"entryId":7}\n\n');
  assert.deepEqual(second.events.map(e=>e.event),['token','done']);
  assert.equal(second.events[1].data.entryId,7);
  assert.equal(second.rest,'');
});

test('unknown or damaged events are skipped',()=>{
  const r=parseSse('event: evil\ndata: {"x":1}\n\nevent: token\ndata: {broken\n\nevent: token\ndata: {"text":"ok"}\n\n');
  assert.deepEqual(r.events,[{event:'token',data:{text:'ok'}}]);
  assert.equal(parseSse('event: token\r\ndata: {"text":"a"}\r\n\r\n').events[0].data.text,'a');
});

test('only the portal report pages can be downloaded from an answer',()=>{
  assert.ok(allowedDownload('/ai/reports/attendance.pdf'));
  assert.ok(allowedDownload('/ai/v10/reports/detailed.xlsx'));
  assert.ok(allowedDownload('/ai/reports/overview.xlsx'));
  assert.ok(!allowedDownload('/salaries/monthly'));
  assert.ok(!allowedDownload('https://evil.example/ai/reports/attendance.pdf'));
  assert.ok(!allowedDownload('/ai/reports/attendance.pdf/../../salaries'));
});

test('answers get bold text and lists, never HTML',()=>{
  const blocks=textBlocks('You have **4** leaves:\n- Casual: 2\n- Sick: 2\n\n1. First\n2. Second\nDone');
  assert.deepEqual(blocks.map(b=>b.kind),['p','ul','ol','p']);
  assert.deepEqual(blocks[1].lines,['Casual: 2','Sick: 2']);
  assert.deepEqual(boldParts('You have **4** leaves'),[{text:'You have ',bold:false},{text:'4',bold:true},{text:' leaves',bold:false}]);
  assert.doesNotMatch(parts,/dangerouslySetInnerHTML/);
});

test('stream failures keep the retry-after wait and the provider code',()=>{
  const f=streamFailure(503,'PROVIDER_RATE_LIMIT',10);
  assert.equal(f.response.status,503);
  assert.equal(f.response.headers['retry-after'],'10');
  assert.equal(f.response.data.code,'PROVIDER_RATE_LIMIT');
});

test('the chat streams first, falls back to the plain endpoint, and confirm is a separate click',()=>{
  assert.match(context,/streamAiChat\(/);
  assert.match(context,/api\.post\("\/ai\/chat"/);
  assert.match(context,/\/ai\/capabilities/);
  assert.match(parts,/\/ai\/actions\/confirm/);
  assert.match(parts,/onClick=\{\(\) => void confirm\(\)\}/);
  assert.match(parts,/Nothing is submitted until you press Confirm\./);
});

test('card fields read in a natural order',()=>{
  const f=orderedFields({reason:'Family function',leaveDurationType:'FULL_DAY',endDate:'2027-01-05',leaveType:'Casual Leave',startDate:'2027-01-05',extra:'x',empty:''});
  assert.deepEqual(f.map(x=>x[0]),['startDate','endDate','leaveType','leaveDurationType','reason','extra']);
});

test('answers are read aloud without formatting marks, in Hindi when written in Hindi',()=>{
  assert.deepEqual(speechText('You have **4** leaves:\n- Casual: 2 #Leave'),{text:'You have 4 leaves:\nCasual: 2 Leave',lang:'en-IN'});
  assert.equal(speechText('आपकी **4** छुट्टियाँ बची हैं').lang,'hi-IN');
});

test('the chat accepts only the file types the server reads, and sends them with the question',()=>{
  assert.equal(ATTACH_ACCEPT,'.pdf,.docx,.xlsx,.csv,.txt,.md,.jpg,.jpeg,.png,.webp');
  const ctx=readFileSync(new URL('../src/contexts/AiChatContext.tsx',import.meta.url),'utf8');
  assert.match(ctx,/files\.map\(f => f\.id\)/);
  assert.match(ctx,/\/ai\/attachments/);
  const tools=readFileSync(new URL('../src/components/AiComposerTools.tsx',import.meta.url),'utf8');
  assert.match(tools,/\/ai\/transcribe/);
  assert.match(tools,/MAX_SECONDS = 120/);
});

test('tables in answers become real tables',()=>{
  const b=textBlocks('What you can do:\n| Area | What |\n|------|------|\n| Leave | Check **balance** |\n| Feed | Post |\nDone');
  assert.deepEqual(b.map(x=>x.kind),['p','table','p']);
  assert.deepEqual(b[1].rows,[['Area','What'],['Leave','Check **balance**'],['Feed','Post']]);
});

test('the chat so far goes with each question so follow-ups keep their details',()=>{
  const h=chatHistory([{role:'user',text:'apply leave tomorrow'},{role:'assistant',text:'Which type?'},{role:'assistant',text:'',streaming:true}]);
  assert.deepEqual(h,[{role:'user',text:'apply leave tomorrow'},{role:'assistant',text:'Which type?'}]);
  assert.equal(chatHistory(Array.from({length:20},(_,i)=>({role:'user',text:'q'+i}))).length,8);
  const tools=readFileSync(new URL('../src/components/AiComposerTools.tsx',import.meta.url),'utf8');
  assert.match(tools,/\/ai\/transcribe\?language=\$\{lang\}/);
});

test('HR insights show for HR, Admin and managers only, with the reasons behind each item',()=>{
  const page=readFileSync(new URL('../src/pages/BlueThinkChatPage.tsx',import.meta.url),'utf8');
  const panel=readFileSync(new URL('../src/components/AiInsightsPanel.tsx',import.meta.url),'utf8');
  assert.match(page,/\(role === "HR" \|\| role === "ADMIN" \|\| role === "MANAGER"\) && <AiInsightsPanel role=\{role\} \/>/);
  assert.match(panel,/a\.reasons\.map/);
  assert.match(panel,/\/ai\/insights\/today/);
  assert.match(panel,/\/ai\/insights\/summary/);
});
