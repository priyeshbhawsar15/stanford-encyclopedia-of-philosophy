#!/usr/bin/env node
// Evaluates a JS expression in the app's reader WebView via Chrome DevTools Protocol.
//   node scripts/cdp.mjs 'Reader._state()'
import { execSync } from 'node:child_process';
const ADB = process.env.HOME + '/Android/Sdk/platform-tools/adb';
const pid = execSync(`${ADB} shell pidof app.philosophyreader`).toString().trim().split(' ')[0];
execSync(`${ADB} forward tcp:9333 localabstract:webview_devtools_remote_${pid}`);
const pages = await (await fetch('http://127.0.0.1:9333/json')).json();
const page = pages.find(p => p.url.includes('reader.html'));
if (!page) { console.error('no reader page', pages.map(p => p.url)); process.exit(1); }
const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise(r => ws.addEventListener('open', r));
const expr = process.argv[2];
ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { expression: expr, awaitPromise: true, returnByValue: true } }));
ws.addEventListener('message', (m) => {
  const d = JSON.parse(m.data);
  if (d.id !== 1) return;
  const r = d.result.result;
  console.log(d.result.exceptionDetails ? 'EXCEPTION ' + JSON.stringify(d.result.exceptionDetails.exception?.description) : JSON.stringify(r.value ?? r.description));
  ws.close(); process.exit(0);
});
