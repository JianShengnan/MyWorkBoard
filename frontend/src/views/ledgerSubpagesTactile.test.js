import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const root = resolve(import.meta.dirname, '..')
const read = rel => readFileSync(resolve(root, rel), 'utf8')

const themeCss = read('styles/theme.css')
const reportsView = read('views/LedgerReportsView.vue')
const reportsCss = read('styles/ledger-reports.css')
const reportsCharts = read('components/ledger/reports/ledgerReportCharts.js')
const reportsSource = `${reportsView}\n${reportsCss}\n${reportsCharts}`
const reportChart = read('components/ledger/LedgerReportChart.vue')
const managementView = read('views/LedgerManagementView.vue')
const scheduledView = read('views/LedgerScheduledTasksView.vue')
const conflictsView = read('views/LedgerConflictsView.vue')

test('LedgerReportsView replaces neon/yellow banners with dark 3D anchor surfaces and aligns polarity', () => {
  // No neon orange/blue/olive-yellow hero banners
  assert.doesNotMatch(reportsSource, /#ff832c/)
  assert.doesNotMatch(reportsSource, /#9fb83e/)
  assert.doesNotMatch(reportsSource, /#376ff2/)
  assert.match(reportsCss, /\.flow-summary-banner[\s\S]*var\(--anchor-bg\)/)
  assert.match(reportsCss, /\.account-summary-banner[\s\S]*var\(--anchor-bg\)/)
  assert.match(reportsCss, /\.month-summary-banner[\s\S]*var\(--anchor-bg\)/)
  // Red = income (--income), Green = expense (--expense)
  assert.match(reportsCss, /\.income[\s\S]*color:\s*var\(--income/)
  assert.match(reportsCss, /\.expense[\s\S]*color:\s*var\(--expense/)
  assert.doesNotMatch(reportsCss, /\.income\s*\{\s*color:\s*var\(--down\)\s*!important/)
  assert.doesNotMatch(reportsCss, /\.expense\s*\{\s*color:\s*var\(--up\)\s*!important/)
  // ECharts uses $tactile-accent instead of inline-yellow-clashing $accent
  assert.doesNotMatch(reportsCharts, /'\$accent'/)
  assert.match(reportsCharts, /'\$tactile-accent'/)
  // Recessed controls & accessible focus rings
  assert.match(reportsCss, /\.level-switch[\s\S]*var\(--well-bg\)/)
  assert.match(reportsCss, /\.date-trigger[\s\S]*var\(--well-bg\)/)
  assert.doesNotMatch(reportsCss, /clickable:focus-visible\s*\{\s*background:\s*var\(--accent-soft\);\s*outline:\s*none/)
  // Mobile subtitle hide matches desktop specificity
  assert.match(reportsCss, /@media \(max-width: 420px\)[\s\S]*\.report-content-heading > div:first-child > span \{ display: none; \}/)
})

test('LedgerReportChart observes data-palette changes in addition to class and data-theme', () => {
  assert.match(reportChart, /attributeFilter:\s*\[\s*'class'\s*,\s*'data-theme'\s*,\s*'data-palette'\s*\]/)
})

test('LedgerManagementView adopts tactile recessed tabs, clean action icons, and correct polarity', () => {
  assert.match(managementView, /editorial-serif/)
  assert.match(managementView, /\.manager-main-tabs[\s\S]*var\(--well-bg\)/)
  assert.match(managementView, /\.segment-control[\s\S]*var\(--well-bg\)/)
  assert.match(managementView, /\.row-actions button:not\(\.ledger-action-icon\)/)
  assert.match(managementView, /var\(--tactile-income/)
  assert.doesNotMatch(managementView, /\.entity-link:focus-visible\{[^}]*outline:none/)
  assert.match(managementView, /\.management-pagination select\{[^}]*width:auto/)
  assert.match(managementView, /\.manager-table-card\{overflow:visible;border:0!important/)
})

test('LedgerScheduledTasksView upgrades table, 3D keycap actions, and recessed form controls', () => {
  assert.match(scheduledView, /editorial-serif/)
  assert.match(scheduledView, /var\(--well-bg\)/)
  assert.match(scheduledView, /var\(--btn-surface-top\)/)
  assert.match(scheduledView, /var\(--btn-lip\)/)
  assert.match(scheduledView, /var\(--tactile-accent/)
  assert.match(scheduledView, /\.ui-button\.primary:focus-visible/)
})

test('LedgerConflictsView removes noisy kickers and adopts tactile ceramic cards and 3D buttons', () => {
  assert.doesNotMatch(conflictsView, /PERSONAL FINANCE \/ SYNC/)
  assert.doesNotMatch(conflictsView, /\/\/ RESOLVE/)
  assert.match(conflictsView, /editorial-serif/)
  assert.match(conflictsView, /var\(--surface-top\)/)
  assert.match(conflictsView, /var\(--card-shadow\)/)
  assert.match(conflictsView, /var\(--btn-lip\)/)
  assert.match(conflictsView, /var\(--tactile-accent/)
  // Critical C1: secondary hover does not clobber primary CTA background
  assert.match(conflictsView, /\.conflict-button:not\(\.primary\):hover:not\(:disabled\)/)
})

test('theme.css eliminates dark yellow table header and prevents hover jump on R3a ledger cards', () => {
  assert.doesNotMatch(themeCss, /\.table-header\s*\{[^}]*var\(--accent-soft\)/)
  assert.doesNotMatch(themeCss, /\.manager-main-tabs\s*\{[^}]*var\(--accent-soft\)/)
  assert.doesNotMatch(themeCss, /\.manager-title-line h1\s*\{\s*font-family:\s*ui-sans-serif[^}]*!important/)
  assert.match(themeCss, /\.page-heading h1\.editorial-serif/)
  assert.match(themeCss, /\.ledger-reports\s+\.card:hover/)
  assert.match(themeCss, /\.ledger-management\s+\.card:hover/)
  assert.match(themeCss, /\.manager-heading-actions\s+\.ledger-action-icon\.action-add/)
})
