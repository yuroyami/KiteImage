// node run.mjs <root of page> <images dir> [path]
import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path'; import { createRequire } from 'node:module';
const { chromium } = createRequire('/opt/node22/lib/node_modules/')('playwright');
const [root, images, page = '/page.html'] = process.argv.slice(2);
const types = { html: 'text/html', js: 'text/javascript', mjs: 'text/javascript', wasm: 'application/wasm', jpg: 'image/jpeg', png: 'image/png', webp: 'image/webp', gif: 'image/gif', avif: 'image/avif', jxl: 'image/jxl', heic: 'image/heic' };
const server = http.createServer((q, r) => {
  const u = decodeURIComponent(q.url.split('?')[0]);
  const f = u.startsWith('/images/') ? path.join(images, path.basename(u)) : path.join(root, path.normalize(u));
  fs.readFile(f, (e, d) => { if (e) { r.writeHead(404); return r.end(); } r.writeHead(200, { 'content-type': types[f.split('.').pop()] || 'application/octet-stream' }); r.end(d); });
}).listen(0, '127.0.0.1', async () => {
  const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
  const p = await browser.newPage({ viewport: { width: 1000, height: 700 } });
  p.on('console', m => { if (m.type() === 'error') console.log('console error:', m.text()); }); p.on('pageerror', e => console.log('page error:', e.message));
  await p.goto(`http://localhost:${server.address().port}${page}`);
  try { await p.waitForFunction(() => globalThis.__done === true, null, { timeout: 180000 }); } catch (e) { console.log('timeout'); }
  console.log((await p.evaluate(() => globalThis.__out || [])).join('\n'));
  console.log('browser', browser.version());
  if (process.env.SHOT) await p.screenshot({ path: process.env.SHOT });
  await browser.close(); server.close();
});
