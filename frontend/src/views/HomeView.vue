<template>
  <main class="home-canvas">
    <header class="home-head">
      <div class="home-head-copy">
        <p class="home-date-eyebrow">{{ dateLabel }}</p>
        <h1 class="editorial-serif">{{ greeting }}，{{ displayName }}</h1>
        <p class="home-sub" :title="headline">{{ headline }}</p>
      </div>
      <div class="home-head-actions">
        <router-link class="home-keycap" to="/agent/chat" aria-label="AI 对话" title="AI 对话">
          <MessagesSquare :size="15" />
          <span class="hk-label-wrap"><span class="hk-label">AI 对话</span></span>
        </router-link>
        <button class="home-keycap" :class="{ 'is-active': editing }" type="button" :aria-pressed="editing" :aria-label="editing ? '完成自定义布局' : '自定义卡片布局'" :title="editing ? '完成' : '自定义卡片布局'" @click="toggleEditing">
          <SlidersHorizontal :size="15" />
          <span class="hk-label-wrap"><span class="hk-label">{{ editing ? '完成' : '自定义布局' }}</span></span>
        </button>
      </div>
    </header>

    <div v-if="editing" class="home-edit-bar">
      <span>拖动卡片调整顺序，点右上角 × 收起不需要的卡片。</span>
      <button type="button" @click="resetLayout">恢复默认布局</button>
    </div>

    <div v-if="editing && hiddenWidgets.length" class="home-hidden-bar">
      <span>已收起：</span>
      <button v-for="widget in hiddenWidgets" :key="widget.key" type="button" @click="restore(widget.key)">＋ {{ titleOf(widget.key) }}</button>
    </div>

    <div class="home-grid" :key="dayKey">
      <div
        v-for="widget in visibleLayout"
        :key="widget.key"
        class="home-cell"
        :class="[`span-${widgetSpan(widget.key)}`, `hw-key-${widget.key}`, { 'is-editing': editing, 'is-dragging': dragKey === widget.key, 'is-drop-target': dropKey === widget.key && dragKey !== widget.key }]"
        :draggable="editing"
        @dragstart="onDragStart(widget.key, $event)"
        @dragend="onDragEnd"
        @dragover.prevent="onDragOver(widget.key)"
        @dragleave="onDragLeave(widget.key)"
        @drop.prevent="onDrop(widget.key)"
      >
        <button v-if="editing" class="home-cell-hide" type="button" :aria-label="`收起${titleOf(widget.key)}`" title="收起这张卡片" @click.stop="hide(widget.key)">×</button>
        <component :is="widgetMap[widget.key]" :editing="editing" />
      </div>
    </div>
  </main>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { MessagesSquare, SlidersHorizontal } from 'lucide-vue-next'
import HomeTasksWidget from '../components/home/HomeTasksWidget.vue'
import HomeCalendarWidget from '../components/home/HomeCalendarWidget.vue'
import HomeLedgerWidget from '../components/home/HomeLedgerWidget.vue'
import HomeAssetsWidget from '../components/home/HomeAssetsWidget.vue'
import HomeCashflowWidget from '../components/home/HomeCashflowWidget.vue'
import HomeBudgetWidget from '../components/home/HomeBudgetWidget.vue'
import HomeCategoryWidget from '../components/home/HomeCategoryWidget.vue'
import HomeWorktimeWidget from '../components/home/HomeWorktimeWidget.vue'
import HomeAiWidget from '../components/home/HomeAiWidget.vue'
import HomeQuitSmokingWidget from '../components/home/HomeQuitSmokingWidget.vue'
import HomeCountdownWidget from '../components/home/HomeCountdownWidget.vue'
import HomePaydayWidget from '../components/home/HomePaydayWidget.vue'
import HomeHolidayWidget from '../components/home/HomeHolidayWidget.vue'
import {
  defaultLayout, HOME_WIDGETS, layoutStorageKey, moveWidget, normalizeLayout, readLayout,
  toggleWidget, visibleWidgets, widgetSpan, writeLayout
} from '../components/home/homeLayout.js'
import { dateKeyOf, monthKeyOf, periodSummary, taskBuckets } from '../components/home/homeMetrics.js'
import { scheduledOn, dayState } from '../components/habits/habitUtils.js'
import { useAppStore } from '../stores/app.js'
import { useTasksStore } from '../stores/tasks.js'
import { useLedgerStore } from '../stores/ledger.js'
import { useWorktimeStore } from '../stores/worktime.js'
import { useQuitSmokingStore } from '../stores/quitSmoking.js'
import { useDayClock } from '../utils/dayClock.js'

