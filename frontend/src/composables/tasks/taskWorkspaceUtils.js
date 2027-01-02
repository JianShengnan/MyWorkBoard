import { CircleMinus, Pencil, Plus, Trash2 } from 'lucide-vue-next'
import { daysUntil, effectiveTarget, parseKey } from '../../components/countdowns/countdownUtils.js'
import { dayLabel, timeLabel } from '../../utils/dateFormat.js'
import { taskCompletedWithin, taskHitsDay, taskMatchesTimeWindow, taskOverlapsKeys, taskRange } from '../../utils/taskDates.js'
import { matchesFilterRules } from '../../views/taskFilterRules.js'
import { buildAdvancedFilterRules } from '../../views/taskAdvancedFilter.js'
import { localDateKey } from '../../views/taskQuickAddDate.js'
import { DAY_CODES, createQuickRepeatState } from '../../views/taskQuickAddRepeat.js'

export const DETAIL_REMINDER_PRESET_MINUTES = {
  ON_TIME: 0,
  TODAY: 0,
  '5_MIN': 5,
  '30_MIN': 30,
  '1_HOUR': 60,
  '1_DAY': 1440,
  '2_DAY': 2880,
  '3_DAY': 4320,
  '1_WEEK': 10080
}

export const DETAIL_REMINDER_UNIT_MINUTES = { MINUTE: 1, HOUR: 60, DAY: 1440, WEEK: 10080 }

export function startOfDay(date) {
  const next = new Date(date)
  next.setHours(0, 0, 0, 0)
  return next
}

export function addDays(date, days) {
  const next = new Date(date)
  next.setDate(next.getDate() + days)
  return next
}

export function dateKey(value) {
  return `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`
}

export function formatDate(value) {
  return new Intl.DateTimeFormat('zh-CN', {
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit'
  }).format(new Date(value))
}

export function isRangeValue(startValue, dueValue) {
  if (!startValue || !dueValue) return false
  const start = new Date(startValue)
  const due = new Date(dueValue)
  if (Number.isNaN(start.getTime()) || Number.isNaN(due.getTime())) return false
  return start.getTime() !== due.getTime()
}

export function compactDateText(value, allDay) {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  const sameYear = date.getFullYear() === new Date().getFullYear()
  const day = new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', ...(sameYear ? {} : { year: 'numeric' }) }).format(date)
  const timed = !allDay && (date.getHours() || date.getMinutes())
  return timed ? `${day} ${new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit' }).format(date)}` : day
}

export function shortDateLabel(value, allDay) {
  const date = new Date(value)
  const day = dayLabel(date)
  if (allDay !== false) return day
  return `${day} ${timeLabel(date)}`
}

export function taskRangeLabel(task) {
  if (!task?.startAt || !task?.dueAt) return ''
  const start = new Date(task.startAt)
  const end = new Date(task.dueAt)
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return ''
  if (dateKey(start) === dateKey(end)) return ''
  return `${shortDateLabel(task.startAt, task.allDay)} - ${shortDateLabel(task.dueAt, task.allDay)}`
}

export function taskDateLabel(task, isDueToday) {
  const range = taskRangeLabel(task)
  if (range) return range
  if (isDueToday) return '今天'
  const date = new Date(task.dueAt)
  const tomorrow = new Date()
  tomorrow.setDate(tomorrow.getDate() + 1)
  if (date.toDateString() === tomorrow.toDateString()) return '明天'
  const label = dayLabel(date)
  return date.getHours() || date.getMinutes() ? `${label} ${timeLabel(date)}` : label
}

export function completedDateLabel(task) {
  if (!task.completedAt) return '已完成'
  const date = new Date(task.completedAt)
  if (Number.isNaN(date.getTime())) return '已完成'
  const day = dayLabel(date)
  return date.getHours() || date.getMinutes() ? `${day} ${timeLabel(date)}` : day
}

export function quickDateLabel(value, allDay = false) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '日期'
  const today = new Date()
  const tomorrow = addDays(new Date(today.getFullYear(), today.getMonth(), today.getDate()), 1)
  const key = localDateKey(date)
  const prefix = key === localDateKey(today)
    ? '今天'
    : key === localDateKey(tomorrow)
      ? '明天'
      : new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric' }).format(date)
  if (allDay || (!date.getHours() && !date.getMinutes())) return prefix
  return `${prefix} ${new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit' }).format(date)}`
}

export function formatCreatedAt(value) {
  if (!value) return '未知'
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit'
  }).format(new Date(value))
}

