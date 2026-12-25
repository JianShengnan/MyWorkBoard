// 前端重设计：基线截图。
// 注册一个临时账号并通过 API 写入少量代表性数据，然后在 3 个宽度 × 明暗 2 套主题下截取各路由。
// 用法：QA_BASE=http://127.0.0.1:5173 QA_OUT=../docs/evidence/redesign-baseline node scripts/qa-redesign-baseline.mjs
// 重设计每批完成后可以用同一脚本输出到其他目录，与基线对比。
import { chromium } from 'playwright'
import { mkdir } from 'node:fs/promises'

const BASE = process.env.QA_BASE || 'http://127.0.0.1:5173'
const OUT = process.env.QA_OUT || '../docs/evidence/redesign-baseline'
const ONLY = process.env.QA_ROUTES ? process.env.QA_ROUTES.split(',') : null
const username = `qard${Date.now()}`
const password = 'Passw0rd!conflict'

const VIEWPORTS = [
  { key: '1440', width: 1440, height: 900 },
  { key: '768', width: 768, height: 1024 },
  { key: '390', width: 390, height: 844, isMobile: true, hasTouch: true }
]
const THEMES = ['light', 'dark']

export const ROUTES = [
  ['home', '/'],
  ['ledger', '/ledger'],
  ['ledger-transactions', '/ledger/transactions'],
  ['ledger-reports', '/ledger/reports'],
  ['ledger-scheduled', '/ledger/scheduled-tasks'],
  ['ledger-manage-categories', '/ledger/manage?view=categories'],
  ['ledger-conflicts', '/ledger/conflicts'],
  ['punch', '/punch'],
  ['records', '/records'],
  ['stats', '/stats'],
  ['worktime-settings', '/worktime/settings'],
  ['reports', '/reports'],
  ['tasks-today', '/tasks/today'],
  ['tasks-kanban', '/tasks/today?workspaceView=KANBAN'],
  ['tasks-calendar', '/tasks/calendar'],
  ['tasks-quadrant', '/tasks/quadrant'],
  ['tasks-focus', '/tasks/focus'],
  ['tasks-habits', '/tasks/habits'],
  ['tasks-countdowns', '/tasks/countdowns'],
  ['tasks-stats', '/tasks/stats'],
  ['tasks-app-settings', '/tasks/app-settings'],
  ['tasks-notifications', '/tasks/inbox-notify'],
  ['agent-chat', '/agent/chat'],
  ['approvals', '/approvals'],
  ['desk', '/desk'],
  ['tools-mortgage', '/tools/mortgage'],
  ['tools-tax', '/tools/tax'],
  ['settings', '/settings']
]

const log = (...args) => console.log('[baseline]', ...args)
const today = new Date()
const iso = offset => {
  const d = new Date(today)
  d.setDate(d.getDate() + offset)
  return d.toISOString().slice(0, 10)
}

async function api(request, token, method, url, data) {
  const response = await request.fetch(`${BASE}${url}`, {
    method,
    headers: { Authorization: `Bearer ${token}`, 'Idempotency-Key': crypto.randomUUID() },
    data
  })
  if (!response.ok()) throw new Error(`${method} ${url} → ${response.status()} ${(await response.text()).slice(0, 200)}`)
  return (await response.json()).data
}

