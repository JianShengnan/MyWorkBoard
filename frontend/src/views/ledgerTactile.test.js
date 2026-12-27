import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const root = resolve(import.meta.dirname, '..')
const read = rel => readFileSync(resolve(root, rel), 'utf8')

const tailwindCss = read('styles/tailwind.css')
const themeCss = read('styles/theme.css')
const ledgerView = read('views/LedgerView.vue')
const transactionsView = read('views/LedgerTransactionsView.vue')
const actionIcon = read('components/ledger/LedgerActionIcon.vue')
const floatingAgent = read('components/FloatingAgentAssistant.vue')

test('theme.css removes blinding pastel dark-mode ledger card overrides and reversed red-income polarity', () => {
  assert.doesNotMatch(themeCss, /\.ledger-summary-grid\s*>\s*\.card:nth-child\(1\)\s*\{\s*background:\s*var\(--cream\)/)
  assert.doesNotMatch(themeCss, /\.ledger-summary-grid\s*>\s*\.card:nth-child\(1\)\s*\.summary-value\s*\{\s*color:\s*#a52f3d/)
  assert.doesNotMatch(themeCss, /\.ledger-summary-grid\s*>\s*\.card:nth-child\(2\)\s*\.summary-value\s*\{\s*color:\s*#735000/)
  assert.doesNotMatch(themeCss, /\.ledger-actions \.ledger-action-icon,\.ledger-actions \.ledger-import-icon \{ width:44px !important/)
  assert.match(themeCss, /\.ledger-summary-grid\s*>\s*\.card[\s\S]*var\(--surface-top\)/)
  assert.match(themeCss, /\.ledger-summary-grid\s*>\s*\.card[\s\S]*var\(--card-shadow\)/)
  assert.match(themeCss, /\.ledger-assets-card[\s\S]*var\(--anchor-bg\)/)
  assert.match(themeCss, /\.bottom-nav-item\.on[\s\S]*var\(--tactile-accent-soft/)
  // C1: data-theme="night" gets full dark tactile tokens (no white-on-white)
  assert.match(tailwindCss, /html\.dark,\s*html\[data-theme="night"\]/)
  assert.match(tailwindCss, /--btn-top-highlight:/)
  // C2: second mobile bottom-nav rule also uses tactile tokens, not raw inline --accent-soft
  assert.doesNotMatch(themeCss, /\.bottom-nav-item\.on\s*\{\s*border-color:color-mix\(in srgb,var\(--accent\)/)
  // I1: no global !important radius clobbering compact row buttons
  assert.doesNotMatch(themeCss, /\.ledger-action-icon,\s*\.ledger-import-icon\s*\{\s*border-radius:\s*12px\s*!important/)
  // I2: ledger card hover excludes dark anchor card
  assert.match(themeCss, /\.ledger-page\s+\.card:not\(\.ledger-assets-card\):hover/)
  // I5: reduced-motion covers ledger-actions label expansion and anchor button
  assert.match(themeCss, /\.ledger-actions \.lai-label[\s\S]*transition:none !important/)
})

test('LedgerView removes noisy all-caps kickers and applies tactile 3D anchor wallet & polarity', () => {
  assert.doesNotMatch(ledgerView, /PERSONAL FINANCE \/ LEDGER/)
  assert.doesNotMatch(ledgerView, /\/\/ OVERVIEW/)
  assert.doesNotMatch(ledgerView, /kicker="DAILY SPENDING"/)
  assert.doesNotMatch(ledgerView, /kicker="TRANSACTION/)
  assert.match(ledgerView, /editorial-serif/)
  // Income = green (--tactile-income), Expense = coral/red (--down)
  assert.match(ledgerView, /\.income\s*\{[^}]*var\(--tactile-income/)
  assert.match(ledgerView, /\.expense\s*\{[^}]*var\(--down/)
  // I3: ready dot is green, danger hover is red, account focus retains visible ring
  assert.doesNotMatch(ledgerView, /\.ai-status i\.ready\{background:var\(--down\)\}/)
  assert.doesNotMatch(ledgerView, /\.row-action\.danger:hover\{color:var\(--up\)\}/)
  assert.doesNotMatch(ledgerView, /\.account:hover,\.account:focus-visible\{[^}]*outline:none/)
  // ECharts style-only uses tactile income/expense tokens rather than inverted down/up
  assert.match(ledgerView, /--tactile-income/)
  assert.match(ledgerView, /--chart-axis/)
  // Recessed period controls
  assert.match(ledgerView, /var\(--well-bg\)/)
  assert.match(ledgerView, /var\(--well-shadow\)/)
})

test('LedgerTransactionsView removes noisy kickers, aligns polarity, and locks tactile row height', () => {
  assert.doesNotMatch(transactionsView, /PERSONAL FINANCE \/ TRANSACTIONS/)
  assert.doesNotMatch(transactionsView, /\/\/ DETAILS/)
  assert.doesNotMatch(transactionsView, /TRANSACTION LEDGER/)
  assert.match(transactionsView, /editorial-serif/)
  // Income = green (--tactile-income), Expense = red (--down)
  assert.match(transactionsView, /\.flow-income\s*\{[^}]*var\(--tactile-income/)
  assert.match(transactionsView, /\.flow-expense\s*\{[^}]*var\(--down/)
  // I1: row & mobile button resets do not strip LedgerActionIcon surface/border
  assert.match(transactionsView, /\.flow-row-actions button:not\(\.ledger-action-icon\)/)
  assert.match(transactionsView, /\.flow-mobile-actions button:not\(\.ledger-action-icon\)/)
  // I3: sync dot and danger alert use correct polarity
  assert.doesNotMatch(transactionsView, /\.flow-sync-summary span\.danger::before\s*\{\s*background:\s*var\(--up\)/)
  assert.doesNotMatch(transactionsView, /\.flow-sync-issue strong\s*\{\s*color:\s*var\(--up\)/)
  // Recessed search/switch tray and tactile surface
  assert.match(transactionsView, /var\(--well-bg\)/)
  assert.match(transactionsView, /var\(--well-shadow\)/)
})

test('LedgerActionIcon provides 3D keycap tactile depth and horizontal hover-expand label slot', () => {
  assert.match(actionIcon, /lai-label/)
  assert.match(actionIcon, /var\(--btn-surface-top\)/)
  assert.match(actionIcon, /var\(--btn-lip\)/)
  assert.match(actionIcon, /var\(--btn-top-highlight/)
  assert.match(actionIcon, /var\(--tactile-accent/)
})

test('FloatingAgentAssistant avoids inline dark yellow clash and keeps mobile bottom media query', () => {
  assert.match(floatingAgent, /var\(--tactile-accent/)
  assert.match(floatingAgent, /var\(--accent-lip/)
  assert.match(floatingAgent, /var\(--on-accent/)
  assert.match(floatingAgent, /@media \(prefers-reduced-motion:reduce\)[\s\S]*\.floating-agent-trigger:hover[\s\S]*transform:none/)
  assert.ok(floatingAgent.includes('@media (max-width:767px) { .floating-agent'))
})
