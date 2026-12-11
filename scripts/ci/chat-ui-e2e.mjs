// Chat UI end-to-end smoke with accessibility check (M1.4: AC-FR-CHAT-016, AC-M1.4-05).
//
// Serves the production build (dist/chat-ui/browser) on 127.0.0.1:4200 and a deterministic stub of the
// RAG API on 127.0.0.1:8081 (the production environment's apiUrl), then drives headless Chrome over the
// DevTools protocol: a question is answered, an abstention is shown as such, a rate-limited request shows
// its code and retry delay. axe-core runs on the empty and the populated conversation; any critical
// violation fails the smoke. No model, provider or database is involved, and every request must stay on
// the loopback interface.
//
// Usage: node scripts/ci/chat-ui-e2e.mjs <chrome-binary> <dist-browser-dir> <axe.min.js> [<evidence.json>]
//        node scripts/ci/chat-ui-e2e.mjs --self-test <chrome-binary> <dist-browser-dir> <axe.min.js>
//        (negative self-test: a seeded page with critical violations must fail the axe gate)
// Environment: CHAT_E2E_NO_SANDBOX=1 adds --no-sandbox (only local content is loaded).
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { mkdtempSync, readFileSync, rmSync, writeFileSync, existsSync, statSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { extname, join, normalize, resolve, sep } from 'node:path';

const selfTest = process.argv[2] === '--self-test';
const [chrome, distDir, axePath, evidencePath] = process.argv.slice(selfTest ? 3 : 2);
if (!chrome || !distDir || !axePath) {
  console.error('usage: chat-ui-e2e.mjs <chrome> <dist-browser-dir> <axe.min.js> [evidence.json]');
  process.exit(2);
}
const root = resolve(distDir);
const APP = 'http://127.0.0.1:4200';
const ANSWER = 'Settlement runs at 18:00 UTC.';
const sleep = ms => new Promise(r => setTimeout(r, ms));
const failures = [];
const check = (ok, what) => { if (!ok) failures.push(what); console.log(`${ok ? 'PASS' : 'FAIL'} ${what}`); };

// --- static server for the production build (SPA fallback to index.html) ---
const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.ico': 'image/x-icon',
  '.json': 'application/json', '.svg': 'image/svg+xml', '.txt': 'text/plain' };
const web = createServer((req, res) => {
  const path = decodeURIComponent(new URL(req.url, APP).pathname);
  if (selfTest && path === '/axe-negative-fixture') {
    // Seeded critical violations: an image without a text alternative and a button without a name.
    res.writeHead(200, { 'Content-Type': 'text/html' });
    res.end('<!doctype html><html lang="en"><head><title>fixture</title></head><body><main><h1>Fixture</h1>'
      + '<img src="data:image/gif;base64,R0lGODlhAQABAAAAACw="><button></button></main></body></html>');
    return;
  }
  let file = normalize(join(root, path));
  if (!file.startsWith(root + sep) && file !== root) { res.writeHead(403).end(); return; }
  if (!existsSync(file) || statSync(file).isDirectory()) file = join(root, 'index.html');
  res.writeHead(200, { 'Content-Type': types[extname(file)] || 'application/octet-stream' });
  res.end(readFileSync(file));
});

