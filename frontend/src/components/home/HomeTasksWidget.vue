<template>
  <HomeWidgetFrame title="今日手账" tone="accent" :count="today.length + overdue.length" more-label="全部任务" more-to="/tasks/today" :editing="editing">
    <form class="tk-add" @submit.prevent="addTask">
      <input v-model="draft" type="text" maxlength="200" placeholder="加一条今天的安排，回车保存…" aria-label="快速添加今天的任务" />
      <button class="hw-btn primary" type="submit" :disabled="!draft.trim() || adding">{{ adding ? '…' : '添加' }}</button>
    </form>
    <p v-if="addError" class="tk-error">{{ addError }}</p>

    <div class="tk-scroll" @mouseleave="hoveredDetail = ''" @focusout="onFocusOut">
      <ul v-if="displayTasks.length" class="tk-list">
        <template v-for="entry in displayTasks" :key="entry.task.publicId">
          <li
            class="tk-row"
            :class="{ 'is-editing-row': editingId === entry.task.publicId }"
            @mouseenter="hoveredDetail = entry.detail"
            @focusin="hoveredDetail = entry.detail"
            @click="hoveredDetail = entry.detail"
          >
            <button
              class="tk-check"
              type="button"
              :aria-label="`完成 ${entry.task.title}`"
              @click.stop="complete(entry.task)"
            >
              <Check :size="11" />
            </button>
            <button
              class="tk-title is-editable"
              type="button"
              :title="`编辑「${entry.task.title}」`"
              @click.stop="toggleEdit(entry.task)"
            >
              {{ entry.task.title }}
            </button>
            <div class="tk-right">
              <span
                class="tk-default-mark tk-dot"
                :class="entry.dotClass"
                :title="entry.detail"
                aria-hidden="true"
              />
              <div class="tk-hover-actions">
                <button
                  class="tk-micro-btn"
                  type="button"
                  :aria-label="`编辑 ${entry.task.title}`"
                  :aria-expanded="editingId === entry.task.publicId"
                  @click.stop="toggleEdit(entry.task)"
                >
                  {{ editingId === entry.task.publicId ? '收起' : '编辑' }}
                </button>
              </div>
            </div>
          </li>
          <li v-if="editingId === entry.task.publicId" class="tk-editor">
            <HomeTaskEditor :task="entry.task" @close="editingId = ''" />
          </li>
        </template>
      </ul>
      <p v-else class="tk-empty">今天没有到期任务，享受清静片刻</p>
    </div>

    <div v-if="habits.length" class="tk-habits" @mouseleave="hoveredDetail = ''" @focusout="onFocusOut">
      <button
        v-for="habit in habits"
        :key="habit.publicId"
        class="tk-habit-pill"
        :class="`is-${stateOf(habit)}`"
        type="button"
        :aria-label="`${habit.name} ${stateOf(habit) === 'done' ? '取消打卡' : '打卡'}（右键更多操作）`"
        @mouseenter="hoveredDetail = `习惯 · ${habit.name} · 连续 ${streakOf(habit)} 天 · 右键或长按更多`"
        @focusin="hoveredDetail = `习惯 · ${habit.name} · 连续 ${streakOf(habit)} 天 · 右键或长按更多`"
        @pointerdown="startHabitLongPress(habit, $event)"
        @pointerup="cancelHabitLongPress"
        @pointercancel="cancelHabitLongPress"
        @pointermove="cancelHabitLongPress"
        @click="onHabitPillClick(habit)"
        @contextmenu.prevent="openHabitContext(habit, $event)"
      >
        <span class="tk-h-icon">
          <Check v-if="stateOf(habit) === 'done'" :size="11" />
          <X v-else-if="stateOf(habit) === 'missed'" :size="11" />
          <Minus v-else-if="stateOf(habit) === 'skip'" :size="11" />
          <span v-else>{{ habitIcon(habit) }}</span>
        </span>
        <span class="tk-h-wrap"><span class="tk-h-text">{{ habit.name }} · {{ streakOf(habit) }}天</span></span>
      </button>
      <span class="tk-h-ratio num">{{ habitDone }}/{{ habits.length }}</span>
    </div>

    <HabitContextMenu
      :open="habitContext.open"
      :habit="habitContext.habit"
      :done="habitContext.habit ? stateOf(habitContext.habit) === 'done' : false"
      :x="habitContext.x"
      :y="habitContext.y"
      @close="closeHabitContext"
      @open-detail="openHabitDetail"
      @toggle-done="toggleHabit"
      @skip="skipHabit"
      @mark-missed="markHabitMissed"
      @open-log="openHabitLog"
      @delete="deleteHabit"
    />

    <HabitLogDialog
      :open="Boolean(habitLogTarget)"
      :habit="habitLogTarget?.habit || null"
      :date="habitLogTarget?.date || ''"
      :mood="habitLogTarget?.checkin?.mood || ''"
      :note="habitLogTarget?.checkin?.note || ''"
      :status="habitLogTarget?.checkin?.status || ''"
      @close="habitLogTarget = null"
      @save="saveHabitLog"
    />

    <template #well>
      <span class="tk-well-text">{{ hoveredDetail || defaultWellText }}</span>
    </template>
  </HomeWidgetFrame>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Check, Minus, X } from 'lucide-vue-next'
