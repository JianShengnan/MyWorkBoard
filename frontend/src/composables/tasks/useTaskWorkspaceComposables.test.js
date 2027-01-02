import test from 'node:test'
import assert from 'node:assert/strict'
import { computed, reactive, ref } from 'vue'
import { useTaskBatchAndContext } from './useTaskBatchAndContext.js'
import { useTaskSidebarOrganization } from './useTaskSidebarOrganization.js'
import { useTaskRowDateEditor } from './useTaskRowDateEditor.js'
import { useTaskQuickAdd } from './useTaskQuickAdd.js'
import { createQuickRepeatState } from '../../views/taskQuickAddRepeat.js'

test('useTaskBatchAndContext guards habitDone(null) and handles batch selection/actions/delete', async () => {
  const calls = []
  const store = reactive({
    tasks: [
      { publicId: 't1', title: '一', listId: 'l1', status: 'OPEN', deleted: false },
      { publicId: 't2', title: '二', listId: 'l1', status: 'OPEN', deleted: false }
    ],
    habits: [],
    habitCheckins: [],
    error: '',
    async batchTasks(targets, action, values) { calls.push({ ids: targets.map(t => t.publicId), action, values }) },
    async remove(task) { calls.push({ remove: task.publicId }) }
  })
  const selectedTask = ref(store.tasks[0])
  let closed = false
  const ctx = useTaskBatchAndContext({
    store,
    focusStore: { async start() {} },
    router: { async push() {} },
    localSettings: { completeSound: 'off' },
    selectedTask,
    closeDetail: () => { closed = true },
    closeWorkspaceMenus: () => {},
    detailMoreOpen: ref(false),
    detailMoreSection: ref(''),
    openTaskRow: () => {},
    toggleComplete: () => {},
    groups: ref([]),
    listGroups: ref([]),
    groupBy: ref('list'),
    sort: ref('manual'),
    dragged: ref(null),
    dragOverTask: ref(null),
    dragOverGroupKey: ref(''),
    dragOverPlacement: ref('before'),
    habitLogTarget: ref(null)
  })

  assert.equal(ctx.habitDone(null), false)
  assert.equal(ctx.habitDone({}), false)

  ctx.toggleSelected(store.tasks[0])
  ctx.toggleSelected(store.tasks[1])
  assert.equal(ctx.selectedIds.size, 2)
  assert.equal(ctx.batchMode.value, true)

  await ctx.applyBatch('PRIORITY', { priority: 'HIGH' })
  assert.equal(ctx.selectedIds.size, 2)
  assert.deepEqual(calls[0], { ids: ['t1', 't2'], action: 'PRIORITY', values: { priority: 'HIGH' } })

  await ctx.applyBatch('COMPLETE')
  assert.equal(ctx.selectedIds.size, 0)
  assert.equal(ctx.batchMode.value, false)

  await ctx.deleteTask(store.tasks[0])
  assert.equal(ctx.deleteTaskConfirmOpen.value, true)
  await ctx.confirmDeleteTasks()
  assert.equal(ctx.deleteTaskConfirmOpen.value, false)
  assert.equal(closed, true)
  assert.deepEqual(calls[2], { remove: 't1' })
})