const widgetMap = {
  tasks: HomeTasksWidget,
  calendar: HomeCalendarWidget,
  ledger: HomeLedgerWidget,
  assets: HomeAssetsWidget,
  cashflow: HomeCashflowWidget,
  budget: HomeBudgetWidget,
  category: HomeCategoryWidget,
  worktime: HomeWorktimeWidget,
  ai: HomeAiWidget,
  quit: HomeQuitSmokingWidget,
  countdown: HomeCountdownWidget,
  payday: HomePaydayWidget,
  holiday: HomeHolidayWidget
}

const store = useAppStore()
const tasksStore = useTasksStore()
const ledgerStore = useLedgerStore()
const worktimeStore = useWorktimeStore()
const quitSmokingStore = useQuitSmokingStore()
// 首页卡片大多在 setup 里取了一次「今天」，跨天必须整块重挂才能拿到新日期；
// 用 dayKey 作为网格 key，零点后一次性重建所有卡片（首页很轻，一次重建代价可接受）。
const { now: clockNow, dayKey } = useDayClock()

const editing = ref(false)
const layout = ref(readLayout(layoutStorageKey(store.accountScope)))
const dragKey = ref('')
const dropKey = ref('')

const visibleLayout = computed(() => visibleWidgets(layout.value))
const hiddenWidgets = computed(() => normalizeLayout(layout.value).filter(item => item.hidden))
const displayName = computed(() => store.authUser?.nickname || store.authUser?.username || '你')

