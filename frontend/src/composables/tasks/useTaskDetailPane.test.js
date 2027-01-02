import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { parse, compileScript } from '@vue/compiler-sfc'
import { reactive, ref } from 'vue'
import { useTaskDetailPane } from './useTaskDetailPane.js'
import { TASK_DETAIL_HISTORY_MARK } from '../../views/taskDetailPresentation.js'

function createDetailFixture(overrides = {}) {
  const updatedCalls = []
  const task = {
    publicId: 't1',
    title: '任务一',
    description: '初始描述',
    listId: 'l1',
    status: 'OPEN',
    priority: 'NONE',
    checklist: [
      { id: 'c1', title: '第一步', completed: false, sortOrder: 0 },
      { id: 'c2', title: '第二步', completed: false, sortOrder: 1 },
      { id: 'c3', title: '第三步', completed: false, sortOrder: 2 },
    ],
  }
  const tasks = ref([task])
  const store = {
    tasks: tasks.value,
    accountScope: 'u1',
    error: '',
    online: true,
    getTaskById: (id) => tasks.value.find((item) => item.publicId === id) || null,
    update: async (target, patch) => {
      updatedCalls.push({ id: target.publicId, patch })
      const next = { ...target, ...patch }
      const idx = tasks.value.findIndex((item) => item.publicId === target.publicId)
      if (idx >= 0) tasks.value[idx] = next
      return next
    },
    releaseSyncHold: () => {},
  }
  const selectedTask = ref(task)
  const isMobileSidebar = ref(false)
  const detailPresentation = ref({ mobileTaskDetail: false, hidden: false, dialog: false })
  const listActivityOpen = ref(false)
  const listActivityLoading = ref(false)
  const editing = ref(task)
  const editorOpen = ref(false)
  const boardDetailAnchor = ref({ left: 0, top: 0 })
  const detailParentPickerOpen = ref(true)
  const detailSecondaryOpen = ref(true)
  const inlineTitleEditing = ref(true)
  const inlineRowTitleTaskId = ref('t1')
  const detailChecklistEditingIndex = ref(1)
  const commentComposerOpen = ref(true)
  const commentDraft = ref('草稿')
  const datePopoverOpen = ref(true)
  const repeatPopoverOpen = ref(true)
  const priorityPopoverOpen = ref(true)
  const detailMoreOpen = ref(true)
  const detailMoreSection = ref('move')
  const inlineDescriptionDraft = ref('初始描述')
  let listActivityRequests = 0
  let collaborationResets = 0

  const pane = useTaskDetailPane({
    store,
    router: { push: () => {}, replace: () => {} },
    focusStore: { start: () => {} },
    localSettings: reactive({ completeSound: 'none' }),
    activeLists: ref([{ publicId: 'l1', name: '收件箱' }]),
    selectedTask,
    selectedIds: reactive(new Set()),
    selectedTasks: ref([]),
    batchParentCandidates: ref([]),
    editing,
    editorOpen,
    draft: reactive({
      title: '',
      description: '',
      listId: 'l1',
      status: 'OPEN',
      priority: 'NONE',
      dueAt: '',
      startAt: '',
      allDay: false,
      rrule: '',
      customRrule: '',
      checklist: [],
      tagIds: [],
    }),
    boardDetailAnchor,
    isMobileSidebar,
    getDetailPresentation: () => detailPresentation.value,
    detailWidth: ref(420),
    detailPreferenceScope: ref('u1'),
    defaultDetailWidth: 420,
    datePopoverOpen,
    detailDateMenu: ref(''),
    repeatPopoverOpen,
    priorityPopoverOpen,
    datePopoverAnchor: ref(null),
    priorityPopoverAnchor: ref(null),
    datePopoverDue: ref(''),
    datePopoverStart: ref(''),
    datePopoverAllDay: ref(false),
    datePickerMode: ref('DATE'),
    datePickerMonth: ref(new Date(2027, 0, 1)),
    dateSaving: ref(false),
    reminderSaving: ref(false),
    quickReminder: reactive({ presets: [], amount: 1, unit: 'DAY', time: '09:00', dailyUntilDone: false }),
    detailRangeStartKey: ref(''),
    detailRangeEndKey: ref(''),
    detailRangeStartTime: ref('09:00'),
    detailRangeEndTime: ref('10:00'),
    detailDateAllDay: ref(false),
    popoverViewportRevision: ref(0),
    checklistDragIndex: ref(null),
    checklistDropTarget: ref(null),
    detailParentPickerOpen,
    detailParentQuery: ref(''),
    detailMoreOpen,
    detailMoreSection,
    detailSecondaryOpen,
    detailRichToolbarOpen: ref(false),
    detailFieldsOpen: ref(false),
    detailFieldsSaving: ref(false),
    detailFieldsDraft: reactive({ listId: '', parentId: '', startAt: '', durationMinutes: 0, allDay: false }),
    detailSubtasks: ref([]),
    detailSubtaskDraftOpen: ref(false),
    detailSubtaskDraft: ref(''),
    detailSubtaskSaving: ref(false),
    detailSubtaskInput: ref(null),
    detailChecklistEditingIndex,
    detailChecklistDraft: ref(''),
    inlineTitleEditing,
    inlineTitleDraft: ref(''),
    inlineTitleSaving: ref(false),
    inlineRowTitleTaskId,
    inlineRowTitleDraft: ref(''),
    inlineDescriptionDraft,
    inlineDescriptionError: ref(''),
    detailAttachmentInput: ref(null),
    attachments: ref([]),
    savedTaskTemplates: ref([]),
    commentComposerOpen,
    commentDraft,
    loadActivity: async () => {},
    loadCollaboration: async () => {},
    resetCollaboration: () => { collaborationResets += 1 },
    listActivityOpen,
    listActivityLoading,
    bumpListActivityRequest: () => { listActivityRequests += 1 },
    listOptionsOpen: ref(false),
    moreOpen: ref(false),
    listName: () => '收件箱',
    getTagFlyout: () => ({ taskId: '' }),
    positionTagFlyout: () => {},
    closeContext: () => {},
    deleteTask: () => {},
    habitPaneId: ref(''),
    recurrenceOptions: [],
    ...overrides,
  })

  return {
    pane,
    updatedCalls,
    selectedTask,
    isMobileSidebar,
    detailPresentation,
    editing,
    editorOpen,
    boardDetailAnchor,
    detailParentPickerOpen,
    detailSecondaryOpen,
    inlineTitleEditing,
    inlineRowTitleTaskId,
    detailChecklistEditingIndex,
    commentComposerOpen,
    commentDraft,
    datePopoverOpen,
    repeatPopoverOpen,
    priorityPopoverOpen,
    detailMoreOpen,
    detailMoreSection,
    listActivityOpen,
    listActivityLoading,
    getListActivityRequests: () => listActivityRequests,
    getCollaborationResets: () => collaborationResets,
  }
}

