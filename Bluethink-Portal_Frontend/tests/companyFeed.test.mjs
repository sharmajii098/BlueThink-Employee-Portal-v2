import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import ts from 'typescript';
const code=readFileSync(new URL('../src/utils/companyFeed.ts',import.meta.url),'utf8');
const transformed=ts.transpileModule(code,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const { initials, timeAgo, linkParts, pollPercent, sizeText, avatarTone }=await import(`data:text/javascript;base64,${Buffer.from(transformed).toString('base64')}`);
const page=readFileSync(new URL('../src/pages/CompanyFeedPage.tsx',import.meta.url),'utf8');
test('only https links become links, trailing punctuation stays text',()=>{
  const parts=linkParts('Register: https://forms.example.com/bt-cricket. Also javascript:alert(1) and http://plain.example');
  assert.deepEqual(parts.filter(p=>p.href).map(p=>p.href),['https://forms.example.com/bt-cricket']);
  assert.equal(parts.map(p=>p.text).join(''),'Register: https://forms.example.com/bt-cricket. Also javascript:alert(1) and http://plain.example');
});
test('poll percentages never divide by zero',()=>{
  assert.equal(pollPercent(0,0),0); assert.equal(pollPercent(24,57),42); assert.equal(pollPercent(57,57),100);
});
test('time labels are short and stable',()=>{
  const now=Date.parse('2026-12-30T12:00:00Z');
  assert.equal(timeAgo('2026-12-30T11:59:30Z',now),'just now');
  assert.equal(timeAgo('2026-12-30T11:15:00Z',now),'45 min');
  assert.equal(timeAgo('2026-12-30T07:00:00Z',now),'5 h');
  assert.equal(timeAgo('2026-12-28T12:00:00Z',now),'2 d');
  assert.equal(timeAgo('not a date',now),'');
});
test('initials, sizes and avatar colours are predictable',()=>{
  assert.equal(initials('Krishna Kumar'),'KK'); assert.equal(initials('NITESH'),'N'); assert.equal(initials(''),'?');
  assert.equal(sizeText(18*1024*1024),'18 MB'); assert.equal(avatarTone('EMP0004'),avatarTone('EMP0004'));
});
test('media is fetched with the sign-in token, never as a bare URL',()=>{
  assert.match(page,/api\.get\(path, \{ responseType: "blob" \}\)/);
  assert.doesNotMatch(page,/src=\{`\/api\/feed/);
});
test('post text is rendered as text, never as HTML',()=>{
  assert.doesNotMatch(page,/dangerouslySetInnerHTML/);
  assert.match(page,/rel="noopener noreferrer"/);
});
test('video limit matches the server: 18 MB and 2 minutes',()=>{
  assert.match(page,/maxVideoBytes: 18 \* 1024 \* 1024/);
  assert.match(page,/maxVideoSeconds: 120/);
});

test("photo and video uploads are sent as files, not as JSON", () => {
  const page = readFileSync(new URL("../src/pages/CompanyFeedPage.tsx", import.meta.url), "utf8");
  const call = page.slice(page.indexOf('"/feed/media", form'), page.indexOf('"/feed/media", form') + 200);
  assert.match(call, /"Content-Type": "multipart\/form-data"/);
});
