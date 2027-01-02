<template>
  <section ref="shellEl" class="cal-shell" :class="{ 'is-collapsed': collapsed, 'is-task-route': isTaskRoute }" @click="closeMenus">
    <CalendarSidebar
      :week-start="weekStart"
      v-if="!collapsed && !mobile"
      :anchor="anchor"
      :today="today"
      :selected="selectedDay"
      :lunar="lunarLabels"
      :holidays="holidayMap"
      :lists="calendarLists"
      :tags="calendarTags"
      :filters="filters"
      :scope="scope"
      @move-month="moveMonth"
      @go-today="goToday"
      @select="jumpToDate"
      @update:scope="applyScope"
    />

    <div class="cal-main">
      <header class="cal-head">
        <div class="cal-head-left">
          <button
            type="button"
            class="cal-icon-btn cal-sidebar-toggle"
            :aria-label="collapsed ? '展开侧边栏' : '收起侧边栏'"
            :title="collapsed ? '展开侧边栏' : '收起侧边栏'"
            @click.stop="toggleSidebar"
          >
            <PanelLeft :size="16" />
          </button>
          <span class="cal-title"><CalendarDays :size="15" aria-hidden="true" />{{ range.title }}</span>
        </div>
        <div class="cal-head-right">
          <button
            v-if="mobile"
            type="button"
            class="cal-icon-btn cal-filter-btn"
            :aria-label="filterButtonLabel"
            :title="filterButtonLabel"
            :aria-expanded="filterOpen"
            @click.stop="openFilterDrawer"
          >
            <SlidersHorizontal :size="17" />
            <b v-if="filterBadge" class="cal-filter-badge" aria-hidden="true">{{ filterBadge }}</b>
          </button>
          <button type="button" class="cal-icon-btn cal-add-btn" aria-label="新增任务" title="新增任务" @click.stop="openQuickAdd()"><Plus :size="17" /></button>
          <div class="cal-menu-wrap cal-view-wrap">
            <button type="button" class="cal-text-btn" :aria-expanded="viewMenu" @click.stop="toggleViewMenu">
              {{ viewLabelText }}<ChevronDown :size="13" aria-hidden="true" />
            </button>
            <div v-if="viewMenu" class="cal-menu" role="menu" @click.stop>
              <button
                v-for="key in VIEW_KEYS"
                :key="key"
                type="button"
                role="menuitemradio"
                :aria-checked="view === key"
                class="cal-menu-row"
                @click="setView(key)"
              >
                <span class="cal-menu-label">{{ VIEW_LABELS[key] }}</span>
                <span class="cal-menu-tail">{{ VIEW_SHORTCUTS[key] }}</span>
              </button>
              <div class="cal-menu-divider"></div>
              <div
                v-for="key in SPAN_KEYS"
                :key="key"
                class="cal-menu-row is-span"
                :class="{ active: view === key }"
                role="menuitemradio"
                :aria-checked="view === key"
                tabindex="0"
                @click="setView(key)"
                @keydown.enter.prevent="setView(key)"
              >
                <span class="cal-menu-label">{{ SPAN_CONFIG[key].label }}</span>
                <span class="cal-span-stepper" @click.stop>
                  <button type="button" :aria-label="`减少${SPAN_CONFIG[key].label}`" :disabled="spans[key] <= SPAN_CONFIG[key].min" @click="changeSpan(key, -1)">−</button>
                  <b>{{ spans[key] }}</b>
                  <button type="button" :aria-label="`增加${SPAN_CONFIG[key].label}`" :disabled="spans[key] >= SPAN_CONFIG[key].max" @click="changeSpan(key, 1)">+</button>
                  <small>{{ SPAN_CONFIG[key].unit }}</small>
                </span>
              </div>
            </div>
          </div>
          <div class="cal-nav">
            <button type="button" aria-label="上一段" title="上一段" @click.stop="navigate('prev')"><ChevronLeft :size="15" /></button>
            <button type="button" class="cal-nav-today" @click.stop="navigate('today')">今天</button>
            <button type="button" aria-label="下一段" title="下一段" @click.stop="navigate('next')"><ChevronRight :size="15" /></button>
          </div>
          <div class="cal-menu-wrap cal-more-wrap">
            <button type="button" class="cal-icon-btn" aria-label="更多" title="更多" :aria-expanded="moreOpen" @click.stop="moreOpen = !moreOpen"><MoreHorizontal :size="17" /></button>
            <div v-if="moreOpen" class="cal-menu is-more" role="menu" @click.stop>
              <button type="button" role="menuitem" class="cal-menu-row" @click="openSettings"><Settings2 :size="15" /><span class="cal-menu-label">显示设置</span></button>
              <button type="button" role="menuitem" class="cal-menu-row" @click="openPlanPanel"><ListTodo :size="15" /><span class="cal-menu-label">安排任务</span></button>
              <div class="cal-menu-row is-print" role="menuitem" tabindex="0" @click.stop="printMenuOpen = !printMenuOpen" @keydown.enter.prevent="printMenuOpen = !printMenuOpen">
                <Printer :size="15" /><span class="cal-menu-label">打印</span>
                <ChevronDown :size="12" :style="{ transform: printMenuOpen ? 'rotate(180deg)' : 'none' }" />
              </div>
              <div v-if="printMenuOpen" class="cal-menu-sub">
                <button type="button" class="cal-menu-row" @click="printCalendar('compact')">缩略打印</button>
                <button type="button" class="cal-menu-row" @click="printCalendar('detail')">打印详细</button>
              </div>
            </div>
          </div>
        </div>
      </header>

      <p v-if="error" class="cal-error">{{ error }}</p>
      <div v-if="loading" class="cal-loading" role="status" aria-label="正在加载日历数据"></div>

      <div
        ref="bodyEl"
        class="cal-body"
        :class="{ 'is-snap': view === 'multiWeek' }"
        @pointerdown="onSwipeStart"
        @pointerup="onSwipeEnd"
        @pointercancel="resetSwipe"
        @lostpointercapture="resetSwipe"
        @pointerleave="resetSwipe"
      >
        <CalendarMonthView
          v-if="view === 'month' || view === 'multiWeek'"
          :weeks="range.weeks"
          :by-day="calendarData.byDay"
          :cell-height="cellHeight"
          :today-key="todayKey"
          :selected-key="selectedKey"
          :month-index="view === 'month' ? anchor.getMonth() : -1"
          :mute-outside-month="view === 'month'"
          :lunar="calendarSettings.showLunar ? lunarLabels : {}"
          :holidays="calendarSettings.showHoliday ? holidayMap : {}"
          :show-week-number="calendarSettings.showWeekNumber"
          :mobile="mobile"
          @select-day="selectDay"
          @open-event="openEvent"
          @select-range="createSpan"
          @drop-task="dropTask"
        />

        <CalendarYearView
          v-else-if="view === 'year'"
          :months="yearMonths(anchor)"
          :completed-counts="completedCounts"
          :today-key="todayKey"
          :selected-key="selectedKey"
          @select-day="selectDay"
          @open-month="openMonthFromYear"
        />

        <CalendarTimeGrid
          v-else-if="isTimeGridView"
          :days="range.days"
          :by-day="calendarData.byDay"
          :today-key="todayKey"
          :lunar="lunarLabels"
          :holidays="holidayMap"
          :hidden-top="timePrefs.hiddenTop"
          :hidden-bottom="timePrefs.hiddenBottom"
          :all-day-height="timePrefs.allDayHeight"
          :all-day-collapsed="timePrefs.allDayCollapsed"
          @open-event="openEvent"
          @select-day="selectDay"
          @create-at="createAt"
          @create-allday="createAllday"
          @create-range="createRange"
          @move-block="rescheduleBlock"
          @resize-block="rescheduleBlock"
          @update:hidden-top="updateTimePrefs({ hiddenTop: $event })"
          @update:hidden-bottom="updateTimePrefs({ hiddenBottom: $event })"
          @update:all-day-height="updateTimePrefs({ allDayHeight: $event })"
          @update:all-day-collapsed="updateTimePrefs({ allDayCollapsed: $event })"
          @drop-task="dropTask"
        />

        <CalendarAgendaView
          v-else
          :days="range.days"
          :by-day="calendarData.byDay"
          :today-key="todayKey"
          :lunar="lunarLabels"
          :holidays="holidayMap"
          :more-before="agendaExtra.before < AGENDA_HORIZON"
          :more-after="agendaExtra.after < AGENDA_HORIZON"
          @open-event="openEvent"
          @load-more="loadAgendaMore"
        />
      </div>
    </div>

    <CalendarTaskPanel
      v-if="planPanel.open"
      :mobile="mobile"
      :tasks="tasksStore.tasks"
      :lists="calendarLists"
      :tags="calendarTags"
      :group-by="planPanel.groupBy"
      :undated="planPanel.undated"
      :overdue="planPanel.overdue"
      :hide-notes="planPanel.hideNotes"
      :hide-hierarchy="planPanel.hideHierarchy"
      @close="planPanel.open = false"
      @update:group-by="updatePlanPanel({ groupBy: $event })"
      @update:undated="updatePlanPanel({ undated: $event })"
      @update:overdue="updatePlanPanel({ overdue: $event })"
      @update:hide-notes="updatePlanPanel({ hideNotes: $event })"
      @update:hide-hierarchy="updatePlanPanel({ hideHierarchy: $event })"
      @schedule="scheduleFromPanel"
    />

    <CalendarEventCard
      v-if="eventCard.open && cardEvent"
      :mobile="mobile"
      :event="cardEvent"
      :task="cardTask"
      :habit="cardHabit"
      :countdown="cardCountdown"
      :session="cardFocus"
      :lists="calendarLists"
      :tags="calendarTags"
      :tasks="tasksStore.tasks"
      :lunar="lunarLabels"
      :habit-streak="cardStreak"
      :focus-minutes="cardFocusMinutes"
      :style="cardStyle"
      @close="closeEventCard"
      @complete="completeCard"
      @reopen="reopenCard"
      @update="updateCardTask"
      @delete="deleteCard"
      @focus="focusCard"
      @open-detail="openDetail"
      @checkin="checkinCard"
      @undo-checkin="undoCheckinCard"
      @update-focus="updateCardFocus"
      @delete-focus="deleteCardFocus"
    />

    <div v-if="dayPopover.open" class="cal-day-popover" :style="dayPopoverStyle" role="dialog" :aria-label="dayPopoverTitle" @click.stop>
      <header>
        <div>
          <b>{{ dayPopoverTitle }}</b>
          <small v-if="dayPopoverSub">{{ dayPopoverSub }}</small>
        </div>
        <button type="button" aria-label="关闭当日列表" @click="closeDayPopover"><X :size="14" /></button>
      </header>
      <div class="cal-popover-list">
        <button
          v-for="event in dayPopoverEvents"
          :key="`popover-${event.id}`"
          type="button"
          class="cal-row"
          :class="{ 'is-done': event.done, 'is-static': event.kind === 'holiday' }"
          :style="tintStyle(event.color, 14)"
          @click="openEvent(event)"
        >
          <span class="cal-row-dot" :style="{ borderColor: event.color }" :class="{ 'is-done': event.done }"></span>
          <span class="cal-row-title">{{ event.title }}</span>
          <span v-if="event.startLabel" class="cal-row-time">{{ event.startLabel }}</span>
          <span v-else-if="event.openChecklist" class="cal-row-extra">+{{ event.openChecklist }}</span>
        </button>
        <p v-if="!dayPopoverEvents.length" class="cal-popover-empty">当天没有安排</p>
      </div>
      <footer>
        <button type="button" class="cal-popover-day" @click="openDayView">打开日视图</button>
        <button type="button" class="cal-popover-add" @click="addFromPopover"><Plus :size="14" />添加任务</button>
      </footer>
    </div>

    <TaskQuickAdd
      :open="quickAdd.open"
      :mobile="mobile"
      :style="quickStyle"
      :date-label="quickAddDateLabel"
      :due-at="quickAddDueIso"
      :all-day="quickAdd.allDay"
      :title="quickAdd.title"
      :description="quickAdd.description"
      :priority="quickAdd.priority"
      :list-id="quickAdd.listId"
      :tag-ids="quickAdd.tagIds"
      :checklist="quickAdd.checklist"
      :lists="calendarLists"
      :tags="calendarTags"
      :saving="quickAdd.saving"
      :create-tag="quickCreateTag"
      :reminder-minutes="quickAdd.reminderMinutes"
      :rrule="quickAdd.rrule"
      @update:title="quickAdd.title = $event"
      @update:description="quickAdd.description = $event"
      @update:priority="quickAdd.priority = $event"
      @update:list-id="quickAdd.listId = $event"
      @update:tag-ids="quickAdd.tagIds = $event"
      @update:checklist="quickAdd.checklist = $event"
      @update:all-day="quickAdd.allDay = $event"
      @update:reminder-minutes="quickAdd.reminderMinutes = $event"
      @update:rrule="quickAdd.rrule = $event"
      @update:due-at="applyQuickDueAt"
      @save="saveQuickAdd"
      @close="closeQuickAdd"
    />

    <CalendarFilterDrawer
      :open="filterOpen"
      :week-start="weekStart"
      :anchor="anchor"
      :today="today"
      :selected="selectedDay"
      :lunar="lunarLabels"
      :holidays="holidayMap"
      :lists="calendarLists"
      :tags="calendarTags"
      :filters="filters"
      :scope="scope"
      @close="closeFilterDrawer"
      @clear="clearFilters"
      @move-month="moveMonth"
      @go-today="goToday"
      @select="jumpToDate"
      @update:scope="applyScope"
    />

    <CalendarSettingsDialog
      :open="settings.open"
      :lists="calendarLists"
      :habits="tasksStore.habits"
      :countdowns="tasksStore.countdowns"
      :settings="colorSettings"
      :aggregate="aggregateMode"
      :layers="calendarLayers"
      @close="settings.open = false"
      @update:layers="applyLayers"
      @update:settings="applyColorSettings"
      @update-list-color="updateListColor"
      @update-habit-color="updateHabitColor"
      @update-countdown-color="updateCountdownColor"
    />
  </section>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { CalendarDays, ChevronDown, ChevronLeft, ChevronRight, Flag, FolderClosed, ListTodo, MoreHorizontal, PanelLeft, Plus, Printer, Settings2, SlidersHorizontal, X } from 'lucide-vue-next'
