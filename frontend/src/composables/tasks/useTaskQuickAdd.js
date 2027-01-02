import { computed, nextTick, ref, watch } from 'vue'
import {
  apiCreateTaskReminder,
  apiParseTaskQuickAdd,
  apiUploadTaskAttachment
} from '../../../packages/api-client/src/index.js'
import { scopedStorageKey } from '../../utils/accountScope.js'
import { message } from '../../services/message.js'
import { uuid } from '../../utils/uuid.js'
import { calendarMonthDays, localDateKey, nextWholeHour, quickReminderPayloads } from '../../views/taskQuickAddDate.js'
import {
  DAY_CODES,
  buildQuickRepeatRule,
  createQuickRepeatState,
  quickRepeatValidation
} from '../../views/taskQuickAddRepeat.js'
import { uploadQuickAttachments, validateQuickAttachmentFiles } from '../../views/taskQuickAddAttachments.js'
import { quickAddTokenAtCaret, replaceQuickAddToken } from '../../views/taskQuickAddSuggestions.js'
import { addDays, syncQuickRepeatFromRule, toLocal } from './taskWorkspaceUtils.js'

const QUICK_WEEKDAY_TEXT = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
const QUICK_REPEAT_GROUPS = {
  WORKDAY: 'group-workday',
  LEGAL_WORKDAY: 'group-workday',
  WEEKEND: 'group-holiday',
  LEGAL_HOLIDAY: 'group-holiday',
  LUNAR_MONTHLY: 'group-lunar',
  LUNAR_YEARLY: 'group-lunar'
}
const QUICK_REMINDER_RECENT_KEY = 'salary-sync.quickReminderRecent'

