import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = name => readFileSync(new URL(`../src/${name}`, import.meta.url), 'utf8');
const widget = read('components/AiChatWidget.tsx');
const page = read('pages/BlueThinkChatPage.tsx');
const context = read('contexts/AiChatContext.tsx');
const routes = read('App.tsx');

test('resize toggles the existing popup instead of opening a separate route or blank screen', () => {
  assert.match(widget, /const \[maximized, setMaximized\] = useState\(false\)/);
  assert.match(widget, /function toggleSize\(\) \{[\s\S]*?setMaximized\(current => !current\)/);
  assert.match(widget, /<Dialog open=\{open\} onClose=\{minimize\} fullScreen=\{maximized\}/);
  assert.match(widget, /onClick=\{toggleSize\}/);
  assert.match(widget, /aria-label=\{maximized \? "Restore AI chat size" : "Maximize AI chat"\}/);
  const handler = widget.match(/function toggleSize\(\)\s*\{([^{}]*)\}/);
  assert.ok(handler);
  assert.match(handler[1], /setMaximized\(current => !current\)/);
  assert.doesNotMatch(handler[1], /navigate\s*\(|resetChat\s*\(|setOpen\s*\(|sendMessage\s*\(/);
  assert.match(widget, /onClick=\{toggleSize\}/);
  assert.match(widget, /navigate\(`\/\$\{role\.toLowerCase\(\)\}\/ai-assistant`\)/);
});

test('maximize, minimize and restore retain the shared prompt and conversation', () => {
  const binding = widget.match(/const\s*\{([^}]+)\}\s*=\s*useAiChat\(\)/);
  assert.ok(binding);
  const fields = binding[1].split(',').map(x => x.trim());
  for (const field of ['messages','prompt','setPrompt','busy','error','cooldownSeconds','sendMessage','resetChat','cancelMessage']) {
    assert.ok(fields.includes(field), `Missing shared context field: ${field}`);
  }
  assert.match(widget, /value=\{prompt\}/);
  assert.match(widget, /onChange=\{event => setPrompt\(event\.target\.value\)\}/);
  assert.match(widget, /\{messages\.map\(message =>/);
  assert.match(widget, /function minimize\(\) \{[\s\S]*?setOpen\(false\);[\s\S]*?setMaximized\(false\);/);
  for (const name of ['toggleSize','minimize']) {
    const handler = widget.match(new RegExp(`function ${name}\\(\\)\\s*\\{([^{}]*)\\}`));
    assert.ok(handler);
    assert.doesNotMatch(handler[1], /resetChat\s*\(|setPrompt\s*\(|setMessages\s*\(|cancelMessage\s*\(/);
  }
  const provider = context.match(/<AiChatContext\.Provider\s+value=\{\{([\s\S]*?)\}\}/);
  assert.ok(provider, 'Shared context provider must exist');
  const providerFields = provider[1];
  for (const field of ['messages','setMessages','prompt','setPrompt','busy','error','sendMessage','resetChat','cancelMessage']) {
    const property = new RegExp(`(?:^|,)\\s*${field}\\s*(?=,|:|$)`);
    assert.match(providerFields, property, `Provider must expose ${field}`);
  }
  assert.match(providerFields, /setMessages:\s*value\s*=>\s*\{\s*intentContext\.current\s*=\s*null;\s*setActionDraft\(null\);\s*setMessages\(value\);\s*\}/);
  assert.match(context, /function resetChat\(\) \{[\s\S]*?setMessages\(\[\]\); setPrompt\(""\)/);
});

test('new AI conversations have empty message areas and empty composer drafts', () => {
  assert.doesNotMatch(widget, /How can I help\?|Show my support tickets|Show my expense claims|Show my training enrollments/);
  assert.doesNotMatch(page, /How can I help you today\?|Suggested for your role|bt-ai-topic-grid|portalTopics|showAllTopics/);
  assert.match(widget, /\{messages\.map\(message =>/);
  assert.match(page, /\{messages\.map\(\(message\) =>/);
  assert.match(context, /const \[messages, setMessages\] = useState<AiMessage\[]>\(\[\]\)/);
  assert.match(context, /const \[prompt, setPrompt\] = useState\(""\)/);
});

test('full-page assistant can render the Stop button during a pending request', () => {
  assert.match(page, /import \{[^}]*\bButton\b[^}]*\} from "@mui\/material"/);
  assert.match(page, /\{busy && <Button[^>]*onClick=\{cancelMessage\}/);
  assert.match(routes, /path=\{`\$\{b\}\/ai-assistant`\}[\s\S]*?element=\{<BlueThinkChatPage \/>\}/);
});
