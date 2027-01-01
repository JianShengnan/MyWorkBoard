#!/usr/bin/env node
import fs from 'node:fs'
import path from 'node:path'
import zlib from 'node:zlib'
import { performance } from 'node:perf_hooks'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const frontendDir = path.resolve(__dirname, '..')
const distDir = path.join(frontendDir, 'dist')

function measureDist() {
  const assetsDir = path.join(distDir, 'assets')
  if (!fs.existsSync(assetsDir)) return { error: 'dist/assets not found — run npm run build first' }
  const files = fs.readdirSync(assetsDir)
  let jsRaw = 0, jsGz = 0, jsCount = 0
  let cssRaw = 0, cssGz = 0, cssCount = 0
  let preGzCount = 0
  const entries = []
  for (const file of files) {
    if (file.endsWith('.gz')) { preGzCount += 1; continue }
    const buf = fs.readFileSync(path.join(assetsDir, file))
    const gz = zlib.gzipSync(buf).length
    if (file.endsWith('.js')) {
      jsRaw += buf.length; jsGz += gz; jsCount += 1
      entries.push({ file, type: 'js', rawKB: +(buf.length / 1024).toFixed(1), gzKB: +(gz / 1024).toFixed(1) })
    } else if (file.endsWith('.css')) {
      cssRaw += buf.length; cssGz += gz; cssCount += 1
      entries.push({ file, type: 'css', rawKB: +(buf.length / 1024).toFixed(1), gzKB: +(gz / 1024).toFixed(1) })
    }
  }
  entries.sort((a, b) => b.rawKB - a.rawKB)

  let swPrecacheCount = 0
  let swPrecacheRawKB = 0
  const swPath = path.join(distDir, 'sw.js')
  if (fs.existsSync(swPath)) {
    const sw = fs.readFileSync(swPath, 'utf8')
    const matches = [...sw.matchAll(/url:"([^"]+)"/g)].map(m => m[1])
    swPrecacheCount = matches.length
    for (const url of matches) {
      const target = path.join(distDir, url.replace(/^\//, ''))
      if (fs.existsSync(target)) swPrecacheRawKB += fs.statSync(target).size / 1024
    }
  }

  const indexHtml = fs.existsSync(path.join(distDir, 'index.html'))
    ? fs.readFileSync(path.join(distDir, 'index.html'), 'utf8')
    : ''
  const entryJs = indexHtml.match(/src="\/assets\/([^"]+\.js)"/)?.[1] || ''
  const entryCss = indexHtml.match(/href="\/assets\/([^"]+\.css)"/)?.[1] || ''
  const findEntry = name => entries.find(item => item.file === name) || null

  return {
    jsCount,
    jsRawKB: +(jsRaw / 1024).toFixed(1),
    jsGzKB: +(jsGz / 1024).toFixed(1),
    cssCount,
    cssRawKB: +(cssRaw / 1024).toFixed(1),
    cssGzKB: +(cssGz / 1024).toFixed(1),
    precompressedGzFiles: preGzCount,
    entryJs: findEntry(entryJs),
    entryCss: findEntry(entryCss),
    swPrecacheCount,
    swPrecacheRawKB: +swPrecacheRawKB.toFixed(1),
    top10: entries.slice(0, 10)
  }
}