import { useSettings } from '../components/settings/useSettings.js'
import CalendarSidebar from './calendar/CalendarSidebar.vue'
import CalendarMonthView from './calendar/CalendarMonthView.vue'
import CalendarTimeGrid from './calendar/CalendarTimeGrid.vue'
import CalendarEventCard from './calendar/CalendarEventCard.vue'
import TaskQuickAdd from '../components/tasks/TaskQuickAdd.vue'
import CalendarYearView from './calendar/CalendarYearView.vue'
import CalendarAgendaView from './calendar/CalendarAgendaView.vue'
import CalendarSettingsDialog from './calendar/CalendarSettingsDialog.vue'
import CalendarTaskPanel from './calendar/CalendarTaskPanel.vue'
import CalendarFilterDrawer from './calendar/CalendarFilterDrawer.vue'
import { message } from '../services/message.js'
import { useExclusivePanels } from '../utils/exclusivePanels.js'
import { useDayClock } from '../utils/dayClock.js'
import { useAppStore } from '../stores/app.js'
import { useTasksStore } from '../stores/tasks.js'
import { useTaskFocusStore } from '../stores/taskFocus.js'
import { apiCreateTaskReminder, apiDeleteFocus, apiGetTaskCalendar, apiListFocusSessions, apiListTaskFilterTasks, apiListTaskFilters, apiUpdateFocusSession } from '../../packages/api-client/src/index.js'
import {
  SPAN_CONFIG, SPAN_KEYS, VIEW_KEYS, VIEW_LABELS, VIEW_SHORTCUTS, WEEKDAY_LABELS,
  addDays, addMonths, clampSpan, formatWeekday, monthWeeks, resolveRange, shiftAnchor, startOfDay, toDateKey, viewLabel as spanViewLabel, yearMonths
} from './calendar/calendarRange.js'
import { buildCalendarEvents } from './calendar/calendarEvents.js'
import { formatLunarLabel } from './calendar/calendarLunar.js'
import { minutesToLabel, snapMinutes } from './calendar/calendarTimeGrid.js'
import { diffDays, fromDateKey } from './calendar/calendarRange.js'
import { formatDuration, spanToInstants } from './calendar/calendarDrag.js'
import { mergedColorSettings, tintStyle } from './calendar/calendarColors.js'
import { countActiveFilters, filterBadgeText, isMobileWidth, reduceFilterDrawer } from './calendar/calendarMobile.js'
import { mobileCellHeight } from './calendar/calendarMonthCompact.js'
import { mergeDevicePreferences, preferenceDevice, resolveDevicePreferences } from './calendar/calendarPreferences.js'

const route = useRoute()
const router = useRouter()
const tasksStore = useTasksStore()
const appStore = useAppStore()

const isTaskRoute = computed(() => route.path.startsWith('/tasks'))
const CAL_ROW_MIN_HEIGHT = 96
// 日程视图按「步进 30 天」向两端增量取数，单侧最多补到半年，避免接口范围过大
const AGENDA_STEP_DAYS = 30
const AGENDA_HORIZON = 180
const today = ref(startOfDay(new Date()))
const todayKey = computed(() => toDateKey(today.value))
// 跨天：只把「今天」标记推到新的一天，用户正在看的月份/日期不动（翻页是用户明确的操作）
const { dayKey: clockDayKey } = useDayClock()
watch(clockDayKey, () => { today.value = startOfDay(new Date()) })
const anchor = ref(startOfDay(new Date()))
const selectedDay = ref(startOfDay(new Date()))
const view = ref('month')
const spans = reactive({ multiDay: SPAN_CONFIG.multiDay.defaultSpan, multiWeek: SPAN_CONFIG.multiWeek.defaultSpan })
const colorSettings = reactive(mergedColorSettings())
const scope = ref({ mode: 'all', listIds: [], tagIds: [], filterId: '' })
const filters = ref([])
const holidayMap = ref({})
const lunarLabels = ref({})
// 每次加载自增，用于丢弃过期响应（连点日期/快速翻月时的竞态）
let loadEpoch = 0
const focusSessions = ref([])
const filterTaskIds = ref(new Set())
const worktimeDays = ref([])
const ledgerDays = ref([])
const aggregateMode = computed(() => route.path === '/calendar')
const isTimeGridView = computed(() => ['day', 'week', 'multiDay'].includes(view.value))
const loading = ref(false)
const error = ref('')
const viewMenu = ref(false)
const moreOpen = ref(false)
const printMenuOpen = ref(false)
const settings = reactive({ open: false })
const filterOpen = ref(false)
const quickAdd = reactive({ open: false, title: '', description: '', priority: 'NONE', listId: '', tagIds: [], checklist: [], saving: false, date: startOfDay(new Date()), allDay: true, startMinutes: null, endMinutes: null, spanEnd: null, reminderMinutes: null, rrule: '' })
const dayPopover = reactive({ open: false, date: startOfDay(new Date()), x: 0, y: 0 })
const eventCard = reactive({ open: false, event: null, x: 0, y: 0 })
const focusStore = useTaskFocusStore()