import HomeWidgetFrame from './HomeWidgetFrame.vue'
import HomeTaskEditor from './HomeTaskEditor.vue'
import HabitContextMenu from '../habits/HabitContextMenu.vue'
import HabitLogDialog from '../habits/HabitLogDialog.vue'
import { useTasksStore } from '../../stores/tasks.js'
import { message } from '../../services/message.js'
import { dateKeyOf, overdueDays, taskBuckets } from './homeMetrics.js'
import { homeQuickAddTaskPayload } from './homeWidgetEdits.js'
import { currentStreak, dayState, scheduledOn } from '../habits/habitUtils.js'

defineProps({ editing: Boolean })

const tasksStore = useTasksStore()
const router = useRouter()
const draft = ref('')
const adding = ref(false)
const addError = ref('')
const editingId = ref('')
const hoveredDetail = ref('')
const todayKey = dateKeyOf(new Date())
const habitContext = reactive({ open: false, habit: null, x: 0, y: 0 })
const habitLogTarget = ref(null)

const buckets = computed(() => taskBuckets(tasksStore.tasks, new Date()))
const today = computed(() => buckets.value.today)
const overdue = computed(() => buckets.value.overdue)

const habits = computed(() => tasksStore.habits.filter(habit => !habit.deleted && scheduledOn(habit, todayKey)))
const habitDone = computed(() => habits.value.filter(habit => stateOf(habit) === 'done').length)

const displayTasks = computed(() => {
  const overdueRows = overdue.value.slice(0, 2).map(task => ({
    task,
    dotClass: 'is-overdue',
    detail: `逾期 ${overdueDays(task)} 天${task.priority && task.priority !== 'NONE' ? ` · ${priorityLabel(task.priority)}` : ''}`
  }))
  const todayRows = today.value.slice(0, 4).map(task => ({
    task,
    dotClass: task.priority && task.priority !== 'NONE' ? `is-${task.priority.toLowerCase()}` : 'is-normal',
    detail: `今日到期${task.priority && task.priority !== 'NONE' ? ` · ${priorityLabel(task.priority)}` : ' · 点击标题编辑'}`
  }))
  return [...overdueRows, ...todayRows]
})

const defaultWellText = computed(() => {
  const parts = [`${today.value.length} 个今日`]
  if (overdue.value.length) parts.push(`${overdue.value.length} 个逾期`)
  if (habits.value.length) parts.push(`习惯 ${habitDone.value}/${habits.value.length}`)
  return `${parts.join(' · ')} · 悬停查看详情`
})

function stateOf(habit) {
  return dayState(habit, tasksStore.habitCheckins, todayKey, todayKey)
}
function streakOf(habit) {
  return currentStreak(habit, tasksStore.habitCheckins, todayKey)
}
function habitIcon(habit) {
  const raw = String(habit.icon || '').trim()
  if (raw && !/^[a-z0-9_-]+$/i.test(raw)) return raw
  return String(habit.name || '习').slice(0, 1)
}
function priorityLabel(priority) {
  return { HIGH: '高优先级', MEDIUM: '中优先级', LOW: '低优先级' }[priority] || priority
}

/** 只允许同时展开一条，避免卡片里堆满日期面板 */
function toggleEdit(task) {
  editingId.value = editingId.value === task.publicId ? '' : task.publicId
  const match = displayTasks.value.find(item => item.task.publicId === task.publicId)
  if (match) hoveredDetail.value = match.detail
}