test('useTaskSidebarOrganization syncs preferences, pinning, section visibility, and filterPayload', () => {
  const store = reactive({
    accountScope: '',
    online: false,
    lists: [],
    tags: [{ publicId: 'tag1' }],
    tasks: [],
    listGroups: [],
    error: ''
  })
  const sections = reactive({ lists: true, filters: true, tags: true })
  const sectionDisplayModes = reactive({ filters: 'SHOW', tags: 'SHOW' })
  const org = useTaskSidebarOrganization({
    store,
    route: { name: 'tasks-today', params: {} },
    router: { async push() {} },
    filters: ref([]),
    sections,
    sectionDisplayModes,
    sectionDisplayMenu: ref(''),
    activeLists: computed(() => store.lists),
    sidebarLists: computed(() => store.lists),
    sortedListGroups: computed(() => store.listGroups),
    listCopy: reactive({ source: null, name: '', mode: 'ALL_PRESERVE', busy: false }),
    listCopyOpen: ref(false),
    tagMerge: reactive({ source: null, targetId: '', busy: false }),
    tagMergeOpen: ref(false),
    mergeTargets: computed(() => []),
    folderDialogOpen: ref(false),
    filterPreview: ref([]),
    filterListAllSelected: computed(() => false),
    filterDateOptions: computed(() => []),
    tagOpenCount: id => (id === 'tag1' ? 2 : 0),
    itemCount: () => 0,
    persistListGroupState: () => {}
  })

  org.applySidebarPreferences({
    revision: 7,
    hiddenSystemViews: ['abandoned'],
    pinnedSystemViews: ['today'],
    conditionalSystemViews: [],
    hiddenListIds: [],
    pinnedListIds: [],
    hiddenTagIds: [],
    pinnedTagIds: [],
    hiddenFilterIds: [],
    pinnedFilterIds: ['f1'],
    collapsedSections: { tags: true }
  })
  assert.equal(sections.tags, false)
  assert.equal(org.sidebarPrefsRevision.value, 7)
  assert.deepEqual(org.sidebarPreferencesPayload().pinnedSystemViews, ['today'])
  assert.equal(org.isPinnedObject('system', { key: 'today' }), true)
  org.toggleHiddenObject('system', { key: 'abandoned' })
  assert.equal(org.isHiddenObject('system', { key: 'abandoned' }), false)

  sectionDisplayModes.tags = 'HIDE'
  assert.equal(org.isSectionDisplayed('tags'), false)
  sectionDisplayModes.tags = 'WHEN_HAS_CONTENT'
  assert.equal(org.isSectionDisplayed('tags'), true)

  org.openOrganizationDialog('filter', null, { name: '高优筛选' })
  assert.equal(org.organizationDialogOpen.value, true)
  const payload = org.filterPayload(null, {}, true)
  assert.equal(payload.name, '高优筛选')
  assert.equal(payload.mode, 'BASIC')
})

test('useTaskRowDateEditor manages mode, reminders, and repeat rules', async () => {
  const store = reactive({
    online: false,
    error: '',
    tasks: [{ publicId: 't1', dueAt: '2026-05-10T01:00:00.000Z', startAt: '', allDay: true, rrule: '', recurrenceAnchor: 'DUE_DATE' }],
    async update() {}
  })
  const editor = useTaskRowDateEditor({
    store,
    quickCalendarMonth: ref(new Date(2026, 4, 1)),
    quickReminderRecent: ref([]),
    rememberQuickReminderPreset: () => {},
    quickFlyoutStyle: () => ({})
  })

  editor.openRowDateEditor(store.tasks[0])
  assert.equal(editor.rowDateTaskId.value, 't1')
  assert.equal(editor.rowDatePanel.mode, 'DATE')

  editor.setRowDateMode('RANGE')
  assert.equal(editor.rowDatePanel.mode, 'RANGE')
  assert.equal(editor.rowDatePanel.allDay, false)

  editor.selectRowReminder('30_MIN')
  assert.equal(editor.rowReminderDirty.value, true)
  assert.deepEqual(editor.rowReminderConfig.presets, ['30_MIN'])
  editor.clearRowReminders()
  assert.deepEqual(editor.rowReminderConfig.presets, [])

  editor.onRowRepeatMenuSelect({ kind: 'preset', value: 'DAILY' })
  assert.equal(editor.rowRepeat.preset, 'DAILY')
  editor.applyRowRepeat()
  assert.equal(editor.rowRepeatEditorOpen.value, false)

  editor.closeRowDateEditor()
  assert.equal(editor.rowDateTaskId.value, '')
})