// --- deterministic API stub ---
const apiRequests = [];
const api = createServer((req, res) => {
  const cors = { 'Access-Control-Allow-Origin': APP, 'Access-Control-Allow-Methods': 'POST',
    'Access-Control-Allow-Headers': 'Content-Type, X-API-Key', 'Access-Control-Expose-Headers': 'Retry-After' };
  if (req.method === 'OPTIONS') { res.writeHead(200, cors).end(); return; }
  let body = '';
  req.on('data', c => (body += c));
  req.on('end', () => {
    apiRequests.push({ method: req.method, url: req.url, apiKeyHeader: 'x-api-key' in req.headers, body });
    let query = '';
    try { query = JSON.parse(body).query || ''; } catch { /* invalid body */ }
    const json = (status, payload, extra = {}) => {
      res.writeHead(status, { ...cors, 'Content-Type': status >= 400 ? 'application/problem+json' : 'application/json', ...extra });
      res.end(JSON.stringify(payload));
    };
    if (req.method !== 'POST' || req.url !== '/api/rag/v1/ask') return json(404, { errorCode: 'NOT_FOUND' });
    if (query.includes('rate limit')) {
      return json(429, { status: 429, errorCode: 'RATE_LIMITED', detail: 'Too many requests for this API key.',
        correlationId: 'e2e-429' }, { 'Retry-After': '30' });
    }
    if (query.includes('unknown')) {
      return json(200, { query, response: '', processingTimeMs: 3, service: 'basic', status: 'NO_EVIDENCE',
        strategyId: 'basic-v1', correlationId: 'e2e-2', sources: [] });
    }
    return json(200, { query, response: ANSWER, processingTimeMs: 7, service: 'basic', status: 'ANSWERED',
      strategyId: 'basic-v1', correlationId: 'e2e-1', sources: [] });
  });
});

await new Promise(r => web.listen(4200, '127.0.0.1', r));
await new Promise(r => api.listen(8081, '127.0.0.1', r));
const api6 = createServer(api.listeners('request')[0]);
await new Promise(r => api6.once('error', () => r()).listen(8081, '::1', r)); // localhost may resolve to ::1

const profile = mkdtempSync(join(tmpdir(), 'chat-e2e-'));
const port = 9334;
const args = ['--headless=new', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, '--no-first-run',
  '--disable-extensions', '--disable-background-networking', '--disable-gpu', '--window-size=1280,900', 'about:blank'];
if (process.env.CHAT_E2E_NO_SANDBOX === '1') args.unshift('--no-sandbox');
const proc = spawn(chrome, args, { stdio: 'ignore' });