const TAG_COLORS = ['#4d78db', '#e34d59', '#e69b2d', '#2fa36b', '#8a63d2', '#12a4b5']

/** 快速添加卡片里现场新建标签 */
async function quickCreateTag(name) {
  const color = TAG_COLORS[tasksStore.tags.length % TAG_COLORS.length]
  const created = await tasksStore.createTag({ name, color, icon: null, parentId: null, sortOrder: tasksStore.tags.length })
  const id = created?.publicId || created?.id
  return { publicId: id, name, color }
}

const shellEl = ref(null)
const bodyEl = ref(null)
const widthBucket = value => (value < 768 ? 'phone' : value < 1180 ? 'tablet' : 'wide')
let currentBucket = typeof window !== 'undefined' ? widthBucket(window.innerWidth) : 'wide'
const narrow = ref(currentBucket !== 'wide')
// 手机断点与 CSS 的 @media (max-width:1023px) 严格一致：两行工具栏、筛选抽屉、底部面板都按它切换
const mobile = ref(typeof window !== 'undefined' ? isMobileWidth(window.innerWidth) : false)
const collapsedManual = ref(null)
const cellHeight = ref(120)
const timePrefs = reactive({ hiddenTop: 420, hiddenBottom: 1380, allDayHeight: 120, allDayCollapsed: false })
const agendaExtra = reactive({ before: 0, after: 0 })
const calendarLayers = reactive({ worktime: true, ledger: true, holiday: true, habit: true })
const planPanel = reactive({ open: false, groupBy: 'list', undated: true, overdue: false, hideNotes: false, hideHierarchy: false })
const collapsed = computed(() => collapsedManual.value ?? narrow.value)

// 日历页各类浮层互斥：视图菜单、更多菜单、设置、日期浮层、事件卡、安排任务、筛选抽屉同时只开一个。
// 快速新增不在这组里：它自己在 quickadd 命名空间广播，这里收到外来广播会顺手关掉上面这些，
// 若把它也放进来，它收到 'calendar:quickadd' 会当成外来浮层把自己关掉。
useExclusivePanels('calendar', [
  ['view', () => viewMenu.value, value => (viewMenu.value = value)],
  ['more', () => moreOpen.value, value => (moreOpen.value = value)],
  ['settings', () => settings.open, value => (settings.open = value)],
  ['day', () => dayPopover.open, value => (dayPopover.open = value)],
  ['event', () => eventCard.open, value => (eventCard.open = value)],
  ['plan', () => planPanel.open, value => (planPanel.open = value)],
  ['filters', () => filterOpen.value, value => (filterOpen.value = value)]
])

const calendarLists = computed(() => tasksStore.lists.filter(item => !item.archived))
const calendarTags = computed(() => tasksStore.tags)
const { settings: calendarSettings } = useSettings()
const weekStart = computed(() => (calendarSettings.weekStartDay === 'SUNDAY' ? 0 : 1))
const range = computed(() => resolveRange({
  view: view.value, span: spans[view.value], anchor: anchor.value,
  agendaBefore: view.value === 'agenda' ? agendaExtra.before : 0,
  agendaAfter: view.value === 'agenda' ? agendaExtra.after : 0,
  weekStart: weekStart.value
}))
const viewLabelText = computed(() => spanViewLabel(view.value, spans[view.value]))
const selectedKey = computed(() => toDateKey(selectedDay.value))

const scopeFilter = computed(() => {
  const current = scope.value
  if (current.mode === 'filter') return task => filterTaskIds.value.has(task.publicId)
  if (current.mode !== 'custom') return null
  const listIds = new Set(current.listIds || [])
  const tagIds = new Set(current.tagIds || [])
  if (!listIds.size && !tagIds.size) return null
  return task => (listIds.size ? listIds.has(task.listId) : true)
    && (tagIds.size ? (task.tagIds || []).some(id => tagIds.has(id)) : true)
})

const calendarData = computed(() => buildCalendarEvents({
  days: range.value.days,
  tasks: tasksStore.tasks,
  habits: tasksStore.habits,
  habitCheckins: tasksStore.habitCheckins,
  countdowns: tasksStore.countdowns,
  focusSessions: focusSessions.value,
  holidays: Object.values(holidayMap.value),
  worktime: aggregateMode.value ? worktimeDays.value : [],
  ledger: aggregateMode.value ? ledgerDays.value : [],
  lists: tasksStore.lists,
  tags: tasksStore.tags,
  colorSettings,
  taskFilter: scopeFilter.value
}))

// 快速添加卡片上的日期浮层写回：改日期/时间就重设落点
// 卡片 Teleport 到了 body，定位改成按日历面板算的 fixed 坐标
const quickStyle = computed(() => {
  // 手机：几何由 TaskQuickAdd 的 .is-mobile 接管（贴底全宽 + 内部滚动），这里只给层级
  if (mobile.value) return { zIndex: 1300 }
  const width = Math.min(420, window.innerWidth - 32)
  const rect = shellEl.value?.getBoundingClientRect?.()
  const left = rect ? Math.max(12, Math.min(rect.right - 132 - width, window.innerWidth - width - 12)) : 24
  const top = rect ? Math.max(12, rect.top + 52) : 80
  return { position: 'fixed', left: `${left}px`, top: `${top}px`, width: `${width}px`, zIndex: 1300 }
})

const quickAddDueIso = computed(() => {
  const day = quickAdd.date
  if (quickAdd.spanEnd) return day.toISOString()
  if (quickAdd.allDay || quickAdd.startMinutes == null) return day.toISOString()
  const start = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Math.floor(quickAdd.startMinutes / 60), quickAdd.startMinutes % 60, 0)
  return start.toISOString()
})

function applyQuickDueAt(iso) {
  if (!iso) return
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return
  quickAdd.date = startOfDay(date)
  quickAdd.spanEnd = null
  // 全天模式下只取日期，不要凭空造出 00:00–00:30 的时间段
  if (quickAdd.allDay) {
    quickAdd.startMinutes = null
    quickAdd.endMinutes = null
    return
  }
  quickAdd.startMinutes = date.getHours() * 60 + date.getMinutes()
  quickAdd.endMinutes = quickAdd.startMinutes + 30
}

const quickAddDateLabel = computed(() => {
  const day = quickAdd.date
  const same = toDateKey(day) === todayKey.value
  const base = `${day.getMonth() + 1}月${day.getDate()}日，${same ? '今天' : formatWeekday(day)}`
  if (quickAdd.spanEnd) return `${day.getMonth() + 1}月${day.getDate()}日 – ${quickAdd.spanEnd.getMonth() + 1}月${quickAdd.spanEnd.getDate()}日，全天`
  if (quickAdd.allDay || quickAdd.startMinutes == null) return `${base}，全天`
  const from = minutesToLabel(snapMinutes(quickAdd.startMinutes, 15))
  const to = minutesToLabel(snapMinutes(quickAdd.endMinutes ?? quickAdd.startMinutes + 30, 15))
  return `${base}，${from} – ${to}`
})

const dayPopoverTitle = computed(() => `${dayPopover.date.getMonth() + 1}月${dayPopover.date.getDate()}日 ${formatWeekday(dayPopover.date)}`)
const dayPopoverSub = computed(() => subLabel(dayPopover.date))
const dayPopoverEvents = computed(() => dayEvents(dayPopover.date))
const dayPopoverStyle = computed(() => ({ left: `${dayPopover.x}px`, top: `${dayPopover.y}px` }))

const cardTask = computed(() => {
  const event = eventCard.event
  if (!event || event.kind !== 'task') return null
  const task = tasksStore.tasks.find(item => item.publicId === event.id)
  if (!task) return null
  return { ...task, openChecklistCount: (task.checklist || []).filter(item => !item.completed).length }
})

const cardHabit = computed(() => {
  const event = eventCard.event
  if (!event || event.kind !== 'habit') return null
  return tasksStore.habits.find(item => item.publicId === event.habit?.publicId) || null
})

const cardCountdown = computed(() => {
  const event = eventCard.event
  if (!event || event.kind !== 'countdown') return null
  return tasksStore.countdowns.find(item => item.publicId === event.countdown?.publicId) || null
})

// 年视图热力图：按「当天完成的任务数」着色，仅年视图激活时遍历任务表
const completedCounts = computed(() => {
  const map = new Map()
  if (view.value !== 'year') return map
  for (const task of tasksStore.tasks) {
    if (!task || task.deleted || task.status !== 'COMPLETED' || !task.completedAt) continue
    const date = new Date(task.completedAt)
    if (Number.isNaN(date.getTime())) continue
    const key = toDateKey(date)
    map.set(key, (map.get(key) || 0) + 1)
  }
  return map
})

const cardEvent = computed(() => {
  const base = eventCard.event
  if (!base) return null
  if (base.kind === 'task' && cardTask.value) {
    return { ...base, title: cardTask.value.title, done: cardTask.value.status === 'COMPLETED', color: cardTask.value.priority ? base.color : base.color }
  }
  if (base.kind === 'habit' && cardHabit.value) {
    const habit = cardHabit.value
    const done = tasksStore.habitCheckins.some(item => item.habitId === habit.publicId
      && item.date === base.startKey && item.status === 'DONE'
      && Number(item.count || 0) >= Number(habit.targetCount || 1))
    return { ...base, done, title: habit.name || base.title }
  }
  if (base.kind === 'countdown' && cardCountdown.value) return { ...base, title: cardCountdown.value.title || base.title }
  return base
})

