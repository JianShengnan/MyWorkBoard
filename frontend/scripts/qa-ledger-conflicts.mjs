// 账本冲突中心的浏览器验收。
// 用两个独立浏览器上下文模拟「两台设备」：A 断网改金额入队，B 在线改同一字段，
// A 恢复联网后必然产生「同字段互改」的真冲突，再走两条处理路径（采用服务端 / 保留本地）。
import { chromium } from 'playwright'

const BASE = process.env.QA_BASE || 'http://127.0.0.1:5173'
const SHOTS = process.env.QA_SHOTS || '../docs/evidence'
const username = `qacf${Date.now()}`
const password = 'Passw0rd!conflict'
const NOTE = '冲突验收-三角对照'

const log = (...args) => console.log('[qa]', ...args)
const consoleErrors = []
const attach = (page, tag) => {
  page.on('console', message => { if (message.type() === 'error') consoleErrors.push(`${tag}: ${message.text().slice(0, 160)}`) })
  page.on('pageerror', error => consoleErrors.push(`${tag}: pageerror ${error.message.slice(0, 160)}`))
}

/** 直接读本地同步库：oplog 与 conflicts 是「队列里到底有没有东西」的唯一硬证据 */
async function engineState(page) {
  return page.evaluate(async () => {
    const databases = await indexedDB.databases()
    const target = databases.map(item => item.name).filter(Boolean).find(name => name.includes('salary-tracker-sync'))
    if (!target) return { oplog: [], conflicts: [] }
    const db = await new Promise((resolve, reject) => {
      const request = indexedDB.open(target)
      request.onsuccess = () => resolve(request.result)
      request.onerror = () => reject(request.error)
    })
    const readAll = store => new Promise(resolve => {
      const tx = db.transaction(store, 'readonly')
      const request = tx.objectStore(store).getAll()
      request.onsuccess = () => resolve(request.result)
    })
    return {
      oplog: (await readAll('oplog')).map(item => ({ baseRevision: item.baseRevision, amount: item.payload?.amount })),
      conflicts: (await readAll('conflicts')).map(item => ({
        fields: item.result?.conflictFields,
        local: item.operation?.payload?.amount,
        server: item.result?.serverEntity?.amount,
        base: item.operation?.base?.amount
      }))
    }
  })
}

async function openApp(context, tag) {
  const page = await context.newPage({ viewport: { width: 1440, height: 940 } })
  attach(page, tag)
  await page.goto(`${BASE}/`, { waitUntil: 'load' })
  await page.waitForTimeout(1200)
  return page
}

async function register(page) {
  await page.getByRole('button', { name: /创建账户/ }).click()
  await page.locator('input[autocomplete="username"]').fill(username)
  await page.locator('input[type="password"]').fill(password)
  await page.getByRole('button', { name: /注册并进入工作台/ }).click()
  await page.waitForTimeout(2500)
}

async function signIn(page) {
  await page.locator('input[autocomplete="username"]').fill(username)
  await page.locator('input[type="password"]').fill(password)
  await page.getByRole('button', { name: /进入工作台/ }).click()
  await page.waitForTimeout(2500)
}

/** 新账号既无账户也无分类；支出流水必须选到二级分类，所以先建一棵最小的分类树 */
async function ensureAccount(page) {
  await page.goto(`${BASE}/ledger`, { waitUntil: 'load' })
  await page.waitForTimeout(2200)
  await page.getByRole('button', { name: '管理账户' }).first().click()
  await page.waitForTimeout(700)
  const drawer = page.locator('[role="dialog"]').last()
  await drawer.getByPlaceholder('账户名称').fill('验收账户')
  await drawer.getByRole('button', { name: '添加账户' }).click()
  await page.waitForTimeout(1200)
  await page.keyboard.press('Escape')
  await page.waitForTimeout(400)
}

async function createCategory(page, name, parentName) {
  await page.locator('.manager-create').first().click()
  await page.waitForTimeout(700)
  const form = page.locator('.manager-form').last()
  await form.locator('label:has-text("分类名称") input').fill(name)
  if (parentName) {
    await form.locator('label:has-text("分类层级") select').selectOption({ label: `${parentName} 下的二级分类` })
  }
  await form.locator('button[type="submit"]').click()
  await page.waitForTimeout(1200)
}

