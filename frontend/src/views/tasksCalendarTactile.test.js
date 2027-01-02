import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { THEME_COLOR, resolveHabitColor } from './calendar/calendarColors.js'

const srcDir = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const read = rel => readFileSync(resolve(srcDir, rel), 'utf8')

const rail = read('components/tasks/TaskModuleRail.vue')
const workspace = read('views/TaskWorkspaceView.vue')
const workspaceCss = read('styles/task-workspace.css')
const workspaceAll = `${workspace}\n${workspaceCss}`
const taskRow = read('components/tasks/TaskRow.vue')
const quickAdd = read('components/tasks/TaskQuickAdd.vue')
const calendarView = read('views/TasksCalendarView.vue')
const calSidebar = read('views/calendar/CalendarSidebar.vue')
const calMonth = read('views/calendar/CalendarMonthView.vue')
const calTimeGrid = read('views/calendar/CalendarTimeGrid.vue')
const calEventCard = read('views/calendar/CalendarEventCard.vue')
const calTaskCard = read('views/calendar/CalendarTaskCard.vue')
const calFilterDrawer = read('views/calendar/CalendarFilterDrawer.vue')
const calSettingsDialog = read('views/calendar/CalendarSettingsDialog.vue')
const calYear = read('views/calendar/CalendarYearView.vue')
const dateTimePopover = read('components/tasks/TaskDateTimePopover.vue')
const datePanel = read('components/tasks/TaskDatePanel.vue')
const searchDialog = read('components/tasks/TaskSearchDialog.vue')
const searchFilterSelect = read('components/tasks/SearchFilterSelect.vue')

