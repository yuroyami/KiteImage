// Opens a page in headless Chrome, evaluates `await window.run()` and prints what it returns. Usage: node chrome.mjs <url> [timeoutSeconds]
import { spawn } from 'node:child_process'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
const url = process.argv[2], limit = Number(process.argv[3] ?? 600) * 1000
const dir = mkdtempSync(join(process.env.PROFILE_DIR ?? tmpdir(), 'chrome-'))
const chrome = spawn(process.env.CHROME ?? '/usr/bin/google-chrome', ['--headless=new', '--no-sandbox', '--remote-debugging-port=0', `--user-data-dir=${dir}`, '--no-first-run', '--disable-background-networking', '--no-proxy-server', ...(process.env.CHROME_FLAGS ?? '').split(' ').filter(Boolean), 'about:blank'], { stdio: ['ignore', 'ignore', 'pipe'] })
const done = (code) => { chrome.kill('SIGKILL'); setTimeout(() => { try { rmSync(dir, { recursive: true, force: true }) } catch {} process.exit(code) }, 300) }
setTimeout(() => { console.error('timeout'); done(1) }, limit)
let err = ''
const ws = await new Promise((ok) => chrome.stderr.on('data', (d) => { err += d; const m = err.match(/ws:\/\/\S+/); if (m) ok(m[0]) }))
const port = new URL(ws).port
const tab = (await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()).find((t) => t.type === 'page')
const sock = new WebSocket(tab.webSocketDebuggerUrl)
await new Promise((ok) => (sock.onopen = ok))
let id = 0; const wait = new Map()
sock.onmessage = (m) => {
  const d = JSON.parse(m.data)
  if (d.id) { wait.get(d.id)?.(d); wait.delete(d.id) }
  else if (d.method === 'Runtime.consoleAPICalled') console.log(d.params.args.map((a) => a.value ?? a.description).join(' '))
  else if (d.method === 'Runtime.exceptionThrown') console.error('PAGE ERROR', d.params.exceptionDetails.exception?.description ?? d.params.exceptionDetails.text)
}
const send = (method, params = {}) => new Promise((ok) => { wait.set(++id, ok); sock.send(JSON.stringify({ id, method, params })) })
await send('Runtime.enable'); await send('Page.enable')
await send('Page.navigate', { url })
for (let i = 0; i < 200; i++) {
  const r = await send('Runtime.evaluate', { expression: 'typeof window.run' })
  if (r.result?.result?.value === 'function') break
  await new Promise((ok) => setTimeout(ok, 100))
}
const r = await send('Runtime.evaluate', { expression: 'window.run()', awaitPromise: true, returnByValue: true })
if (r.result?.exceptionDetails) { console.error('FAILED', r.result.exceptionDetails.exception?.description); done(1) }
else { const v = r.result?.result?.value; if (v !== undefined) console.log(typeof v === 'string' ? v : JSON.stringify(v)); done(0) }