test('useTaskQuickAdd applies defaults, priority, tag drafts, and cancels cleanly', () => {
  const quickEntry = reactive({ dueAt: '', startAt: '', allDay: false, dateSelected: false, priority: 'NONE', prioritySelected: false, listId: '', listSelected: false, tagIds: [] })
  const quickRepeat = reactive(createQuickRepeatState())
  const quickAddReminder = reactive({ enabled: false, presets: [], amount: 1, unit: 'DAY', time: '09:00', dailyUntilDone: false })
  const store = reactive({
    accountScope: '',
    online: false,
    inbox: { publicId: 'inbox-1' },
    lists: [{ publicId: 'inbox-1', name: '收集箱', archived: false }],
    tags: [{ publicId: 'tag-1', name: '工作' }],
    tasks: [],
    async create(payload) { return { publicId: 'created-1', ...payload } }
  })
  const quick = useTaskQuickAdd({
    store,
    route: { name: 'tasks-today', params: {} },
    localSettings: { defaultPriority: 'MEDIUM', defaultDate: 'TODAY' },
    groupBy: ref('list'),
    noteLists: computed(() => []),
    quickTitle: ref(''),
    quickTitleInput: ref(null),
    quickSuggestion: ref(null),
    quickSuggestionIndex: ref(0),
    quickSuggestionOptions: computed(() => []),
    quickAttachmentInput: ref(null),
    quickAttachments: ref([]),
    quickAttachmentError: ref(''),
    quickAttachmentSelectionError: ref(''),
    pendingQuickAttachmentBatches: ref([]),
    quickAttachmentUploading: ref(false),
    quickAttachmentProgress: ref(0),
    quickDraft: ref(null),
    quickDraftDue: ref(''),
    quickDraftStart: ref(''),
    quickDraftAllDay: ref(false),
    quickDraftReminder: ref(null),
    quickParseError: ref(''),
    quickParsing: ref(false),
    quickSaving: ref(false),
    quickAddExpanded: ref(false),
    quickAction: ref(''),
    taskTemplatesOpen: ref(false),
    taskTemplateQuery: ref(''),
    quickTemplateDraft: ref(null),
    boardQuickAddOpen: ref(false),
    boardQuickAddInput: ref(null),
    boardQuickAddGroup: ref(null),
    boardQuickAddTitle: ref(''),
    boardQuickAttachmentInput: ref(null),
    boardQuickAddAttachments: ref([]),
    boardQuickAddError: ref(''),
    boardQuickAddSaving: ref(false),
    quickPriorityToggleRef: ref(null),
    quickPriorityMenuRef: ref(null),
    quickPriorityMenuStyle: ref({}),
    quickListToggleRef: ref(null),
    quickListMenuRef: ref(null),
    quickListMenuStyle: ref({}),
    quickMoreToggleRef: ref(null),
    quickMoreMenuRef: ref(null),
    quickMoreMenuStyle: ref({}),
    quickTagsMenuRef: ref(null),
    quickTagsMenuStyle: ref({}),
    quickListQuery: ref(''),
    quickTagsQuery: ref(''),
    quickTagsDraft: ref([]),
    quickEntry,
    quickRepeat,
    quickAddSettings: ref({ defaultListId: '', defaultDueDate: 'TODAY', defaultDueTime: 'NONE', defaultReminderMinutes: 30 }),
    quickRepeatError: ref(''),
    quickDateMode: ref('DATE'),
    quickCalendarMonth: ref(new Date(2026, 4, 1)),
    quickRangeStart: ref(''),
    quickRangeEnd: ref(''),
    quickSelectedDate: ref(''),
    quickRangeStartTime: ref('09:00'),
    quickRangeEndTime: ref('10:00'),
    quickDateTime: ref(''),
    quickAddReminder,
    quickDateContext: computed(() => new Date(2026, 4, 10))
  })

  quick.applyQuickAddDefaults()
  assert.equal(quickEntry.listId, 'inbox-1')
  assert.equal(quickEntry.priority, 'MEDIUM')
  assert.equal(quickEntry.dueAt, '2026-05-10T00:00')

  quick.selectQuickPriority('HIGH')
  assert.equal(quickEntry.priority, 'HIGH')
  assert.equal(quickEntry.prioritySelected, true)

  quick.toggleQuickTagsDraft('tag-1')
  quick.applyQuickTags()
  assert.deepEqual(quickEntry.tagIds, ['tag-1'])

  quick.cancelQuickDraft()
  assert.equal(quickEntry.priority, 'NONE')
  assert.deepEqual(quickEntry.tagIds, [])
  assert.equal(quickEntry.dueAt, '')
})
