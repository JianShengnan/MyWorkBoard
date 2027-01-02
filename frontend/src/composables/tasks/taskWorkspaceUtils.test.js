import test from 'node:test'
import assert from 'node:assert/strict'
import { CircleMinus, Pencil, Plus, Trash2 } from 'lucide-vue-next'
import {
  activityIcon,
  activityTone,
  addDays,
  dateKey,
  formatBytes,
  formatCreatedAt,
  listActivityGroupLabel,
  lunarDayLabel,
  matchesFilterDraft,
  matchesTimeScope,
  reminderMinutesFromPresets,
  reminderPresetFromMinutes,
  reminderPresetFromTask,
  shortDateLabel,
  startOfDay,
  syncQuickRepeatFromRule,
  taskRangeLabel
} from './taskWorkspaceUtils.js'

test('date helpers normalize startOfDay, addDays, dateKey, and range labels', () => {
  const base = new Date(2026, 4, 10, 15, 30)
  const start = startOfDay(base)
  assert.equal(start.getHours(), 0)
  assert.equal(start.getMinutes(), 0)
  assert.equal(dateKey(addDays(start, 3)), '2026-05-13')
  assert.equal(shortDateLabel(new Date(2026, 4, 10, 9, 5).toISOString(), false).includes('09:05'), true)
  assert.equal(taskRangeLabel({ startAt: '2026-05-10T01:00:00.000Z', dueAt: '2026-05-10T05:00:00.000Z', allDay: false }), '')
  assert.ok(taskRangeLabel({ startAt: '2026-05-10T01:00:00.000Z', dueAt: '2026-05-12T05:00:00.000Z', allDay: true }).includes(' - '))
  assert.equal(formatCreatedAt(''), '未知')
  assert.match(formatCreatedAt('2026-05-10T01:00:00.000Z'), /2026/)
  assert.equal(formatBytes(512), '512 B')
  assert.equal(formatBytes(2048), '2 KB')
  assert.equal(formatBytes(2 * 1024 * 1024), '2.0 MB')
  assert.equal(lunarDayLabel('闰六月初三'), '初三')
})

test('reminder preset conversions round-trip preset and custom offsets', () => {
  assert.equal(reminderPresetFromMinutes(30), '30_MIN')
  assert.equal(reminderPresetFromMinutes(45), 'CUSTOM:45:MINUTE')
  assert.equal(reminderMinutesFromPresets(['1_DAY']), 1440)
  assert.equal(reminderMinutesFromPresets(['CUSTOM:2:HOUR']), 120)
  assert.equal(reminderMinutesFromPresets([]), null)
  assert.equal(reminderPresetFromTask({ kind: 'RELATIVE', offsetMinutes: 60 }, null), '1_HOUR')
  assert.equal(reminderPresetFromTask({ kind: 'RELATIVE', offsetMinutes: 15 }, null), 'CUSTOM:15:MINUTE')
  assert.equal(
    reminderPresetFromTask({ kind: 'ABSOLUTE', remindAt: '2026-05-08T01:00:00.000Z' }, '2026-05-10T01:00:00.000Z'),
    ''
  )
  assert.equal(
    reminderPresetFromTask({ kind: 'ABSOLUTE', remindAt: '2026-05-12T01:00:00.000Z' }, '2026-05-10T01:00:00.000Z'),
    '2_DAY'
  )
})

test('syncQuickRepeatFromRule parses built-in, lunar, and custom rules', () => {
  const target = {}
  syncQuickRepeatFromRule(target, 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR', 'COMPLETION_DATE')
  assert.equal(target.preset, 'WORKDAY')
  assert.equal(target.mode, 'COMPLETION_DATE')

  syncQuickRepeatFromRule(target, 'FREQ=YEARLY;X-TASK-KIND=LUNAR_YEARLY;X-LUNAR-MONTH=8;X-LUNAR-DAY=15')
  assert.equal(target.preset, 'LUNAR_YEARLY')
  assert.equal(target.lunarMonth, 8)
  assert.equal(target.lunarDay, 15)

  syncQuickRepeatFromRule(target, 'FREQ=MONTHLY;INTERVAL=2;BYDAY=2MO;COUNT=5')
  assert.equal(target.preset, 'CUSTOM')
  assert.equal(target.frequency, 'MONTHLY')
  assert.equal(target.interval, 2)
  assert.equal(target.monthMode, 'WEEKDAY')
  assert.equal(target.ordinal, 2)
  assert.equal(target.weekday, 'MO')
  assert.equal(target.endMode, 'COUNT')
  assert.equal(target.count, 5)
})

test('matchesTimeScope separates completed tasks from overdue open rules', () => {
  const dayStart = new Date(2026, 4, 10, 0, 0, 0)
  const dayEnd = new Date(2026, 4, 11, 0, 0, 0)
  const completedEarlier = { status: 'COMPLETED', dueAt: new Date(2026, 4, 1).toISOString(), completedAt: new Date(2026, 4, 2).toISOString() }
  const completedToday = { status: 'COMPLETED', dueAt: new Date(2026, 4, 1).toISOString(), completedAt: new Date(2026, 4, 10, 12).toISOString() }
  const overdueOpen = { status: 'OPEN', dueAt: new Date(2026, 4, 1).toISOString() }
  assert.equal(matchesTimeScope(completedEarlier, dayStart, dayEnd, dayStart), false)
  assert.equal(matchesTimeScope(completedToday, dayStart, dayEnd, dayStart), true)
  assert.equal(matchesTimeScope(overdueOpen, dayStart, dayEnd, dayStart), true)
})

test('matchesFilterDraft handles basic filters, note itemKind override, and list objectType', () => {
  const lists = [{ publicId: 'note-list', objectType: 'NOTE' }, { publicId: 'task-list', objectType: 'TASK' }]
  const baseFilter = {
    mode: 'BASIC',
    status: 'ALL',
    includeSubtasks: true,
    listIds: [],
    priorities: [],
    tagMode: 'ALL',
    tagIds: [],
    matchAllTags: false,
    taskTypes: ['NOTE'],
    keyword: '',
    dueRange: 'ALL'
  }
  assert.equal(matchesFilterDraft({ publicId: '1', listId: 'note-list', status: 'OPEN', title: 'A' }, baseFilter, lists), true)
  assert.equal(matchesFilterDraft({ publicId: '2', listId: 'note-list', itemKind: 'TASK', status: 'OPEN', title: 'B' }, baseFilter, lists), false)
  assert.equal(matchesFilterDraft({ publicId: '3', listId: 'task-list', deleted: true, status: 'OPEN', title: 'C' }, baseFilter, lists), false)
})

test('activity helpers classify icons, tones, and today group label', () => {
  assert.equal(activityIcon({ summary: '移出了任务', eventType: 'UPDATED' }), CircleMinus)
  assert.equal(activityTone({ summary: '移出了任务', eventType: 'UPDATED' }), 'is-destructive')
  assert.equal(activityIcon({ summary: '删除了任务', eventType: 'DELETED' }), Trash2)
  assert.equal(activityIcon({ summary: '创建了任务', eventType: 'CREATED' }), Plus)
  assert.equal(activityTone({ summary: '创建了任务', eventType: 'CREATED' }), 'is-created')
  assert.equal(activityIcon({ summary: '更新了任务', eventType: 'UPDATED' }), Pencil)
  assert.equal(activityTone({ summary: '更新了任务', eventType: 'UPDATED' }), 'is-updated')
  assert.match(listActivityGroupLabel(new Date()), /^今天 /)
})