// 专注浮层直接从会话列表取实时数据（id 形如 focus:<publicId>:<日期>）
const cardFocus = computed(() => {
  const base = eventCard.event
  if (!base || base.kind !== 'focus') return null
  const publicId = String(base.id || '').split(':')[1] || ''
  return focusSessions.value.find(item => item.publicId === publicId) || base.session || null
})

const cardFocusMinutes = computed(() => {
  const task = cardTask.value
  if (!task) return 0
  const total = focusSessions.value
    .filter(item => item.taskId === task.publicId && item.status !== 'ABORTED')
    .reduce((sum, item) => sum + (Number(item.actualMinutes) || 0), 0)
  return Math.max(total, Number(task.focusMinutes) || 0)
})

const cardStreak = computed(() => {
  const habit = cardHabit.value
  if (!habit) return 0
  const target = Number(habit.targetCount || 1)
  const done = new Set(tasksStore.habitCheckins
    .filter(item => item.habitId === habit.publicId && item.status === 'DONE' && Number(item.count || 0) >= target)
    .map(item => item.date))
  let cursor = startOfDay(new Date())
  if (!done.has(toDateKey(cursor))) cursor = addDays(cursor, -1)
  let streak = 0
  while (done.has(toDateKey(cursor))) {
    streak += 1
    cursor = addDays(cursor, -1)
  }
  return streak
})

// 筛选按钮徽标：清单 + 标签勾选数，过滤器生效时算 1
const activeFilterCount = computed(() => countActiveFilters(scope.value))
const filterBadge = computed(() => filterBadgeText(activeFilterCount.value))
const filterButtonLabel = computed(() => (activeFilterCount.value ? `筛选，已选 ${activeFilterCount.value} 项条件` : '筛选'))

// 手机：卡片几何由 CalendarTaskCard / CalendarEventCard 的 .is-mobile 接管，不再下发浮层坐标
const cardStyle = computed(() => (mobile.value ? {} : { left: `${eventCard.x}px`, top: `${eventCard.y}px` }))

function closeEventCard() {
  eventCard.open = false
  eventCard.event = null
}

async function completeCard() {
  if (!cardTask.value) return
  await tasksStore.complete(cardTask.value)
  message.success('已完成')
}

async function reopenCard() {
  if (!cardTask.value) return
  try {
    await tasksStore.reopen(cardTask.value)
    message.success('已恢复')
  } catch (cause) {
    message.error(cause?.message || '无法恢复任务')
  }
}

async function updateCardTask(patch) {
  const task = cardTask.value
  if (!task || !patch) return
  try {
    await tasksStore.update(task, patch)
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '保存失败')
  }
}

async function updateCardFocus(patch) {
  const session = cardFocus.value
  if (!session || !patch) return
  try {
    const next = await apiUpdateFocusSession(session.publicId, patch, session.revision)
    const index = focusSessions.value.findIndex(item => item.publicId === session.publicId)
    if (index >= 0) focusSessions.value.splice(index, 1, next)
    else focusSessions.value = [...focusSessions.value, next]
    message.success('已保存')
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '保存失败')
  }
}

async function deleteCardFocus() {
  const session = cardFocus.value
  if (!session) return
  if (!window.confirm('删除这条专注记录？')) return
  try {
    await apiDeleteFocus(session.publicId, session.revision)
    focusSessions.value = focusSessions.value.filter(item => item.publicId !== session.publicId)
    closeEventCard()
    message.success('已删除')
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '删除失败')
  }
}

async function deleteCard() {
  const task = cardTask.value
  if (!task) return
  if (!window.confirm(`删除任务「${task.title}」？`)) return
  await tasksStore.remove(task)
  closeEventCard()
  message.success('已删除')
}

async function focusCard() {
  const task = cardTask.value
  if (!task) return
  try {
    await focusStore.start({ taskId: task.publicId, plannedMinutes: 25 })
    void router.push('/tasks/focus')
  } catch (cause) {
    message.error(cause?.message || '无法开始专注')
  }
}

async function checkinCard() {
  const habit = cardHabit.value
  if (!habit || !eventCard.event) return
  await tasksStore.checkinHabit(habit, { date: eventCard.event.startKey, status: 'DONE', count: 1 })
  message.success('已打卡')
}

async function undoCheckinCard() {
  const habit = cardHabit.value
  if (!habit || !eventCard.event) return
  await tasksStore.uncheckHabit(habit, eventCard.event.startKey)
}

function dayEvents(day) {
  const bucket = calendarData.value.byDay.get(toDateKey(day))
  return bucket ? [...bucket.allDay, ...bucket.timed] : []
}

function hasEvents(day) {
  return dayEvents(day).length > 0
}

function subLabel(day) {
  const key = toDateKey(day)
  return holidayMap.value[key]?.name || lunarLabels.value[key] || ''
}

const preferenceKey = computed(() => `calendar_view_v1:${appStore.authUser?.id || 'local'}`)
const currentDevice = () => preferenceDevice(mobile.value)

function readStoredPreferences() {
  try {
    const parsed = JSON.parse(localStorage.getItem(preferenceKey.value) || '{}')
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {}
  } catch {
    return {}
  }
}

/** 只把当前设备的 view/spans 写进 devices[device]，另一个设备条目原样保留 */
function savePreferences() {
  try {
    const payload = mergeDevicePreferences(readStoredPreferences(), currentDevice(), {
      view: view.value, spans: { ...spans }
    })
    localStorage.setItem(preferenceKey.value, JSON.stringify({
      ...payload,
      colorSettings: { ...colorSettings }, scope: scope.value,
      timePrefs: { ...timePrefs },
      layers: { ...calendarLayers },
      planPanel: { groupBy: planPanel.groupBy, undated: planPanel.undated, overdue: planPanel.overdue, hideNotes: planPanel.hideNotes, hideHierarchy: planPanel.hideHierarchy }
    }))
  } catch { /* 忽略存储配额错误 */ }
}

/** 按当前断点恢复 view/spans：手机默认 month，桌面沿用原默认并迁移旧版顶层值 */
function applyDevicePreferences(stored) {
  const prefs = resolveDevicePreferences(stored, currentDevice())
  view.value = prefs.view
  Object.assign(spans, prefs.spans)
}

function readPreferences() {
  try {
    const stored = readStoredPreferences()
    applyDevicePreferences(stored)
    Object.assign(colorSettings, mergedColorSettings(stored.colorSettings))
    if (stored.timePrefs) {
      Object.assign(timePrefs, {
        hiddenTop: Number(stored.timePrefs.hiddenTop) || timePrefs.hiddenTop,
        hiddenBottom: Number(stored.timePrefs.hiddenBottom) || timePrefs.hiddenBottom,
        allDayHeight: Number.isFinite(stored.timePrefs.allDayHeight) ? stored.timePrefs.allDayHeight : timePrefs.allDayHeight,
        allDayCollapsed: Boolean(stored.timePrefs.allDayCollapsed)
      })
    }
    if (stored.layers) Object.assign(calendarLayers, stored.layers)
    if (stored.planPanel) Object.assign(planPanel, stored.planPanel)
    if (stored.scope && ['all', 'custom', 'filter'].includes(stored.scope.mode)) {
      scope.value = { mode: stored.scope.mode, listIds: stored.scope.listIds || [], tagIds: stored.scope.tagIds || [], filterId: stored.scope.filterId || '' }
    }
  } catch { /* 使用默认偏好 */ }
}

function openFilterDrawer() {
  filterOpen.value = true
}

/** source: 'backdrop' | 'escape' | 'done' | 'close'，都统一交给纯函数归约，方便单测 */
function closeFilterDrawer(source = 'close') {
  filterOpen.value = reduceFilterDrawer(filterOpen.value, source)
}

function clearFilters() {
  applyScope({ mode: 'all', listIds: [], tagIds: [], filterId: '' })
}

function applyScope(next) {
  scope.value = next
  savePreferences()
  if (next.mode === 'filter' && next.filterId) void loadFilterTasks(next.filterId)
  else filterTaskIds.value = new Set()
}

async function loadFilterTasks(filterId) {
  try {
    const rows = await apiListTaskFilterTasks(filterId, { size: 500 })
    filterTaskIds.value = new Set((rows?.items || []).map(item => item.publicId))
  } catch (cause) {
    filterTaskIds.value = new Set()
    message.error(cause?.response?.data?.detail || '过滤器任务加载失败')
  }
}

function miniMonthRange() {
  const weeks = monthWeeks(anchor.value, weekStart.value)
  const first = weeks[0][0]
  const last = weeks[weeks.length - 1][6]
  return { from: toDateKey(first), to: toDateKey(addDays(last, 1)) }
}