test('TaskModuleRail 升级为暖陶轻拟物 3D 轨道并保留 50px 尺寸与可见焦点环', () => {
  assert.match(rail, /width:\s*50px/)
  assert.match(rail, /--accent:\s*var\(--tactile-accent/)
  assert.match(rail, /\.task-rail-avatar[\s\S]*?var\(--accent-top/)
  assert.match(rail, /\.task-module-rail\s+a\.active[\s\S]*?var\(--tactile-accent-soft/)
  assert.match(rail, /:focus-visible[\s\S]*?outline:\s*2px\s+solid\s+var\(--tactile-accent/)
  assert.match(rail, /prefers-reduced-motion:\s*reduce/)
})

test('TaskWorkspaceView 与 TaskRow 统一轻拟物令牌、内凹快速添加、零抽动看板与编辑衬线标题', () => {
  assert.match(workspaceCss, /\.clone-task-shell[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(workspaceCss, /\.clone-title-block\s+h1[\s\S]*?Iowan Old Style/)
  assert.match(workspaceCss, /\.clone-quick-add\.is-collapsed[\s\S]*?var\(--well-bg\b/)
  assert.match(workspaceCss, /\.clone-inline-board-card[\s\S]*?var\(--surface-top\b/)
  assert.match(workspaceCss, /\.clone-inline-board-card:hover[\s\S]*?transform:\s*none/)
  assert.match(workspaceCss, /\.clone-mini-calendar-grid\s*>\s*a\.selected[\s\S]*?var\(--tactile-accent/)
  assert.match(workspaceCss, /\.clone-primary-button[\s\S]*?var\(--accent-top/)
  assert.match(taskRow, /\.clone-task-row[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(taskRow, /\.clone-task-row\.selected[\s\S]*?var\(--tactile-accent-soft/)
})

test('日历域与弹层消除暗色荧光黄冲突并统一轻拟物 3D 顶栏、侧栏与习惯主题色', () => {
  assert.equal(THEME_COLOR, 'var(--tactile-accent, var(--accent))')
  assert.equal(resolveHabitColor({}, { habitColorMode: 'theme' }), 'var(--tactile-accent, var(--accent))')
  assert.match(calendarView, /\.cal-shell[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(calendarView, /\.cal-title[\s\S]*?Iowan Old Style/)
  assert.match(calendarView, /\.cal-nav[\s\S]*?var\(--btn-surface-top\b/)
  assert.match(calendarView, /\.cal-text-btn[\s\S]*?var\(--btn-surface-top\b/)
  assert.match(calSidebar, /\.cal-sidebar[\s\S]*?var\(--surface-top/)
  assert.match(calSidebar, /\.cal-mini-day\.today\s+b[\s\S]*?var\(--on-accent/)
  assert.match(calMonth, /\.cal-day\.today\s+\.cal-day-num[\s\S]*?var\(--on-accent/)
  assert.match(calTimeGrid, /\.cal-time-dow\.today\s+b[\s\S]*?var\(--on-accent/)
  for (const [name, src] of [
    ['TaskQuickAdd.vue', quickAdd],
    ['CalendarEventCard.vue', calEventCard],
    ['CalendarTaskCard.vue', calTaskCard],
    ['CalendarFilterDrawer.vue', calFilterDrawer],
    ['CalendarSettingsDialog.vue', calSettingsDialog]
  ]) {
    assert.match(src, /--accent:\s*var\(--tactile-accent/, `${name} should rebind --accent to --tactile-accent`)
  }
})

test('R4a 审查修复：Teleport 弹层色板、暗色对比度、焦点环与移动端断点不被覆盖', () => {
  // C1: 所有挂载到 body / DialogPortal 的弹层与弹窗均重绑 --accent
  assert.match(workspaceCss, /\.clone-row-date-panel[\s\S]*?\.clone-date-popover-shell[\s\S]*?\.clone-organization-form[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(quickAdd, /\.cal-quick-date-popover[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(calTaskCard, /\.ctc-date-popover[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(dateTimePopover, /\.task-date-time-popover[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(datePanel, /\.clone-date-panel[\s\S]*?\.clone-quick-flyout[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(searchDialog, /\.tsd-backdrop[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(searchFilterSelect, /\.sfs-menu[\s\S]*?--accent:\s*var\(--tactile-accent/)
  // C2: 暗色高对比度前景使用 --on-accent
  assert.match(rail, /\.task-rail-bottom\s+b\{[^}]*color:var\(--on-accent/)
  assert.match(workspaceCss, /\.clone-folder-form\s+footer\s*>\s*\.clone-primary-button/)
  assert.match(workspaceCss, /\.clone-detail-subtask-row\.completed\s+\.clone-detail-subtask-check[\s\S]*?var\(--on-accent/)
  assert.match(quickAdd, /\.cal-quick-check-box\.done[\s\S]*?var\(--on-accent/)
  assert.match(calYear, /\.cal-year-day\.is-l4[\s\S]*?background:\s*var\(--tactile-accent[\s\S]*?color:\s*var\(--on-accent/)
  // I1: 移动端字号与紧凑条圆角不被后置桌面规则覆盖
  assert.match(workspaceCss, /@media\s*\(max-width:\s*760px\)\s*\{\s*\.clone-title-block\s+h1\s*\{\s*font-size:\s*19px;\s*\}\s*\}/)
  assert.match(calendarView, /@media\s*\(max-width:\s*1023px\)\s*\{\s*\.cal-title\s*\{\s*font-size:\s*15px;\s*\}\s*\}/)
  assert.match(calMonth, /@media\s*\(max-width:\s*1023px\)\s*\{\s*\.cal-event\s*\{\s*border-radius:\s*3px;\s*\}\s*\}/)
  // I2 & 行边框细节: 聚焦环、按键悬停保渐变、日历导航内描边防裁切、列表行常态无弧角底边
  assert.match(workspaceAll, /\.clone-quick-add\.is-collapsed:focus-within/)
  assert.match(calendarView, /\.cal-nav\s+button:focus-visible[\s\S]*?outline-offset:\s*-2px/)
  assert.match(calendarView, /\.cal-text-btn:hover[\s\S]*?var\(--btn-surface-top/)
  assert.doesNotMatch(taskRow, /\.clone-task-row\s*\{\s*--accent:[\s\S]*?border-radius:\s*10px;/)
})