export function useTaskQuickAdd({
  store,
  route,
  localSettings,
  groupBy,
  noteLists,
  quickTitle,
  quickTitleInput,
  quickSuggestion,
  quickSuggestionIndex,
  quickSuggestionOptions,
  quickAttachmentInput,
  quickAttachments,
  quickAttachmentError,
  quickAttachmentSelectionError,
  pendingQuickAttachmentBatches,
  quickAttachmentUploading,
  quickAttachmentProgress,
  quickDraft,
  quickDraftDue,
  quickDraftStart,
  quickDraftAllDay,
  quickDraftReminder,
  quickParseError,
  quickParsing,
  quickSaving,
  quickAddExpanded,
  quickAction,
  taskTemplatesOpen,
  taskTemplateQuery,
  quickTemplateDraft,
  boardQuickAddOpen,
  boardQuickAddInput,
  boardQuickAddGroup,
  boardQuickAddTitle,
  boardQuickAttachmentInput,
  boardQuickAddAttachments,
  boardQuickAddError,
  boardQuickAddSaving,
  quickPriorityToggleRef,
  quickPriorityMenuRef,
  quickPriorityMenuStyle,
  quickListToggleRef,
  quickListMenuRef,
  quickListMenuStyle,
  quickMoreToggleRef,
  quickMoreMenuRef,
  quickMoreMenuStyle,
  quickTagsMenuRef,
  quickTagsMenuStyle,
  quickListQuery,
  quickTagsQuery,
  quickTagsDraft,
  quickEntry,
  quickRepeat,
  quickAddSettings,
  quickRepeatError,
  quickDateMode,
  quickCalendarMonth,
  quickRangeStart,
  quickRangeEnd,
  quickSelectedDate,
  quickRangeStartTime,
  quickRangeEndTime,
  quickDateTime,
  quickAddReminder,
  quickDateContext,
  api = { apiCreateTaskReminder, apiParseTaskQuickAdd, apiUploadTaskAttachment }
}) {
  let quickBarObserver = null
  const quickFlyoutAnchor = ref(null)
  const quickDateToggleRef = ref(null)
  const quickPanelMenuRef = ref(null)
  const quickPanelStyle = ref({})
  let quickPanelObserver = null
  let quickFlyoutObserver = null

  const quickDateMenu = ref('')
  const quickTimeToggleRef = ref(null)
  const quickReminderToggleRef = ref(null)
  const quickReminderMenuRef = ref(null)
  const quickReminderMenuStyle = ref({})
  const quickRepeatToggleRef = ref(null)
  const quickRepeatMenuRef = ref(null)
  const quickRepeatMenuStyle = ref({})
  const quickEndToggleRef = ref(null)
  const quickEndMenuRef = ref(null)
  const quickEndMenuStyle = ref({})
  const quickRepeatGroupOpen = ref('')
  const quickRepeatSnapshot = ref(null)
  const quickEndPanel = ref('')
  const quickEndCountDraft = ref(10)
  const quickEndCalendarMonth = ref(new Date(new Date().getFullYear(), new Date().getMonth(), 1))

  function configuredQuickTime() {
    const configured = quickAddSettings.value.defaultDueTime
    if (!configured || configured === 'NONE') return ''
    if (configured === 'NEXT_HOUR') return nextWholeHour().slice(11, 16)
    return /^\d{2}:\d{2}$/.test(configured) ? configured : ''
  }

  function quickDefaultListId() {
    if (route.name === 'tasks-list') return route.params.publicId || store.inbox?.publicId || ''
    if (quickAddSettings.value.defaultListId && store.lists.some(item => item.publicId === quickAddSettings.value.defaultListId && !item.archived)) {
      return quickAddSettings.value.defaultListId
    }
    return store.inbox?.publicId || ''
  }

  function quickDefaultTaskFields(dateOverride = null) {
    const contextDate = dateOverride || quickDateContext.value || (quickAddSettings.value.defaultDueDate === 'TODAY' ? new Date() : null)
    if (!contextDate) return { dueAt: '', allDay: false }
    return { dueAt: `${localDateKey(contextDate)}T00:00`, allDay: true }
  }

  function applyQuickAddDefaults() {
    const defaults = quickDefaultTaskFields()
    Object.assign(quickEntry, {
      dueAt: defaults.dueAt,
      startAt: '',
      allDay: defaults.allDay,
      dateSelected: Boolean(defaults.dueAt),
      priority: localSettings.defaultPriority !== 'NONE' ? localSettings.defaultPriority : 'NONE',
      prioritySelected: localSettings.defaultPriority !== 'NONE',
      listId: quickDefaultListId(),
      listSelected: Boolean(quickDefaultListId()),
      tagIds: []
    })
    if (localSettings.defaultDate === 'NONE') {
      quickEntry.dueAt = ''
      quickEntry.allDay = false
      quickEntry.dateSelected = false
    }
    quickSelectedDate.value = quickEntry.dueAt ? quickEntry.dueAt.slice(0, 10) : ''
    quickDateTime.value = ''
  }

  function openBoardQuickAdd(group) {
    quickAddExpanded.value = false
    quickAction.value = ''
    quickFlyoutAnchor.value = null
    boardQuickAddGroup.value = group
    boardQuickAddTitle.value = ''
    applyQuickAddDefaults()
    Object.assign(quickAddReminder, { enabled: false, presets: [], amount: 1, unit: 'DAY', time: '09:00', dailyUntilDone: false })
    Object.assign(quickRepeat, createQuickRepeatState())
    quickRepeatError.value = ''
    quickRangeStart.value = ''
    quickRangeEnd.value = ''
    if (groupBy.value === 'list' && String(group.key).startsWith('list:')) {
      const listId = String(group.key).slice('list:'.length)
      quickEntry.listId = listId === 'no-list' ? store.inbox?.publicId || '' : listId
      quickEntry.listSelected = true
    } else if (groupBy.value === 'priority') {
      quickEntry.priority = String(group.key).slice('priority:'.length) || 'NONE'
      quickEntry.prioritySelected = true
    } else if (groupBy.value === 'tag') {
      const tagId = String(group.key).slice('tag:'.length)
      if (tagId && tagId !== 'no-tag') quickEntry.tagIds = [tagId]
    } else if (groupBy.value === 'time') {
      const dayOffset = { overdue: -1, today: 0, later: 1 }[group.key]
      if (dayOffset !== undefined) {
        const groupDate = addDays(new Date(), dayOffset)
        const groupDefaults = quickDefaultTaskFields(groupDate)
        quickEntry.dueAt = groupDefaults.dueAt
        quickEntry.allDay = groupDefaults.allDay
        quickEntry.dateSelected = Boolean(groupDefaults.dueAt)
        quickSelectedDate.value = groupDefaults.dueAt ? groupDefaults.dueAt.slice(0, 10) : ''
      }
    }
    boardQuickAddOpen.value = true
    nextTick(() => {
      const input = Array.isArray(boardQuickAddInput.value) ? boardQuickAddInput.value[0] : boardQuickAddInput.value
      input?.focus()
    })
  }

  function closeBoardQuickAdd() {
    boardQuickAddOpen.value = false
    boardQuickAddError.value = ''
    boardQuickAddAttachments.value = []
    quickFlyoutAnchor.value = null
    cancelQuickDraft()
  }

  function openBoardAttachmentPicker() {
    boardQuickAttachmentInput.value?.click()
  }

  function selectBoardQuickAttachments(event) {
    const files = Array.from(event.target.files || [])
    event.target.value = ''
    const { accepted } = validateQuickAttachmentFiles(files)
    boardQuickAddAttachments.value.push(...accepted.map(file => ({ id: uuid(), file, name: file.name, size: file.size })))
  }

  function closeBoardQuickAddOnOutsidePointer(event) {
    if (boardQuickAddOpen.value && !event.target.closest?.('.clone-board-quick-inline, .clone-inline-board-column-head, .clone-quick-action-panel, .clone-quick-flyout')) closeBoardQuickAdd()
  }

  async function saveBoardQuickAdd() {
    const titleText = boardQuickAddTitle.value.trim()
    if (!titleText || boardQuickAddSaving.value) return
    boardQuickAddSaving.value = true
    boardQuickAddError.value = ''
    try {
      const dueAt = quickEntry.dueAt ? new Date(quickEntry.dueAt).toISOString() : ''
      const reminderConfig = { ...quickAddReminder, presets: [...quickAddReminder.presets] }
      const reminderPayloads = quickReminderPayloads({ dueAt, allDay: quickEntry.allDay, config: reminderConfig })
      if (quickAddReminder.enabled && !dueAt) throw new Error('提醒需要先设置任务日期')
      const saved = await store.create({
        title: titleText,
        listId: quickEntry.listId || store.inbox?.publicId || '',
        priority: quickEntry.prioritySelected ? quickEntry.priority : 'NONE',
        dueAt,
        allDay: quickEntry.allDay,
        tagIds: [...quickEntry.tagIds],
        rrule: buildQuickRepeatRule(quickRepeat) || ''
      })
      if (saved?.publicId && boardQuickAddAttachments.value.length) {
        const result = await uploadQuickAttachments(saved.publicId, boardQuickAddAttachments.value, api.apiUploadTaskAttachment)
        if (result.error) message.warning('任务已添加，但部分附件上传失败')
      }
      for (const reminderPayload of reminderPayloads) await api.apiCreateTaskReminder(saved.publicId, reminderPayload)
      closeBoardQuickAdd()
      message.success('任务已添加')
    } catch (error) {
      boardQuickAddError.value = error?.response?.data?.detail || error?.message || '任务新增失败'
    } finally {
      boardQuickAddSaving.value = false
    }
  }

  function quickReminderRecentStorageKey() {
    return scopedStorageKey(QUICK_REMINDER_RECENT_KEY, store.accountScope)
  }

  function loadQuickReminderRecent() {
    try {
      const raw = JSON.parse(localStorage.getItem(quickReminderRecentStorageKey()) || '[]')
      return Array.isArray(raw) ? raw.filter(value => typeof value === 'string') : []
    } catch {
      return []
    }
  }

  const quickReminderRecent = ref(loadQuickReminderRecent())

  function rememberQuickReminderPreset(preset) {
    if (!preset || preset === 'CUSTOM') return
    quickReminderRecent.value = [preset, ...quickReminderRecent.value.filter(value => value !== preset)].slice(0, 5)
    try { localStorage.setItem(quickReminderRecentStorageKey(), JSON.stringify(quickReminderRecent.value)) } catch { /* 忽略存储失败 */ }
  }

  function quickFlyoutStyle(toggle, menu, minWidth = 224) {
    if (!toggle || !menu) return {}
    const rect = toggle.getBoundingClientRect()
    const menuHeight = Math.min(menu.scrollHeight || 240, 320)
    const popover = toggle.closest('.task-date-time-popover')
    const popRect = popover?.getBoundingClientRect()
    const menuWidth = Math.max(rect.width, minWidth)
    const spaceRight = popRect ? window.innerWidth - popRect.right - 12 : 0
    if (popRect && spaceRight >= menuWidth + 8) {
      const top = Math.max(12, Math.min(rect.top - 6, window.innerHeight - menuHeight - 12))
      return { position: 'fixed', top: `${top}px`, left: `${popRect.right + 8}px`, width: `${menuWidth}px` }
    }
    const spaceBelow = window.innerHeight - rect.bottom - 12
    const top = spaceBelow >= menuHeight ? rect.bottom + 4 : Math.max(12, rect.top - Math.min(menuHeight, spaceBelow) - 4)
    return { position: 'fixed', top: `${Math.max(12, Math.min(top, window.innerHeight - menuHeight - 12))}px`, left: `${rect.left}px`, width: `${menuWidth}px` }
  }

  function quickFlyoutToggleFallback(name) {
    if (name === 'priority') return quickPriorityToggleRef.value
    if (name === 'list') return quickListToggleRef.value
    if (name === 'more' || name === 'tags') return quickMoreToggleRef.value
    return null
  }

  function stopQuickPanelObserver() {
    quickPanelObserver?.disconnect()
    quickPanelObserver = null
  }

  function positionQuickPanel() {
    stopQuickPanelObserver()
    const menu = quickPanelMenuRef.value
    if (!menu) return
    const toggle = quickFlyoutAnchor.value || quickDateToggleRef.value
    quickPanelStyle.value = quickFlyoutStyle(toggle, menu, 378)
    quickPanelObserver = new ResizeObserver(() => {
      quickPanelStyle.value = quickFlyoutStyle(quickFlyoutAnchor.value || quickDateToggleRef.value, quickPanelMenuRef.value, 378)
    })
    quickPanelObserver.observe(menu)
  }

  function quickBarMenuRefs(name) {
    const toggle = quickFlyoutAnchor.value || quickFlyoutToggleFallback(name)
    if (name === 'priority') return { toggle, menu: quickPriorityMenuRef.value, style: quickPriorityMenuStyle }
    if (name === 'list') return { toggle, menu: quickListMenuRef.value, style: quickListMenuStyle }
    if (name === 'more') return { toggle, menu: quickMoreMenuRef.value, style: quickMoreMenuStyle }
    if (name === 'tags') return { toggle, menu: quickTagsMenuRef.value, style: quickTagsMenuStyle }
    return null
  }

  function applyQuickBarPosition(name) {
    const target = quickBarMenuRefs(name)
    if (!target) return
    target.style.value = quickFlyoutStyle(target.toggle, target.menu, name === 'list' ? 264 : name === 'tags' ? 300 : 224)
  }

  function stopQuickBarObserver() {
    quickBarObserver?.disconnect()
    quickBarObserver = null
  }

  function positionQuickBarFlyout(name) {
    stopQuickBarObserver()
    const menu = quickBarMenuRefs(name)?.menu
    if (!menu) return
    quickBarObserver = new ResizeObserver(() => applyQuickBarPosition(name))
    quickBarObserver.observe(menu)
    applyQuickBarPosition(name)
  }

  function toggleQuickAction(action, anchorEl = null) {
    quickFlyoutAnchor.value = anchorEl
    const nextAction = quickAction.value === action ? '' : action
    quickAction.value = nextAction
    if (nextAction !== 'date' && nextAction !== 'repeat') {
      stopQuickPanelObserver()
      return
    }
    if (nextAction === 'date') {
      const selected = quickEntry.dueAt ? new Date(quickEntry.dueAt) : new Date()
      quickSelectedDate.value = quickEntry.dueAt ? localDateKey(selected)
        : quickEntry.dateSelected ? '' : quickDateContext.value ? localDateKey(quickDateContext.value) : quickAddSettings.value.defaultDueDate === 'TODAY' ? localDateKey(selected) : ''
      quickCalendarMonth.value = new Date(selected.getFullYear(), selected.getMonth(), 1)
      quickDateTime.value = quickEntry.dueAt && !quickEntry.allDay ? toLocal(quickEntry.dueAt).slice(11, 16) : ''
      quickRangeStart.value = quickEntry.startAt ? localDateKey(new Date(quickEntry.startAt)) : ''
      quickRangeEnd.value = quickEntry.startAt && quickEntry.dueAt ? localDateKey(new Date(quickEntry.dueAt)) : ''
      if (quickEntry.startAt) {
        quickDateMode.value = 'RANGE'
        quickRangeStartTime.value = toLocal(quickEntry.startAt).slice(11, 16)
        quickRangeEndTime.value = toLocal(quickEntry.dueAt).slice(11, 16)
      }
    }
    nextTick(positionQuickPanel)
  }

  function openQuickAttachmentPicker() {
    quickAction.value = ''
    quickAttachmentInput.value?.click()
  }

  function selectQuickPriority(value) {
    quickEntry.priority = value
    quickEntry.prioritySelected = true
    quickAction.value = ''
  }

  function selectQuickList(publicId) {
    quickEntry.listId = publicId
    quickEntry.listSelected = true
    quickListQuery.value = ''
    quickAction.value = ''
  }

  function toggleQuickTagsDraft(publicId) {
    const list = quickTagsDraft.value
    const index = list.indexOf(publicId)
    if (index >= 0) list.splice(index, 1)
    else list.push(publicId)
  }

  function cancelQuickTags() {
    quickTagsDraft.value = []
    quickTagsQuery.value = ''
    quickAction.value = ''
  }

  function applyQuickTags() {
    quickEntry.tagIds = [...quickTagsDraft.value]
    quickTagsDraft.value = []
    quickTagsQuery.value = ''
    quickAction.value = ''
  }

  function updateQuickSuggestion(event) {
    quickSuggestion.value = quickAddTokenAtCaret(quickTitle.value, event.target.selectionStart)
    quickSuggestionIndex.value = 0
  }

  function handleQuickSuggestionKeydown(event) {
    if (!quickSuggestion.value || !quickSuggestionOptions.value.length) return
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault()
      const delta = event.key === 'ArrowDown' ? 1 : -1
      quickSuggestionIndex.value = (quickSuggestionIndex.value + delta + quickSuggestionOptions.value.length) % quickSuggestionOptions.value.length
    } else if (event.key === 'Enter') {
      event.preventDefault()
      selectQuickSuggestion(quickSuggestionOptions.value[quickSuggestionIndex.value])
    } else if (event.key === 'Escape') {
      event.preventDefault()
      quickSuggestion.value = null
    }
  }

  function selectQuickSuggestion(option) {
    const token = quickSuggestion.value
    if (!token || !option) return
    if (token.kind === 'priority') {
      quickEntry.priority = option.value
      quickEntry.prioritySelected = true
    } else if (token.kind === 'tag') {
      if (!quickEntry.tagIds.includes(option.value)) quickEntry.tagIds.push(option.value)
    } else if (token.kind === 'list') {
      quickEntry.listId = option.value
      quickEntry.listSelected = true
    }
    quickTitle.value = replaceQuickAddToken(quickTitle.value, token)
    quickSuggestion.value = null
    nextTick(() => quickTitleInput.value?.focus())
  }

  function convertQuickAddToNote() {
    const noteList = noteLists.value[0]
    if (!noteList) return message.warning('请先创建笔记清单，再转换为笔记')
    quickEntry.listId = noteList.publicId
    quickEntry.listSelected = true
    quickEntry.priority = 'NONE'
    quickEntry.prioritySelected = true
    Object.assign(quickRepeat, createQuickRepeatState())
    quickRepeatError.value = ''
    quickAction.value = ''
    message.success(`新内容将添加至笔记清单“${noteList.name}”`)
  }

  function openTaskTemplates() {
    quickAction.value = ''
    taskTemplateQuery.value = ''
    taskTemplatesOpen.value = true
  }

  function applyQuickTaskTemplate(template) {
    quickTemplateDraft.value = {
      description: template.description || '',
      checklist: template.checklist.map((title, sortOrder) => ({ title, completed: false, sortOrder }))
    }
    const titleText = template.templateName || template.title
    if (quickFlyoutAnchor.value) boardQuickAddTitle.value = titleText
    else {
      quickTitle.value = titleText
      quickAddExpanded.value = true
      nextTick(() => quickTitleInput.value?.focus())
    }
    taskTemplatesOpen.value = false
  }

  function selectQuickAttachments(event) {
    const files = Array.from(event.target.files || [])
    event.target.value = ''
    const { accepted, rejected } = validateQuickAttachmentFiles(files)
    quickAttachments.value.push(...accepted.map(file => ({ id: uuid(), file, name: file.name, size: file.size })))
    quickAttachmentSelectionError.value = rejected.map(item => `${item.file.name}：${item.reason}`).join('；')
  }

  function removeQuickAttachment(id) {
    quickAttachments.value = quickAttachments.value.filter(item => item.id !== id)
    if (!quickAttachments.value.length) quickAttachmentSelectionError.value = ''
  }

  function removePendingQuickAttachment(batchId, attachmentId) {
    pendingQuickAttachmentBatches.value = pendingQuickAttachmentBatches.value
      .map(batch => batch.id === batchId ? { ...batch, attachments: batch.attachments.filter(item => item.id !== attachmentId) } : batch)
      .filter(batch => batch.attachments.length)
    if (!pendingQuickAttachmentBatches.value.length) quickAttachmentError.value = ''
  }

  async function retryQuickAttachments() {
    if (!pendingQuickAttachmentBatches.value.length || quickAttachmentUploading.value) return
    if (!store.online) {
      quickAttachmentError.value = '当前离线，附件待联网后重试'
      return
    }
    quickAttachmentUploading.value = true
    quickAttachmentError.value = ''
    quickAttachmentProgress.value = 0
    try {
      for (const batch of [...pendingQuickAttachmentBatches.value]) {
        await store.syncNow()
        const syncedTask = store.tasks.find(item => item.publicId === batch.taskId)
        if (!syncedTask || Number(syncedTask.revision || 0) <= 0) throw new Error('任务尚未同步到服务端，请稍后重试')
        const total = batch.attachments.length
        const result = await uploadQuickAttachments(batch.taskId, batch.attachments, api.apiUploadTaskAttachment, (index, percent) => {
          quickAttachmentProgress.value = Math.round(((index + percent / 100) / total) * 100)
        })
        if (result.remaining.length) {
          pendingQuickAttachmentBatches.value = pendingQuickAttachmentBatches.value.map(value => value.id === batch.id ? { ...value, attachments: result.remaining } : value)
        } else {
          pendingQuickAttachmentBatches.value = pendingQuickAttachmentBatches.value.filter(value => value.id !== batch.id)
        }
        if (result.error) throw result.error
      }
      quickAttachmentError.value = ''
    } catch (error) {
      quickAttachmentError.value = error?.response?.data?.detail || error?.message || '附件上传失败'
    } finally {
      quickAttachmentUploading.value = false
      if (!pendingQuickAttachmentBatches.value.length) quickAttachmentProgress.value = 0
    }
  }

  function moveQuickMonth(offset) {
    quickCalendarMonth.value = new Date(quickCalendarMonth.value.getFullYear(), quickCalendarMonth.value.getMonth() + offset, 1)
  }

  function isQuickDateSelected(key) {
    if (quickDateMode.value === 'DATE') return key === quickSelectedDate.value
    return key === quickRangeStart.value || key === quickRangeEnd.value
  }

  function isQuickRangeEndpoint(key) {
    return quickDateMode.value === 'RANGE' && Boolean(quickRangeStart.value && quickRangeEnd.value && key >= quickRangeStart.value && key <= quickRangeEnd.value)
  }

  function selectQuickCalendarDate(key) {
    quickSelectedDate.value = key
    if (quickDateMode.value !== 'RANGE') return
    if (!quickRangeStart.value) quickRangeStart.value = key
  }

  function applyQuickRangeStart(key) {
    quickRangeStart.value = key
    if (quickRangeEnd.value && quickRangeEnd.value < key) quickRangeEnd.value = ''
  }

  function applyQuickRangeEnd(key) {
    if (quickRangeStart.value && key < quickRangeStart.value) {
      quickRangeEnd.value = quickRangeStart.value
      quickRangeStart.value = key
      return
    }
    quickRangeEnd.value = key
  }

  function chooseQuickDatePreset(preset) {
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
    if (quickDateMode.value === 'RANGE') {
      quickRangeStart.value = key
      quickRangeEnd.value = ''
    } else quickSelectedDate.value = key
  }

  function setQuickAllDay(allDay) {
    quickEntry.allDay = allDay
    if (allDay) quickAddReminder.unit = 'DAY'
    if (quickAddReminder.presets.length) {
      const portableCustoms = quickAddReminder.presets.filter(value => /^CUSTOM:\d+:(DAY|WEEK)$/.test(value))
      quickAddReminder.presets = [allDay ? 'TODAY' : '30_MIN', ...portableCustoms]
    }
  }

  function setQuickDateMode(mode) {
    quickDateMode.value = mode
    if (mode === 'RANGE') {
      setQuickAllDay(false)
      if (!quickRangeStart.value) quickRangeStart.value = quickSelectedDate.value || (quickEntry.dueAt ? localDateKey(new Date(quickEntry.dueAt)) : '')
      return
    }
    quickRangeStart.value = ''
    quickRangeEnd.value = ''
  }

  function stopQuickFlyoutObserver() {
    quickFlyoutObserver?.disconnect()
    quickFlyoutObserver = null
  }

  function applyQuickDateTime() {
    const key = quickSelectedDate.value || (quickEntry.dueAt ? localDateKey(new Date(quickEntry.dueAt)) : localDateKey(new Date()))
    const time = quickEntry.allDay ? '00:00' : quickDateTime.value
    if (!time) quickEntry.allDay = true
    quickEntry.dueAt = `${key}T${time || '00:00'}`
    quickEntry.dateSelected = true
  }

  function selectQuickTime(time) {
    quickEntry.allDay = false
    quickDateTime.value = time
    applyQuickDateTime()
    quickDateMenu.value = ''
    stopQuickFlyoutObserver()
  }

  function clearQuickTime() {
    quickDateTime.value = ''
    quickEntry.allDay = true
    if (quickEntry.dueAt) {
      const date = new Date(quickEntry.dueAt)
      date.setHours(0, 0, 0, 0)
      quickEntry.dueAt = toLocal(date)
    }
  }

  function defaultQuickTime() {
    return configuredQuickTime() || '00:00'
  }

  function applyQuickDate() {
    if (quickDateMode.value === 'RANGE') {
      const rangeStart = `${quickRangeStart.value}T${quickEntry.allDay ? '00:00' : (quickRangeStartTime.value || '09:00')}`
      const rangeEnd = `${quickRangeEnd.value}T${quickEntry.allDay ? '00:00' : (quickRangeEndTime.value || '10:00')}`
      if (!quickRangeStart.value || !quickRangeEnd.value || rangeEnd <= rangeStart) {
        quickParseError.value = '请选择有效的开始和结束日期'
        return
      }
      quickEntry.startAt = rangeStart
      quickEntry.dueAt = rangeEnd
      if (!quickEntry.allDay) quickEntry.allDay = false
    } else {
      if (!quickSelectedDate.value && !quickEntry.dueAt) {
        quickParseError.value = '请选择日期'
        return
      }
      applyQuickDateTime()
      quickEntry.startAt = ''
    }
    quickEntry.dateSelected = true
    quickParseError.value = ''
    quickAction.value = ''
  }

  function applyQuickRepeat() {
    quickRepeatError.value = quickRepeatValidation(quickRepeat)
    if (quickRepeatError.value) return
    quickAction.value = ''
  }

  function setQuickRepeatFrequency(event) {
    quickRepeat.frequency = event.target.value
    if (quickRepeat.frequency === 'YEARLY' && quickRepeat.monthMode === 'WORKDAY') quickRepeat.monthMode = 'DATE'
  }

  function cancelQuickRepeat() {
    if (quickRepeatSnapshot.value) Object.assign(quickRepeat, quickRepeatSnapshot.value)
    quickRepeatError.value = ''
    quickAction.value = ''
  }

  function toggleQuickRepeatWeekday(day) {
    const selected = quickRepeat.weekdays.includes(day) ? quickRepeat.weekdays.filter(item => item !== day) : [...quickRepeat.weekdays, day]
    quickRepeat.weekdays = DAY_CODES.filter(code => selected.includes(code))
  }

  function clearQuickDate() {
    Object.assign(quickEntry, { dueAt: '', startAt: '', allDay: false, dateSelected: true })
    quickSelectedDate.value = ''
    quickRangeStart.value = ''
    quickRangeEnd.value = ''
    quickAddReminder.enabled = false
    quickAction.value = ''
  }

  const quickDefaultTime = computed(() => configuredQuickTime())

  function applyQuickDatePanel(payload) {
    if (!payload?.dueAt) return
    quickEntry.dueAt = payload.dueAt
    quickEntry.startAt = payload.startAt || ''
    quickEntry.allDay = Boolean(payload.allDay)
    quickEntry.dateSelected = true
    quickParseError.value = ''
    quickAction.value = ''
  }

  function clearQuickDatePanel() {
    Object.assign(quickEntry, { dueAt: '', startAt: '', allDay: false, dateSelected: true })
    Object.assign(quickAddReminder, { enabled: false, presets: [], amount: 1, unit: 'DAY', time: '09:00', dailyUntilDone: false })
    Object.assign(quickRepeat, createQuickRepeatState())
    quickParseError.value = ''
    quickAction.value = ''
  }

  function onQuickReminderUpdate(payload) {
    if (!payload) return
    Object.assign(quickAddReminder, {
      presets: [...payload.presets],
      amount: payload.amount,
      unit: payload.unit,
      time: payload.time,
      dailyUntilDone: payload.dailyUntilDone,
      enabled: payload.enabled
    })
  }

  function onQuickRepeatUpdate(payload) {
    if (!payload) return
    syncQuickRepeatFromRule(quickRepeat, payload.rrule, payload.recurrenceAnchor)
  }

  const quickShowEndRow = computed(() => Boolean(buildQuickRepeatRule(quickRepeat)))
  const quickEndLabel = computed(() => {
    if (quickRepeat.endMode === 'UNTIL' && quickRepeat.until) return `直到 ${quickRepeat.until}`
    if (quickRepeat.endMode === 'COUNT') return `${Math.max(1, Number(quickRepeat.count) || 1)} 次重复`
    return '永不结束'
  })
  const quickEndCalendarTitle = computed(() => new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: 'long' }).format(quickEndCalendarMonth.value))
  const quickEndCalendarDays = computed(() => calendarMonthDays(quickEndCalendarMonth.value).map(day => ({ ...day, selected: quickRepeat.endMode === 'UNTIL' && quickRepeat.until === day.key })))
  const quickTimeOptions = computed(() => Array.from({ length: 48 }, (_, index) => `${String(Math.floor(index / 2)).padStart(2, '0')}:${index % 2 ? '30' : '00'}`))

  function quickFlyoutToggleFor(menu) {
    if (quickFlyoutAnchor.value) return quickFlyoutAnchor.value
    if (menu === 'reminder') return quickReminderToggleRef.value
    if (menu === 'repeat') return quickRepeatToggleRef.value
    if (menu === 'end') return quickEndToggleRef.value
    return null
  }

  function quickFlyoutMenuFor(menu) {
    if (menu === 'reminder') return quickReminderMenuRef.value
    if (menu === 'repeat') return quickRepeatMenuRef.value
    if (menu === 'end') return quickEndMenuRef.value
    return null
  }

  function applyQuickFlyoutPosition(menu) {
    const style = quickFlyoutStyle(quickFlyoutToggleFor(menu), quickFlyoutMenuFor(menu))
    if (menu === 'reminder') quickReminderMenuStyle.value = style
    else if (menu === 'repeat') quickRepeatMenuStyle.value = style
    else if (menu === 'end') quickEndMenuStyle.value = style
  }

  function positionQuickDateMenu(menu) {
    stopQuickFlyoutObserver()
    const target = quickFlyoutMenuFor(menu)
    if (!target) return
    quickFlyoutObserver = new ResizeObserver(() => applyQuickFlyoutPosition(menu))
    quickFlyoutObserver.observe(target)
    applyQuickFlyoutPosition(menu)
  }

  function toggleQuickDateMenu(menu) {
    quickDateMenu.value = quickDateMenu.value === menu ? '' : menu
    if (!quickDateMenu.value) {
      stopQuickFlyoutObserver()
      return
    }
    quickEndPanel.value = ''
    if (menu === 'reminder' && !quickAddReminder.presets.length) applyQuickReminderDefaults()
    if (menu === 'repeat') quickRepeatGroupOpen.value = QUICK_REPEAT_GROUPS[quickRepeat.preset] || ''
    if (menu === 'end') {
      const anchor = quickRepeat.until ? new Date(`${quickRepeat.until}T00:00:00`) : quickRepeatAnchorDate.value
      quickEndCalendarMonth.value = new Date(anchor.getFullYear(), anchor.getMonth(), 1)
      quickEndCountDraft.value = Math.max(1, Number(quickRepeat.count) || 10)
    }
    nextTick(() => positionQuickDateMenu(menu))
  }

  watch(quickAction, value => {
    quickDateMenu.value = ''
    quickEndPanel.value = ''
    stopQuickFlyoutObserver()
    if (['priority', 'list', 'more', 'tags'].includes(value)) {
      if (value === 'tags') quickTagsDraft.value = [...quickEntry.tagIds]
      nextTick(() => positionQuickBarFlyout(value))
    } else {
      stopQuickBarObserver()
    }
    if (!['date', 'repeat'].includes(value)) stopQuickPanelObserver()
    if (value === 'repeat') {
      quickRepeatSnapshot.value = JSON.parse(JSON.stringify(quickRepeat))
      if (!['CUSTOM', 'LUNAR_MONTHLY', 'LUNAR_YEARLY'].includes(quickRepeat.preset)) quickRepeat.preset = 'CUSTOM'
    }
  })

  function toggleQuickRepeatGroup(key) {
    quickRepeatGroupOpen.value = quickRepeatGroupOpen.value === key ? '' : key
  }

  const quickRepeatAnchorDate = computed(() => {
    const key = quickSelectedDate.value || (quickEntry.dueAt ? localDateKey(new Date(quickEntry.dueAt)) : '')
    const parsed = key ? new Date(`${key}T00:00:00`) : new Date()
    return Number.isNaN(parsed.getTime()) ? new Date() : parsed
  })

  const quickRepeatMenuOptions = computed(() => {
    const preset = quickRepeat.preset
    const date = quickRepeatAnchorDate.value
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

  function onQuickRepeatMenuSelect(option) {
    if (!option || option.separator || option.isGroup) return
    if (option.kind === 'custom') {
      quickDateMenu.value = ''
      if (!['CUSTOM', 'LUNAR_MONTHLY', 'LUNAR_YEARLY'].includes(quickRepeat.preset)) quickRepeat.preset = 'CUSTOM'
      quickAction.value = 'repeat'
      nextTick(positionQuickPanel)
      return
    }
    const value = option.value
    if (!value) {
      Object.assign(quickRepeat, createQuickRepeatState())
    } else {
      quickRepeat.preset = value
      const anchor = quickRepeatAnchorDate.value
      if (value === 'WEEKLY') quickRepeat.weekdays = [DAY_CODES[(anchor.getDay() + 6) % 7]]
      if (value === 'MONTHLY') {
        quickRepeat.monthMode = 'DATE'
        quickRepeat.monthDays = [anchor.getDate()]
        quickRepeat.lastDay = false
      }
      if (value === 'YEARLY') {
        quickRepeat.monthMode = 'DATE'
        quickRepeat.month = anchor.getMonth() + 1
        quickRepeat.monthDays = [anchor.getDate()]
        quickRepeat.lastDay = false
      }
      if (value === 'LUNAR_MONTHLY') quickRepeat.lunarDay = Math.min(30, anchor.getDate())
      if (value === 'LUNAR_YEARLY') {
        quickRepeat.lunarMonth = Math.min(12, anchor.getMonth() + 1)
        quickRepeat.lunarDay = Math.min(30, anchor.getDate())
      }
    }
    quickRepeatError.value = ''
    quickDateMenu.value = ''
  }

  function toggleQuickRepeatMonthDay(day) {
    const selected = quickRepeat.monthDays.includes(day) ? quickRepeat.monthDays.filter(value => value !== day) : [...quickRepeat.monthDays, day]
    quickRepeat.monthDays = selected.sort((a, b) => a - b)
    quickRepeat.lastDay = false
  }

  function selectQuickEndMode(mode) {
    quickRepeat.endMode = mode
    if (mode === 'NEVER') quickRepeat.until = ''
    quickEndPanel.value = ''
    quickDateMenu.value = ''
  }

  function toggleQuickEndPanel(panel) {
    quickEndPanel.value = quickEndPanel.value === panel ? '' : panel
  }

  function moveQuickEndMonth(offset) {
    quickEndCalendarMonth.value = new Date(quickEndCalendarMonth.value.getFullYear(), quickEndCalendarMonth.value.getMonth() + offset, 1)
  }

  function pickQuickEndDate(key) {
    quickRepeat.endMode = 'UNTIL'
    quickRepeat.until = key
    quickEndPanel.value = ''
    quickDateMenu.value = ''
  }

  function applyQuickEndCount() {
    const count = Number(quickEndCountDraft.value)
    if (!Number.isInteger(count) || count < 1) return
    quickRepeat.endMode = 'COUNT'
    quickRepeat.count = count
    quickEndPanel.value = ''
    quickDateMenu.value = ''
  }

  function cancelQuickEndCount() {
    quickEndCountDraft.value = Math.max(1, Number(quickRepeat.count) || 10)
    quickEndPanel.value = ''
  }

  function applyQuickReminderDefaults() {
    const minutes = quickAddSettings.value.defaultReminderMinutes
    const timedPreset = ({ 0: 'ON_TIME', 5: '5_MIN', 30: '30_MIN', 60: '1_HOUR', 1440: '1_DAY' })[minutes]
    const dayPreset = ({ 0: 'TODAY', 1440: '1_DAY', 2880: '2_DAY', 4320: '3_DAY', 10080: '1_WEEK' })[minutes]
    quickAddReminder.enabled = true
    quickAddReminder.presets = [quickEntry.allDay ? dayPreset || 'TODAY' : timedPreset || '30_MIN']
    if (!quickEntry.allDay && !timedPreset && minutes != null) {
      quickAddReminder.amount = Math.max(1, minutes)
      quickAddReminder.unit = 'MINUTE'
    }
    rememberQuickReminderPreset(quickAddReminder.presets[0])
  }

  function selectQuickReminder(preset) {
    const selected = quickAddReminder.presets.includes(preset)
    quickAddReminder.presets = selected
      ? quickAddReminder.presets.filter(value => value !== preset)
      : [...quickAddReminder.presets, preset]
    quickAddReminder.enabled = quickAddReminder.presets.length > 0
    if (!selected) rememberQuickReminderPreset(preset)
    if (preset === 'CUSTOM' && !selected) {
      quickAddReminder.amount = 1
      quickAddReminder.unit = quickEntry.allDay ? 'DAY' : 'MINUTE'
    }
  }

  function applyQuickReminderCustom() {
    const amount = Math.max(1, Math.round(Number(quickAddReminder.amount) || 1))
    quickAddReminder.amount = amount
    const encoded = `CUSTOM:${amount}:${quickAddReminder.unit}`
    quickAddReminder.presets = quickAddReminder.presets.map(value => value === 'CUSTOM' ? encoded : value)
    if (!quickAddReminder.presets.includes(encoded)) quickAddReminder.presets = [...quickAddReminder.presets, encoded]
    quickAddReminder.enabled = true
    rememberQuickReminderPreset(encoded)
  }

  function cancelQuickReminderCustom() {
    quickAddReminder.presets = quickAddReminder.presets.filter(value => value !== 'CUSTOM')
    quickAddReminder.enabled = quickAddReminder.presets.length > 0
  }

  function clearQuickReminders() {
    quickAddReminder.enabled = false
    quickAddReminder.presets = []
  }

  function cancelQuickDraft() {
    quickDraft.value = null
    quickDraftDue.value = ''
    quickDraftStart.value = ''
    quickDraftAllDay.value = false
    quickDraftReminder.value = null
    quickTemplateDraft.value = null
    taskTemplatesOpen.value = false
    taskTemplateQuery.value = ''
    quickAction.value = ''
    Object.assign(quickRepeat, createQuickRepeatState())
    quickRepeatError.value = ''
    Object.assign(quickEntry, { dueAt: '', startAt: '', allDay: false, dateSelected: false, priority: 'NONE', prioritySelected: false, listId: '', listSelected: false, tagIds: [] })
    Object.assign(quickAddReminder, { enabled: false, presets: [], amount: 1, unit: 'DAY', time: '09:00', dailyUntilDone: false })
    quickDateMode.value = 'DATE'
    quickSelectedDate.value = ''
    quickRangeStart.value = ''
    quickRangeEnd.value = ''
  }

  async function createQuickAddTask() {
    if (!quickDraft.value?.title?.trim() || quickSaving.value) return
    quickSaving.value = true
    quickParseError.value = ''
    try {
      const dueAt = quickDraftDue.value ? new Date(quickDraftDue.value).toISOString() : ''
      const reminderPayloads = quickReminderPayloads({ dueAt, allDay: quickDraftAllDay.value, config: quickDraftReminder.value })
      if (quickDraftReminder.value?.enabled && !dueAt) throw new Error('提醒需要先设置任务日期')
      const saved = await store.create({
        title: quickDraft.value.title.trim(),
        description: quickDraft.value.description || '',
        listId: quickDraft.value.listId || store.inbox?.publicId || '',
        priority: quickDraft.value.priority || 'NONE',
        startAt: quickDraftStart.value ? new Date(quickDraftStart.value).toISOString() : '',
        dueAt,
        durationMinutes: 0,
        allDay: quickDraftAllDay.value,
        timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
        rrule: quickDraft.value.rrule || '',
        recurrenceAnchor: quickDraft.value.rrule ? (quickDraft.value.repeatState?.mode === 'COMPLETION_DATE' ? 'COMPLETION_DATE' : 'DUE_DATE') : '',
        tagIds: [...quickDraft.value.tagIds],
        checklist: quickDraft.value.checklist?.map((item, sortOrder) => ({ ...item, sortOrder })) || []
      })
      if (saved?.publicId && quickAttachments.value.length) {
        pendingQuickAttachmentBatches.value.push({ id: uuid(), taskId: saved.publicId, attachments: quickAttachments.value })
        quickAttachments.value = []
        quickAttachmentSelectionError.value = ''
        if (store.online) await retryQuickAttachments()
        else quickAttachmentError.value = '当前离线，附件待联网后重试'
      }
      let reminderError = ''
      if (saved?.publicId && reminderPayloads.length) {
        try {
          for (const reminderPayload of reminderPayloads) await api.apiCreateTaskReminder(saved.publicId, reminderPayload)
        } catch (error) {
          reminderError = error?.response?.data?.detail || error?.message || '提醒保存失败'
        }
      }
      quickTitle.value = ''
      cancelQuickDraft()
      quickAddExpanded.value = false
      if (reminderError) quickParseError.value = `任务已添加，但${reminderError}；可在任务详情中重试`
    } catch (error) {
      quickParseError.value = error?.response?.data?.detail || error?.message || '新增任务失败'
    } finally {
      quickSaving.value = false
    }
  }

  async function quickAdd() {
    const text = quickTitle.value.trim()
    if (!text || quickParsing.value) return
    quickParsing.value = true
    quickParseError.value = ''
    try {
      const parsed = await api.apiParseTaskQuickAdd(text)
      const fallbackListId = route.name === 'tasks-list' ? route.params.publicId : store.inbox?.publicId || ''
      const list = store.lists.find(item => item.name.toLocaleLowerCase() === String(parsed.listName || '').toLocaleLowerCase())
      quickDraft.value = {
        ...parsed,
        title: parsed.title || text,
        description: quickTemplateDraft.value?.description || '',
        checklist: quickTemplateDraft.value?.checklist?.map(item => ({ ...item })) || [],
        rrule: buildQuickRepeatRule(quickRepeat) || parsed.rrule || '',
        repeatState: { ...quickRepeat, weekdays: [...quickRepeat.weekdays] },
        priority: quickEntry.prioritySelected ? quickEntry.priority : parsed.priority || (localSettings.defaultPriority !== 'NONE' ? localSettings.defaultPriority : 'NONE'),
        listId: quickEntry.listSelected ? quickEntry.listId || store.inbox?.publicId || '' : list?.publicId || fallbackListId,
        tagIds: [...new Set([
          ...store.tags.filter(tag => parsed.tagNames?.some(name => name.toLocaleLowerCase() === tag.name.toLocaleLowerCase())).map(tag => tag.publicId),
          ...quickEntry.tagIds
        ])]
      }
      const fallbackDefaults = quickDefaultTaskFields()
      quickDraftDue.value = quickEntry.dateSelected ? quickEntry.dueAt : parsed.dueAt ? toLocal(parsed.dueAt) : fallbackDefaults.dueAt
      quickDraftStart.value = quickEntry.dateSelected ? quickEntry.startAt : ''
      quickDraftAllDay.value = quickEntry.dateSelected ? quickEntry.allDay : fallbackDefaults.allDay
      quickDraftReminder.value = { ...quickAddReminder, presets: [...quickAddReminder.presets] }
      quickAction.value = ''
      await createQuickAddTask()
    } catch (error) {
      quickParseError.value = error?.response?.data?.detail || error?.message || '解析快速添加内容失败'
    } finally {
      quickParsing.value = false
    }
  }

  function expandQuickAdd() {
    quickAddExpanded.value = true
    applyQuickAddDefaults()
    nextTick(() => quickTitleInput.value?.focus())
  }

  function disposeQuickObservers() {
    stopQuickPanelObserver()
    stopQuickBarObserver()
    stopQuickFlyoutObserver()
  }

  return {
    quickFlyoutAnchor,
    quickDateToggleRef,
    quickPanelMenuRef,
    quickPanelStyle,
    quickDateMenu,
    quickTimeToggleRef,
    quickReminderToggleRef,
    quickReminderMenuRef,
    quickReminderMenuStyle,
    quickRepeatToggleRef,
    quickRepeatMenuRef,
    quickRepeatMenuStyle,
    quickEndToggleRef,
    quickEndMenuRef,
    quickEndMenuStyle,
    quickRepeatGroupOpen,
    quickRepeatSnapshot,
    quickEndPanel,
    quickEndCountDraft,
    quickEndCalendarMonth,
    quickReminderRecent,
    quickDefaultTime,
    quickShowEndRow,
    quickEndLabel,
    quickEndCalendarTitle,
    quickEndCalendarDays,
    quickTimeOptions,
    quickRepeatAnchorDate,
    quickRepeatMenuOptions,
    configuredQuickTime,
    quickDefaultListId,
    quickDefaultTaskFields,
    applyQuickAddDefaults,
    openBoardQuickAdd,
    closeBoardQuickAdd,
    openBoardAttachmentPicker,
    selectBoardQuickAttachments,
    closeBoardQuickAddOnOutsidePointer,
    saveBoardQuickAdd,
    quickReminderRecentStorageKey,
    loadQuickReminderRecent,
    rememberQuickReminderPreset,
    quickFlyoutStyle,
    positionQuickPanel,
    stopQuickPanelObserver,
    positionQuickBarFlyout,
    stopQuickBarObserver,
    stopQuickFlyoutObserver,
    toggleQuickAction,
    openQuickAttachmentPicker,
    selectQuickPriority,
    selectQuickList,
    toggleQuickTagsDraft,
    cancelQuickTags,
    applyQuickTags,
    updateQuickSuggestion,
    handleQuickSuggestionKeydown,
    selectQuickSuggestion,
    convertQuickAddToNote,
    openTaskTemplates,
    applyQuickTaskTemplate,
    selectQuickAttachments,
    removeQuickAttachment,
    removePendingQuickAttachment,
    retryQuickAttachments,
    moveQuickMonth,
    isQuickDateSelected,
    isQuickRangeEndpoint,
    selectQuickCalendarDate,
    applyQuickRangeStart,
    applyQuickRangeEnd,
    chooseQuickDatePreset,
    setQuickAllDay,
    setQuickDateMode,
    selectQuickTime,
    clearQuickTime,
    applyQuickDateTime,
    defaultQuickTime,
    applyQuickDate,
    applyQuickRepeat,
    setQuickRepeatFrequency,
    cancelQuickRepeat,
    toggleQuickRepeatWeekday,
    clearQuickDate,
    applyQuickDatePanel,
    clearQuickDatePanel,
    onQuickReminderUpdate,
    onQuickRepeatUpdate,
    toggleQuickDateMenu,
    toggleQuickRepeatGroup,
    onQuickRepeatMenuSelect,
    toggleQuickRepeatMonthDay,
    selectQuickEndMode,
    toggleQuickEndPanel,
    moveQuickEndMonth,
    pickQuickEndDate,
    applyQuickEndCount,
    cancelQuickEndCount,
    applyQuickReminderDefaults,
    selectQuickReminder,
    applyQuickReminderCustom,
    cancelQuickReminderCustom,
    clearQuickReminders,
    cancelQuickDraft,
    createQuickAddTask,
    quickAdd,
    expandQuickAdd,
    disposeQuickObservers
  }
}