const greeting = computed(() => {
  const hour = clockNow.value.getHours()
  if (hour < 6) return '夜深了'
  if (hour < 11) return '早上好'
  if (hour < 13) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const dateLabel = computed(() => {
  const now = clockNow.value
  const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  return `${now.getFullYear()} 年 ${now.getMonth() + 1} 月 ${now.getDate()} 日 ${weekdays[now.getDay()]}`
})

const headline = computed(() => {
  const now = clockNow.value
  const todayKey = dateKeyOf(now)
  const buckets = taskBuckets(tasksStore.tasks, now)
  const habits = tasksStore.habits.filter(habit => !habit.deleted && scheduledOn(habit, todayKey))
  const habitLeft = habits.filter(habit => !['done', 'skip', 'none'].includes(dayState(habit, tasksStore.habitCheckins, todayKey, todayKey))).length
  const monthKey = monthKeyOf(now)
  const spent = periodSummary(ledgerStore.transactions, `${monthKey}-01`, `${monthKey}-31`).expense
  const parts = []
  parts.push(buckets.today.length ? `${buckets.today.length} 个任务到期` : '今天没有到期任务')
  if (buckets.overdue.length) parts.push(`${buckets.overdue.length} 个逾期`)
  if (habits.length) parts.push(`习惯还差 ${habitLeft} 个`)
  if (spent > 0) parts.push(`本月已支出 ¥${Math.round(spent).toLocaleString('zh-CN')}`)
  return parts.join(' · ')
})

function titleOf(key) {
  return HOME_WIDGETS.find(item => item.key === key)?.title || key
}

function persist() {
  writeLayout(layoutStorageKey(store.accountScope), layout.value)
}

function toggleEditing() {
  editing.value = !editing.value
  dragKey.value = ''
  dropKey.value = ''
}

function hide(key) {
  layout.value = toggleWidget(layout.value, key)
  persist()
}

function restore(key) {
  layout.value = toggleWidget(layout.value, key)
  persist()
}

function resetLayout() {
  layout.value = defaultLayout()
  persist()
}

function onDragStart(key, event) {
  if (!editing.value) return
  dragKey.value = key
  event.dataTransfer?.setData('text/plain', key)
  if (event.dataTransfer) event.dataTransfer.effectAllowed = 'move'
}

function onDragOver(key) {
  if (!editing.value || !dragKey.value) return
  dropKey.value = key
}

function onDragLeave(key) {
  if (dropKey.value === key) dropKey.value = ''
}

function onDragEnd() {
  dragKey.value = ''
  dropKey.value = ''
}

function onDrop(key) {
  if (!editing.value) return
  const from = dragKey.value
  dragKey.value = ''
  dropKey.value = ''
  if (!from || from === key) return
  layout.value = moveWidget(layout.value, from, key)
  persist()
}

onMounted(async () => {
  if (!ledgerStore.ready) {
    try { await ledgerStore.init({ waitForRemote: true }) } catch { /* 账本加载失败时组件按空数据处理 */ }
  }
  if (!tasksStore.ready) {
    try { await tasksStore.init({ waitForRemote: true }) } catch { /* 同上 */ }
  }
  if (!Object.keys(worktimeStore.records).length) {
    try { await worktimeStore.fetch() } catch { /* 工时接口失败时显示 0 */ }
  }
  // 戒烟卡片要展示今日支数与补录状态，首次进首页时按需拉一次
  const showQuit = visibleLayout.value.some(widget => widget.key === 'quit')
  if (showQuit && !quitSmokingStore.loaded) {
    try { await quitSmokingStore.fetchAll() } catch { /* 接口失败时卡片显示未配置态 */ }
  }
})
</script>

<style scoped>
.home-canvas { height: 100%; overflow-y: auto; padding: 26px clamp(16px, 2.25vw, 32px) 48px; background: transparent; }
.home-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 18px; margin-bottom: 22px; }
.home-head-copy { min-width: 0; }
.home-date-eyebrow { margin: 0 0 4px; color: var(--accent-ink, var(--accent)); font-size: 12.5px; font-weight: 650; letter-spacing: .04em; }
.home-head h1 { margin: 0; font-size: clamp(26px, 2.6vw, 34px); font-weight: 700; letter-spacing: -.02em; line-height: 1.15; }
.home-sub { margin: 6px 0 0; color: var(--muted); font-size: 12.5px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 68ch; }
.home-head-actions { display: flex; align-items: center; gap: 8px; flex-shrink: 0; }
.home-keycap {
  display: inline-flex;
  height: 36px;
  align-items: center;
  padding: 0 11px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: linear-gradient(180deg, var(--btn-surface-top) 0%, var(--btn-surface-bot) 100%);
  color: var(--ink2);
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .85), 0 2px 0 var(--btn-lip), 0 4px 10px -3px rgba(0, 0, 0, .08);
  transition: transform 140ms var(--ease-tactile, ease), box-shadow 140ms var(--ease-tactile, ease), padding 240ms var(--ease-tactile, ease), color 160ms ease;
}
:global(html.dark) .home-keycap {
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .12), 0 2px 0 var(--btn-lip), 0 5px 12px -3px rgba(0, 0, 0, .45);
}
.home-keycap:hover, .home-keycap:focus-visible {
  color: var(--ink);
  padding: 0 14px 0 12px;
  transform: translateY(-1px);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .95), 0 3px 0 var(--btn-lip), 0 8px 16px -4px rgba(0, 0, 0, .12);
}
.home-keycap:active { transform: translateY(2px); box-shadow: inset 0 1px 2px rgba(0, 0, 0, .14), 0 0 0 var(--btn-lip); }
.home-keycap.is-active, .home-keycap[aria-pressed="true"] {
  border-color: transparent;
  background: linear-gradient(180deg, var(--accent-top) 0%, var(--accent-bot) 100%);
  color: var(--on-accent);
  padding: 0 14px 0 12px;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .32), 0 2.5px 0 var(--accent-lip), 0 8px 16px -4px color-mix(in srgb, var(--accent) 44%, transparent);
}
.hk-label-wrap {
  display: grid;
  grid-template-columns: 0fr;
  opacity: 0;
  margin-left: 0;
  transition: grid-template-columns 240ms var(--ease-tactile, ease), opacity 180ms ease, margin-left 220ms var(--ease-tactile, ease);
}
.hk-label { overflow: hidden; white-space: nowrap; }
.home-keycap:hover .hk-label-wrap,
.home-keycap:focus-visible .hk-label-wrap,
.home-keycap.is-active .hk-label-wrap { grid-template-columns: 1fr; opacity: 1; margin-left: 7px; }
.home-edit-bar {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  margin-bottom: 14px; padding: 10px 14px; border: 1px dashed color-mix(in srgb, var(--accent) 42%, var(--line));
  border-radius: 13px; background: color-mix(in srgb, var(--accent-soft) 55%, var(--card)); color: var(--ink2); font-size: 12.5px;
}
.home-edit-bar button { padding: 0; border: 0; background: transparent; color: var(--accent-ink, var(--accent)); font-size: 12.5px; font-weight: 650; }
.home-hidden-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 7px; margin-bottom: 14px; color: var(--muted); font-size: 12px; }
.home-hidden-bar button { padding: 5px 11px; border: 1px dashed var(--line2); border-radius: 999px; background: var(--card); color: var(--ink2); font-size: 12px; }
.home-hidden-bar button:hover { border-color: var(--accent); color: var(--accent); }
.home-grid { display: grid; grid-template-columns: repeat(12, minmax(0, 1fr)); gap: 18px; align-items: stretch; }
.home-cell { position: relative; min-width: 0; min-height: 330px; }
/*
 * 高度只给「下限」，不再写死：网格行默认 stretch，同一行里最高的那张卡决定行高，
 * 其余卡片被拉伸对齐，换宽度或用户拖乱顺序都不会出现半行错位。
 */
