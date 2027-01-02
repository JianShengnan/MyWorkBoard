import { computed, nextTick, reactive, ref } from 'vue'
import {
  apiCreateTaskReminder,
  apiDeleteTaskReminder,
  apiListTaskReminders
} from '../../../packages/api-client/src/index.js'
import { calendarMonthDays, localDateKey, quickReminderOptions as getQuickReminderOptions, quickReminderPayloads, quickReminderPresetLabel } from '../../views/taskQuickAddDate.js'
import {
  DAY_CODES,
  buildQuickRepeatRule,
  createQuickRepeatState,
  quickRepeatValidation
} from '../../views/taskQuickAddRepeat.js'
import { isRangeValue, reminderPresetFromTask, syncQuickRepeatFromRule, toLocal } from './taskWorkspaceUtils.js'

const QUICK_WEEKDAY_TEXT = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
const QUICK_REPEAT_GROUPS = {
  WORKDAY: 'group-workday',
  LEGAL_WORKDAY: 'group-workday',
  WEEKEND: 'group-holiday',
  LEGAL_HOLIDAY: 'group-holiday',
  LUNAR_MONTHLY: 'group-lunar',
  LUNAR_YEARLY: 'group-lunar'
}

export function useTaskRowDateEditor({
  store,
  quickCalendarMonth,
  quickReminderRecent,
  rememberQuickReminderPreset,
  quickFlyoutStyle,
  api = { apiListTaskReminders, apiDeleteTaskReminder, apiCreateTaskReminder }
}) {
  const rowDateTaskId = ref('')
  const rowDatePanel = reactive({
    mode: 'DATE',
    selectedDate: '',
    time: '',
    allDay: false,
    rangeStart: '',
    rangeEnd: '',
    rangeStartTime: '09:00',
    rangeEndTime: '10:00'
  })
  const rowDateAnchor = ref(null)
  const rowDateStyle = ref({})
  const rowDatePanelRef = ref(null)
  const rowTimeListOpen = ref(false)
  let rowDateObserver = null

  const rowDateTarget = computed(() => store.tasks.find(item => item.publicId === rowDateTaskId.value) || null)

  const rowDateMenu = ref('')
  const rowReminderToggleRef = ref(null)
  const rowReminderMenuRef = ref(null)
  const rowReminderMenuStyle = ref({})
  const rowRepeatToggleRef = ref(null)
  const rowRepeatMenuRef = ref(null)
  const rowRepeatMenuStyle = ref({})
  const rowEndToggleRef = ref(null)
  const rowEndMenuRef = ref(null)
  const rowEndMenuStyle = ref({})
  const rowRepeatGroupOpen = ref('')
  const rowEndPanel = ref('')
  const rowEndCountDraft = ref(10)
  const rowEndCalendarMonth = ref(new Date(new Date().getFullYear(), new Date().getMonth(), 1))
  const rowRepeatEditorOpen = ref(false)
  const rowRepeatError = ref('')
  const rowRepeat = reactive(createQuickRepeatState())
  const rowReminderLoading = ref(false)
  const rowReminderDirty = ref(false)
  const rowReminderExisting = ref([])
  const rowReminderConfig = reactive({ presets: [], amount: 1, unit: 'DAY', time: '09:00' })
  let rowFlyoutObserver = null
  let rowReminderLoadSeq = 0

  function stopRowFlyoutObserver() {
    rowFlyoutObserver?.disconnect()
    rowFlyoutObserver = null
  }

  function resetRowDateMenu() {
    rowDateMenu.value = ''
    rowTimeListOpen.value = false
    rowEndPanel.value = ''
    stopRowFlyoutObserver()
  }

  function openRowDateEditor(task, anchorEl = null) {
    if (rowDateTaskId.value === task.publicId) {
      closeRowDateEditor()
      return
    }
    rowDateTaskId.value = task.publicId
    rowDateAnchor.value = anchorEl
    rowTimeListOpen.value = false
    const due = task.dueAt ? new Date(task.dueAt) : null
    const allDay = Boolean(task.allDay)
    rowDatePanel.mode = isRangeValue(task.startAt, task.dueAt) ? 'RANGE' : 'DATE'
    rowDatePanel.selectedDate = due ? localDateKey(due) : ''
    rowDatePanel.time = due && !allDay ? toLocal(task.dueAt).slice(11, 16) : ''
    rowDatePanel.allDay = allDay || !due
    rowDatePanel.rangeStart = task.startAt ? localDateKey(new Date(task.startAt)) : ''
    rowDatePanel.rangeEnd = due ? localDateKey(due) : ''
    if (task.startAt && due) {
      rowDatePanel.rangeStartTime = toLocal(task.startAt).slice(11, 16)
      rowDatePanel.rangeEndTime = toLocal(task.dueAt).slice(11, 16)
    }
    const monthBase = due || new Date()
    quickCalendarMonth.value = new Date(monthBase.getFullYear(), monthBase.getMonth(), 1)
    syncQuickRepeatFromRule(rowRepeat, task.rrule || '', task.recurrenceAnchor || 'DUE_DATE')
    rowRepeatEditorOpen.value = false
    resetRowDateMenu()
    void loadRowReminders(task)
    nextTick(positionRowDatePanel)
  }

  function closeRowDateEditor() {
    rowDateTaskId.value = ''
    rowDateAnchor.value = null
    rowDateObserver?.disconnect()
    rowDateObserver = null
    resetRowDateMenu()
  }

  function positionRowDatePanel() {
    rowDateObserver?.disconnect()
    rowDateObserver = null
    const panel = rowDatePanelRef.value
    if (!panel) return
    const width = 378
    const height = panel.offsetHeight || 560
    const rect = rowDateAnchor.value?.getBoundingClientRect()
    const left = rect ? Math.max(12, Math.min(rect.left, window.innerWidth - width - 12)) : Math.max(12, (window.innerWidth - width) / 2)
    const below = rect ? rect.bottom + 6 : 120
    const top = below + height <= window.innerHeight - 12 ? below : Math.max(12, Math.min((rect?.top || below) - height - 6, window.innerHeight - height - 12))
    rowDateStyle.value = { position: 'fixed', top: `${top}px`, left: `${left}px`, width: `${width}px` }
    rowDateObserver = new ResizeObserver(positionRowDatePanel)
    rowDateObserver.observe(panel)
  }

  function setRowDateMode(mode) {
    rowDatePanel.mode = mode
    if (mode === 'RANGE') {
      rowDatePanel.allDay = false
      if (!rowDatePanel.rangeStart) rowDatePanel.rangeStart = rowDatePanel.rangeEnd || rowDatePanel.selectedDate
      return
    }
    rowDatePanel.rangeStart = ''
    rowDatePanel.rangeEnd = ''
  }

  function pickRowRangeStart(key) {
    rowDatePanel.rangeStart = key
    if (!rowDatePanel.rangeEnd || rowDatePanel.rangeEnd < key) rowDatePanel.rangeEnd = key
  }

  function pickRowRangeEnd(key) {
    if (rowDatePanel.rangeStart && key < rowDatePanel.rangeStart) {
      rowDatePanel.rangeEnd = rowDatePanel.rangeStart
      rowDatePanel.rangeStart = key
      return
    }
    rowDatePanel.rangeEnd = key
  }

  function chooseRowDatePreset(preset) {
    const now = new Date()
    const date = new Date(now.getFullYear(), now.getMonth(), now.getDate())
    if (preset === 'TOMORROW') date.setDate(date.getDate() + 1)
    if (preset === 'NEXT_WEEK') {
      const daysUntilNextMonday = ((8 - date.getDay()) % 7) || 7
      date.setDate(date.getDate() + daysUntilNextMonday)
    }
    if (preset === 'NEXT_MONTH') date.setMonth(date.getMonth() + 1, 1)
    const key = localDateKey(date)
    quickCalendarMonth.value = new Date(date.getFullYear(), date.getMonth(), 1)
    if (rowDatePanel.mode === 'RANGE') {
      rowDatePanel.rangeStart = key
      rowDatePanel.rangeEnd = ''
    } else rowDatePanel.selectedDate = key
  }

  function selectRowDate(key) {
    if (rowDatePanel.mode !== 'RANGE') {
      rowDatePanel.selectedDate = key
      return
    }
    if (!rowDatePanel.rangeStart || rowDatePanel.rangeEnd) {
      rowDatePanel.rangeStart = key
      rowDatePanel.rangeEnd = ''
      return
    }
    if (key < rowDatePanel.rangeStart) {
      rowDatePanel.rangeStart = key
      rowDatePanel.rangeEnd = ''
    } else rowDatePanel.rangeEnd = key
  }

  function selectRowTime(time) {
    rowDatePanel.time = time
    rowDatePanel.allDay = false
    rowTimeListOpen.value = false
  }

  function clearRowTime() {
    rowDatePanel.time = ''
    rowDatePanel.allDay = true
  }

  function clearRowDateFromPanel() {
    const task = store.tasks.find(item => item.publicId === rowDateTaskId.value)
    closeRowDateEditor()
    if (task) void saveRowDate(task, '', { startAt: '', allDay: false })
  }

  async function saveRowDate(task, dueAt = '', extra = {}) {
    try {
      await store.update(task, { dueAt, allDay: extra.allDay ?? false, ...extra })
      rowDateTaskId.value = ''
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || '日期更新失败'
    }
  }

  async function applyRowDatePanel() {
    const task = store.tasks.find(item => item.publicId === rowDateTaskId.value)
    if (!task) {
      closeRowDateEditor()
      return
    }
    const rule = buildQuickRepeatRule(rowRepeat)
    const anchor = rule ? (rowRepeat.mode === 'COMPLETION_DATE' ? 'COMPLETION_DATE' : 'DUE_DATE') : ''
    let newDueAt = ''
    if (rowDatePanel.mode === 'RANGE') {
      if (!rowDatePanel.rangeStart || !rowDatePanel.rangeEnd) {
        store.error = '请选择有效的开始和结束日期'
        return
      }
      const startAt = new Date(`${rowDatePanel.rangeStart}T${rowDatePanel.allDay ? '00:00' : (rowDatePanel.rangeStartTime || '09:00')}`).toISOString()
      newDueAt = new Date(`${rowDatePanel.rangeEnd}T${rowDatePanel.allDay ? '00:00' : (rowDatePanel.rangeEndTime || '10:00')}`).toISOString()
      if (newDueAt <= startAt) {
        store.error = '请选择有效的开始和结束日期'
        return
      }
      await saveRowDate(task, newDueAt, { startAt, allDay: rowDatePanel.allDay, rrule: rule, recurrenceAnchor: anchor })
    } else {
      if (!rowDatePanel.selectedDate) {
        store.error = '请选择日期'
        return
      }
      newDueAt = new Date(`${rowDatePanel.selectedDate}T${rowDatePanel.time || '00:00'}`).toISOString()
      await saveRowDate(task, newDueAt, { startAt: '', allDay: !rowDatePanel.time, rrule: rule, recurrenceAnchor: anchor })
    }
    await syncRowReminders(task.publicId, newDueAt, rowDatePanel.mode === 'RANGE' ? rowDatePanel.allDay : !rowDatePanel.time)
    closeRowDateEditor()
  }

  function closeRowDatePanelOnOutsidePointer(event) {
    if (!rowDateTaskId.value) return
    if (event.target.closest?.('.clone-row-date-panel, .clone-quick-flyout, [data-row-date-trigger]')) return
    closeRowDateEditor()
  }

  function closeRowDateMenuOnOutsidePointer(event) {
    if (!rowDateMenu.value) return
    if (event.target.closest?.('.clone-quick-flyout, .clone-date-prop-trigger, .clone-date-prop-clear, .clone-date-time-list')) return
    resetRowDateMenu()
  }

  async function loadRowReminders(task) {
    rowReminderExisting.value = []
    rowReminderConfig.presets = []
    rowReminderDirty.value = false
    if (!store.online || !task?.publicId) return
    const seq = ++rowReminderLoadSeq
    const taskId = task.publicId
    rowReminderLoading.value = true
    try {
      const reminders = await api.apiListTaskReminders(taskId)
      if (seq !== rowReminderLoadSeq || rowDateTarget.value?.publicId !== taskId) return
      rowReminderExisting.value = reminders || []
      rowReminderConfig.presets = (reminders || []).map(reminder => reminderPresetFromTask(reminder, task.dueAt)).filter(Boolean)
    } catch { /* 读取失败时按无提醒展示，保存日期不受影响 */ }
    finally { if (seq === rowReminderLoadSeq) rowReminderLoading.value = false }
  }

  async function syncRowReminders(taskPublicId, dueAt, allDay) {
    if (!rowReminderDirty.value) return
    if (!store.online) { store.error = '提醒需要联网保存'; return }
    for (const reminder of rowReminderExisting.value) {
      try { await api.apiDeleteTaskReminder(taskPublicId, reminder.publicId, reminder.revision) }
      catch (error) { store.error = error?.response?.data?.detail || error?.message || '提醒更新失败'; return }
    }
    rowReminderExisting.value = []
    if (rowReminderConfig.presets.length && dueAt) {
      for (const preset of rowReminderConfig.presets) {
        let payloads = []
        try {
          payloads = quickReminderPayloads({ dueAt, allDay, config: { enabled: true, presets: [preset], amount: rowReminderConfig.amount, unit: rowReminderConfig.unit, time: rowReminderConfig.time } })
        } catch { store.error = '部分提醒与新日期不兼容，已跳过该提醒'; continue }
        for (const payload of payloads) {
          try { rowReminderExisting.value.push(await api.apiCreateTaskReminder(taskPublicId, payload)) }
          catch (error) { store.error = error?.response?.data?.detail || error?.message || '提醒保存失败'; return }
        }
      }
    }
  }

  function selectRowReminder(preset) {
    rowReminderDirty.value = true
    const selected = rowReminderConfig.presets.includes(preset)
    rowReminderConfig.presets = selected
      ? rowReminderConfig.presets.filter(value => value !== preset)
      : [...rowReminderConfig.presets, preset]
    if (!selected) rememberQuickReminderPreset(preset)
    if (preset === 'CUSTOM' && !selected) {
      rowReminderConfig.amount = 1
      rowReminderConfig.unit = rowDatePanel.allDay ? 'DAY' : 'MINUTE'
    }
  }

  function clearRowReminders() {
    rowReminderDirty.value = true
    rowReminderConfig.presets = []
  }

  function applyRowReminderCustom() {
    rowReminderDirty.value = true
    const amount = Math.max(1, Math.round(Number(rowReminderConfig.amount) || 1))
    rowReminderConfig.amount = amount
    const encoded = `CUSTOM:${amount}:${rowReminderConfig.unit}`
    rowReminderConfig.presets = rowReminderConfig.presets.map(value => value === 'CUSTOM' ? encoded : value)
    if (!rowReminderConfig.presets.includes(encoded)) rowReminderConfig.presets = [...rowReminderConfig.presets, encoded]
    rememberQuickReminderPreset(encoded)
  }

  function cancelRowReminderCustom() {
    rowReminderConfig.presets = rowReminderConfig.presets.filter(value => value !== 'CUSTOM')
  }

  const rowReminderMenuOptions = computed(() => getQuickReminderOptions(rowDatePanel.allDay).map(option => ({ ...option, label: rowDatePanel.allDay && option.value !== 'CUSTOM' ? `${option.label} (${rowReminderConfig.time})` : option.label })))
  const rowReminderSummary = computed(() => rowReminderConfig.presets.map(value => quickReminderPresetLabel(value, rowDatePanel.allDay, rowReminderConfig.time)).join('、'))
  const rowReminderValidPreset = value => {
    if (/^CUSTOM:(\d+):(MINUTE|HOUR|DAY|WEEK)$/.test(value)) return rowDatePanel.allDay ? !value.endsWith(':MINUTE') && !value.endsWith(':HOUR') : true
    return rowDatePanel.allDay ? ['TODAY', '1_DAY', '2_DAY', '3_DAY', '1_WEEK'].includes(value) : ['ON_TIME', '5_MIN', '30_MIN', '1_HOUR', '1_DAY'].includes(value)
  }
  const rowReminderRecentOptions = computed(() => quickReminderRecent.value
    .filter(value => value !== 'CUSTOM' && rowReminderValidPreset(value) && !rowReminderMenuOptions.value.some(option => option.value === value))
    .map(value => ({ value, label: quickReminderPresetLabel(value, rowDatePanel.allDay, rowReminderConfig.time) })))
  const rowReminderCustomPreview = computed(() => {
    const key = rowDatePanel.selectedDate || rowDatePanel.rangeEnd
    if (!key) return ''
    const base = rowDatePanel.allDay ? new Date(`${key}T00:00:00`) : new Date(`${key}T${rowDatePanel.time || '09:00'}`)
    if (Number.isNaN(base.getTime())) return ''
    const amount = Math.max(1, Number(rowReminderConfig.amount) || 1)
    if (rowDatePanel.allDay) {
      base.setDate(base.getDate() - amount * (rowReminderConfig.unit === 'WEEK' ? 7 : 1))
      const [hours, minutes] = String(rowReminderConfig.time).split(':').map(Number)
      base.setHours(hours || 0, minutes || 0, 0, 0)
    } else {
      base.setMinutes(base.getMinutes() - amount * ({ MINUTE: 1, HOUR: 60, DAY: 1440, WEEK: 10080 }[rowReminderConfig.unit] || 1))
    }
    return `将于 ${new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false }).format(base)} 提醒`
  })

  const rowRepeatAnchorDate = computed(() => {
    const task = store.tasks.find(item => item.publicId === rowDateTaskId.value)
    const key = rowDatePanel.selectedDate || rowDatePanel.rangeEnd || (task?.dueAt ? localDateKey(new Date(task.dueAt)) : '')
    const parsed = key ? new Date(`${key}T00:00:00`) : new Date()
    return Number.isNaN(parsed.getTime()) ? new Date() : parsed
  })

  const rowRepeatMenuOptions = computed(() => {
    const preset = rowRepeat.preset
    const date = rowRepeatAnchorDate.value
    const weekdayText = QUICK_WEEKDAY_TEXT[date.getDay()]
    const monthDay = date.getDate()
    const month = date.getMonth() + 1
    return [
      { key: 'none', label: '不重复', kind: 'preset', value: '', active: !preset },
      { key: 'DAILY', label: '每天', kind: 'preset', value: 'DAILY', active: preset === 'DAILY' },
      { key: 'WEEKLY', label: `每周（${weekdayText}）`, kind: 'preset', value: 'WEEKLY', active: preset === 'WEEKLY' },
      { key: 'MONTHLY', label: `每月（${monthDay}日）`, kind: 'preset', value: 'MONTHLY', active: preset === 'MONTHLY' },
      { key: 'YEARLY', label: `每年（${month}月${monthDay}日）`, kind: 'preset', value: 'YEARLY', active: preset === 'YEARLY' },
      { key: 'group-workday', label: '工作日', isGroup: true },
      { key: 'WORKDAY', label: '每周工作日（周一至五）', kind: 'preset', value: 'WORKDAY', active: preset === 'WORKDAY', child: true, groupKey: 'group-workday' },
      { key: 'LEGAL_WORKDAY', label: '法定工作日', kind: 'preset', value: 'LEGAL_WORKDAY', active: preset === 'LEGAL_WORKDAY', child: true, groupKey: 'group-workday' },
      { key: 'group-holiday', label: '节假日', isGroup: true },
      { key: 'WEEKEND', label: '每周末', kind: 'preset', value: 'WEEKEND', active: preset === 'WEEKEND', child: true, groupKey: 'group-holiday' },
      { key: 'LEGAL_HOLIDAY', label: '法定节假日', kind: 'preset', value: 'LEGAL_HOLIDAY', active: preset === 'LEGAL_HOLIDAY', child: true, groupKey: 'group-holiday' },
      { key: 'group-lunar', label: '农历重复', isGroup: true },
      { key: 'LUNAR_MONTHLY', label: `农历每月（${monthDay}日）`, kind: 'preset', value: 'LUNAR_MONTHLY', active: preset === 'LUNAR_MONTHLY', child: true, groupKey: 'group-lunar' },
      { key: 'LUNAR_YEARLY', label: `农历每年（${month}月${monthDay}日）`, kind: 'preset', value: 'LUNAR_YEARLY', active: preset === 'LUNAR_YEARLY', child: true, groupKey: 'group-lunar' },
      { key: 'separator-2', separator: true },
      { key: 'CUSTOM', label: '自定义', kind: 'custom', active: preset === 'CUSTOM' }
    ]
  })

  function onRowRepeatMenuSelect(option) {
    if (!option || option.separator || option.isGroup) return
    if (option.kind === 'custom') {
      resetRowDateMenu()
      if (!['CUSTOM', 'LUNAR_MONTHLY', 'LUNAR_YEARLY'].includes(rowRepeat.preset)) rowRepeat.preset = 'CUSTOM'
      rowRepeatEditorOpen.value = true
      return
    }
    const value = option.value
    if (!value) {
      Object.assign(rowRepeat, createQuickRepeatState())
    } else {
      rowRepeat.preset = value
      const anchor = rowRepeatAnchorDate.value
      if (value === 'WEEKLY') rowRepeat.weekdays = [DAY_CODES[(anchor.getDay() + 6) % 7]]
      if (value === 'MONTHLY') {
        rowRepeat.monthMode = 'DATE'
        rowRepeat.monthDays = [anchor.getDate()]
        rowRepeat.lastDay = false
      }
      if (value === 'YEARLY') {
        rowRepeat.monthMode = 'DATE'
        rowRepeat.month = anchor.getMonth() + 1
        rowRepeat.monthDays = [anchor.getDate()]
        rowRepeat.lastDay = false
      }
      if (value === 'LUNAR_MONTHLY') rowRepeat.lunarDay = Math.min(30, anchor.getDate())
      if (value === 'LUNAR_YEARLY') {
        rowRepeat.lunarMonth = Math.min(12, anchor.getMonth() + 1)
        rowRepeat.lunarDay = Math.min(30, anchor.getDate())
      }
    }
    rowRepeatError.value = ''
    resetRowDateMenu()
  }

  function applyRowRepeat() {
    rowRepeatError.value = quickRepeatValidation(rowRepeat)
    if (rowRepeatError.value) return
    rowRepeatEditorOpen.value = false
  }

  function cancelRowRepeat() {
    const task = store.tasks.find(item => item.publicId === rowDateTaskId.value)
    syncQuickRepeatFromRule(rowRepeat, task?.rrule || '', task?.recurrenceAnchor || 'DUE_DATE')
    rowRepeatError.value = ''
    rowRepeatEditorOpen.value = false
  }

  function setRowRepeatFrequency(event) {
    rowRepeat.frequency = event.target.value
    if (rowRepeat.frequency === 'YEARLY' && rowRepeat.monthMode === 'WORKDAY') rowRepeat.monthMode = 'DATE'
  }

  function toggleRowRepeatWeekday(day) {
    const selected = rowRepeat.weekdays.includes(day) ? rowRepeat.weekdays.filter(item => item !== day) : [...rowRepeat.weekdays, day]
    rowRepeat.weekdays = DAY_CODES.filter(code => selected.includes(code))
  }

  function toggleRowRepeatMonthDay(day) {
    const selected = rowRepeat.monthDays.includes(day) ? rowRepeat.monthDays.filter(value => value !== day) : [...rowRepeat.monthDays, day]
    rowRepeat.monthDays = selected.sort((a, b) => a - b)
    rowRepeat.lastDay = false
  }

  const rowRepeatCalendarDays = computed(() => {
    const date = rowRepeatAnchorDate.value
    const year = date.getFullYear()
    const monthIndex = rowRepeat.frequency === 'YEARLY' ? Number(rowRepeat.month || 1) - 1 : date.getMonth()
    const first = new Date(year, monthIndex, 1)
    const offset = (first.getDay() + 6) % 7
    return [...Array(offset).fill(null), ...Array.from({ length: new Date(year, monthIndex + 1, 0).getDate() }, (_, index) => index + 1)]
  })
  const rowShowEndRow = computed(() => Boolean(buildQuickRepeatRule(rowRepeat)))
  const rowEndLabel = computed(() => {
    if (rowRepeat.endMode === 'UNTIL' && rowRepeat.until) return `直到 ${rowRepeat.until}`
    if (rowRepeat.endMode === 'COUNT') return `${Math.max(1, Number(rowRepeat.count) || 1)} 次重复`
    return '永不结束'
  })
  const rowEndCalendarTitle = computed(() => new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: 'long' }).format(rowEndCalendarMonth.value))
  const rowEndCalendarDays = computed(() => calendarMonthDays(rowEndCalendarMonth.value).map(day => ({ ...day, selected: rowRepeat.endMode === 'UNTIL' && rowRepeat.until === day.key })))

  function moveRowEndMonth(offset) {
    rowEndCalendarMonth.value = new Date(rowEndCalendarMonth.value.getFullYear(), rowEndCalendarMonth.value.getMonth() + offset, 1)
  }

  function toggleRowEndPanel(panel) {
    rowEndPanel.value = rowEndPanel.value === panel ? '' : panel
  }

  function selectRowEndMode(mode) {
    rowRepeat.endMode = mode
    resetRowDateMenu()
  }

  function applyRowEndCount() {
    rowRepeat.endMode = 'COUNT'
    rowRepeat.count = Math.max(1, Number(rowEndCountDraft.value) || 1)
    resetRowDateMenu()
  }

  function cancelRowEndCount() {
    rowEndCountDraft.value = Math.max(1, Number(rowRepeat.count) || 10)
    rowEndPanel.value = ''
  }

  function pickRowEndDate(dayKey) {
    rowRepeat.endMode = 'UNTIL'
    rowRepeat.until = dayKey
    resetRowDateMenu()
  }

  function toggleRowDateMenu(menu) {
    rowDateMenu.value = rowDateMenu.value === menu ? '' : menu
    if (!rowDateMenu.value) {
      stopRowFlyoutObserver()
      return
    }
    rowTimeListOpen.value = false
    rowEndPanel.value = ''
    if (menu === 'repeat') rowRepeatGroupOpen.value = QUICK_REPEAT_GROUPS[rowRepeat.preset] || ''
    if (menu === 'end') {
      const anchor = rowRepeat.until ? new Date(`${rowRepeat.until}T00:00:00`) : rowRepeatAnchorDate.value
      rowEndCalendarMonth.value = new Date(anchor.getFullYear(), anchor.getMonth(), 1)
      rowEndCountDraft.value = Math.max(1, Number(rowRepeat.count) || 10)
    }
    nextTick(() => positionRowDateMenu(menu))
  }

  function rowFlyoutToggleFor(menu) {
    if (menu === 'reminder') return rowReminderToggleRef.value
    if (menu === 'repeat') return rowRepeatToggleRef.value
    if (menu === 'end') return rowEndToggleRef.value
    return null
  }

  function rowFlyoutMenuFor(menu) {
    if (menu === 'reminder') return rowReminderMenuRef.value
    if (menu === 'repeat') return rowRepeatMenuRef.value
    if (menu === 'end') return rowEndMenuRef.value
    return null
  }

  function applyRowFlyoutPosition(menu) {
    const style = quickFlyoutStyle(rowFlyoutToggleFor(menu), rowFlyoutMenuFor(menu))
    if (menu === 'reminder') rowReminderMenuStyle.value = style
    else if (menu === 'repeat') rowRepeatMenuStyle.value = style
    else if (menu === 'end') rowEndMenuStyle.value = style
  }

  function positionRowDateMenu(menu) {
    rowFlyoutObserver?.disconnect()
    rowFlyoutObserver = null
    const target = rowFlyoutMenuFor(menu)
    if (!target) return
    rowFlyoutObserver = new ResizeObserver(() => applyRowFlyoutPosition(menu))
    rowFlyoutObserver.observe(target)
    applyRowFlyoutPosition(menu)
  }

  function disposeRowDateObservers() {
    rowDateObserver?.disconnect()
    rowDateObserver = null
    stopRowFlyoutObserver()
  }

  return {
    rowDateTaskId,
    rowDatePanel,
    rowDateAnchor,
    rowDateStyle,
    rowDatePanelRef,
    rowTimeListOpen,
    rowDateTarget,
    rowDateMenu,
    rowReminderToggleRef,
    rowReminderMenuRef,
    rowReminderMenuStyle,
    rowRepeatToggleRef,
    rowRepeatMenuRef,
    rowRepeatMenuStyle,
    rowEndToggleRef,
    rowEndMenuRef,
    rowEndMenuStyle,
    rowRepeatGroupOpen,
    rowEndPanel,
    rowEndCountDraft,
    rowEndCalendarMonth,
    rowRepeatEditorOpen,
    rowRepeatError,
    rowRepeat,
    rowReminderLoading,
    rowReminderDirty,
    rowReminderExisting,
    rowReminderConfig,
    rowReminderMenuOptions,
    rowReminderSummary,
    rowReminderRecentOptions,
    rowReminderCustomPreview,
    rowRepeatAnchorDate,
    rowRepeatMenuOptions,
    rowRepeatCalendarDays,
    rowShowEndRow,
    rowEndLabel,
    rowEndCalendarTitle,
    rowEndCalendarDays,
    resetRowDateMenu,
    openRowDateEditor,
    closeRowDateEditor,
    positionRowDatePanel,
    setRowDateMode,
    pickRowRangeStart,
    pickRowRangeEnd,
    chooseRowDatePreset,
    selectRowDate,
    selectRowTime,
    clearRowTime,
    clearRowDateFromPanel,
    saveRowDate,
    applyRowDatePanel,
    closeRowDatePanelOnOutsidePointer,
    closeRowDateMenuOnOutsidePointer,
    loadRowReminders,
    syncRowReminders,
    selectRowReminder,
    clearRowReminders,
    applyRowReminderCustom,
    cancelRowReminderCustom,
    onRowRepeatMenuSelect,
    applyRowRepeat,
    cancelRowRepeat,
    setRowRepeatFrequency,
    toggleRowRepeatWeekday,
    toggleRowRepeatMonthDay,
    moveRowEndMonth,
    toggleRowEndPanel,
    selectRowEndMode,
    applyRowEndCount,
    cancelRowEndCount,
    pickRowEndDate,
    toggleRowDateMenu,
    positionRowDateMenu,
    stopRowFlyoutObserver,
    disposeRowDateObservers
  }
}