async function seed(request) {
  const register = await request.post(`${BASE}/api/v1/auth/register`, { data: { username, password, nickname: '基线' } })
  if (!register.ok()) throw new Error(`register → ${register.status()}`)
  const token = (await register.json()).data.accessToken
  const call = (method, url, data) => api(request, token, method, url, data)

  const book = await call('POST', '/api/v1/ledger/books', { name: '基线账本', currency: 'CNY', mode: 'SYSTEM_TEMPLATE' })
  const accounts = await call('GET', `/api/v1/ledger/books/${book.id}/accounts`)
  const categories = await call('GET', `/api/v1/ledger/books/${book.id}/categories`)
  const leaf = kind => categories.find(c => c.kind === kind && c.parentId) || categories.find(c => c.kind === kind)
  const account = accounts[0]
  const rows = [
    ['EXPENSE', 3860, -1, '午餐'], ['EXPENSE', 12800, -2, '超市'], ['EXPENSE', 4500, -4, '地铁'],
    ['EXPENSE', 26900, -8, '书'], ['INCOME', 1850000, -10, '工资'], ['EXPENSE', 9900, -15, '电影'],
    ['EXPENSE', 158000, -35, '房租'], ['INCOME', 1850000, -40, '工资']
  ]
  for (const [kind, cents, offset, note] of rows) {
    const category = leaf(kind)
    await call('POST', `/api/v1/ledger/books/${book.id}/transactions`, {
      kind, amount: cents / 100, occurredOn: iso(offset), accountId: account?.id, categoryId: category?.id, note
    }).catch(error => log('跳过流水', note, error.message))
  }

  const list = await call('POST', '/api/v1/tasks/lists', { name: '工作' })
  const tasks = [
    ['整理季度复盘材料', 'HIGH', 0], ['回复设计评审意见', 'MEDIUM', 0], ['预约体检', 'LOW', 1],
    ['更新部署文档', 'NONE', 3], ['阅读《设计系统》第 4 章', 'NONE', null]
  ]
  for (const [title, priority, offset] of tasks) {
    await call('POST', '/api/v1/tasks', {
      listId: list.id, title, priority,
      ...(offset === null ? {} : { dueAt: `${iso(offset)}T10:00:00+08:00`, allDay: false, timezone: 'Asia/Shanghai' })
    }).catch(error => log('跳过任务', title, error.message))
  }
  await call('POST', '/api/v1/tasks/habits', { name: '早起', frequency: 'DAILY', targetCount: 1, startDate: iso(-14) })
    .catch(error => log('跳过习惯', error.message))
  await call('POST', '/api/v1/tasks/countdowns', { title: '春节', targetDate: `${today.getFullYear() + 1}-02-17`, kind: 'COUNTDOWN' })
    .catch(error => log('跳过倒数日', error.message))
  for (let offset = -6; offset <= -1; offset += 1) {
    await call('POST', '/api/v1/worktime/records', { date: iso(offset), start: '09:12', end: '18:40', rest: 60 })
      .catch(error => log('跳过工时', iso(offset), error.message))
  }
}

async function login(page) {
  await page.goto(`${BASE}/`, { waitUntil: 'load' })
  await page.waitForTimeout(1000)
  await page.locator('input[autocomplete="username"]').fill(username)
  await page.locator('input[type="password"]').fill(password)
  await page.getByRole('button', { name: /进入工作台/ }).click()
  await page.waitForTimeout(2500)
  if (await page.locator('input[autocomplete="username"]').count()) throw new Error('登录失败，仍停留在登录页')
}

const browser = await chromium.launch()
const errors = []
try {
  const seedContext = await browser.newContext()
  await seed(seedContext.request)
  await seedContext.close()
  log('数据准备完成', username)

  for (const viewport of VIEWPORTS) {
    for (const theme of THEMES) {
      const context = await browser.newContext({
        viewport: { width: viewport.width, height: viewport.height },
        isMobile: !!viewport.isMobile,
        hasTouch: !!viewport.hasTouch,
        locale: 'zh-CN',
        timezoneId: 'Asia/Shanghai',
        reducedMotion: 'reduce'
      })
      await context.addInitScript(mode => {
        localStorage.setItem('st_sun_auto', '0')
        localStorage.setItem('st_theme', mode)
      }, theme)
      const page = await context.newPage()
      page.on('pageerror', error => errors.push(`${viewport.key}/${theme}: ${error.message.slice(0, 160)}`))
      await login(page)
      const dir = `${OUT}/${viewport.key}-${theme}`
      await mkdir(dir, { recursive: true })
      for (const [name, path] of ROUTES) {
        if (ONLY && !ONLY.includes(name)) continue
        await page.goto(`${BASE}${path}`, { waitUntil: 'load' })
        await page.waitForTimeout(1800)
        await page.screenshot({ path: `${dir}/${name}.png`, fullPage: false })
        const textLength = await page.evaluate(() => document.querySelector('.page-content')?.innerText.trim().length ?? 0)
        if (textLength < 20) errors.push(`${viewport.key}/${theme} ${name}: 内容区几乎为空（${textLength} 字）`)
      }
      log('完成', viewport.key, theme)
      await context.close()
    }
  }
} finally {
  await browser.close()
}
if (errors.length) {
  log(`页面错误 ${errors.length} 条：`)
  for (const error of [...new Set(errors)]) log(' ', error)
}