async function ensureCategories(page) {
  await page.goto(`${BASE}/ledger/manage?view=categories`, { waitUntil: 'load' })
  await page.waitForTimeout(2200)
  await createCategory(page, '验收餐饮', null)
  await createCategory(page, '验收外卖', '验收餐饮')
}

async function openFlow(page) {
  await page.goto(`${BASE}/ledger/transactions`, { waitUntil: 'load' })
  await page.waitForTimeout(2200)
  await page.getByRole('button', { name: '记一笔' }).first().waitFor({ timeout: 15000 })
}

/** 表单里的账户下拉靠 option 文本反查，避免依赖 select 的排列顺序 */
async function selectAccount(sheet, name) {
  const selects = sheet.locator('select')
  const count = await selects.count()
  for (let index = 0; index < count; index += 1) {
    const options = await selects.nth(index).locator('option').allInnerTexts()
    if (options.includes(name)) {
      await selects.nth(index).selectOption({ label: name })
      return
    }
  }
  throw new Error(`未找到含「${name}」的下拉`)
}

/**
 * 分类是可输入的组合框：输入完整名称就会命中精确匹配并自动选中，
 * 比点下拉按钮稳（下拉在失焦后 120ms 关闭，点击时序很容易错过）。
 */
async function selectCategory(page, sheet, labelText, name) {
  await sheet.locator(`label:has-text("${labelText}") input`).first().fill(name)
  await page.waitForTimeout(300)
  // 用点回金额输入框来失焦；按 Esc 会直接关掉整个抽屉
  await sheet.getByLabel('金额').click()
  await page.waitForTimeout(200)
}

async function createTransaction(page, amount) {
  await page.getByRole('button', { name: '记一笔' }).first().click()
  await page.waitForTimeout(700)
  const sheet = page.locator('.ui-sheet').last()
  await sheet.getByLabel('金额').fill(String(amount))
  await selectAccount(sheet, '验收账户')
  await selectCategory(page, sheet, '一级分类', '验收餐饮')
  await selectCategory(page, sheet, '二级分类', '验收外卖')
  await sheet.getByLabel('备注').fill(NOTE)
  await page.locator('.ui-sheet button[type="submit"]').first().click()
  await page.waitForTimeout(2800)
  if (await page.locator('.ui-sheet').count()) throw new Error('新增流水面板未关闭：表单校验未通过')
}

async function editAmount(page, amount) {
  await page.getByRole('button', { name: '编辑流水' }).first().click()
  await page.waitForTimeout(800)
  const sheet = page.locator('.ui-sheet').last()
  await sheet.getByLabel('金额').fill(String(amount))
  await page.locator('.ui-sheet button[type="submit"]').first().click()
  await page.waitForTimeout(2800)
  if (await page.locator('.ui-sheet').count()) throw new Error(`改金额为 ${amount} 后面板未关闭`)
}

/** 断网改一笔，交给调用方决定何时恢复联网 */
async function editOffline(page, context, amount) {
  await context.setOffline(true)
  await editAmount(page, amount)
  const state = await engineState(page)
  if (state.oplog.length !== 1) throw new Error(`离线改动没有进入队列：${JSON.stringify(state.oplog)}`)
  return state
}

const browser = await chromium.launch()
const contextA = await browser.newContext()
const pageA = await openApp(contextA, 'A')
await register(pageA)
log('注册完成', username)

await ensureAccount(pageA)
await ensureCategories(pageA)
await openFlow(pageA)

await createTransaction(pageA, 100)
log('A 新建支出 100 并同步')

const contextB = await browser.newContext()
const pageB = await openApp(contextB, 'B')
await signIn(pageB)
await openFlow(pageB)
await pageB.locator('.flow-desktop-table tbody tr').first().waitFor({ timeout: 20000 })
log('B 已拉取到同一笔流水')