async function loadRange() {
  loading.value = true
  error.value = ''
  const mainFrom = toDateKey(range.value.start)
  const mainTo = toDateKey(range.value.end)
  let from = mainFrom
  let to = mainTo
  // 迷你月历始终展示整月，主视图只取 1 天或 7 天时要把它的范围并进来，否则农历会缺一大半
  const mainDays = diffDays(range.value.start, range.value.end)
  if (mainDays < 60) {
    const mini = miniMonthRange()
    if (mini.from < from) from = mini.from
    if (mini.to > to) to = mini.to
  }
  try {
    const layers = aggregateMode.value
      ? ['worktime', 'ledger', 'holiday'].filter(key => calendarLayers[key] !== false).join(',') || 'holiday'
      : 'holiday'
    const epoch = ++loadEpoch
    const [calendar, sessions] = await Promise.all([
      apiGetTaskCalendar({ from, to, layers, lunar: 1 }),
      apiListFocusSessions({ from, to }).catch(() => [])
    ])
    // 连点日期/翻月会并发触发多次加载，旧请求晚回来时不能覆盖新范围的数据，
    // 否则会出现「迷你月历换月了但农历还在上一批范围里」——整月农历看起来全没了
    if (epoch !== loadEpoch) return
    // 农历与节假日按日期累加而不是整体替换：侧栏始终展示整月，任何一批数据都不应抹掉已取到的日期
    holidayMap.value = {
      ...holidayMap.value,
      ...Object.fromEntries((calendar?.holidays || []).map(item => [item.date, item]))
    }
    lunarLabels.value = {
      ...lunarLabels.value,
      ...Object.fromEntries((calendar?.lunar || []).map(item => [item.date, formatLunarLabel(item)]))
    }
    focusSessions.value = sessions || []
    worktimeDays.value = calendar?.worktime || []
    ledgerDays.value = calendar?.ledger || []
  } catch (cause) {
    error.value = cause?.response?.data?.detail || cause?.message || '日历数据加载失败'
  } finally {
    loading.value = false
    await nextTick()
    measure()
  }
}

async function loadFilters() {
  try {
    filters.value = (await apiListTaskFilters()) || []
  } catch {
    filters.value = []
  }
}

function measure() {
  if (typeof window === 'undefined') return
  const nextMobile = isMobileWidth(window.innerWidth)
  if (nextMobile !== mobile.value) {
    // 跨断点：先把当前视图写回原设备，再恢复目标设备的偏好，避免把手机视图写到桌面条目上
    savePreferences()
    mobile.value = nextMobile
    applyDevicePreferences(readStoredPreferences())
  }
  const bucket = widthBucket(window.innerWidth)
  // 断点变化时清掉手动开关，避免“手机上被强制展开”的遗留状态
  if (bucket !== currentBucket) {
    currentBucket = bucket
    narrow.value = bucket !== 'wide'
    collapsedManual.value = null
  }
  const body = bodyEl.value
  if (!body) return
  if (view.value === 'month' || view.value === 'multiWeek') {
    const rows = range.value.weeks.length || 5
    // 手机按可用高度等分且允许更矮的格子；桌面保持原来的 96px 下限
    cellHeight.value = mobile.value
      ? mobileCellHeight(body.clientHeight, rows)
      : Math.max(CAL_ROW_MIN_HEIGHT, Math.round((body.clientHeight - 28) / rows))
  }
}

function toggleSidebar() {
  collapsedManual.value = !collapsed.value
}

function closeMenus() {
  viewMenu.value = false
  moreOpen.value = false
  printMenuOpen.value = false
  dayPopover.open = false
  closeEventCard()
}

function toggleViewMenu() {
  moreOpen.value = false
  viewMenu.value = !viewMenu.value
}

function setView(next) {
  view.value = next
  viewMenu.value = false
  savePreferences()
}

function changeSpan(key, delta) {
  spans[key] = clampSpan(key, spans[key] + delta)
  savePreferences()
}

function navigate(direction) {
  anchor.value = shiftAnchor(anchor.value, { view: view.value, span: spans[view.value], direction })
  if (direction === 'today') {
    selectedDay.value = startOfDay(new Date())
    today.value = startOfDay(new Date())
  }
}

function moveMonth(delta) {
  anchor.value = addMonths(anchor.value, delta)
}

function goToday() {
  navigate('today')
}

function jumpToDate(date) {
  anchor.value = startOfDay(date)
  selectedDay.value = startOfDay(date)
}

function selectDay(day, event) {
  event?.stopPropagation?.()
  if (swipe.suppressClick) {
    swipe.suppressClick = false
    return
  }
  const target = startOfDay(day)
  selectedDay.value = target
  const width = 272
  const height = 320
  const pointerX = Number.isFinite(event?.clientX) ? event.clientX : window.innerWidth / 2
  const pointerY = Number.isFinite(event?.clientY) ? event.clientY : 140
  const x = Math.min(Math.max(12, pointerX + 8), Math.max(12, window.innerWidth - width - 12))
  const y = Math.min(Math.max(56, pointerY - 10), Math.max(56, window.innerHeight - height - 12))
  Object.assign(dayPopover, { open: true, date: target, x, y })
}

function closeDayPopover() {
  dayPopover.open = false
}

function loadAgendaMore(direction) {
  const step = AGENDA_STEP_DAYS
  if (direction === 'before') {
    if (agendaExtra.before >= AGENDA_HORIZON) return
    agendaExtra.before = Math.min(AGENDA_HORIZON, agendaExtra.before + step)
  } else {
    if (agendaExtra.after >= AGENDA_HORIZON) return
    agendaExtra.after = Math.min(AGENDA_HORIZON, agendaExtra.after + step)
  }
}

function updateTimePrefs(patch) {
  Object.assign(timePrefs, patch)
  savePreferences()
}

function createAt(day, minutes) {
  void openQuickAdd(day, minutes)
}

function createAllday(day) {
  void openQuickAdd(day)
}

function createRange(day, startMinutes, endMinutes) {
  void openQuickAdd(day, startMinutes, { endMinutes })
}

function createSpan(startKey, endKey) {
  const start = fromDateKey(startKey)
  const end = fromDateKey(endKey)
  void openQuickAdd(start, null, { spanEnd: end })
}

async function rescheduleBlock(event, startMinutes, endMinutes, dayKey = '') {
  if (!event || event.kind !== 'task') return
  const task = tasksStore.tasks.find(item => item.publicId === event.id)
  if (!task) return
  const day = fromDateKey(dayKey || event.segmentKey || event.startKey)
  const start = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Math.floor(startMinutes / 60), startMinutes % 60, 0)
  const endDay = endMinutes >= 1440 ? addDays(day, 1) : day
  const normalizedEnd = endMinutes >= 1440 ? endMinutes - 1440 : endMinutes
  const end = new Date(endDay.getFullYear(), endDay.getMonth(), endDay.getDate(), Math.floor(normalizedEnd / 60), normalizedEnd % 60, 0)
  try {
    await tasksStore.update(task, { startAt: start.toISOString(), dueAt: end.toISOString(), allDay: false })
    message.success(`已改到 ${minutesToLabel(startMinutes)} – ${minutesToLabel(endMinutes)}`)
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '改期失败')
  }
}

function addFromPopover() {
  const target = dayPopover.date
  dayPopover.open = false
  void openQuickAdd(target)
}

// 月/多周视图左右滑动翻页：横向位移超过阈值且明显大于纵向才触发，避免与纵向滚动/点击冲突
const swipe = { startX: 0, startY: 0, pointerId: null, active: false, suppressClick: false }
let swipeClickTimer

function onSwipeStart(event) {
  resetSwipe()
  if (event.button !== 0 || event.isPrimary === false) return
  if (view.value !== 'month' && view.value !== 'multiWeek') return
  // 日期内容始终优先浏览/长按选择，不将其横向滚动解释为翻月。
  if (event.target?.closest?.('.cal-week')) return
  const body = bodyEl.value
  if (event.pointerType === 'touch' && body && (body.scrollWidth > body.clientWidth + 1 || body.scrollHeight > body.clientHeight + 1)) return
  swipe.pointerId = event.pointerId
  swipe.startX = event.clientX
  swipe.startY = event.clientY
  swipe.active = true
}

function resetSwipe() {
  swipe.active = false
  swipe.pointerId = null
}

function onSwipeEnd(event) {
  if (!swipe.active || event.pointerId !== swipe.pointerId) return
  resetSwipe()
  const dx = event.clientX - swipe.startX
  const dy = event.clientY - swipe.startY
  if (Math.abs(dx) < 64 || Math.abs(dx) < Math.abs(dy) * 1.6) return
  swipe.suppressClick = true
  window.clearTimeout(swipeClickTimer)
  swipeClickTimer = window.setTimeout(() => { swipe.suppressClick = false }, 260)
  navigate(dx < 0 ? 'next' : 'prev')
}

function openMonthFromYear(month) {
  anchor.value = new Date(anchor.value.getFullYear(), month - 1, 1)
  view.value = 'month'
  savePreferences()
}

function openDayView() {
  const target = dayPopover.date
  closeDayPopover()
  anchor.value = startOfDay(target)
  selectedDay.value = startOfDay(target)
  view.value = 'day'
  savePreferences()
}

function openEvent(event, nativeEvent) {
  if (!event || event.kind === 'holiday') return
  if (event.kind === 'worktime') {
    void router.push({ path: '/punch', query: { date: event.startKey } })
    return
  }
  if (event.kind === 'ledger') {
    void router.push({ path: '/ledger/transactions', query: { from: event.startKey, to: event.startKey } })
    return
  }
  const pointerX = Number.isFinite(nativeEvent?.clientX) ? nativeEvent.clientX : window.innerWidth / 2
  const pointerY = Number.isFinite(nativeEvent?.clientY) ? nativeEvent.clientY : 180
  // 任务浮层是任务右栏的浮层版，比旧卡片高，按内容估个高度再做边界收拢
  const width = event.kind === 'task' ? 340 : 316
  const height = event.kind === 'task' ? 470 : 260
  eventCard.event = event
  eventCard.x = Math.min(Math.max(12, pointerX + 10), Math.max(12, window.innerWidth - width - 12))
  eventCard.y = Math.min(Math.max(52, pointerY - 10), Math.max(52, window.innerHeight - height - 12))
  eventCard.open = true
}

function openDetail() {
  const event = eventCard.event
  if (!event) return
  closeEventCard()
  if (event.kind === 'task') void router.push({ path: '/tasks/all', query: { task: event.id } })
  else if (event.kind === 'habit') void router.push('/tasks/habits')
  else if (event.kind === 'countdown') void router.push('/tasks/countdowns')
  else if (event.kind === 'focus') void router.push('/tasks/focus')
}