test('useTaskDetailPane reorders and persists checklist items via moveDetailChecklistItem', async () => {
  const ctx = createDetailFixture()
  ctx.pane.moveDetailChecklistItem(0, 1)
  await new Promise((resolve) => setTimeout(resolve, 10))

  assert.equal(ctx.updatedCalls.length, 1)
  assert.deepEqual(
    ctx.updatedCalls[0].patch.checklist.map((item) => ({ id: item.id, sortOrder: item.sortOrder })),
    [
      { id: 'c2', sortOrder: 0 },
      { id: 'c1', sortOrder: 1 },
      { id: 'c3', sortOrder: 2 },
    ],
  )
  assert.deepEqual(
    ctx.selectedTask.value.checklist.map((item) => item.id),
    ['c2', 'c1', 'c3'],
  )

  // Boundary move does nothing
  ctx.pane.moveDetailChecklistItem(0, -1)
  await new Promise((resolve) => setTimeout(resolve, 10))
  assert.equal(ctx.updatedCalls.length, 1)
})

test('useTaskDetailPane closeDetail resets editing state and closes mobile sub-pickers', () => {
  const ctx = createDetailFixture()
  ctx.isMobileSidebar.value = true
  ctx.listActivityOpen.value = true
  ctx.listActivityLoading.value = true
  ctx.pane.detailListPickerOpen.value = true
  ctx.pane.detailTagPickerOpen.value = true
  ctx.pane.detailBlockMenuOpen.value = true
  ctx.pane.detailLinkPickerOpen.value = true

  ctx.pane.closeDetail()

  assert.equal(ctx.selectedTask.value, null)
  assert.equal(ctx.editing.value, null)
  assert.equal(ctx.editorOpen.value, false)
  assert.equal(ctx.boardDetailAnchor.value, null)
  assert.equal(ctx.detailParentPickerOpen.value, false)
  assert.equal(ctx.detailSecondaryOpen.value, false)
  assert.equal(ctx.inlineTitleEditing.value, false)
  assert.equal(ctx.inlineRowTitleTaskId.value, '')
  assert.equal(ctx.detailChecklistEditingIndex.value, -1)
  assert.equal(ctx.commentComposerOpen.value, false)
  assert.equal(ctx.commentDraft.value, '')
  assert.equal(ctx.datePopoverOpen.value, false)
  assert.equal(ctx.repeatPopoverOpen.value, false)
  assert.equal(ctx.priorityPopoverOpen.value, false)
  assert.equal(ctx.listActivityOpen.value, false)
  assert.equal(ctx.listActivityLoading.value, false)
  assert.equal(ctx.getListActivityRequests(), 1)
  assert.equal(ctx.getCollaborationResets(), 1)
  assert.equal(ctx.pane.detailListPickerOpen.value, false)
  assert.equal(ctx.pane.detailTagPickerOpen.value, false)
  assert.equal(ctx.pane.detailBlockMenuOpen.value, false)
  assert.equal(ctx.pane.detailLinkPickerOpen.value, false)
  assert.equal(ctx.detailMoreOpen.value, false)
  assert.equal(ctx.detailMoreSection.value, '')
})