function onFocusOut(event) {
  if (!event.currentTarget?.contains(event.relatedTarget)) hoveredDetail.value = ''
}

// 任务完成后会从「今天」列表消失，编辑器随之收起，避免浮在别的任务下面
watch(() => [today.value.map(item => item.publicId).join(','), overdue.value.map(item => item.publicId).join(',')], () => {
  if (!editingId.value) return
  if (![...today.value, ...overdue.value].some(item => item.publicId === editingId.value)) editingId.value = ''
})

async function complete(task) {
  try {
    await tasksStore.complete(task)
  } catch (error) {
    message.error(error?.response?.data?.detail || error?.message || '完成任务失败')
  }
}

function todayCheckinOf(habit) {
  return (tasksStore.habitCheckins || [])
    .filter(row => row.habitId === habit?.publicId && String(row.date).slice(0, 10) === todayKey)
    .pop() || null
}

function openHabitContext(habit, event) {
  if (!habit || !event) return
  habitContext.habit = habit
  habitContext.x = event.clientX
  habitContext.y = event.clientY
  habitContext.open = true
}

function closeHabitContext() {
  habitContext.open = false
}

let habitLongPressTimer = null
let habitLongPressTriggered = false

function startHabitLongPress(habit, event) {
  if (event?.pointerType === 'mouse') return
  cancelHabitLongPress()
  habitLongPressTriggered = false
  const point = { clientX: event?.clientX ?? 160, clientY: event?.clientY ?? 240 }
  habitLongPressTimer = window.setTimeout(() => {
    habitLongPressTriggered = true
    openHabitContext(habit, point)
  }, 480)
}

function cancelHabitLongPress() {
  if (habitLongPressTimer) {
    window.clearTimeout(habitLongPressTimer)
    habitLongPressTimer = null
  }
}

function onHabitPillClick(habit) {
  if (habitLongPressTriggered) {
    habitLongPressTriggered = false
    return
  }
  void toggleHabit(habit)
}

function openHabitDetail(habit) {
  router.push({ path: '/tasks/habits', query: habit?.publicId ? { habit: habit.publicId } : undefined })
}

async function toggleHabit(habit) {
  const done = stateOf(habit) === 'done'
  const isQuantity = habit.targetType === 'QUANTITY'
  try {
    await tasksStore.checkinHabit(habit, {
      date: todayKey,
      status: done ? 'CLEAR' : 'DONE',
      count: done ? 0 : 1,
      amount: done ? 0 : (isQuantity ? Math.max(1, Number(habit.dailyTimes) || 1) : 0)
    })
  } catch (error) {
    message.error(error?.response?.data?.detail || error?.message || '打卡失败')
  }
}

async function skipHabit(habit) {
  try {
    await tasksStore.checkinHabit(habit, { date: todayKey, status: 'SKIP', count: 0, amount: 0 })
  } catch (error) {
    message.error(error?.response?.data?.detail || error?.message || '跳过失败')
  }
}

async function markHabitMissed(habit) {
  try {
    await tasksStore.checkinHabit(habit, {
      date: todayKey,
      status: 'MISS',
      count: 0,
      amount: 0,
      mood: '',
      note: '',
      skipReason: ''
    })
  } catch (error) {
    message.error(error?.response?.data?.detail || error?.message || '标记未完成失败')
  }
}

async function openHabitLog(habit) {
  if (!habit) return
  try {
    let current = todayCheckinOf(habit)
    if (!current || current.status === 'CLEAR') {
      await tasksStore.checkinHabit(habit, {
        date: todayKey,
        status: 'DONE',
        count: 1,
        amount: habit.targetType === 'QUANTITY' ? Math.max(1, Number(habit.dailyTimes) || 1) : 0
      })
      current = todayCheckinOf(habit)
    }
    habitLogTarget.value = { habit, date: todayKey, checkin: current || null }
  } catch (error) {
    message.error(error?.response?.data?.detail || error?.message || '打开日志失败')
  }
}

async function saveHabitLog({ mood, note }) {
  const target = habitLogTarget.value
  habitLogTarget.value = null
  if (!target) return
  const current = todayCheckinOf(target.habit) || target.checkin
  if (!current) return
  try {
    await tasksStore.saveEfficiency('habit-checkin', { ...current, mood, note })
    await tasksStore.syncNow().catch(() => {})
    message.success('打卡日志已保存')
  } catch (error) {
    message.error(error?.response?.data?.detail || error?.message || '日志保存失败')
  }
}