.home-cell.hw-key-tasks, .home-cell.hw-key-calendar, .home-cell.hw-key-ledger { min-height: 468px; }
.home-cell.span-3 { grid-column: span 3; }
.home-cell.span-4 { grid-column: span 4; }
.home-cell.span-5 { grid-column: span 5; }
.home-cell.span-6 { grid-column: span 6; }
.home-cell.span-8 { grid-column: span 8; }
.home-cell.is-editing { cursor: grab; }
.home-cell.is-editing:active { cursor: grabbing; }
.home-cell.is-dragging { opacity: .45; }
.home-cell.is-drop-target :deep(.hw) { border-color: var(--accent); box-shadow: 0 0 0 2px color-mix(in srgb, var(--accent) 26%, transparent); }
.home-cell-hide {
  position: absolute; z-index: 3; top: -7px; right: -7px;
  display: grid; width: 24px; height: 24px; place-items: center; padding: 0;
  border: 1px solid var(--line2); border-radius: 50%; background: var(--card); color: var(--muted);
  font-size: 14px; line-height: 1; box-shadow: 0 2px 6px rgba(0, 0, 0, .12);
}
.home-cell-hide:hover { border-color: var(--down); color: var(--down); }
@media (hover: none), (max-width: 900px) {
  .hk-label-wrap { grid-template-columns: 1fr; opacity: 1; margin-left: 6px; }
}
@media (max-width: 1439px) {
  /* 6 栏网格：4/3 栏卡各占半行，6 栏卡独占一行，正好两两成对 */
  .home-grid { grid-template-columns: repeat(6, minmax(0, 1fr)); }
  .home-cell.span-8, .home-cell.span-6, .home-cell.span-5 { grid-column: span 6; }
  .home-cell.span-4, .home-cell.span-3 { grid-column: span 3; }
  .home-cell.hw-key-ledger { grid-column: span 6; min-height: 330px; }
  .home-cell.hw-key-cashflow { grid-column: span 3; }
  .home-cell.hw-key-tasks, .home-cell.hw-key-calendar { min-height: 440px; }
}
@media (max-width: 900px) {
  .home-canvas { padding: 18px 14px 36px; }
  .home-cell { min-height: 0; }
  .home-cell.hw-key-tasks, .home-cell.hw-key-calendar, .home-cell.hw-key-ledger { min-height: 0; }
  .home-head { align-items: flex-start; flex-direction: column; gap: 12px; }
  .home-sub { white-space: normal; }
  .home-grid { grid-template-columns: minmax(0, 1fr); gap: 14px; }
  .home-cell.span-8, .home-cell.span-6, .home-cell.span-5, .home-cell.span-4, .home-cell.span-3 { grid-column: span 1; }
  .home-edit-bar { flex-direction: column; align-items: flex-start; gap: 6px; }
}
@media (prefers-reduced-motion: reduce) {
  .home-keycap, .hk-label-wrap { transition: none !important; transform: none !important; }
}
</style>