export function formatBytes(size = 0) {
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${Math.round(size / 1024)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

export function toLocal(value) {
  if (!value) return ''
  const date = new Date(value)
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}T${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}

export function countdownLabel(item, today = localDateKey(new Date())) {
  const target = effectiveTarget(item, today)
  if (!target) return '倒数日'
  const days = daysUntil(item, today)
  if (item.displayRule === 'D3' && days > 0) return `${days} 天后`
  if (item.displayRule === 'D7' && days > 0) return `${days} 天后`
  return days >= 0 ? `还有 ${days} 天` : `已过 ${Math.abs(days)} 天`
}

export function iconBadgeStyle(color) {
  if (!color) return undefined
  return { background: `color-mix(in srgb, ${color} 20%, transparent)`, color }
}

export function lunarDayLabel(value) {
  if (!value) return ''
  const text = String(value).trim()
  if (/^(?:闰)?(?:正|冬|腊|[一二三四五六七八九十]{1,3}|\d{1,2})月/.test(text)) {
    return text.replace(/^(?:闰)?(?:正|冬|腊|[一二三四五六七八九十]{1,3}|\d{1,2})月/, '')
  }
  return text
}

export function miniCalendarAriaLabel(cell) {
  return `${cell.date.getMonth() + 1}月${cell.date.getDate()}日${cell.lunar ? `，${cell.lunar}` : ''}${cell.holiday ? `，${cell.holiday.name}${cell.holiday.off ? '休息' : '调休上班'}` : ''}${cell.hasTask ? '，有待办任务' : ''}`
}

export function priorityLabel(value) {
  return { NONE: '无', LOW: '低', MEDIUM: '中', HIGH: '高' }[value] || value
}

export function recurrenceLabel(value, recurrenceOptions = []) {
  return recurrenceOptions.find(option => option.value === value)?.label || (value ? '自定义' : '不重复')
}

export function recurrenceValue(value, recurrenceOptions = []) {
  return recurrenceOptions.some(option => option.value === value) ? value : value ? 'CUSTOM' : ''
}

export function reminderPresetFromMinutes(minutes) {
  const value = Number(minutes)
  const found = Object.entries(DETAIL_REMINDER_PRESET_MINUTES).find(([, amount]) => amount === value)
  if (found) return found[0]
  return Number.isFinite(value) ? `CUSTOM:${Math.max(1, Math.round(value))}:MINUTE` : '30_MIN'
}

export function reminderMinutesFromPresets(presets) {
  const first = (presets || [])[0]
  if (!first) return null
  if (DETAIL_REMINDER_PRESET_MINUTES[first] != null) return DETAIL_REMINDER_PRESET_MINUTES[first]
  const match = /^CUSTOM:(\d+):(MINUTE|HOUR|DAY|WEEK)$/.exec(first)
  if (match) return Number(match[1]) * (DETAIL_REMINDER_UNIT_MINUTES[match[2]] || 1)
  return 30
}

export function reminderPresetFromTask(reminder, dueAt) {
  if (reminder?.kind === 'ABSOLUTE' && reminder.remindAt) {
    if (!dueAt) return ''
    const dayStart = date => { const copy = new Date(date); copy.setHours(0, 0, 0, 0); return copy }
    const days = Math.round((dayStart(new Date(reminder.remindAt)) - dayStart(new Date(dueAt))) / 86400000)
    if (days === 0) return 'TODAY'
    if (days === 1) return '1_DAY'
    if (days === 2) return '2_DAY'
    if (days === 3) return '3_DAY'
    if (days === 7) return '1_WEEK'
    return days >= 1 ? `CUSTOM:${days}:DAY` : ''
  }
  const offset = Number(reminder?.offsetMinutes)
  if (!Number.isFinite(offset) || offset < 0) return ''
  return { 0: 'ON_TIME', 5: '5_MIN', 30: '30_MIN', 60: '1_HOUR', 1440: '1_DAY' }[offset] ?? `CUSTOM:${offset}:MINUTE`
}

export function checklistReminderLocalValue(value) {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  const pad = number => String(number).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

export function formatChecklistReminder(value) {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' }).format(date)
}

export function syncQuickRepeatFromRule(target, rule = '', anchor = 'DUE_DATE') {
  Object.assign(target, createQuickRepeatState())
  const value = String(rule || '')
  const parts = Object.fromEntries(value.split(';').map(item => item.split('=')).filter(item => item.length === 2))
  if (!value) return
  target.mode = anchor === 'COMPLETION_DATE' ? 'COMPLETION_DATE' : 'DUE_DATE'
  if (value === 'FREQ=DAILY') target.preset = 'DAILY'
  else if (value === 'FREQ=WEEKLY') target.preset = 'WEEKLY'
  else if (value === 'FREQ=MONTHLY') target.preset = 'MONTHLY'
  else if (value === 'FREQ=YEARLY') target.preset = 'YEARLY'
  else if (value === 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR') target.preset = 'WORKDAY'
  else if (value === 'FREQ=WEEKLY;BYDAY=SA,SU') target.preset = 'WEEKEND'
  else if (parts['X-TASK-KIND'] === 'LEGAL_WORKDAY') target.preset = 'LEGAL_WORKDAY'
  else if (parts['X-TASK-KIND'] === 'LEGAL_HOLIDAY') target.preset = 'LEGAL_HOLIDAY'
  else if (parts['X-TASK-KIND'] === 'LUNAR_MONTHLY') { target.preset = 'LUNAR_MONTHLY'; target.lunarDay = Number(parts['X-LUNAR-DAY']) || 1 }
  else if (parts['X-TASK-KIND'] === 'LUNAR_YEARLY') { target.preset = 'LUNAR_YEARLY'; target.lunarMonth = Number(parts['X-LUNAR-MONTH']) || 1; target.lunarDay = Number(parts['X-LUNAR-DAY']) || 1 }
  else {
    target.preset = 'CUSTOM'
    target.frequency = parts.FREQ || 'WEEKLY'
    target.interval = Number(parts.INTERVAL) || 1
    const byDays = parts.BYDAY ? parts.BYDAY.split(',') : []
    const ordinalDay = byDays.find(day => /^-?\d+(MO|TU|WE|TH|FR|SA|SU)$/.test(day))
    target.weekdays = byDays.map(day => day.replace(/^-?\d+/, '')).filter(day => DAY_CODES.includes(day))
    if (ordinalDay) {
      target.monthMode = 'WEEKDAY'
      target.ordinal = Number(ordinalDay.match(/^-?\d+/)?.[0]) || 1
      target.weekday = ordinalDay.replace(/^-?\d+/, '')
    } else if (parts.BYSETPOS) {
      target.monthMode = 'WORKDAY'
      target.workdayPosition = Number(parts.BYSETPOS) < 0 ? -1 : 1
    }
    target.month = Number(parts.BYMONTH) || 1
    target.lastDay = Number(parts.BYMONTHDAY) === -1
    const byMonthDays = String(parts.BYMONTHDAY || '').split(',').map(Number).filter(v => Number.isFinite(v) && v >= 1 && v <= 31)
    target.monthDays = byMonthDays.length ? byMonthDays : [1]
    if (target.frequency === 'DAILY' && byDays.join(',') === 'MO,TU,WE,TH,FR') target.skipWeekends = true
    target.endMode = parts.COUNT ? 'COUNT' : parts.UNTIL ? 'UNTIL' : 'NEVER'
    target.count = Number(parts.COUNT) || 10
    target.until = parts.UNTIL ? `${parts.UNTIL.slice(0, 4)}-${parts.UNTIL.slice(4, 6)}-${parts.UNTIL.slice(6, 8)}` : ''
    target.skipLegalHolidays = parts['X-SKIP-HOLIDAYS'] === 'TRUE'
    target.skipWeekends = parts['X-SKIP-WEEKENDS'] === 'TRUE'
  }
  if (parts.COUNT) { target.endMode = 'COUNT'; target.count = Number(parts.COUNT) || 1 }
  if (parts.UNTIL) { target.endMode = 'UNTIL'; target.until = `${parts.UNTIL.slice(0, 4)}-${parts.UNTIL.slice(4, 6)}-${parts.UNTIL.slice(6, 8)}` }
}

export function listActivityGroupLabel(date) {
  const today = new Date()
  const day = new Date(date.getFullYear(), date.getMonth(), date.getDate())
  const current = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  const dayName = new Intl.DateTimeFormat('zh-CN', { weekday: 'long' }).format(date)
  if (day.getTime() === current.getTime()) return `今天 ${dayName}`
  return new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }).format(date)
}

export function formatListActivityTime(value) {
  const date = new Date(value)
  const elapsed = Math.max(0, Date.now() - date.getTime())
  if (elapsed < 60 * 60 * 1000) return `${Math.max(1, Math.floor(elapsed / 60000))}分钟前`
  if (elapsed < 24 * 60 * 60 * 1000) return `${Math.floor(elapsed / (60 * 60 * 1000))}小时前`
  return new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(date)
}

export function activityIcon(item) {
  if (item.summary?.startsWith('移出') || ['DELETED', 'ATTACHMENT_DELETED'].includes(item.eventType)) {
    return item.summary?.startsWith('移出') ? CircleMinus : Trash2
  }
  if (['CREATED', 'RESTORED', 'ATTACHMENT_ADDED'].includes(item.eventType)) return Plus
  return Pencil
}

export function activityTone(item) {
  if (item.summary?.startsWith('移出') || ['DELETED', 'ATTACHMENT_DELETED'].includes(item.eventType)) return 'is-destructive'
  return ['CREATED', 'RESTORED', 'ATTACHMENT_ADDED'].includes(item.eventType) ? 'is-created' : 'is-updated'
}

export function matchesTimeScope(task, dayStart, dayEnd, overdueBefore) {
  if (task.status === 'COMPLETED') return taskCompletedWithin(task, dayStart, dayEnd)
  return taskMatchesTimeWindow(task, dayStart, dayEnd, overdueBefore)
}

export function matchesFilterDraft(task, filter, lists = []) {
  if (task.deleted) return false
  const listObjectType = lists.find(list => list.publicId === task.listId)?.objectType || 'TASK'
  const effectiveTaskType = task.itemKind || listObjectType
  if (filter.mode === 'ADVANCED') {
    try { return matchesFilterRules({ ...task, objectType: effectiveTaskType }, buildAdvancedFilterRules(filter.advanced.conditions, filter.advanced.joins)) }
    catch { return false }
  }
  if (filter.status !== 'ALL' && task.status !== filter.status) return false
  if (!filter.includeSubtasks && task.parentId) return false
  if (filter.listIds.length && !filter.listIds.includes(task.listId)) return false
  if (filter.priorities.length && !filter.priorities.includes(task.priority)) return false
  const taskTags = task.tagIds || []
  if (filter.tagMode === 'NO_TAGS' && taskTags.length) return false
  if (filter.tagMode === 'HAS_TAGS' && !taskTags.length) return false
  if (filter.tagMode === 'SELECTED' && filter.tagIds.length && (filter.matchAllTags ? !filter.tagIds.every(id => taskTags.includes(id)) : !filter.tagIds.some(id => taskTags.includes(id)))) return false
  if (filter.taskTypes?.length && !filter.taskTypes.includes(effectiveTaskType)) return false
  if (filter.keyword && !`${task.title} ${task.description || ''}`.toLocaleLowerCase().includes(filter.keyword.toLocaleLowerCase())) return false
  const dueDate = task.dueAt ? new Date(task.dueAt) : null
  const today = new Date(); today.setHours(0, 0, 0, 0)
  const tomorrow = new Date(today); tomorrow.setDate(tomorrow.getDate() + 1)
  const range = taskRange(task)
  if (filter.dueRange === 'NONE' && dueDate) return false
  if (filter.dueRange === 'REPEATING' && !task.rrule) return false
  if (filter.dueRange === 'CUSTOM' && (!dueDate || !filter.dueStart || !filter.dueEnd || !taskOverlapsKeys(task, filter.dueStart, filter.dueEnd, parseKey))) return false
  if (['TODAY', 'TOMORROW', 'NEXT7', 'OVERDUE', 'THIS_WEEK', 'NEXT_WEEK', 'THIS_MONTH', 'NEXT_MONTH'].includes(filter.dueRange)) {
    if (!dueDate) return false
    const weekStart = new Date(today); weekStart.setDate(today.getDate() - ((today.getDay() + 6) % 7))
    const nextWeek = new Date(weekStart); nextWeek.setDate(nextWeek.getDate() + 7)
    const nextMonth = new Date(today.getFullYear(), today.getMonth() + 1, 1)
    const windows = {
      TODAY: [today, tomorrow],
      TOMORROW: [tomorrow, addDays(tomorrow, 1)],
      NEXT7: [today, new Date(today.getTime() + 8 * 86400000)],
      THIS_WEEK: [weekStart, nextWeek],
      NEXT_WEEK: [nextWeek, new Date(nextWeek.getTime() + 7 * 86400000)],
      THIS_MONTH: [new Date(today.getFullYear(), today.getMonth(), 1), nextMonth],
      NEXT_MONTH: [nextMonth, new Date(today.getFullYear(), today.getMonth() + 2, 1)]
    }
    if (filter.dueRange === 'OVERDUE') {
      const endedAt = range ? range.end : dueDate
      if (!(endedAt < today && task.status === 'OPEN')) return false
    } else {
      const window = windows[filter.dueRange]
      if (window && !taskHitsDay(task, window[0], window[1])) return false
    }
  }
  return true
}
