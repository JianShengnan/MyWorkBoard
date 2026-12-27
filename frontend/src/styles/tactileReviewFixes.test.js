import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

const themeCss = await readFile(new URL('./theme.css', import.meta.url), 'utf8')
const frameVue = await readFile(new URL('../components/home/HomeWidgetFrame.vue', import.meta.url), 'utf8')
const assetsVue = await readFile(new URL('../components/home/HomeAssetsWidget.vue', import.meta.url), 'utf8')
const tasksVue = await readFile(new URL('../components/home/HomeTasksWidget.vue', import.meta.url), 'utf8')
const ledgerVue = await readFile(new URL('../components/home/HomeLedgerWidget.vue', import.meta.url), 'utf8')
const cashflowVue = await readFile(new URL('../components/home/HomeCashflowWidget.vue', import.meta.url), 'utf8')
const calendarVue = await readFile(new URL('../components/home/HomeCalendarWidget.vue', import.meta.url), 'utf8')

test('Critical #1: theme.css does not clobber warm-stone light/dark palette or canvas gradient, and defines inline-safe tactile accent/income tokens', () => {
  assert.doesNotMatch(themeCss, /html\[data-theme="sun"\]\s*\{[\s\S]{0,400}--paper:#f7f8fa/)
  assert.doesNotMatch(themeCss, /html\.dark\s*\{\s*--paper:#14171c/)
  assert.doesNotMatch(themeCss, /html:not\(\.dark\) body,\s*html:not\(\.dark\) \.app-shell\s*\{\s*background:\s*var\(--paper\)/)
  assert.match(themeCss, /--tactile-accent:\s*#b85d3b/i)
  assert.match(themeCss, /--tactile-income:\s*#2e7755/i)
  assert.match(themeCss, /\.app-shell\.is-home \.page-content\s*\{[\s\S]*background:\s*transparent/)
  assert.match(themeCss, /html\[data-palette="celadon"\]/)
  assert.match(themeCss, /html\[data-palette="indigo"\]/)
})

test('Important #2: HomeAssetsWidget exposes aria-pressed and visible focus-visible outline', () => {
  assert.match(assetsVue, /:aria-pressed="pinned"/)
  assert.match(assetsVue, /\.as-body:focus-visible\s*\{[\s\S]*outline:/)
})

test('Important #3 & #4: tasks & ledger rows handle focus-within, focusout, touch visibility, and reduced-motion centering without translateY(-50%) breakage', () => {
  assert.match(tasksVue, /\.tk-row:focus-within \.tk-default-mark/)
  assert.match(tasksVue, /@focusout=/)
  assert.doesNotMatch(tasksVue, /\.tk-hover-actions[\s\S]{0,180}translateY\(-50%\)/)

  assert.match(ledgerVue, /role="button"/)
  assert.match(ledgerVue, /@keydown\.space\.prevent=/)
  assert.match(ledgerVue, /@focusout=/)
  assert.match(ledgerVue, /\.lg-row:focus-visible \.lg-amount\s*\{\s*opacity:\s*1/)
  assert.doesNotMatch(ledgerVue, /\.lg-hover-actions[\s\S]{0,180}translateY\(-50%\)/)
})

test('Important #5: HomeWidgetFrame .hw-count truncates long strings without collapsing title', () => {
  assert.match(frameVue, /\.hw-count\s*\{[\s\S]*text-overflow:\s*ellipsis/)
  assert.match(frameVue, /\.hw-count\s*\{[\s\S]*max-width:/)
})

test('Important #6: HomeCashflowWidget and HomeCalendarWidget use consistent income (green) / expense (red) polarity', () => {
  assert.doesNotMatch(cashflowVue, /\.cf-totals \.is-in\s*\{\s*color:\s*var\(--down\)/)
  assert.doesNotMatch(cashflowVue, /\.cf-totals \.is-out\s*\{\s*color:\s*var\(--up\)/)
  assert.doesNotMatch(calendarVue, /\.hc-line\.is-in \.hc-amount\s*\{\s*color:\s*var\(--down\)/)
  assert.doesNotMatch(calendarVue, /\.hc-line\.is-out \.hc-amount\s*\{\s*color:\s*var\(--up\)/)
})

test('Important #7: mobile/tablet homepage height uses dynamic --app-topbar-h instead of hardcoded 88px', () => {
  assert.doesNotMatch(themeCss, /\.app-shell\.is-home \.app-main\s*\{\s*height:calc\(100dvh - 88px\)/)
})
