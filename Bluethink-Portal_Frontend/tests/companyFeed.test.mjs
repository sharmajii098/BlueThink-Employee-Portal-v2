import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import ts from 'typescript';
const code=readFileSync(new URL('../src/utils/companyFeed.ts',import.meta.url),'utf8');
const transformed=ts.transpileModule(code,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const { initials, timeAgo, linkParts, pollPercent, sizeText, avatarTone }=await import(`data:text/javascript;base64,${Buffer.from(transformed).toString('base64')}`);
const page=readFileSync(new URL('../src/pages/CompanyFeedPage.tsx',import.meta.url),'utf8')+readFileSync(new URL('../src/pages/feed/media.ts',import.meta.url),'utf8')+readFileSync(new URL('../src/pages/feed/FeedStories.tsx',import.meta.url),'utf8')+readFileSync(new URL('../src/pages/feed/MentionField.tsx',import.meta.url),'utf8')+readFileSync(new URL('../src/pages/feed/PhotoEditor.tsx',import.meta.url),'utf8');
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
  const media = readFileSync(new URL("../src/pages/feed/media.ts", import.meta.url), "utf8");
  const call = media.slice(media.indexOf('"/feed/media", form'), media.indexOf('"/feed/media", form') + 200);
  assert.match(call, /"Content-Type": "multipart\/form-data"/);
});

const feedUtils=await import(`data:text/javascript;base64,${Buffer.from(ts.transpileModule(readFileSync(new URL('../src/utils/companyFeed.ts',import.meta.url),'utf8'),{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText).toString('base64')}`);
test('mentions show names only for real people, hashtags become tags, links stay links',()=>{
  const parts=feedUtils.richParts('Thanks @EMP0002 and @ghost! #TeamLunch at https://x.in/a#b. Mail hr@bt.in #होली',{EMP0002:'Nitesh Sharma'});
  assert.deepEqual(parts.filter(p=>p.mention).map(p=>[p.mention,p.text]),[['EMP0002','@Nitesh Sharma']]);
  assert.deepEqual(parts.filter(p=>p.tag).map(p=>p.tag),['teamlunch','होली']);
  assert.deepEqual(parts.filter(p=>p.href).map(p=>p.href),['https://x.in/a#b']);
  assert.equal(parts.filter(p=>!p.mention).map(p=>p.text).join('').includes('@ghost'),true);
});
test('photo frames keep the photo shape within Instagram limits',()=>{
  assert.equal(feedUtils.fitRatio(1080,1350),0.8); assert.equal(feedUtils.fitRatio(1080,1920),0.8);
  assert.equal(feedUtils.fitRatio(4000,1000),1.91); assert.equal(feedUtils.fitRatio(1600,1200),1600/1200); assert.equal(feedUtils.fitRatio(0,0),1);
});
test('typing @ suggests people and picking one inserts the user id',()=>{
  assert.deepEqual(feedUtils.mentionQuery('Hello @kri',10),{start:6,query:'kri'});
  assert.equal(feedUtils.mentionQuery('mail hr@bt',10),null);
  const r=feedUtils.insertMention('Hello @kri today',6,10,'EMP0007'); assert.equal(r.text,'Hello @EMP0007 today'); assert.equal(r.caret,15);
});
test('crop keeps the chosen shape inside the photo',()=>{
  assert.deepEqual(feedUtils.cropRect(4000,3000,1),{sx:500,sy:0,sw:3000,sh:3000});
  assert.deepEqual(feedUtils.cropRect(4000,3000,1,1,-1,0),{sx:0,sy:0,sw:3000,sh:3000});
  assert.deepEqual(feedUtils.cropRect(4000,3000,null,2),{sx:1000,sy:750,sw:2000,sh:1500});
  assert.deepEqual(feedUtils.fitInside(4000,3000,2048),{w:2048,h:1536}); assert.deepEqual(feedUtils.fitInside(800,600,2048),{w:800,h:600});
});
test('filters change pixels; Normal leaves them alone; black & white is grey',()=>{
  const px=new Uint8ClampedArray([200,100,50,255]); feedUtils.applyFilter(px,feedUtils.PHOTO_FILTERS[0]); assert.deepEqual([...px],[200,100,50,255]);
  const bw=new Uint8ClampedArray([200,100,50,255]); feedUtils.applyFilter(bw,feedUtils.PHOTO_FILTERS.find(f=>f.key==='mono')); assert.equal(bw[0],bw[1]); assert.equal(bw[1],bw[2]); assert.equal(bw[3],255);
  assert.equal(feedUtils.reactionEmoji('CLAP'),'👏'); assert.equal(feedUtils.reactionEmoji(null),'❤️');
});

test('stories, saved posts, replies, reactions and profiles call the right server addresses',()=>{
  for (const s of ['/feed/stories','/view`','/viewers`','/save`','parentId','/comments/${c.id}/like`','{ reaction: r }','/feed/people','/feed/tags','author: v.value','tag: v.value','"SAVED"'])
    assert.ok(page.includes(s),`missing ${s}`);
});
test('photos are shrunk before upload and videos play muted until tapped',()=>{
  assert.match(page,/preparePhoto/); assert.match(page,/PHOTO_MAX_EDGE = 2048/);
  assert.match(page,/muted=\{!sound\}/); assert.match(page,/intersectionRatio >= 0\.6/);
});
