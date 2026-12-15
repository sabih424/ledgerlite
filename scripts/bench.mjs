// Measures LedgerLite against a running stack (docker compose up): import throughput,
// re-import deduplication, and API latency. Writes results/bench.json. Every number in RESULTS.md comes from here.
//
//   node scripts/bench.mjs [--rows 100000] [--requests 2000] [--concurrency 8] [--base http://localhost:8081]
import { mkdirSync, writeFileSync } from 'node:fs'
import os from 'node:os'

const arg = (name, dflt) => {
  const i = process.argv.indexOf(`--${name}`)
  return i > 0 ? process.argv[i + 1] : dflt
}
const ROWS = Number(arg('rows', 100000))
const REQUESTS = Number(arg('requests', 2000))
const CONCURRENCY = Number(arg('concurrency', 8))
const BASE = arg('base', 'http://localhost:8081')
const BAD_EVERY = 200 // one malformed row in every 200, to exercise the error path

// Deterministic PRNG so every run imports the same file.
let seed = 42
const rand = () => ((seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648)
const pick = (xs) => xs[Math.floor(rand() * xs.length)]

const merchants = [
  ['NO FRILLS #', -2000, -15000], ['LOBLAWS #', -1500, -20000], ['METRO #', -800, -9000],
  ['TIM HORTONS #', -150, -1500], ['STARBUCKS #', -300, -1200], ['UBER EATS TORONTO', -1500, -6000],
  ['PRESTO AUTOLOAD', -1000, -5000], ['GO TRANSIT', -500, -1500], ['UBER TRIP ', -900, -4500],
  ['TORONTO HYDRO', -4000, -12000], ['ROGERS WIRELESS', -5000, -9000], ['NETFLIX.COM', -1699, -1699],
  ['CINEPLEX #', -1300, -4000], ['AMAZON.CA', -1000, -25000], ['PAYROLL ACME INC', 150000, 250000],
  ['SHOPPERS DRUG MART #', -500, -6000], ['CORNER STORE ', -200, -3000], ['ETRANSFER ', -2000, 20000],
]

function makeCsv(n) {
  const lines = ['date,description,amount']
  for (let i = 0; i < n; i++) {
    if (i % BAD_EVERY === BAD_EVERY - 1) { lines.push('2026-02-30,BROKEN ROW,-1.00'); continue }
    const [name, lo, hi] = pick(merchants)
    const month = 1 + Math.floor(rand() * 12)
    const day = 1 + Math.floor(rand() * 28)
    const cents = Math.round(lo + rand() * (hi - lo))
    const amt = (cents < 0 ? '-' : '') + (Math.abs(cents) / 100).toFixed(2)
    const desc = /[# ]$/.test(name) ? name + Math.floor(rand() * 900 + 100) : name
    const quoted = desc.includes(',') ? `"${desc}"` : desc
    lines.push(`2026-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')},${quoted},${amt}`)
  }
  return lines.join('\n') + '\n'
}

async function importCsv(csv) {
  const form = new FormData()
  form.append('file', new Blob([csv], { type: 'text/csv' }), 'bench.csv')
  const t0 = performance.now()
  const res = await fetch(`${BASE}/api/imports`, { method: 'POST', body: form })
  const ms = performance.now() - t0
  if (res.status !== 201) throw new Error(`import failed: ${res.status} ${await res.text()}`)
  return { ms, body: await res.json() }
}

const pct = (sorted, p) => sorted[Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1)]

async function latency(label, urlFor) {
  const times = []
  let next = 0
  let errors = 0
  const worker = async () => {
    while (next < REQUESTS) {
      const i = next++
      const t0 = performance.now()
      const res = await fetch(urlFor(i))
      await res.arrayBuffer()
      times.push(performance.now() - t0)
      if (!res.ok) errors++
    }
  }
  // warm-up (JIT, connection pool) is excluded from the measurement
  for (let i = 0; i < 100; i++) await (await fetch(urlFor(i))).arrayBuffer()
  const t0 = performance.now()
  await Promise.all(Array.from({ length: CONCURRENCY }, worker))
  const wall = performance.now() - t0
  times.sort((a, b) => a - b)
  const r = {
    endpoint: label, requests: times.length, concurrency: CONCURRENCY, errors,
    p50_ms: +pct(times, 50).toFixed(2), p95_ms: +pct(times, 95).toFixed(2), p99_ms: +pct(times, 99).toFixed(2),
    max_ms: +times.at(-1).toFixed(2), throughput_rps: +(times.length / (wall / 1000)).toFixed(0),
  }
  console.log(r)
  return r
}

const health = await fetch(`${BASE}/actuator/health`).then((r) => r.json()).catch(() => null)
if (health?.status !== 'UP') throw new Error(`API not up at ${BASE}; run docker compose up -d first`)
const before = await fetch(`${BASE}/api/transactions?month=2026-01&size=1`).then((r) => r.json())
if (before.total > 0) console.warn('warning: database is not empty; run docker compose down -v first for a clean measurement')

const csv = makeCsv(ROWS)
console.log(`generated ${ROWS} rows (${(csv.length / 1e6).toFixed(1)} MB)`)
const first = await importCsv(csv)
console.log('first import', first.ms.toFixed(0), 'ms', first.body)
const second = await importCsv(csv)
console.log('re-import', second.ms.toFixed(0), 'ms', second.body)

const months = Array.from({ length: 12 }, (_, i) => `2026-${String(i + 1).padStart(2, '0')}`)
const summary = await latency('GET /api/summary', (i) => `${BASE}/api/summary?month=${months[i % 12]}`)
const txns = await latency('GET /api/transactions (page of 50)', (i) =>
  `${BASE}/api/transactions?month=${months[i % 12]}&size=50&page=${i % 10}`)

const valid = first.body.rowsTotal - first.body.rejected
const result = {
  measured_at: new Date().toISOString(),
  environment: {
    cpu: os.cpus()[0].model, cores: os.cpus().length, ram_gb: Math.round(os.totalmem() / 2 ** 30),
    os: `${os.type()} ${os.release()}`, node: process.version,
    note: 'API, PostgreSQL 17 and this script on one machine; API and DB in Docker Desktop (WSL2)',
  },
  import: {
    rows_in_file: first.body.rowsTotal, file_mb: +(csv.length / 1e6).toFixed(2),
    inserted: first.body.inserted, rejected_malformed: first.body.rejected,
    categorized: first.body.categorized, categorized_pct: +((100 * first.body.categorized) / first.body.inserted).toFixed(1),
    seconds: +(first.ms / 1000).toFixed(2), rows_per_second: Math.round(first.body.rowsTotal / (first.ms / 1000)),
  },
  reimport_same_file: {
    inserted: second.body.inserted, duplicates_skipped: second.body.duplicates,
    duplicates_caught_pct: +((100 * second.body.duplicates) / valid).toFixed(2),
    seconds: +(second.ms / 1000).toFixed(2),
  },
  latency: [summary, txns],
}
mkdirSync('results', { recursive: true })
writeFileSync('results/bench.json', JSON.stringify(result, null, 2) + '\n')
console.log('wrote results/bench.json')