async function openQuickAdd(day, startMinutes = null, options = {}) {
  viewMenu.value = false
  moreOpen.value = false
  dayPopover.open = false
  quickAdd.date = startOfDay(day || selectedDay.value || anchor.value)
  quickAdd.description = ''
  quickAdd.tagIds = []
  quickAdd.checklist = []
  quickAdd.startMinutes = Number.isFinite(startMinutes) ? startMinutes : null
  quickAdd.endMinutes = Number.isFinite(options.endMinutes) ? options.endMinutes : (quickAdd.startMinutes == null ? null : quickAdd.startMinutes + 30)
  quickAdd.spanEnd = options.spanEnd ? startOfDay(options.spanEnd) : null
  quickAdd.allDay = quickAdd.startMinutes == null || Boolean(quickAdd.spanEnd)
  quickAdd.title = ''
  quickAdd.priority = 'NONE'
  quickAdd.reminderMinutes = null
  quickAdd.rrule = ''
  quickAdd.listId = tasksStore.inbox?.publicId || calendarLists.value[0]?.publicId || ''
  quickAdd.open = true
  await nextTick()

}

function closeQuickAdd() {
  quickAdd.open = false
}

async function saveQuickAdd() {
  const title = quickAdd.title.trim()
  if (!title || quickAdd.saving) return
  quickAdd.saving = true
  try {
    const day = startOfDay(quickAdd.date)
    let payload
    if (quickAdd.spanEnd) {
      const span = spanToInstants(toDateKey(day), toDateKey(quickAdd.spanEnd))
      payload = { allDay: true, startAt: span.startAt, dueAt: span.dueAt }
    } else if (quickAdd.startMinutes != null) {
      const startMinutes = snapMinutes(quickAdd.startMinutes, 15)
      const endMinutes = Math.max(startMinutes + 15, snapMinutes(quickAdd.endMinutes ?? startMinutes + 30, 15))
      const start = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Math.floor(startMinutes / 60), startMinutes % 60, 0)
      const endDay = endMinutes >= 1440 ? addDays(day, 1) : day
      const normalizedEnd = endMinutes >= 1440 ? endMinutes - 1440 : endMinutes
      const end = new Date(endDay.getFullYear(), endDay.getMonth(), endDay.getDate(), Math.floor(normalizedEnd / 60), normalizedEnd % 60, 0)
      payload = { allDay: false, startAt: start.toISOString(), dueAt: end.toISOString() }
    } else {
      payload = { allDay: true, startAt: day.toISOString(), dueAt: day.toISOString() }
    }
    const created = await tasksStore.create({
      title, ...payload,
      description: quickAdd.description,
      priority: quickAdd.priority,
      listId: quickAdd.listId || tasksStore.inbox?.publicId || '',
      tagIds: [...quickAdd.tagIds],
      rrule: quickAdd.rrule || '',
      checklist: quickAdd.checklist.filter(item => item.title.trim()).map(item => ({ title: item.title.trim(), completed: item.completed }))
    })
    // 提醒是独立资源，且要等任务同步到服务端才有 publicId 可用
    const createdId = created?.publicId || created?.id
    const reminderMinutes = quickAdd.reminderMinutes
    if (createdId && payload.dueAt && reminderMinutes !== null && reminderMinutes !== undefined) {
      void (async () => {
        try {
          await tasksStore.syncNow()
          await apiCreateTaskReminder(createdId, {
            kind: 'RELATIVE', offsetMinutes: Number(reminderMinutes), remindAt: null, channel: 'IN_APP', dailyUntilDone: false
          })
        } catch { /* 提醒失败不阻塞任务创建 */ }
      })()
    }
    quickAdd.open = false
    message.success('任务已创建')
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '任务创建失败')
  } finally {
    quickAdd.saving = false
  }
}

function openSettings() {
  moreOpen.value = false
  settings.open = true
}

function printCalendar(mode = 'detail') {
  moreOpen.value = false
  document.body.classList.toggle('cal-print-compact', mode === 'compact')
  document.body.classList.toggle('cal-print-detail', mode === 'detail')
  window.setTimeout(() => {
    window.print()
    window.setTimeout(() => document.body.classList.remove('cal-print-compact', 'cal-print-detail'), 200)
  }, 60)
}

function openPlanPanel() {
  moreOpen.value = false
  planPanel.open = true
}

function updatePlanPanel(patch) {
  Object.assign(planPanel, patch)
  savePreferences()
}

async function scheduleTaskTo(task, dateKey, minutes) {
  if (!task) return
  const day = fromDateKey(dateKey)
  if (minutes == null) {
    const instant = new Date(day.getFullYear(), day.getMonth(), day.getDate(), 0, 0, 0)
    await tasksStore.update(task, { allDay: true, startAt: instant.toISOString(), dueAt: instant.toISOString() })
  } else {
    const start = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Math.floor(minutes / 60), minutes % 60, 0)
    const end = new Date(start.getTime() + 30 * 60000)
    await tasksStore.update(task, { allDay: false, startAt: start.toISOString(), dueAt: end.toISOString() })
  }
  message.success(`已安排到 ${day.getMonth() + 1}月${day.getDate()}日`)
}

async function scheduleFromPanel(task) {
  const target = toDateKey(selectedDay.value || anchor.value)
  await scheduleTaskTo(task, target, null)
}

async function dropTask(dateKey, minutes, event) {
  const id = event?.dataTransfer?.getData('application/x-calendar-task')
    || event?.dataTransfer?.getData('text/plain')
  const task = tasksStore.tasks.find(item => item.publicId === id)
  if (!task) return
  try {
    await scheduleTaskTo(task, dateKey, minutes)
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '排期失败')
  }
}

function applyLayers(next) {
  Object.assign(calendarLayers, next)
  savePreferences()
  void loadRange()
}

function applyColorSettings(next) {
  Object.assign(colorSettings, next)
  savePreferences()
}

async function updateListColor(list, color) {
  try {
    await tasksStore.updateList(list, { color })
    message.success('清单颜色已更新')
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '清单颜色保存失败')
  }
}

async function updateHabitColor(habit, color) {
  try {
    await tasksStore.updateHabit(habit, { color })
    message.success('习惯颜色已更新')
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '习惯颜色保存失败')
  }
}

async function updateCountdownColor(item, color) {
  try {
    await tasksStore.updateCountdown(item, { color })
    message.success('纪念日颜色已更新')
  } catch (cause) {
    message.error(cause?.response?.data?.detail || cause?.message || '纪念日颜色保存失败')
  }
}

let observer
function onKeydown(event) {
  if (event.key !== 'Escape') return
  if (filterOpen.value) closeFilterDrawer('escape')
  else if (planPanel.open) planPanel.open = false
  else if (quickAdd.open) closeQuickAdd()
  else if (eventCard.open) closeEventCard()
  else if (dayPopover.open) closeDayPopover()
  else if (settings.open) settings.open = false
  else closeMenus()
}

let mounted = false
watch([() => range.value.start.getTime(), () => range.value.end.getTime()], () => {
  if (!mounted) return
  void loadRange()
})
watch([view, () => anchor.value.getTime()], () => {
  if (agendaExtra.before || agendaExtra.after) {
    agendaExtra.before = 0
    agendaExtra.after = 0
  }
})
watch(preferenceKey, () => {
  readPreferences()
  if (mounted) void loadRange()
})

async function ensureStore() {
  // 登录切换会话时旧索引库可能正在关闭，init 会抛 InvalidStateError；此处只做一次补拉，避免把错误抛到全局错误边界
  try {
    await tasksStore.init({ waitForRemote: false })
  } catch { /* 会话切换中，交由下面的补拉处理 */ }
  if (!tasksStore.lists.length && tasksStore.online) {
    try {
      await tasksStore.refreshServer()
    } catch { /* 网络异常时保留空态并沿用接口错误提示 */ }
  }
}

onMounted(async () => {
  readPreferences()
  mounted = true
  window.addEventListener('keydown', onKeydown)
  if (typeof ResizeObserver !== 'undefined' && shellEl.value) {
    observer = new ResizeObserver(() => measure())
    observer.observe(shellEl.value)
  }
  window.addEventListener('resize', measure)
  await ensureStore()
  if (scope.value.mode === 'filter' && scope.value.filterId) void loadFilterTasks(scope.value.filterId)
  await Promise.all([loadFilters(), loadRange()])
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('resize', measure)
  observer?.disconnect()
  window.clearTimeout(swipeClickTimer)
  resetSwipe()
})
</script>

<style scoped>
.cal-shell {
  position: relative;
  display: flex;
  /* 顶栏/底栏高度由 App.vue 实测写入（隐藏时是 0），不再按断点各自猜 88/64 */
  height: calc(100dvh - var(--app-topbar-h, 64px) - var(--app-bottombar-h, 0px));
  margin: 0;
  background: var(--card);
  color: var(--ink);
  overflow: hidden;
}
/* 任务域里的日历（/tasks/calendar）顶栏被隐藏时 --app-topbar-h 实测为 0，
   公式自然退化成 100dvh，不需要再单独写 is-task-route 的高度 */
