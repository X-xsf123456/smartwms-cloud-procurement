import { preview } from 'vite'

const server = await preview({ preview: { host: '127.0.0.1', port: 4188, strictPort: true } })
process.env.WMS_URL = 'http://127.0.0.1:4188'
try {
  await import('./smoke.mjs')
} finally {
  await server.close()
}
