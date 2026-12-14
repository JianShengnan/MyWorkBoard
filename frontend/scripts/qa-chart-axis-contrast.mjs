import { chromium } from 'playwright'

const BASE = process.env.QA_BASE || 'http://127.0.0.1:5173'
const USER = process.env.QA_USER || 'qa1796179966'
const PASS = process.env.QA_PASS || 'Qa123456!'
const OUT = process.env.QA_SHOTS || '../docs/evidence'

const browser = await chromium.launch()

async function prepare(page) {
  await page.goto(`${BASE}/`, { waitUntil: 'load' })
  await page.waitForTimeout(1200)
  if (await page.locator('input[type="password"]').count()) {
    await page.locator('input').first().fill(USER)
    await page.locator('input[type="password"]').first().fill(PASS)
    await page.locator('button[type="submit"], button:has-text("登录"), button:has-text("进入")').first().click()
    await page.waitForTimeout(3000)
  }
}

async function setMode(page, mode) {
  await page.evaluate(target => {
    localStorage.setItem('st_sun_auto', '0')
    localStorage.setItem('st_theme', target)
    document.documentElement.classList.toggle('dark', target === 'dark')
  }, mode)
  await page.waitForTimeout(900)
}

const plan = [
  { file: 'chart-axis-ledger-reports-dark-20261214', viewport: { width: 1440, height: 1000 }, mode: 'dark', path: '/ledger/reports', label: '收支趋势图' },
  { file: 'chart-axis-ledger-reports-light-20261214', viewport: { width: 1440, height: 1000 }, mode: 'light', path: '/ledger/reports', label: '收支趋势图' },
  { file: 'chart-axis-worktime-dark-20261214', viewport: { width: 1440, height: 1000 }, mode: 'dark', path: '/stats', label: '工时趋势图' },
  { file: 'chart-axis-mobile-390-dark-20261214', viewport: { width: 390, height: 844 }, mode: 'dark', path: '/ledger/reports', label: '收支趋势图' }
]

for (const item of plan) {
  const page = await browser.newPage({ viewport: item.viewport })
  await prepare(page)
  await setMode(page, item.mode)
  await page.goto(`${BASE}${item.path}`, { waitUntil: 'load' })
  await page.waitForTimeout(3800)
  const wrap = page.locator(`[aria-label="${item.label}"]`).first()
  await wrap.scrollIntoViewIfNeeded()
  await page.waitForTimeout(800)
  // 连同卡片标题一起截，便于人工核对落在哪个模块
  const card = wrap.locator('xpath=ancestor::*[contains(@class,"module-card") or contains(@class,"card")][1]')
  const target = await card.count() ? card.first() : wrap
  await target.screenshot({ path: `${OUT}/${item.file}.png` })
  console.log('saved', item.file, JSON.stringify(await target.boundingBox()))
  await page.close()
}
await browser.close()