const offline = await editOffline(pageA, contextA, 150)
log('A 断网改金额 150，队列', JSON.stringify(offline.oplog))

await editAmount(pageB, 200)
log('B 在线改金额 200，服务端版本前进一档')

await contextA.setOffline(false)
await pageA.waitForTimeout(1200)
await pageA.goto(`${BASE}/ledger/conflicts`, { waitUntil: 'load' })
await pageA.waitForTimeout(4000)

const state = await engineState(pageA)
log('本地冲突记录', JSON.stringify(state.conflicts))
const cardCount = await pageA.locator('.conflict-card').count()
const headline = cardCount ? await pageA.locator('.conflict-card .conflict-card-title strong').first().innerText() : ''
const rows = cardCount
  ? await pageA.locator('.conflict-card tbody tr').evaluateAll(list => list.map(row => ({
      field: row.querySelector('th')?.innerText.trim(),
      base: row.querySelectorAll('td')[0]?.innerText.trim(),
      local: row.querySelectorAll('td')[1]?.innerText.trim(),
      server: row.querySelectorAll('td')[2]?.innerText.trim(),
      conflicting: row.classList.contains('conflicting')
    })))
  : []
log('冲突卡片', cardCount, '| 标题', headline)
log('三栏行', JSON.stringify(rows))
await pageA.screenshot({ path: `${SHOTS}/ledger-conflicts-three-way-desktop-20261206.png`, fullPage: true })

await pageA.setViewportSize({ width: 390, height: 844 })
await pageA.waitForTimeout(700)
await pageA.screenshot({ path: `${SHOTS}/ledger-conflicts-three-way-mobile-390-20261206.png`, fullPage: true })
await pageA.setViewportSize({ width: 1440, height: 940 })

// 路径一：金额默认取服务端，按所选合并 => 服务端值 200 落地
await pageA.getByRole('button', { name: '按所选合并后重试' }).first().click()
await pageA.waitForTimeout(3500)
const remainingOne = await pageA.locator('.conflict-card').count()
const summaryOne = (await pageA.locator('.conflict-summary').innerText()).replace(/\s+/g, ' ')
log('合并后剩余冲突', remainingOne, '|', summaryOne)

await pageA.goto(`${BASE}/ledger/transactions`, { waitUntil: 'load' })
await pageA.waitForTimeout(2500)
const rowOne = (await pageA.locator('.flow-desktop-table tbody tr').first().innerText()).replace(/\s+/g, ' ')
log('合并后流水首行', rowOne)
await pageA.screenshot({ path: `${SHOTS}/ledger-conflicts-resolved-flow-20261206.png`, fullPage: true })

// 路径二：再来一次冲突，这次选「保留本地」，确认本地值 300 覆盖服务端
await pageB.reload({ waitUntil: 'load' })
await pageB.waitForTimeout(2500)
await editOffline(pageA, contextA, 300)
await editAmount(pageB, 400)
await contextA.setOffline(false)
await pageA.waitForTimeout(1200)
await pageA.goto(`${BASE}/ledger/conflicts`, { waitUntil: 'load' })
await pageA.waitForTimeout(4000)
const roundTwoCards = await pageA.locator('.conflict-card').count()
await pageA.getByRole('button', { name: '保留本地并重试' }).first().click()
await pageA.waitForTimeout(3500)
const roundTwoLeft = await pageA.locator('.conflict-card').count()
await pageA.goto(`${BASE}/ledger/transactions`, { waitUntil: 'load' })
await pageA.waitForTimeout(2500)
const rowTwo = (await pageA.locator('.flow-desktop-table tbody tr').first().innerText()).replace(/\s+/g, ' ')
log('第二轮 冲突', roundTwoCards, '剩余', roundTwoLeft, '| 流水首行', rowTwo)

console.log('[result]', JSON.stringify({
  username,
  cardCount,
  headline,
  rows,
  remainingOne,
  summaryOne,
  rowOne,
  roundTwoCards,
  roundTwoLeft,
  rowTwo,
  consoleErrors
}, null, 2))

await browser.close()
