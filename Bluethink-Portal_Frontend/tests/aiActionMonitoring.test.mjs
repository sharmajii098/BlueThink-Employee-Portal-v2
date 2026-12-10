import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = process.env.BLUETHINK_BACKEND_ROOT
  ? resolve(process.env.BLUETHINK_BACKEND_ROOT)
  : fileURLToPath(new URL('../../Bluethink-Portal-Backend/', import.meta.url));

const readBackend = name => readFileSync(
  join(root, 'src/main/java/EmployeeManagementSystem', name),
  'utf8'
);

const ui = readFileSync(new URL('../src/components/AiActionLauncher.tsx', import.meta.url), 'utf8');
const service = readBackend('service/AiActionService.java');
const store = readBackend('service/AiActionTokenStore.java');
const security = readBackend('config/SecurityConfig.java');
const repo = readBackend('repository/AiActionPreviewRepository.java');

test('uncertain confirmations are never automatically replayed', () => {
  assert.match(ui, /setRecoveryToken\(preview\.token\)/);
  assert.match(ui, /disabled=\{busy \|\| recoveryRequired\}/);
  assert.match(ui, /markUnverifiedAiAction\(session\?\.userId\)/);
  assert.match(ui, /\/ai\/actions\/status/);
  assert.doesNotMatch(ui, /await api\.post<Result>\("\/ai\/actions\/confirm"[\s\S]*?catch \([^)]*\) \{[\s\S]*?await api\.post<Result>\("\/ai\/actions\/confirm"/);
});

test('monitoring requires ADMIN at UI HTTP and service layers', () => {
  assert.match(ui, /role === "ADMIN" && <Box/);
  assert.match(security, /"\/api\/ai\/actions\/monitor",\s*"\/api\/ai\/actions\/diagnostics"(?:,\s*"\/api\/ai\/model-health")?\)\.hasRole\("ADMIN"\)/);
  assert.match(service, /if \(!"ROLE_ADMIN"\.equals\(me\.role\(\)\)\)/);
});

test('prepared consumed and committed states remain distinct', () => {
  assert.match(service, /case "PREPARED" -> "This preview has not been submitted/);
  assert.match(service, /"CONSUMED" -> "A submission was attempted/);
  assert.match(service, /case "COMMITTED" -> "The server recorded a receipt/);
  assert.match(store, /"CONSUMED"\.equals\(state\) && row\.getCommittedAt\(\) != null/);
  assert.match(ui, /Do not submit another draft until you inspect the originating module/);
});

test('confirmation requires consent ownership and atomic one-time consumption', () => {
  assert.match(service, /@Transactional\s+public Result confirm\(/);
  assert.match(service, /!Boolean\.TRUE\.equals\(confirmation\.confirmed\(\)\)/);
  assert.match(service, /tokenStore\.get\(token, me\.username\(\), me\.role\(\)\)/);
  assert.match(service, /!tokenStore\.consume\(token, me\.username\(\), me\.role\(\)\)/);
  assert.match(store, /@Transactional\(propagation = Propagation\.REQUIRES_NEW\)\s+public boolean consume/);
  assert.match(store, /previews\.consumeOnce\(digest\(token\), actor, role, Instant\.now\(\)\) == 1/);
});

test('valid business receipt and workflow commit atomically', () => {
  assert.match(service, /tokenStore\.recordCommit\(token, me\.username\(\), me\.role\(\), result\.reference\(\)\)/);
  assert.match(store, /@Transactional\(propagation = Propagation\.MANDATORY\)\s+public void recordCommit/);
  assert.match(store, /businessReference == null \|\| businessReference\.isBlank\(\)/);
  assert.match(store, /throw new IllegalStateException\("Invalid AI action business reference"\)/);
  assert.match(repo, /p\.state = 'CONSUMED' and p\.committedAt is null/);
  assert.match(service, /@Override public void afterCommit\(\) \{ audit\.record\(event, "SUCCESS"\); \}/);
  assert.match(ui, /recoveryStatus\?\.state === "COMMITTED"/);
  assert.match(ui, /Recorded commit receipts/);
});