let ws;
const evidence = { checks: [], axe: {}, apiRequests, browserRequests: [], exceptions: [] };
try {
  let targets = [];
  for (let i = 0; i < 100 && !targets.some(t => t.type === 'page'); i++) {
    try { targets = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json(); } catch { await sleep(200); }
  }
  ws = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl);
  await new Promise(r => ws.addEventListener('open', r));
  let seq = 0;
  const pending = new Map();
  ws.addEventListener('message', ev => {
    const m = JSON.parse(ev.data);
    if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); return; }
    if (m.method === 'Runtime.exceptionThrown') evidence.exceptions.push(m.params.exceptionDetails.text);
    if (m.method === 'Network.requestWillBeSent') evidence.browserRequests.push(m.params.request.url);
  });
  const send = (method, params = {}) => new Promise(r => { const id = ++seq; pending.set(id, r); ws.send(JSON.stringify({ id, method, params })); });
  const evaluate = async (expression, awaitPromise = false) => {
    const m = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise });
    if (m.result.exceptionDetails) throw new Error(m.result.exceptionDetails.exception?.description || m.result.exceptionDetails.text);
    return m.result.result.value;
  };
  const waitFor = async (expression, what, ms = 10000) => {
    for (const end = Date.now() + ms; Date.now() < end; await sleep(100)) if (await evaluate(expression)) return true;
    throw new Error(`timed out waiting for ${what}`);
  };
  const ask = async question => {
    const before = await evaluate(`document.querySelectorAll('.message').length`);
    await evaluate(`document.querySelector('textarea').focus(), true`);
    await send('Input.insertText', { text: question });
    await send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13 });
    await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13 });
    await waitFor(`document.querySelectorAll('.message:not(:has(.typing-indicator))').length >= ${before + 2}`, 'the reply');
    return evaluate(`[...document.querySelectorAll('.message-text')].at(-1).textContent.trim()`);
  };
  const axeSource = readFileSync(axePath, 'utf8');
  const runAxe = async label => {
    // Measure the settled page: an entry animation in progress lowers the computed contrast.
    await waitFor(`document.getAnimations().every(a => a.playState !== 'running' || a.effect?.getTiming().iterations === Infinity)`,
      'entry animations to finish');
    await evaluate(`window.axe ? true : (eval(${JSON.stringify(axeSource)}), true)`);
    const result = await evaluate(`axe.run(document, { resultTypes: ['violations'] }).then(r => r.violations.map(v =>
      ({ id: v.id, impact: v.impact, nodes: v.nodes.length, help: v.help, targets: v.nodes.slice(0, 5).map(n => n.target.join(' ')) })))`, true);
    evidence.axe[label] = result;
    const critical = result.filter(v => v.impact === 'critical');
    check(critical.length === 0, `axe (${label}): 0 critical violations (found ${critical.length}: ${critical.map(v => v.id).join(', ')}; `
      + `all impacts: ${result.map(v => `${v.id}=${v.impact}`).join(', ') || 'none'})`);
  };

  await send('Runtime.enable');
  await send('Network.enable');
  await send('Page.enable');
  if (selfTest) {
    await send('Page.navigate', { url: APP + '/axe-negative-fixture' });
    await waitFor(`document.querySelector('h1')?.textContent === 'Fixture'`, 'the fixture');
    await runAxe('seeded negative fixture');
    const detected = failures.length > 0 && evidence.axe['seeded negative fixture'].some(v => v.impact === 'critical');
    failures.length = 0;
    check(detected, 'self-test: the axe gate rejects a page with critical violations');
    throw new Error(detected ? 'SELF_TEST_DONE' : 'self-test: the seeded violations were not detected');
  }
  await send('Page.navigate', { url: APP + '/' });
  await waitFor(`document.querySelector('h1')?.textContent.includes('Chat Interface')`, 'the title');
  check(true, 'production build renders the chat title');
  check(await evaluate(`document.querySelector('[role=log]')?.getAttribute('aria-live')`) === 'polite',
    'conversation is a polite live region');
  await runAxe('empty conversation');

  const answer = await ask('When does settlement run?');
  check(answer === ANSWER, `answer is shown (got: ${answer})`);
  const first = apiRequests.find(r => r.method === 'POST');
  check(first && JSON.parse(first.body).query === 'When does settlement run?', 'the question is posted as {"query": ...}');
  check(first && !first.apiKeyHeader, 'no X-API-Key header is sent when none is configured');

  const abstention = await ask('Tell me about an unknown topic');
  check(abstention.startsWith('No matching information was found'), `abstention is shown as such (got: ${abstention})`);

  const limited = await ask('Trigger the rate limit please');
  check(limited.includes('(RATE_LIMITED)') && limited.includes('retry in 30 seconds') && limited.includes('Reference: e2e-429'),
    `rate limit shows code, delay and reference (got: ${limited})`);
  check(await evaluate(`!document.querySelector('textarea').disabled`), 'input is enabled again after the error');

  await runAxe('populated conversation');
  check(evidence.exceptions.length === 0, `no uncaught page exceptions (${evidence.exceptions.length})`);
  const offLoopback = evidence.browserRequests.filter(u => !/^(https?:\/\/(127\.0\.0\.1|localhost|\[::1\])(:\d+)?\/|data:|about:|blob:)/.test(u));
  check(offLoopback.length === 0, `every browser request stays on loopback (${offLoopback.join(', ') || 'none elsewhere'})`);
} catch (e) {
  if (e.message !== 'SELF_TEST_DONE') check(false, `smoke aborted: ${e.message}`);
} finally {
  try { ws?.close(); } catch { /* closing */ }
  proc.kill();
  web.close(); api.close(); api6.close();
  await sleep(300);
  try { rmSync(profile, { recursive: true, force: true }); } catch { /* Chrome may still hold files */ }
}
evidence.failures = failures;
if (evidencePath) writeFileSync(evidencePath, JSON.stringify(evidence, null, 2));
const name = selfTest ? 'axe gate self-test' : 'chat UI E2E smoke';
console.log(failures.length ? `${name} FAILED (${failures.length})` : `${name} passed`);
process.exit(failures.length ? 1 : 0);
