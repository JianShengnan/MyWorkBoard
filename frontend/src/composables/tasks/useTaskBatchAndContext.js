import { computed, reactive, ref } from 'vue'
import { dayState, todayKey } from '../../components/habits/habitUtils.js'
import { copyText } from '../../utils/clipboard.js'
import { playCompleteSound } from '../../utils/completeSound.js'
import { message } from '../../services/message.js'
import { taskGroupDropPatch } from '../../views/taskList.js'

export function useTaskBatchAndContext({
  store,
  focusStore,
  router,
  localSettings,
  selectedTask,
  closeDetail,
  closeWorkspaceMenus,
  detailMoreOpen,
  detailMoreSection,
  openTaskRow,
  toggleComplete,
  groups,
  listGroups,
  groupBy,
  sort,
  dragged,
  dragOverTask,
  dragOverGroupKey,
  dragOverPlacement,
  habitLogTarget,
  closeListActivity
}) {
  const context = reactive({ open: false, x: 0, y: 0, task: null })
  const contextSubmenu = ref('')
  const habitContext = reactive({ open: false, x: 0, y: 0, habit: null })
  const habitPaneId = ref('')
  const habitPaneHabit = computed(() => (habitPaneId.value ? store.habits.find(item => item.publicId === habitPaneId.value) || null : null))

  const selectedIds = reactive(new Set())
  const selectedTasks = computed(() => store.tasks.filter(task => !task.deleted && selectedIds.has(task.publicId)))
  const deleteTaskConfirmOpen = ref(false)
  const deleteTaskBusy = ref(false)
  const deleteTaskTargets = ref([])
  const deleteTaskMode = ref('single')
  const batchMode = computed(() => selectedIds.size > 0)
  const batchPriority = ref('NONE')
  const batchDueAt = ref('')
  const batchDueClear = ref(false)
  const batchListId = ref('')
  const batchTagIds = ref([])

  function closeContext() {
    context.open = false
    contextSubmenu.value = ''
    context.task = null
  }

  function openContext(task, event) {
    if (!task) return
    context.task = task
    contextSubmenu.value = ''
    context.x = Math.max(8, Math.min(event.clientX, window.innerWidth - 290))
    const menuHeight = Math.min(window.innerHeight * 0.8, 680)
    context.y = Math.max(8, Math.min(event.clientY, window.innerHeight - menuHeight - 8))
    context.open = true
  }

  async function setContextPriority(priority) {
    const task = context.task
    closeContext()
    if (task) await store.update(task, { priority })
  }

  async function moveContextTask(list) {
    const task = context.task
    closeContext()
    if (task && list.publicId !== task.listId) await store.update(task, { listId: list.publicId })
  }

  async function toggleContextTag(tag) {
    const task = context.task
    if (!task) return
    const current = task.tagIds || []
    const tagIds = current.includes(tag.publicId)
      ? current.filter(id => id !== tag.publicId)
      : [...current, tag.publicId]
    try {
      const updated = await store.update(task, { tagIds })
      context.task = updated
      message.success(current.includes(tag.publicId) ? `已移除标签 ${tag.name}` : `已添加标签 ${tag.name}`)
    } catch (error) {
      message.error(error?.response?.data?.detail || error?.message || '标签更新失败')
    }
  }

  async function startContextFocus() {
    const task = context.task
    closeContext()
    if (!task) return
    try {
      await focusStore.start({ taskId: task.publicId })
      await router.push('/tasks/focus')
    } catch (error) {
      message.error(error?.response?.data?.detail || error?.message || '无法开始专注')
    }
  }

  async function copyContextTaskLink() {
    const task = context.task
    if (!task) return
    const url = new URL('/tasks/all', window.location.origin)
    url.searchParams.set('task', task.publicId)
    try {
      await copyText(url.href)
      closeContext()
      message.success('任务链接已复制')
    } catch {
      message.warning('复制失败，请检查浏览器剪贴板权限')
    }
  }

  function openHabitPane(habit) {
    if (!habit?.publicId) return
    closeDetail()
    closeListActivity?.()
    habitPaneId.value = habit.publicId
  }

  function closeHabitPane() {
    habitPaneId.value = ''
  }

  async function deleteTask(task) {
    if (!task) return
    closeContext()
    closeWorkspaceMenus()
    detailMoreOpen.value = false
    detailMoreSection.value = ''
    deleteTaskMode.value = 'single'
    deleteTaskTargets.value = [task]
    deleteTaskConfirmOpen.value = true
  }

  function cancelDeleteTasks() {
    if (deleteTaskBusy.value) return
    deleteTaskConfirmOpen.value = false
    deleteTaskTargets.value = []
  }

  async function confirmDeleteTasks() {
    const targets = [...deleteTaskTargets.value]
    if (!targets.length || deleteTaskBusy.value) return
    deleteTaskBusy.value = true
    try {
      if (deleteTaskMode.value === 'batch') {
        await applyBatch('DELETE')
      } else {
        await store.remove(targets[0])
        if (selectedTask.value?.publicId === targets[0].publicId) closeDetail()
      }
      deleteTaskConfirmOpen.value = false
      deleteTaskTargets.value = []
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || '任务删除失败'
    } finally {
      deleteTaskBusy.value = false
    }
  }

  function resetBatchFields() {
    batchDueAt.value = ''
    batchDueClear.value = false
    batchPriority.value = 'NONE'
    batchListId.value = ''
    batchTagIds.value = []
  }

  function clearBatchSelection() {
    selectedIds.clear()
    resetBatchFields()
  }

  function toggleSelected(task) {
    selectedIds.has(task.publicId)
      ? selectedIds.delete(task.publicId)
      : selectedIds.add(task.publicId)
    if (!selectedIds.size) resetBatchFields()
  }

  function handleTaskContentClick(task, event) {
    if (event.metaKey || event.ctrlKey) {
      event.preventDefault()
      toggleSelected(task)
      return
    }
    openTaskRow(task)
  }

  function handleTaskCheckClick(task, event) {
    if (event.metaKey || event.ctrlKey) {
      event.preventDefault()
      toggleSelected(task)
      return
    }
    toggleComplete(task)
  }

  function habitDone(habit) {
    if (!habit?.publicId) return false
    const today = todayKey()
    const item = store.habitCheckins.find(row => row.habitId === habit.publicId
      && String(row.date).slice(0, 10) === today && row.status === 'DONE')
    if (!item) return false
    if (habit.targetType === 'QUANTITY') return Number(item.amount || 0) >= Math.max(1, Number(habit.dailyTimes) || 1)
    return Number(item.count || 0) >= 1
  }

  function habitStateToday(habit) {
    if (!habit) return 'none'
    return dayState(habit, store.habitCheckins, todayKey(), todayKey())
  }

  function habitSettled(habit) {
    return ['done', 'missed', 'skip'].includes(habitStateToday(habit))
  }

  function habitMissed(habit) {
    return habitStateToday(habit) === 'missed'
  }

  function habitStateLabel(habit) {
    const state = habitStateToday(habit)
    if (state === 'done') return '已完成'
    if (state === 'missed') return '未完成'
    if (state === 'skip') return '已跳过'
    return '今天'
  }

  function todayCheckinOf(habit) {
    const key = todayKey()
    return (store.habitCheckins || []).filter(row => row.habitId === habit?.publicId && String(row.date).slice(0, 10) === key).pop() || null
  }

  function openHabitLog(habit, checkin) {
    if (!habit) return
    habitLogTarget.value = { habit, date: String(checkin?.date || todayKey()).slice(0, 10), checkin: checkin || null }
  }

  async function toggleHabitToday(habit) {
    const done = habitDone(habit)
    const key = todayKey()
    if (done) {
      await store.uncheckHabit(habit, key)
      return
    }
    const isQuantity = habit.targetType === 'QUANTITY'
    await store.checkinHabit(habit, {
      date: key,
      count: 1,
      status: 'DONE',
      amount: isQuantity ? Math.max(1, Number(habit.dailyTimes) || 1) : 0
    })
    playCompleteSound(localSettings?.completeSound)
    if (habit.autoPopupLog) openHabitLog(habit, todayCheckinOf(habit))
  }

  function openHabitContext(habit, event) {
    if (!habit || !event) return
    habitContext.habit = habit
    habitContext.x = Math.max(8, Math.min(event.clientX, window.innerWidth - 250))
    habitContext.y = Math.max(8, Math.min(event.clientY, window.innerHeight - 300))
    habitContext.open = true
  }

  function closeHabitContext() {
    habitContext.open = false
  }

  function toggleHabitFromContext(habit) {
    closeHabitContext()
    if (habit) void toggleHabitToday(habit)
  }

  function skipHabitFromContext(habit) {
    closeHabitContext()
    if (habit) void store.checkinHabit(habit, { date: todayKey(), status: 'SKIP', count: 0, amount: 0 })
  }

  function markHabitMissedFromContext(habit) {
    closeHabitContext()
    if (habit) void store.checkinHabit(habit, { date: todayKey(), status: 'MISS', count: 0, amount: 0, mood: '', note: '', skipReason: '' })
  }

  async function openHabitLogForContext(habit) {
    closeHabitContext()
    if (!habit) return
    const key = todayKey()
    let current = todayCheckinOf(habit)
    if (!current || current.status === 'CLEAR') {
      await store.checkinHabit(habit, {
        date: key,
        status: 'DONE',
        count: 1,
        amount: habit.targetType === 'QUANTITY' ? Math.max(1, Number(habit.dailyTimes) || 1) : 0
      })
      current = todayCheckinOf(habit)
    }
    openHabitLog(habit, current)
  }

  async function saveHabitLog({ mood, note }) {
    const target = habitLogTarget.value
    habitLogTarget.value = null
    if (!target) return
    const current = todayCheckinOf(target.habit) || target.checkin
    if (!current) return
    await store.saveEfficiency('habit-checkin', { ...current, mood, note })
    await store.syncNow().catch(() => {})
  }

  async function deleteHabitFromContext(habit) {
    closeHabitContext()
    if (!habit) return
    if (!window.confirm(`删除习惯「${habit.name}」？打卡记录会一起消失。`)) return
    await store.deleteHabit(habit)
    if (habitPaneId.value === habit.publicId) closeHabitPane()
  }

  async function applyBatch(action, values = {}) {
    const targets = selectedTasks.value
    if (!targets.length) return
    try {
      await store.batchTasks(targets, action, values)
      if (action === 'COMPLETE' || action === 'DELETE') clearBatchSelection()
      message.success(action === 'COMPLETE' ? `已完成 ${targets.length} 项` : action === 'DELETE' ? `已删除 ${targets.length} 项` : '批量修改已应用')
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || '批量操作失败'
    }
  }

  async function batchComplete() {
    await applyBatch('COMPLETE')
  }

  async function batchDelete() {
    if (!selectedTasks.value.length) return
    deleteTaskMode.value = 'batch'
    deleteTaskTargets.value = [...selectedTasks.value]
    deleteTaskConfirmOpen.value = true
  }

  async function batchPin() {
    const targets = [...selectedTasks.value]
    if (!targets.length) return
    try {
      const groupsMap = new Map()
      for (const task of targets) {
        const key = `${task.listId}:${task.status}`
        if (!groupsMap.has(key)) groupsMap.set(key, [])
        groupsMap.get(key).push(task)
      }
      for (const group of groupsMap.values()) {
        for (const task of [...group].reverse()) await store.sortTask(task, 0)
      }
      message.success(`已将 ${targets.length} 项置顶到所属清单`)
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || '批量置顶失败'
    }
  }

  async function batchDuplicate() {
    const targets = [...selectedTasks.value]
    if (!targets.length) return
    try {
      for (const task of targets) {
        await store.create({ ...task, title: `${task.title} 副本`, parentId: null, status: 'OPEN', completedAt: null, abandonedAt: null, deleted: false, publicId: undefined })
      }
      message.success(`已创建 ${targets.length} 项副本`)
    } catch (error) {
      store.error = error?.response?.data?.detail || error?.message || '批量创建副本失败'
    }
  }

  function openBatchStickyNote() {
    const targets = [...selectedTasks.value]
    if (!targets.length) return
    const popup = window.open('', 'task-batch-note', 'popup,width=520,height=680,resizable=yes,scrollbars=yes')
    if (!popup) return message.warning('浏览器阻止了便签窗口，请允许弹窗后重试')
    popup.document.title = `已选 ${targets.length} 项任务 - 便签`
    const style = popup.document.createElement('style')
    style.textContent = 'body{margin:0;padding:24px;background:#f7f7f5;color:#242424;font:14px/1.65 system-ui,sans-serif}main{max-width:720px;margin:0 auto}article{padding:0 0 18px;margin:0 0 18px;border-bottom:1px solid #ddd}h1{margin:0 0 8px;font-size:20px}p{margin:0;white-space:pre-wrap;overflow-wrap:anywhere;color:#555}'
    const main = popup.document.createElement('main')
    for (const task of targets) {
      const article = popup.document.createElement('article')
      const heading = popup.document.createElement('h1')
      heading.textContent = task.title
      const description = popup.document.createElement('p')
      description.textContent = task.description || ''
      article.append(heading, description)
      main.append(article)
    }
    popup.document.head.append(style)
    popup.document.body.replaceChildren(main)
    popup.focus()
  }

  async function copyBatchTaskText() {
    const text = selectedTasks.value.map(task => task.title).filter(Boolean).join('\n')
    if (!text) return
    try {
      await copyText(text)
      message.success(`已复制 ${selectedTasks.value.length} 项任务文本`)
    } catch {
      message.error('复制失败，请检查浏览器剪贴板权限')
    }
  }

  function startTaskDrag(task, event) {
    if (batchMode.value || (sort.value !== 'manual' && !['list', 'tag', 'priority', 'time'].includes(groupBy.value))) return
    dragged.value = task
    dragOverTask.value = null
    dragOverGroupKey.value = ''
    dragOverPlacement.value = 'before'
    event.dataTransfer?.setData('text/plain', task.publicId)
    if (event.dataTransfer) event.dataTransfer.effectAllowed = 'move'
  }

  function setTaskDragTarget(task, event) {
    const bounds = event.currentTarget.getBoundingClientRect()
    const nextPlacement = event.clientY >= bounds.top + bounds.height / 2 ? 'after' : 'before'
    if (dragOverTask.value?.publicId === task.publicId && dragOverPlacement.value === nextPlacement && !dragOverGroupKey.value) return
    dragOverTask.value = task
    dragOverGroupKey.value = ''
    dragOverPlacement.value = nextPlacement
  }

  function setTaskGroupDragTarget(group) {
    if (dragOverTask.value === null && dragOverGroupKey.value === group.key) return
    dragOverTask.value = null
    dragOverGroupKey.value = group.key
  }

  function manualTaskSortIndex(groupKey, movingTask, targetTask = null, after = false) {
    const siblings = store.tasks.filter(task => task.listId === movingTask.listId && task.status === movingTask.status && !task.deleted)
      .sort((left, right) => Number(left.sortOrder || 0) - Number(right.sortOrder || 0))
      .filter(task => task.publicId !== movingTask.publicId)
    if (targetTask) {
      const targetIndex = siblings.findIndex(task => task.publicId === targetTask.publicId)
      if (targetIndex >= 0) return targetIndex + (after ? 1 : 0)
    }
    const targetGroup = groups.value.find(group => group.key === groupKey)
    const lastTarget = targetGroup?.tasks?.filter(task => task.publicId !== movingTask.publicId).at(-1)
    const lastIndex = lastTarget ? siblings.findIndex(task => task.publicId === lastTarget.publicId) : -1
    return lastIndex >= 0 ? lastIndex + 1 : siblings.length
  }

  function endTaskDrag() {
    dragged.value = null
    dragOverTask.value = null
    dragOverPlacement.value = 'before'
    dragOverGroupKey.value = ''
  }

  async function dropTaskIntoGroup(group) {
    if (!dragged.value || batchMode.value) return endTaskDrag()
    try {
      const patch = taskGroupDropPatch(dragged.value, groupBy.value, group.key)
      if (patch) {
        const updated = await store.update(dragged.value, patch)
        if (sort.value === 'manual') await store.sortTask(updated, manualTaskSortIndex(group.key, updated))
      } else if (sort.value === 'manual') {
        await store.sortTask(dragged.value, manualTaskSortIndex(group.key, dragged.value))
      }
    } finally {
      endTaskDrag()
    }
  }

  async function dropTask(target, index = 0, groupKey = '') {
    if (!dragged.value || dragged.value.publicId === target.publicId || batchMode.value) return endTaskDrag()
    try {
      const patch = taskGroupDropPatch(dragged.value, groupBy.value, groupKey)
      if (patch) {
        const updated = await store.update(dragged.value, patch)
        if (sort.value === 'manual') await store.sortTask(updated, manualTaskSortIndex(groupKey, updated, target, dragOverPlacement.value === 'after'))
      } else {
        if (sort.value !== 'manual') sort.value = 'manual'
        await store.sortTask(dragged.value, manualTaskSortIndex(groupKey, dragged.value, target, dragOverPlacement.value === 'after'))
      }
    } finally {
      endTaskDrag()
    }
  }

  function dropRowTask(task, groupKey) {
    const group = listGroups.value.find(item => item.key === groupKey)
    return dropTask(task, group ? group.tasks.indexOf(task) : 0, groupKey)
  }

  return {
    context,
    contextSubmenu,
    habitContext,
    habitPaneId,
    habitPaneHabit,
    selectedIds,
    selectedTasks,
    deleteTaskConfirmOpen,
    deleteTaskBusy,
    deleteTaskTargets,
    deleteTaskMode,
    batchMode,
    batchPriority,
    batchDueAt,
    batchDueClear,
    batchListId,
    batchTagIds,
    closeContext,
    openContext,
    setContextPriority,
    moveContextTask,
    toggleContextTag,
    startContextFocus,
    copyContextTaskLink,
    openHabitPane,
    closeHabitPane,
    deleteTask,
    cancelDeleteTasks,
    confirmDeleteTasks,
    resetBatchFields,
    clearBatchSelection,
    toggleSelected,
    handleTaskContentClick,
    handleTaskCheckClick,
    habitDone,
    habitStateToday,
    habitSettled,
    habitMissed,
    habitStateLabel,
    todayCheckinOf,
    openHabitLog,
    toggleHabitToday,
    openHabitContext,
    closeHabitContext,
    toggleHabitFromContext,
    skipHabitFromContext,
    markHabitMissedFromContext,
    openHabitLogForContext,
    saveHabitLog,
    deleteHabitFromContext,
    applyBatch,
    batchComplete,
    batchDelete,
    batchPin,
    batchDuplicate,
    openBatchStickyNote,
    copyBatchTaskText,
    startTaskDrag,
    setTaskDragTarget,
    setTaskGroupDragTarget,
    manualTaskSortIndex,
    dropTaskIntoGroup,
    dropTask,
    dropRowTask,
    endTaskDrag
  }
}