test('useTaskDetailPane manages mobile detail history arm, release, and popstate transitions', () => {
  const prevWindow = globalThis.window
  const pushed = []
  let backCalls = 0
  const state = {}
  globalThis.window = {
    matchMedia: () => ({ matches: true, addEventListener: () => {}, removeEventListener: () => {} }),
    history: {
      get state() {
        return state
      },
      pushState(next) {
        pushed.push(next)
        Object.assign(state, next)
      },
      back() {
        backCalls += 1
      },
    },
  }

  try {
    const ctx = createDetailFixture()
    ctx.isMobileSidebar.value = true
    ctx.detailPresentation.value = { mobileTaskDetail: true, hidden: false, dialog: true }

    // Arm pushes one history entry
    ctx.pane.armDetailHistory()
    assert.equal(pushed.length, 1)
    assert.equal(pushed[0][TASK_DETAIL_HISTORY_MARK], true)
    assert.equal(ctx.pane.getDetailHistoryState().armed, true)

    // Popstate closes detail when armed
    ctx.pane.onDetailHistoryPopState({ state: {} })
    assert.equal(ctx.pane.getDetailHistoryState().armed, false)
    assert.equal(ctx.selectedTask.value, null)

    // Re-arm and release pops entry cleanly
    ctx.selectedTask.value = { publicId: 't1', title: '任务一', description: '', checklist: [] }
    ctx.pane.armDetailHistory()
    assert.equal(ctx.pane.getDetailHistoryState().armed, true)
    ctx.pane.releaseDetailHistory()
    assert.equal(backCalls, 1)
    assert.equal(ctx.pane.getDetailHistoryState().armed, false)
    assert.equal(ctx.pane.getDetailHistoryState().releasing, true)

    // Reopen while releasing re-arms once popstate lands
    ctx.pane.armDetailHistory()
    assert.equal(ctx.pane.getDetailHistoryState().reopen, true)
    ctx.pane.onDetailHistoryPopState({ state: {} })
    assert.equal(ctx.pane.getDetailHistoryState().releasing, false)
    assert.equal(ctx.pane.getDetailHistoryState().armed, true)
    assert.equal(pushed.length, 3)

    // Dispose clears internal flags cleanly
    ctx.pane.disposeDetailPane()
    assert.equal(ctx.pane.getDetailHistoryState().armed, false)
    assert.equal(ctx.pane.getDetailHistoryState().releasing, false)
    assert.equal(ctx.pane.getDetailHistoryState().reopen, false)
  } finally {
    globalThis.window = prevWindow
  }
})

test('TaskWorkspaceView and all 6 workspace subcomponents have zero unbound _ctx refs and full provide/inject coverage', async () => {
  const viewPath = new URL('../../views/TaskWorkspaceView.vue', import.meta.url)
  const viewSrc = await readFile(viewPath, 'utf8')
  const provideMatch = viewSrc.match(/provide\(TASK_WORKSPACE_KEY,\s*\{([\s\S]*?)\}\);/)
  assert.ok(provideMatch, 'TaskWorkspaceView.vue must call provide(TASK_WORKSPACE_KEY, { ... })')
  const providedSet = new Set(provideMatch[1].split(',').map((s) => s.trim()).filter(Boolean))

  const sfcUrls = [
    viewPath,
    new URL('../../components/tasks/workspace/TaskWorkspaceSidebar.vue', import.meta.url),
    new URL('../../components/tasks/workspace/TaskWorkspaceBoard.vue', import.meta.url),
    new URL('../../components/tasks/workspace/TaskWorkspaceBatchPane.vue', import.meta.url),
    new URL('../../components/tasks/workspace/TaskWorkspaceListActivityPane.vue', import.meta.url),
    new URL('../../components/tasks/workspace/TaskWorkspaceDetailPane.vue', import.meta.url),
    new URL('../../components/tasks/workspace/TaskWorkspaceDialogs.vue', import.meta.url),
  ]

  for (const url of sfcUrls) {
    const sfc = await readFile(url, 'utf8')
    const filename = url.pathname.split('/').pop()
    const { descriptor, errors } = parse(sfc, { filename })
    assert.equal(errors.length, 0, `${filename} parse errors: ${errors.join(', ')}`)
    const compiled = compileScript(descriptor, { id: filename, inlineTemplate: true })
    const unbound = [...new Set([...compiled.content.matchAll(/\b_ctx\.([A-Za-z_$][A-Za-z0-9_$]*)/g)].map((m) => m[1]))]
    assert.deepEqual(unbound, [], `${filename} has unbound _ctx refs: ${unbound.join(', ')}`)

    const injectMatch = sfc.match(/const\s*\{([\s\S]*?)\}\s*=\s*inject\(TASK_WORKSPACE_KEY\);/)
    if (injectMatch) {
      const missing = injectMatch[1]
        .split(',')
        .map((s) => s.trim())
        .filter(Boolean)
        .filter((k) => !providedSet.has(k))
      assert.deepEqual(missing, [], `${filename} injects keys missing from provide(): ${missing.join(', ')}`)
    }
  }
})