async function measureMicro() {
  const accounting = await import('../src/components/ledger/ledgerAccounting.js')
  const metrics = await import('../src/components/home/homeMetrics.js')
  const { createTaskSyncEngine } = await import('../packages/sync-engine/src/index.js')

  const accounts = Array.from({ length: 20 }, (_, i) => ({
    id: `acc-${i}`,
    name: `账户 ${i}`,
    accountType: i < 4 ? 'credit_card' : 'bank',
    openingBalance: 10000 + i * 500,
    balance: 15000 + i * 300
  }))
  const categories = []
  for (let p = 0; p < 12; p += 1) {
    categories.push({ id: `cat-p-${p}`, name: `大类${p}`, kind: 'EXPENSE', parentId: null })
    for (let c = 0; c < 4; c += 1) {
      categories.push({ id: `cat-${p}-${c}`, name: `子类${p}-${c}`, kind: 'EXPENSE', parentId: `cat-p-${p}` })
    }
  }
  const transactions = Array.from({ length: 8500 }, (_, i) => {
    const month = String((i % 12) + 1).padStart(2, '0')
    const day = String((i % 28) + 1).padStart(2, '0')
    const year = i < 4500 ? '2026' : '2025'
    const kind = i % 15 === 0 ? 'TRANSFER' : (i % 7 === 0 ? 'INCOME' : 'EXPENSE')
    return {
      id: `tx-${i}`,
      kind,
      storedKind: kind === 'TRANSFER' ? 'TRANSFER_OUT' : kind,
      transferGroupId: kind === 'TRANSFER' ? `tg-${i}` : null,
      accountId: `acc-${i % 20}`,
      targetAccountId: kind === 'TRANSFER' ? `acc-${(i + 1) % 20}` : null,
      categoryId: `cat-${i % 12}-${i % 4}`,
      amount: (i % 300) + 12.5,
      occurredOn: `${year}-${month}-${day}`,
      deleted: false
    }
  })
  const budgets = [
    { id: 'b-total', monthKey: '2026-06', categoryId: null, amount: 8000 },
    ...Array.from({ length: 12 }, (_, p) => ({
      id: `b-${p}`, monthKey: '2026-06', categoryId: `cat-p-${p}`, amount: 1500
    }))
  ]

  const bench = (fn, runs = 5) => {
    fn() // warmup
    const samples = []
    for (let i = 0; i < runs; i += 1) {
      const t0 = performance.now()
      fn()
      samples.push(performance.now() - t0)
    }
    samples.sort((a, b) => a - b)
    return +samples[Math.floor(samples.length / 2)].toFixed(2)
  }

  const endOfMonth = ym => {
    const [y, m] = ym.split('-').map(Number)
    return `${ym}-${String(new Date(y, m, 0).getDate()).padStart(2, '0')}`
  }

  const netAssetTrendMs = bench(() => {
    if (typeof accounting.monthlyNetAssetTrend === 'function') {
      accounting.monthlyNetAssetTrend(accounts, transactions, '2026', { today: '2026-12-31' })
      return
    }
    Array.from({ length: 12 }, (_, idx) => {
      const month = `2026-${String(idx + 1).padStart(2, '0')}`
      const cutoff = endOfMonth(month)
      const balances = accounting.accountBalancesAt(accounts, transactions, cutoff, { today: '2026-12-31' })
      const assets = accounting.totalLedgerAssets(balances, transactions, cutoff)
      const liabilities = accounting.totalLedgerLiabilities(balances, transactions, cutoff)
      return { key: month, value: assets - liabilities }
    })
  }, 5)

  const cashflowDayMs = bench(() => {
    metrics.cashflowSeries(transactions, { mode: 'day', today: '2026-06-20' })
  }, 5)

  const cashflowMonthMs = bench(() => {
    metrics.cashflowSeries(transactions, { mode: 'month', today: '2026-06-20' })
  }, 5)

  const budgetExecMs = bench(() => {
    metrics.budgetExecutions(budgets, transactions, categories, '2026-06')
  }, 5)

  // SyncEngine in-memory 10,000 tasks list() benchmark
  const engine = createTaskSyncEngine({ dbName: 'bench-tasks', transport: {} })
  const taskRows = Array.from({ length: 10000 }, (_, i) => ({
    id: `task-${i}`,
    title: `任务 ${i}`,
    status: i % 3 === 0 ? 'COMPLETED' : 'OPEN',
    sortOrder: i * 1024,
    tagIds: ['tag-1', 'tag-2'],
    checklist: [],
    updatedAt: `2026-06-${String((i % 28) + 1).padStart(2, '0')}T10:00:00.000Z`
  }))
  await engine.putMany('task', taskRows, { bookId: 'tasks' })
  const syncListSamples = []
  for (let i = 0; i < 5; i += 1) {
    const t0 = performance.now()
    await engine.list('task', { bookId: 'tasks', includeDeleted: true })
    syncListSamples.push(performance.now() - t0)
  }
  syncListSamples.sort((a, b) => a - b)

  return {
    netAssetTrend12MonthsMs: netAssetTrendMs,
    cashflowSeriesDay8500Ms: cashflowDayMs,
    cashflowSeriesMonth8500Ms: cashflowMonthMs,
    budgetExecutions8500Ms: budgetExecMs,
    syncEngineList10kTasksMs: +syncListSamples[2].toFixed(2)
  }
}

async function main() {
  const report = {
    timestamp: new Date().toISOString(),
    dist: measureDist(),
    micro: await measureMicro()
  }
  console.log(JSON.stringify(report, null, 2))
}

main().catch(err => {
  console.error(err)
  process.exit(1)
})