.cal-main {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
}
.cal-head {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 46px;
  padding: 0 12px;
  border-bottom: 1px solid var(--line);
}
.cal-head-left,
.cal-head-right {
  display: flex;
  align-items: center;
  gap: 6px;
}
.cal-head-right {
  gap: 8px;
}
.cal-icon-btn {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: var(--ink2);
}
.cal-icon-btn:hover {
  border-color: var(--line);
  background: var(--paper);
  color: var(--ink);
}
.cal-title {
  display: inline-flex;
  min-width: 0;
  align-items: center;
  gap: 6px;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  color: var(--ink);
  font-size: 15px;
  font-weight: 650;
  letter-spacing: .01em;
}
.cal-filter-btn {
  position: relative;
  flex: 0 0 auto;
}
.cal-filter-btn[aria-expanded="true"] {
  border-color: var(--accent);
  color: var(--accent);
}
.cal-filter-badge {
  position: absolute;
  top: 0;
  right: 0;
  display: grid;
  place-items: center;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 9px;
  background: var(--accent);
  color: var(--accent-contrast, #fff);
  font-size: 10px;
  font-weight: 700;
  line-height: 1;
}
.cal-text-btn {
  display: inline-flex;
  align-items: center;
  white-space: nowrap;
  gap: 4px;
  height: 30px;
  padding: 0 9px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: transparent;
  color: var(--ink);
  font-size: 12.5px;
  font-weight: 550;
}
.cal-text-btn:hover {
  background: var(--paper);
}
.cal-nav {
  display: flex;
  align-items: stretch;
  height: 30px;
  border: 1px solid var(--line);
  border-radius: 7px;
  overflow: hidden;
}
.cal-nav button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 28px;
  white-space: nowrap;
  padding: 0 7px;
  border: 0;
  border-right: 1px solid var(--line);
  background: transparent;
  color: var(--ink2);
  font-size: 12.5px;
}
.cal-nav button:last-child {
  border-right: 0;
}
.cal-nav button:hover {
  background: var(--paper);
  color: var(--ink);
}
.cal-nav .cal-nav-today {
  font-weight: 600;
}
.cal-menu-wrap {
  position: relative;
}
.cal-menu {
  position: absolute;
  z-index: 40;
  top: 36px;
  right: 0;
  min-width: 208px;
  padding: 6px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--card);
  box-shadow: 0 16px 38px rgba(15, 23, 42, .16);
}
.cal-menu.is-more {
  min-width: 168px;
}
.cal-menu-row {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 8px;
  min-height: 34px;
  padding: 0 10px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--ink);
  font-size: 13px;
  text-align: left;
}
.cal-menu-row:hover {
  background: var(--paper);
}
.cal-menu-row.active {
  color: var(--accent);
}
.cal-menu-label {
  min-width: 0;
  flex: 1;
}
.cal-menu-tail {
  color: var(--muted);
  font-size: 11px;
}
.cal-menu-row.is-print {
  cursor: pointer;
}
.cal-menu-sub {
  padding-left: 14px;
}
.cal-menu-sub .cal-menu-row {
  min-height: 30px;
  font-size: 12.5px;
  color: var(--ink2);
}
.cal-menu-row.is-print {
  cursor: pointer;
}
.cal-menu-sub {
  padding-left: 14px;
}
.cal-menu-sub .cal-menu-row {
  min-height: 30px;
  font-size: 12.5px;
  color: var(--ink2);
}
.cal-menu-divider {
  height: 1px;
  margin: 5px 8px;
  background: var(--line);
}
.cal-span-stepper {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
.cal-span-stepper button {
  display: grid;
  place-items: center;
  width: 20px;
  height: 20px;
  border: 1px solid var(--line);
  border-radius: 5px;
  background: transparent;
  color: var(--ink2);
  font-size: 12px;
  line-height: 1;
}
.cal-span-stepper button:disabled {
  opacity: .35;
}
.cal-span-stepper b {
  min-width: 16px;
  color: var(--ink);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  text-align: center;
}
.cal-span-stepper small {
  color: var(--muted);
  font-size: 10px;
}
.cal-menu-row.active .cal-menu-label,
.cal-menu-row.active .cal-span-stepper b {
  color: var(--accent);
}
.cal-error {
  margin: 0;
  padding: 8px 14px;
  border-bottom: 1px solid var(--line);
  background: color-mix(in srgb, var(--down) 8%, transparent);
  color: var(--down);
  font-size: 12px;
}
.cal-loading {
  position: relative;
  flex: 0 0 auto;
  height: 2px;
  overflow: hidden;
  background: color-mix(in srgb, var(--accent) 12%, transparent);
}
.cal-loading::after {
  position: absolute;
  inset: 0 auto 0 0;
  width: 34%;
  background: var(--accent);
  content: '';
  animation: cal-loading-slide 1.1s ease-in-out infinite;
}
@keyframes cal-loading-slide {
  0% { transform: translateX(-100%); }
  100% { transform: translateX(320%); }
}
.cal-body {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
}
.cal-year {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 18px 24px;
  padding: 18px;
}
.cal-year-month h3 {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 650;
}
.cal-year-dow,
.cal-year-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  text-align: center;
}
.cal-year-dow span {
  padding-bottom: 3px;
  color: var(--muted);
  font-size: 9.5px;
}
.cal-year-day {
  position: relative;
  display: grid;
  place-items: center;
  height: 24px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: var(--ink);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}
.cal-year-day.has-event {
  background: color-mix(in srgb, var(--accent) 12%, transparent);
  color: var(--accent);
  font-weight: 600;
}
.cal-year-day.muted {
  color: var(--muted);
  opacity: .45;
}
.cal-year-day.today {
  background: var(--accent);
  color: #fff;
  font-weight: 700;
}
.cal-year-day i {
  position: absolute;
  bottom: 3px;
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: currentColor;
}
.cal-stack {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 0;
  height: 100%;
}
.cal-stack-day {
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 8px 8px 12px;
  border-right: 1px solid var(--line);
  overflow: auto;
}
.cal-stack-day:last-child {
  border-right: 0;
}
.cal-stack.is-agenda {
  display: block;
  height: auto;
  padding: 6px 0 40px;
}
.cal-stack.is-agenda .cal-stack-day {
  border-right: 0;
  border-bottom: 1px solid var(--line);
}
.cal-stack-head {
  display: flex;
  align-items: baseline;
  gap: 6px;
  padding-bottom: 6px;
  color: var(--ink);
}
.cal-stack-head b {
  font-size: 17px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.cal-stack-weekday {
  color: var(--ink2);
  font-size: 11px;
}
.cal-stack-head small {
  margin-left: auto;
  color: var(--muted);
  font-size: 10px;
}
.cal-stack-body {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.cal-stack-empty {
  margin: 2px 0;
  color: var(--muted);
  font-size: 11px;
}
.cal-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 26px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: 6px;
  color: var(--ink);
  font-size: 12px;
  text-align: left;
}
.cal-row.is-static {
  cursor: default;
}
.cal-row-dot {
  flex: 0 0 auto;
  width: 9px;
  height: 9px;
  border: 1.5px solid currentColor;
  border-radius: 50%;
}
.cal-row-dot.is-done {
  background: currentColor;
  box-shadow: inset 0 0 0 1.5px var(--card);
}
.cal-row-title {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cal-row.is-done .cal-row-title {
  color: var(--muted);
  text-decoration: line-through;
}
.cal-row-time,
.cal-row-extra {
  flex: 0 0 auto;
  color: var(--ink2);
  font-size: 10.5px;
  font-variant-numeric: tabular-nums;
}
/* 快速添加卡片由 TaskQuickAdd 自己 Teleport 到 body，定位由 quickStyle 计算 */
.cal-day-popover {
  position: fixed;
  z-index: 55;
  display: flex;
  width: 272px;
  max-height: min(340px, calc(100vh - 80px));
  max-height: min(340px, calc(100dvh - 80px));
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--line2);
  border-radius: 10px;
  background: var(--card);
  box-shadow: 0 18px 42px rgba(15, 23, 42, .2);
}
.cal-day-popover > header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--line);
}
.cal-day-popover > header b {
  display: block;
  font-size: 12.5px;
  font-weight: 650;
}
.cal-day-popover > header small {
  display: block;
  margin-top: 1px;
  color: var(--muted);
  font-size: 10px;
}
.cal-day-popover > header button {
  display: grid;
  flex: 0 0 auto;
  place-items: center;
  width: 24px;
  height: 24px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--muted);
}
.cal-day-popover > header button:hover {
  background: var(--paper);
  color: var(--ink);
}
.cal-popover-list {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  gap: 3px;
  min-height: 0;
  padding: 8px;
  overflow-y: auto;
}
.cal-popover-empty {
  margin: 6px 4px;
  color: var(--muted);
  font-size: 11.5px;
}
.cal-day-popover > footer {
  display: flex;
  gap: 6px;
  padding: 8px;
  border-top: 1px solid var(--line);
}
.cal-popover-day {
  flex: 0 0 auto;
  height: 30px;
  padding: 0 10px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: transparent;
  color: var(--ink2);
  font-size: 12px;
}
.cal-popover-day:hover {
  border-color: var(--accent);
  color: var(--accent);
}
.cal-popover-add {
  display: inline-flex;
  flex: 1 1 auto;
  width: auto;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 30px;
  border: 1px dashed var(--line2);
  border-radius: 7px;
  background: transparent;
  color: var(--ink2);
  font-size: 12px;
}
.cal-popover-add:hover {
  border-color: var(--accent);
  color: var(--accent);
}
.cal-body.is-snap {
  scroll-snap-type: y proximity;
}
.cal-body.is-snap :deep(.cal-week) {
  scroll-snap-align: start;
}
.cal-body.is-snap :deep(.cal-week) {
  min-height: 96px;
}
@media (max-width: 1023px) {
  .cal-day-popover {
    right: 10px !important;
    left: 10px !important;
    width: auto;
  }
}

