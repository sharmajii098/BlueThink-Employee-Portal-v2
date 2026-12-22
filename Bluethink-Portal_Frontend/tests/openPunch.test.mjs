import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import ts from 'typescript';
const code=ts.transpileModule(fs.readFileSync(new URL('../src/utils/openPunch.ts',import.meta.url),'utf8'),{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
const {findOpenPunch,logoutWarning,MAX_OVERNIGHT_HOURS}=await import('data:text/javascript;base64,'+Buffer.from(code).toString('base64'));
const at=text=>new Date(text).getTime();
const punch={date:'2026-12-21',checkInTime:'2026-12-21T14:03:47',checkOutTime:null,workingHours:null};
test('an open punch stays current after midnight',()=>{
  assert.equal(findOpenPunch([punch],'2026-12-22',at('2026-12-22T01:54:00')),punch);
});
test('a forgotten punch does not block the next day',()=>{
  assert.equal(findOpenPunch([punch],'2026-12-22',at('2026-12-22T09:30:00')),undefined);
});
test('closed and expired punches are not open',()=>{
  const now=at('2026-12-22T01:54:00');
  assert.equal(findOpenPunch([{...punch,checkOutTime:'19:00:00',workingHours:5}],'2026-12-22',now),undefined);
  assert.equal(findOpenPunch([{...punch,workingHours:0}],'2026-12-22',now),undefined);
});
test('browser and server use the same overnight limit',()=>{
  const java=fs.readFileSync(new URL('../../Bluethink-Portal-Backend/src/main/java/EmployeeManagementSystem/service/WorkSessionRules.java',import.meta.url),'utf8');
  assert.match(java,new RegExp(`MAX_OVERNIGHT_HOURS = ${MAX_OVERNIGHT_HOURS};`));
});
test('logout warns about open work only',()=>{
  assert.match(logoutWarning(true,true),/still punched in/);
  assert.match(logoutWarning(false,true),/work timer/);
  assert.equal(logoutWarning(false,false),null);
});