async function deleteHabit(habit) {
  if (!habit) return
  if (!window.confirm(`删除习惯「${habit.name}」？打卡记录会一起消失。`)) return
  try {
    await tasksStore.deleteHabit(habit)
    message.success('习惯已删除')
  } catch (error) {
    message.error(error?.response?.data?.detail || error?.message || '删除习惯失败')
  }
}

async function addTask() {
  const payload = homeQuickAddTaskPayload({
    title: draft.value,
    listId: tasksStore.inbox?.publicId || '',
    todayKey: dateKeyOf(new Date())
  })
  if (!payload || adding.value) return
  adding.value = true
  addError.value = ''
  try {
    await tasksStore.create(payload)
    draft.value = ''
    message.success('任务已添加')
  } catch (error) {
    addError.value = error?.response?.data?.detail || error?.message || '添加失败'
  } finally {
    adding.value = false
  }
}
</script>

<style scoped>
.tk-add { display: flex; gap: 7px; margin-bottom: 10px; }
.tk-add input {
  min-width: 0;
  height: 36px;
  flex: 1;
  padding: 0 12px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: var(--well-bg);
  box-shadow: var(--well-shadow);
  color: var(--ink);
  font-size: 13px;
  transition: background 150ms ease, border-color 150ms ease, box-shadow 150ms ease;
}
.tk-add input::placeholder { color: var(--muted); }
.tk-add input:focus {
  background: var(--card);
  border-color: var(--accent);
  outline: 0;
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--accent) 16%, transparent);
}
.tk-add .hw-btn { height: 36px; padding: 0 14px; }
.tk-error { margin: -4px 0 8px; color: var(--down); font-size: 12px; }

.tk-scroll { flex: 1; min-height: 0; overflow-y: auto; scrollbar-width: thin; }
.tk-list { display: flex; flex-direction: column; gap: 4px; margin: 0; padding: 2px 0; list-style: none; }

/* 严格锁定 44px 行高，零垂直抽动 */
.tk-row {
  position: relative;
  display: flex;
  height: 44px;
  min-height: 44px;
  max-height: 44px;
  align-items: center;
  gap: 10px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: 13px;
  transition: background 160ms ease, border-color 160ms ease, box-shadow 180ms var(--ease-tactile, ease), transform 160ms var(--ease-tactile, ease);
}
.tk-row:hover {
  border-color: var(--line);
  background: linear-gradient(180deg, var(--btn-surface-top) 0%, var(--btn-surface-bot) 100%);
  transform: translateY(-1px);
  box-shadow: 0 2px 0 color-mix(in srgb, var(--btn-lip) 60%, transparent), 0 6px 14px -4px rgba(0, 0, 0, .08), inset 0 1px 0 rgba(255, 255, 255, .75);
}
:global(html.dark) .tk-row:hover {
  box-shadow: 0 2px 0 rgba(0, 0, 0, .45), 0 8px 16px -4px rgba(0, 0, 0, .42), inset 0 1px 0 rgba(255, 255, 255, .10);
}

/* 3D 内凹圆坑复选框 -> 悬停/完成时立体亮起 */
.tk-check {
  display: grid;
  flex: 0 0 20px;
  width: 20px;
  height: 20px;
  min-width: 0;
  min-height: 0;
  place-items: center;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 50%;
  background: var(--well-bg);
  color: transparent;
  box-shadow: inset 0 1.5px 3px rgba(0, 0, 0, .14), 0 1px 0 rgba(255, 255, 255, .65);
  transition: all 180ms var(--ease-tactile, ease);
}
.tk-check:hover {
  border-color: var(--accent-bot);
  background: linear-gradient(180deg, var(--accent-top) 0%, var(--accent-bot) 100%);
  color: var(--on-accent);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .36), 0 2px 6px color-mix(in srgb, var(--accent) 40%, transparent);
}

.tk-title {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--ink);
  font: inherit;
  font-size: 13.8px;
  font-weight: 530;
  text-align: left;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tk-right {
  position: relative;
  display: flex;
  min-width: 56px;
  height: 28px;
  align-items: center;
  justify-content: flex-end;
}
.tk-default-mark { transition: opacity 150ms ease, transform 180ms var(--ease-tactile, ease); }
.tk-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--cat-2-fg);
  box-shadow: inset 0 1px 1px rgba(255, 255, 255, .5), 0 1px 3px rgba(0, 0, 0, .16);
}
.tk-dot.is-overdue, .tk-dot.is-high { background: var(--down); }
.tk-dot.is-medium { background: var(--cat-5-fg); }
.tk-dot.is-low { background: var(--cat-3-fg); }