.cal-day-popover {
  position: fixed;
  z-index: 55;
  display: flex;
  width: 272px;
  max-height: min(340px, calc(100vh - 80px));
  max-height: min(340px, calc(100dvh - 80px));
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--line2);
  border-radius: 10px;
  background: var(--card);
  box-shadow: 0 18px 42px rgba(15, 23, 42, .2);
}
.cal-day-popover > header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--line);
}
.cal-day-popover > header b {
  display: block;
  font-size: 12.5px;
  font-weight: 650;
}
.cal-day-popover > header small {
  display: block;
  margin-top: 1px;
  color: var(--muted);
  font-size: 10px;
}
.cal-day-popover > header button {
  display: grid;
  flex: 0 0 auto;
  place-items: center;
  width: 24px;
  height: 24px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--muted);
}
.cal-day-popover > header button:hover {
  background: var(--paper);
  color: var(--ink);
}
.cal-popover-list {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  gap: 3px;
  min-height: 0;
  padding: 8px;
  overflow-y: auto;
}
.cal-popover-empty {
  margin: 6px 4px;
  color: var(--muted);
  font-size: 11.5px;
}
.cal-day-popover > footer {
  display: flex;
  gap: 6px;
  padding: 8px;
  border-top: 1px solid var(--line);
}
.cal-popover-day {
  flex: 0 0 auto;
  height: 30px;
  padding: 0 10px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: transparent;
  color: var(--ink2);
  font-size: 12px;
}
.cal-popover-day:hover {
  border-color: var(--accent);
  color: var(--accent);
}
.cal-popover-add {
  display: inline-flex;
  flex: 1 1 auto;
  width: auto;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 30px;
  border: 1px dashed var(--line2);
  border-radius: 7px;
  background: transparent;
  color: var(--ink2);
  font-size: 12px;
}
.cal-popover-add:hover {
  border-color: var(--accent);
  color: var(--accent);
}
.cal-body.is-snap {
  scroll-snap-type: y proximity;
}
.cal-body.is-snap :deep(.cal-week) {
  scroll-snap-align: start;
}
.cal-body.is-snap :deep(.cal-week) {
  min-height: 96px;
}
@media (max-width: 1023px) {
  .cal-day-popover {
    right: 10px !important;
    left: 10px !important;
    width: auto;
  }
}

@media (max-width: 1023px) {
  /* 手机高度同样走实测变量：日历路由没有底栏（0），任务域日历有底栏时也不会被压住 */
  .cal-shell {
    height: calc(100dvh - var(--app-topbar-h, 64px) - var(--app-bottombar-h, 0px));
  }
  /* 手机工具栏改两行：
     第一行 [日期标题][上一段/今天/下一段]，第二行 [筛选][视图][...][新增][更多]。
     用 grid + display:contents 重排，DOM 顺序保持桌面那套，桌面样式完全不受影响。 */
  .cal-head {
    display: grid;
    grid-template-columns: auto auto minmax(0, 1fr) auto auto;
    grid-template-areas:
      'title title title title nav'
      'filter view . add more';
    align-items: center;
    gap: 8px 6px;
    min-height: 0;
    padding: 8px;
  }
  .cal-head-left,
  .cal-head-right {
    display: contents;
  }
  /* 手机上没有左侧栏可展开，筛选统一走抽屉 */
  .cal-sidebar-toggle {
    display: none;
  }
  .cal-title {
    grid-area: title;
    font-size: 15px;
  }
  .cal-nav {
    grid-area: nav;
    height: 36px;
    justify-self: end;
  }
  .cal-nav button {
    min-width: 34px;
    padding: 0 8px;
  }
  .cal-nav .cal-nav-today {
    padding: 0 10px;
    font-size: 12.5px;
  }
  .cal-filter-btn {
    grid-area: filter;
  }
  .cal-view-wrap {
    grid-area: view;
  }
  .cal-add-btn {
    grid-area: add;
  }
  .cal-more-wrap {
    grid-area: more;
    justify-self: end;
  }
  /* 命中区不小于 36px，靠尺寸而不是缩字号塞进 390px */
  .cal-head .cal-icon-btn {
    width: 36px;
    height: 36px;
  }
  .cal-head .cal-text-btn {
    height: 36px;
    padding: 0 10px;
    font-size: 12.5px;
  }
  .cal-view-wrap .cal-menu {
    top: 42px;
    right: auto;
    left: 0;
  }
  .cal-more-wrap .cal-menu {
    top: 42px;
  }
  .cal-quick {
    top: 50px;
    right: 10px;
    left: 10px;
    width: auto;
  }
  .cal-stack {
    grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
    overflow-x: auto;
  }
  .cal-year {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 14px;
    padding: 12px;
  }
}
@media print {
  :global(body.cal-print-compact .cal-event .cal-ev-title),
  :global(body.cal-print-compact .cal-event .cal-ev-time),
  :global(body.cal-print-compact .cal-event .cal-ev-extra),
  :global(body.cal-print-compact .cal-lane .cal-ev-title),
  :global(body.cal-print-compact .cal-lane .cal-ev-extra),
  :global(body.cal-print-compact .cal-time .cal-block-title),
  :global(body.cal-print-compact .cal-time .cal-block-time),
  :global(body.cal-print-compact .cal-agenda-row .cal-agenda-title) {
    display: none !important;
  }
  :global(body.cal-print-compact .cal-event),
  :global(body.cal-print-compact .cal-lane) {
    height: 6px !important;
  }
  .cal-shell {
    height: auto;
  }
  .cal-head,
  .cal-sidebar,
  .cal-quick {
    display: none !important;
  }
  .cal-body {
    overflow: visible;
  }
}

/* R4a: C1 Tactile Editorial Desk calendar visual polish (preserves full-height layout & interactions) */
.cal-shell,
.cal-day-popover {
  --accent: var(--tactile-accent, #b85d3b);
  --accent-soft: var(--tactile-accent-soft, #f7eae4);
  --accent-contrast: var(--on-accent, #ffffff);
}
.cal-shell {
  background: var(--canvas-grad, var(--paper));
}
.cal-head {
  background: linear-gradient(180deg, var(--surface-top, var(--card)), var(--surface-bot, var(--card)));
  box-shadow: 0 2px 12px -6px rgba(42, 34, 24, 0.10), inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.65));
}
.cal-title {
  font-family: "Iowan Old Style", "New York", Georgia, "Songti SC", "STSong", serif;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: -0.015em;
}
@media (max-width: 1023px) {
  .cal-title { font-size: 15px; }
}
.cal-text-btn {
  border-radius: 10px;
  background: linear-gradient(180deg, var(--btn-surface-top, var(--card)), var(--btn-surface-bot, var(--paper)));
  box-shadow: inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.78)), 0 2px 0 var(--btn-lip, var(--line2)), 0 4px 10px -3px rgba(42, 34, 24, 0.08);
  transition: transform 0.14s var(--ease-tactile, ease), filter 0.15s ease, box-shadow 0.14s ease;
}
.cal-text-btn:hover {
  background: linear-gradient(180deg, var(--btn-surface-top, var(--card)), var(--btn-surface-bot, var(--paper)));
  filter: brightness(1.02);
  transform: translateY(-1px);
  box-shadow: inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.88)), 0 3px 0 var(--btn-lip, var(--line2)), 0 8px 16px -4px rgba(42, 34, 24, 0.12);
}
.cal-text-btn:active {
  transform: translateY(1.5px);
  box-shadow: inset 0 1px 2px rgba(0, 0, 0, 0.14), 0 0.5px 0 var(--btn-lip, var(--line2));
}
.cal-nav {
  border-radius: 10px;
  background: linear-gradient(180deg, var(--btn-surface-top, var(--card)), var(--btn-surface-bot, var(--paper)));
  box-shadow: inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.78)), 0 2px 0 var(--btn-lip, var(--line2)), 0 4px 10px -3px rgba(42, 34, 24, 0.08);
}
.cal-nav button:focus-visible {
  outline: 2px solid var(--tactile-accent, var(--accent));
  outline-offset: -2px;
  box-shadow: none;
}
.cal-icon-btn {
  border: 1px solid var(--line);
  border-radius: 10px;
  background: linear-gradient(180deg, var(--btn-surface-top, var(--card)), var(--btn-surface-bot, var(--paper)));
  box-shadow: inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.78)), 0 2px 0 var(--btn-lip, var(--line2)), 0 4px 10px -3px rgba(42, 34, 24, 0.08);
  transition: transform 0.14s var(--ease-tactile, ease), box-shadow 0.14s ease, color 0.14s ease;
}
.cal-icon-btn:hover {
  background: linear-gradient(180deg, var(--btn-surface-top, var(--card)), var(--btn-surface-bot, var(--paper)));
  color: var(--ink);
  transform: translateY(-1px);
  box-shadow: inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.88)), 0 3px 0 var(--btn-lip, var(--line2)), 0 8px 16px -4px rgba(42, 34, 24, 0.12);
}
.cal-icon-btn:active {
  transform: translateY(1.5px);
  box-shadow: inset 0 1px 2px rgba(0, 0, 0, 0.14), 0 0.5px 0 var(--btn-lip, var(--line2));
}
.cal-menu,
.cal-day-popover {
  border-radius: 14px;
  background: linear-gradient(180deg, var(--surface-top, var(--card)), var(--surface-bot, var(--card)));
  box-shadow: var(--card-shadow-hover);
}
.cal-filter-badge {
  background: var(--tactile-accent, #b85d3b);
  color: var(--on-accent, #ffffff);
}
@media (prefers-reduced-motion: reduce) {
  .cal-text-btn {
    transition: none !important;
    transform: none !important;
  }
}
</style>
