// Static file server with the headers that SharedArrayBuffer and wasm streaming need. Usage: node serve.mjs <root> <port>
import { createServer } from 'node:http'
import { createReadStream, statSync } from 'node:fs'
import { join, extname, normalize } from 'node:path'
const [root, port] = [process.argv[2], Number(process.argv[3] ?? 8093)]
const types = { '.html': 'text/html', '.mjs': 'text/javascript', '.js': 'text/javascript', '.wasm': 'application/wasm', '.jpg': 'image/jpeg', '.png': 'image/png', '.webp': 'image/webp', '.avif': 'image/avif', '.gif': 'image/gif', '.jxl': 'image/jxl', '.heic': 'image/heic', '.json': 'application/json' }
createServer((req, res) => {
  const path = join(root, normalize(decodeURIComponent(new URL(req.url, 'http://x').pathname)))
  try {
    const s = statSync(path)
    if (!s.isFile()) throw 0
    res.writeHead(200, { 'content-type': types[extname(path)] ?? 'application/octet-stream', 'content-length': s.size, 'cross-origin-opener-policy': 'same-origin', 'cross-origin-embedder-policy': 'require-corp', 'cache-control': 'no-store' })
    createReadStream(path).pipe(res)
  } catch { res.writeHead(404); res.end('not found') }
}).listen(port, '127.0.0.1', () => console.log('listening ' + port))