.tk-hover-actions {
  position: absolute;
  top: 0;
  bottom: 0;
  right: 0;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  opacity: 0;
  pointer-events: none;
  transform: translateX(8px);
  transition: opacity 170ms ease, transform 200ms var(--ease-tactile, ease);
}
.tk-row:hover .tk-default-mark,
.tk-row:focus-within .tk-default-mark,
.tk-row.is-editing-row .tk-default-mark { opacity: 0; transform: translateX(-6px); }
.tk-row:hover .tk-hover-actions,
.tk-row:focus-within .tk-hover-actions,
.tk-row.is-editing-row .tk-hover-actions {
  opacity: 1;
  pointer-events: auto;
  transform: translateX(0);
}

.tk-micro-btn {
  padding: 3px 9px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: linear-gradient(180deg, var(--btn-surface-top) 0%, var(--btn-surface-bot) 100%);
  color: var(--ink);
  font-size: 11.5px;
  font-weight: 600;
  box-shadow: 0 1.5px 0 var(--btn-lip), inset 0 1px 0 rgba(255, 255, 255, .7);
  transition: transform 100ms ease, box-shadow 100ms ease;
}
.tk-micro-btn:active { transform: translateY(1.5px); box-shadow: none; }

.tk-editor { display: block; padding: 4px 0; }
.tk-empty { margin: 18px 0; color: var(--muted); font-size: 12.5px; text-align: center; }

/* 底部 3D 习惯胶囊：平时紧凑，悬停横向展开名称与连续天数 */
.tk-habits { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-top: 10px; }
.tk-habits::-webkit-scrollbar { display: none; }
.tk-habit-pill {
  display: inline-flex;
  height: 29px;
  flex-shrink: 0;
  align-items: center;
  padding: 0 10px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: linear-gradient(180deg, var(--btn-surface-top) 0%, var(--btn-surface-bot) 100%);
  color: var(--ink2);
  font-size: 12px;
  font-weight: 600;
  box-shadow: 0 1.5px 0 var(--btn-lip), inset 0 1px 0 rgba(255, 255, 255, .65);
  transition: transform 120ms ease, box-shadow 120ms ease, background 180ms ease;
}
.tk-habit-pill:active { transform: translateY(1.5px); box-shadow: none; }
.tk-habit-pill.is-done {
  border-color: color-mix(in srgb, var(--tactile-income, var(--up)) 24%, transparent);
  background: var(--income-soft);
  color: var(--tactile-income, var(--up));
}
.tk-habit-pill.is-missed {
  border-color: color-mix(in srgb, var(--down, #b94a39) 28%, transparent);
  background: color-mix(in srgb, var(--down, #b94a39) 10%, var(--card));
  color: var(--down, #b94a39);
}
.tk-habit-pill.is-skip {
  border-color: var(--line);
  background: var(--well-bg);
  color: var(--muted);
}
.tk-h-icon { display: inline-grid; place-items: center; font-size: 12px; }
.tk-h-wrap {
  display: grid;
  grid-template-columns: 0fr;
  opacity: 0;
  margin-left: 0;
  transition: grid-template-columns 240ms var(--ease-tactile, ease), opacity 180ms ease, margin-left 220ms ease;
}
.tk-h-text { overflow: hidden; white-space: nowrap; }
.tk-habit-pill:hover .tk-h-wrap,
.tk-habit-pill:focus-visible .tk-h-wrap { grid-template-columns: 1fr; opacity: 1; margin-left: 5px; }
.tk-h-ratio { margin-left: auto; flex-shrink: 0; color: var(--muted); font-size: 11.5px; }

.tk-well-text { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

@media (hover: none), (max-width: 767px) {
  .tk-default-mark { display: none; }
  .tk-hover-actions { position: static; opacity: 1; pointer-events: auto; transform: none; }
}
@media (prefers-reduced-motion: reduce) {
  .tk-row, .tk-hover-actions, .tk-h-wrap, .tk-check { transition: none !important; transform: none !important; }
}
</style>
