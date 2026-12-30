import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { buildWorktimeBarOption } from '../utils/worktimeChart.js'

const srcDir = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const read = rel => readFileSync(resolve(srcDir, rel), 'utf8')

const punchView = read('views/PunchView.vue')
const recordsView = read('views/RecordsView.vue')
const statsView = read('views/StatsView.vue')
const worktimeSettingsView = read('views/WorktimeSettingsView.vue')
const reportsView = read('views/ReportsView.vue')
const homeWorktimeWidget = read('components/home/HomeWorktimeWidget.vue')
const themeCss = read('styles/theme.css')

test('工时四页移除全大写 WORKTIME 英文噪音并使用编辑衬线标题', () => {
  for (const [name, source] of [
    ['PunchView.vue', punchView],
    ['RecordsView.vue', recordsView],
    ['StatsView.vue', statsView],
    ['WorktimeSettingsView.vue', worktimeSettingsView]
  ]) {
    assert.doesNotMatch(source, /WORKTIME\s*\//, `${name} should not contain WORKTIME / kicker`)
    assert.match(source, /class="editorial-serif"/, `${name} should use editorial-serif heading`)
    assert.match(source, /class="worktime-page\b/, `${name} should use worktime-page container`)
  }
  assert.doesNotMatch(punchView, /实际上班\s*·\s*IN/)
  assert.doesNotMatch(punchView, /今日明细\s+BREAKDOWN/)
  assert.doesNotMatch(recordsView, /style="color:var\(--accent\)"/)
  assert.doesNotMatch(statsView, /style="color:var\(--accent\)"/)
  assert.doesNotMatch(statsView, /SELECTED\s*\/\//)
})

test('worktimeChart 柱状主色使用 tactile-accent 避免暗色荧光黄冲突', () => {
  const option = buildWorktimeBarOption({
    rows: [{ label: '12/01', total: 8, overtime: 0.5 }],
    standardHours: 7.5
  })
  assert.equal(option.series[0].itemStyle.color, '$tactile-accent')
  assert.equal(option.series[0].emphasis.itemStyle.color, '$tactile-accent')
  assert.equal(option.xAxis.axisLabel.color, '$chart-axis')
  assert.equal(option.yAxis.splitLine.lineStyle.color, '$chart-grid')
})

test('ReportsView 升级为深色 3D 锚点主卡、温润陶瓷卡片与色板重绘支持', () => {
  assert.doesNotMatch(reportsView, /background:\s*#16324f\b/, 'ReportsView hero should not hardcode cold navy #16324f')
  assert.doesNotMatch(reportsView, /Monthly Report|Weekly Report/)
  assert.match(reportsView, /var\(--anchor-bg\)/)
  assert.match(reportsView, /var\(--anchor-glow\)/)
  assert.match(reportsView, /var\(--anchor-lip\)/)
  assert.match(reportsView, /var\(--surface-top\)/)
  assert.match(reportsView, /var\(--card-shadow\)/)
  assert.match(reportsView, /var\(--well-bg\)/)
  assert.match(reportsView, /var\(--tactile-accent/)
  assert.match(reportsView, /var\(--tactile-income/)
  assert.match(reportsView, /var\(--down/)
  assert.match(reportsView, /class="editorial-serif"/)
  assert.match(reportsView, /attributeFilter:\s*\[\s*'class'\s*,\s*'data-theme'\s*,\s*'data-palette'\s*\]/)
  assert.match(reportsView, /prefers-reduced-motion:\s*reduce/)
  assert.match(reportsView, /const isCurrent = computed\(\(\) => !report\.value \|\| Boolean\(report\.value\.partial\) \|\| inFuture\(\)\)/)
})

test('theme.css 消除工时与全局按钮暗色荧光黄、硬编码浅色底并抑制大卡片悬停跳动', () => {
  assert.doesNotMatch(themeCss, /color:\s*#132019/, 'Dark active controls should not use legacy #132019 on yellow accent')
  assert.doesNotMatch(themeCss, /\.chip\.warn\s*\{\s*background:\s*#fff8f0\b/)
  assert.doesNotMatch(themeCss, /\.punch-offday\s*\{[^}]*background:\s*#fff8f0\b/)
  assert.doesNotMatch(themeCss, /\.rec\s+\.rest-tag\s*\{\s*background:\s*#eef4f0\b/)
  assert.doesNotMatch(themeCss, /\.rec\s+\.hol-tag\s*\{\s*background:\s*#fff8f0\b/)
  assert.match(themeCss, /\.worktime-page\b/)
  assert.match(themeCss, /\.worktime-page\s+\.punch-grid:hover[\s\S]*?transform:\s*none/)
  assert.match(themeCss, /\.page-toolbar\s+\.basis-seg[\s\S]*?var\(--well-bg\)/)
  assert.match(themeCss, /\.view-tabs[\s\S]*?var\(--well-bg\)/)
  assert.match(themeCss, /html\.dark\s+\.ui-button\.variant-ink[\s\S]*?var\(--accent-top/)
})

test('R3b 审查修复：焦点环、按键按压反馈、语义色优先级、移动端排版与首页图例一致', () => {
  // C1: 全局按钮保留可见 focus-visible 轮廓，且使用 tactile-accent 避免暗色荧光黄
  assert.match(themeCss, /\.ui-button:focus-visible\s*\{[^}]*outline:\s*2px\s+solid\s+var\(--tactile-accent/)
  // C2: 工时统计数字保留 accent / warn / up 语义色（高于 .month-sum .cell .v 与 .grid4 .stat .v）
  assert.match(themeCss, /\.worktime-page\s+\.month-sum\s+\.cell\s+\.v\.rate-accent/)
  assert.match(themeCss, /\.worktime-page\s+\.month-sum\s+\.cell\s+\.v\.warn/)
  assert.match(themeCss, /\.worktime-page\s+\.grid4\s+\.stat\s+\.v\.warn/)
  // C3: 后段不重复声明 .ui-button:hover:not(:disabled) 覆盖 :active 下压反馈
  assert.doesNotMatch(themeCss, /\.ui-button\s*\{\s*border-radius:\s*12px;\s*transition:[^}]*\}\s*\.ui-button:hover:not\(:disabled\)/)
  // I1: 打卡时间凹槽支持 :focus-within
  assert.match(themeCss, /\.worktime-page\s+\.punch-times\s+\.time-entry:focus-within/)
  // I2 & 移动端实测: 390px 下记录头部自动换行、统计筛选纵向排布、Toggle 保持胶囊高度
  assert.match(themeCss, /\.records-head\s*\{[^}]*flex-wrap:\s*wrap/)
  assert.match(themeCss, /\.stats-filter-head\s*\{[^}]*flex-direction:\s*column/)
  assert.match(themeCss, /\.ui-toggle\s*\{[^}]*min-height:\s*24px/)
  // I3: 首页工时小组件图例点与柱状图主色保持同一 tactile-accent 令牌
  assert.match(homeWorktimeWidget, /\.wt-legend\s+i\s*\{[^}]*var\(--tactile-accent/)
  // I4: 工时页次级标签覆盖旧版冷灰 #9aa1af，保证 WCAG 对比度
  assert.match(themeCss, /\.worktime-page\s+\.label\s*\{[^}]*color:\s*var\(--ink2\)/)
  // I5 & 报表细节: 移动端触摸高度、基准线标签内嵌防裁切、打印浅色令牌、减少动效支持
  assert.match(reportsView, /position:\s*'insideEndTop'/)
  assert.match(reportsView, /matchMedia\('\(prefers-reduced-motion:\s*reduce\)'\)\.matches/)
  assert.match(reportsView, /@media\s*\(max-width:\s*760px\)[\s\S]*?min-height:\s*40px/)
  assert.match(reportsView, /@media\s+print[\s\S]*?--ink:\s*#1f1d1a/)
})
