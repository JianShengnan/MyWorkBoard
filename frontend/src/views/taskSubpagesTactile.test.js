import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const srcDir = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const read = rel => readFileSync(resolve(srcDir, rel), 'utf8')

const quadrantView = read('views/TasksQuadrantView.vue')
const quadrantDialog = read('components/tasks/QuadrantEditDialog.vue')
const focusView = read('views/TaskFocusView.vue')
const focusBatch = read('components/tasks/FocusBatchDialog.vue')
const focusDetail = read('components/tasks/FocusRecordDetail.vue')
const focusRecord = read('components/tasks/FocusRecordDialog.vue')
const focusTarget = read('components/tasks/FocusTargetPicker.vue')
const focusDt = read('components/tasks/FocusDateTimeField.vue')
const habitsView = read('views/TaskHabitsView.vue')
const habitRow = read('components/habits/HabitRow.vue')
const habitForm = read('components/habits/HabitFormDialog.vue')
const habitWeek = read('components/habits/HabitWeekStrip.vue')
const habitDetail = read('components/habits/HabitDetailPanel.vue')
const countdownsView = read('views/TaskCountdownsView.vue')
const statsView = read('views/TaskStatsView.vue')
const appSettingsView = read('views/TaskAppSettingsView.vue')
const settingSwitch = read('components/settings/SettingSwitch.vue')
const settingsGroup = read('components/settings/SettingsGroup.vue')
const notificationsView = read('views/TaskNotificationsView.vue')
const summaryView = read('views/TaskSummaryWorkspace.vue')
const timelineView = read('views/TasksTimelineView.vue')

test('四象限与专注页统一轻拟物 3D 卡片/键帽并消除暗色荧光黄', () => {
  assert.match(quadrantView, /\.quadrant-page[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(quadrantView, /\.quadrant-head\s+h1[\s\S]*?Iowan Old Style/)
  assert.match(quadrantView, /\.quadrant-card[\s\S]*?var\(--surface-top\b/)
  assert.match(quadrantDialog, /\.qe-form[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(focusView, /\.focus-page[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(focusView, /\.focus-pane-head\s+h1[\s\S]*?Iowan Old Style/)
  assert.match(focusView, /\.focus-primary[\s\S]*?var\(--accent-top/)
  assert.match(focusView, /\.focus-card[\s\S]*?var\(--surface-top\b/)
  for (const [name, src] of [
    ['FocusBatchDialog.vue', focusBatch],
    ['FocusRecordDetail.vue', focusDetail],
    ['FocusRecordDialog.vue', focusRecord],
    ['FocusTargetPicker.vue', focusTarget],
    ['FocusDateTimeField.vue', focusDt]
  ]) {
    assert.match(src, /--accent:\s*var\(--tactile-accent/, `${name} should rebind --accent`)
  }
})

test('习惯、倒数纪念日与任务统计去除硬编码冷蓝 #3d8fce/#3f7ae0 并切换轻拟物令牌', () => {
  assert.match(habitsView, /--hb-accent:\s*var\(--tactile-accent/)
  assert.match(habitsView, /\.hp-title[\s\S]*?Iowan Old Style/)
  assert.match(habitRow, /\.hr\.is-active[\s\S]*?var\(--tactile-accent/)
  assert.match(habitForm, /<style scoped>\s*\.hf-mask[^{]*\{/)
  assert.match(habitRow, /\.hr-check\.is-done[\s\S]*?var\(--on-accent/)
  assert.match(habitWeek, /\.habit-week-day\.is-active[\s\S]*?var\(--tactile-accent/)
  assert.match(habitDetail, /\.hd-stat[\s\S]*?var\(--surface-top\b/)
  assert.match(habitDetail, /\.hd-cell\.is-done[\s\S]*?var\(--tactile-accent/)
  assert.match(countdownsView, /--cd-accent:\s*var\(--tactile-accent/)
  assert.match(countdownsView, /\.cd-title[\s\S]*?Iowan Old Style/)
  assert.match(statsView, /const BLUE = '\$tactile-accent'/)
  assert.match(statsView, /\.ts-done[\s\S]*?var\(--accent-top/)
  assert.match(statsView, /\.ts-card[\s\S]*?var\(--surface-top\b/)
  assert.match(statsView, /\.ts-kpis\s+b[\s\S]*?var\(--accent-ink/)
})

test('任务设置、通知中心、摘要与时间线统一轻拟物视觉与无荧光黄状态', () => {
  assert.match(appSettingsView, /\.aps-sheet[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(appSettingsView, /\.aps-nav\s+button\.active[\s\S]*?var\(--tactile-accent-soft/)
  assert.match(settingSwitch, /\.set-switch\.is-on\{[^}]*var\(--tactile-accent/)
  assert.match(settingsGroup, /\.set-card-body\{[^}]*var\(--surface-top\b/)
  assert.doesNotMatch(notificationsView, /<p class="label">TASKS<\/p>/)
  assert.match(notificationsView, /\.notification-page[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(notificationsView, /\.notification-tabs\s+span\.online\{[^}]*var\(--tactile-income/)
  assert.match(summaryView, /\.summary-workspace[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(timelineView, /\.timeline-page[\s\S]*?--primary:\s*var\(--tactile-accent/)
})
