<template>
  <section class="ov-card" aria-label="工作台总览">
    <div class="ov-grid">
      <!-- 左侧：本月收支脉搏 + 近 14 日平滑曲线微图（整区可点击跳转账本报表） -->
      <router-link class="ov-hero" to="/ledger/reports">
        <div class="ov-hero-top">
          <div class="ov-hero-head">
            <span>{{ monthLabel }}收支脉搏</span>
            <span class="ov-badge" :class="{ 'is-neg': monthSummary.net < 0 }">
              {{ savingRateLabel }}
            </span>
          </div>
          <div class="ov-net editorial-serif num" :class="monthSummary.net < 0 ? 'is-expense' : 'is-income'">
            {{ signedMoney(monthSummary.net) }}
          </div>
          <div class="ov-hero-meta num">
            <span class="is-income">收入 ¥{{ compact(monthSummary.income) }}</span>
            <span class="is-expense">支出 ¥{{ compact(monthSummary.expense) }}</span>
            <span class="is-muted">今日 {{ todayNetLabel }}</span>
          </div>
        </div>

        <div class="ov-chart-well" @mouseleave="hoveredDayIndex = -1">
          <div class="ov-chart-head">
            <div class="ov-chart-legend">
              <span><i class="is-income"></i>收入</span>
              <span><i class="is-expense"></i>支出</span>
            </div>
            <div class="ov-chart-readout num">
              <template v-if="hoveredDay">
                <b>{{ hoveredDay.shortDate }}</b>
                <span class="is-income">收 ¥{{ compact(hoveredDay.income) }}</span>
                <span class="is-expense">支 ¥{{ compact(hoveredDay.expense) }}</span>
              </template>
              <template v-else>
                <span class="is-muted">14 日峰值 ¥{{ compact(sparkPeak) }}</span>
              </template>
            </div>
          </div>

          <svg viewBox="0 0 260 72" class="ov-spark" aria-hidden="true">
            <defs>
              <linearGradient :id="gradId" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stop-color="var(--anchor-income, #f28b7d)" stop-opacity="0.32" />
                <stop offset="100%" stop-color="var(--anchor-income, #f28b7d)" stop-opacity="0" />
              </linearGradient>
              <linearGradient :id="expGradId" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stop-color="var(--anchor-expense, #78d4a6)" stop-opacity="0.20" />
                <stop offset="100%" stop-color="var(--anchor-expense, #78d4a6)" stop-opacity="0" />
              </linearGradient>
            </defs>
            <!-- 参考网格线 -->
            <line x1="4" y1="14" x2="256" y2="14" stroke="rgba(255,248,236,0.08)" stroke-dasharray="2 3" stroke-width="1" />
            <line x1="4" y1="39" x2="256" y2="39" stroke="rgba(255,248,236,0.06)" stroke-dasharray="2 3" stroke-width="1" />
            <line x1="4" y1="64" x2="256" y2="64" stroke="rgba(255,248,236,0.12)" stroke-width="1" />
            <!-- 面积与曲线 -->
            <path :d="sparkPaths.expenseArea" :fill="`url(#${expGradId})`" />
            <path :d="sparkPaths.incomeArea" :fill="`url(#${gradId})`" />
            <path :d="sparkPaths.expenseLine" fill="none" stroke="var(--anchor-expense, #78d4a6)" stroke-width="1.9" stroke-dasharray="4 3" stroke-linecap="round" stroke-linejoin="round" />
            <path :d="sparkPaths.incomeLine" fill="none" stroke="var(--anchor-income, #f28b7d)" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" />
            <!-- 悬停指示线与数据点 -->
            <g v-if="hoveredPoint">
              <line :x1="hoveredPoint.x" y1="8" :x2="hoveredPoint.x" y2="64" stroke="rgba(255,248,236,0.28)" stroke-dasharray="2 2" stroke-width="1" />
              <circle :cx="hoveredPoint.x" :cy="hoveredPoint.expY" r="3.2" fill="var(--anchor-expense, #78d4a6)" stroke="#1e1b18" stroke-width="1.4" />
              <circle :cx="hoveredPoint.x" :cy="hoveredPoint.incY" r="3.4" fill="var(--anchor-income, #f28b7d)" stroke="#1e1b18" stroke-width="1.4" />
            </g>
            <!-- 14 日透明交互热区 -->
            <rect
              v-for="(pt, idx) in sparkPaths.points"
              :key="pt.key"
              :x="pt.hitX"
              y="0"
              :width="pt.hitW"
              height="72"
              fill="transparent"
              @mouseenter="hoveredDayIndex = idx"
            />
          </svg>
          <div class="ov-chart-foot num">
            <span v-for="tick in sparkTicks" :key="tick">{{ tick }}</span>
          </div>
        </div>
      </router-link>

      <!-- 右侧：2×2 深色内凹微仪表，每格独立可点击跳转 + 悬浮详情浮窗 -->
      <div class="ov-tiles">
        <!-- 1. 今日任务 -->
        <div
          class="ov-tile-wrap"
          @mouseenter="openPopover('tasks')"
          @mouseleave="scheduleClose('tasks')"
          @focusin="openPopover('tasks')"
          @focusout="scheduleClose('tasks')"
        >
          <router-link class="ov-tile ov-tile-row" to="/tasks/today">
            <svg width="50" height="50" viewBox="0 0 50 50" class="ov-ring" aria-hidden="true">
              <circle cx="25" cy="25" r="20" fill="none" stroke="rgba(255,248,236,0.12)" stroke-width="5" />
              <circle
                cx="25" cy="25" r="20" fill="none" stroke="var(--anchor-accent)" stroke-width="5" stroke-linecap="round"
                :stroke-dasharray="ringCircumference"
                :stroke-dashoffset="taskRingOffset"
                transform="rotate(-90 25 25)"
              />
              <text x="25" y="29" text-anchor="middle" font-size="12" font-weight="700" fill="var(--anchor-ink)" class="num">
                {{ taskSummary.done }}/{{ taskSummary.total }}
              </text>
            </svg>
            <div class="ov-tile-copy">
              <div class="ov-tile-label"><span>今日任务</span><span class="ov-arrow" aria-hidden="true">→</span></div>
              <div class="ov-tile-main">
                <template v-if="taskSummary.remaining > 0">剩 {{ taskSummary.remaining }} 项</template>
                <template v-else>今日已清零</template>
                <em v-if="taskSummary.overdue > 0" class="is-warn"> · {{ taskSummary.overdue }} 逾期</em>
              </div>
              <div class="ov-tile-sub">
                {{ habitSummary.total > 0 ? `习惯打卡 ${habitSummary.done}/${habitSummary.total}` : '点击进入今日清单' }}
              </div>
            </div>
          </router-link>

          <Transition name="ov-pop">
            <div v-if="activePopover === 'tasks'" class="ov-popover" role="tooltip">
              <div class="ov-pop-head">
                <b>今日任务</b>
                <span class="num">{{ taskSummary.done }}/{{ taskSummary.total }} 已完成</span>
              </div>
              <ul v-if="todayTaskPreview.length" class="ov-pop-list">
                <li v-for="t in todayTaskPreview" :key="t.id" :class="{ 'is-done': t.done }">
                  <i class="ov-pop-dot" :class="t.done ? 'is-done' : t.overdue ? 'is-warn' : 'is-active'"></i>
                  <span class="ov-pop-title">{{ t.title }}</span>
                  <small v-if="t.overdue && !t.done" class="is-warn">逾期</small>
                  <small v-else-if="t.done" class="ov-muted">完成</small>
                </li>
              </ul>
              <p v-else class="ov-pop-empty">今日暂无待办任务</p>
              <div v-if="taskSummary.total > todayTaskPreview.length" class="ov-pop-more">
                还有 {{ taskSummary.total - todayTaskPreview.length }} 项 · 点击卡片查看全部
              </div>
            </div>
          </Transition>
        </div>

        <!-- 2. 月度预算 -->
        <div class="ov-tile-wrap">
          <router-link class="ov-tile ov-tile-col" to="/ledger">
            <div class="ov-tile-label">
              <span>预算执行</span>
              <span class="ov-em num" :class="budgetTone">{{ budgetPercentLabel }}</span>
            </div>
            <div class="ov-bar-track">
              <div class="ov-bar-fill" :class="budgetTone" :style="{ width: `${budgetWidth}%` }"></div>
            </div>
            <div class="ov-tile-foot num">
              <template v-if="budgetMain">
                <span>{{ budgetMain.remaining >= 0 ? `剩 ¥${compact(budgetMain.remaining)}` : `超支 ¥${compact(Math.abs(budgetMain.remaining))}` }}</span>
                <span class="ov-muted">日均 ¥{{ compact(dailyBudgetAllowance) }}</span>
              </template>
              <template v-else>
                <span class="ov-muted">本月未设预算</span>
                <span class="ov-em">去设定 →</span>
              </template>
            </div>
          </router-link>
        </div>

        <!-- 3. 本周工时 -->
        <div
          class="ov-tile-wrap"
          @mouseenter="openPopover('worktime')"
          @mouseleave="scheduleClose('worktime')"
          @focusin="openPopover('worktime')"
          @focusout="scheduleClose('worktime')"
        >
          <router-link class="ov-tile ov-tile-col" to="/punch">
            <div class="ov-tile-label">
              <span>本周工时</span>
              <span class="ov-em num" :class="{ 'is-pos': todayWorkHours > 0 }">
                {{ todayWorkHours > 0 ? `今日 ${todayWorkHours}h` : '今日未打卡' }}
              </span>
            </div>
            <div class="ov-bars" aria-hidden="true">
              <div
                v-for="bar in weekBars"
                :key="bar.key"
                class="ov-bar-col"
                :class="{ 'is-today': bar.isToday, 'is-ot': bar.overtime, 'is-empty': bar.minutes === 0 }"
                :style="{ height: `${bar.height}%` }"
              ></div>
            </div>
            <div class="ov-tile-foot num">
              <span class="ov-muted">累计 {{ weekHoursLabel }}h</span>
              <span :class="weekStats.overtimeMin > 0 ? 'ov-em' : 'ov-muted'">
                {{ weekStats.overtimeMin > 0 ? `加班 +${hoursLabel(weekStats.overtimeMin)}h` : '正常节奏' }}
              </span>
            </div>
          </router-link>

          <Transition name="ov-pop">
            <div v-if="activePopover === 'worktime'" class="ov-popover ov-popover-top" role="tooltip">
              <div class="ov-pop-head">
                <b>本周工时</b>
                <span class="num">累计 {{ weekHoursLabel }}h</span>
              </div>
              <ul class="ov-pop-list ov-pop-week">
                <li v-for="bar in weekBars" :key="bar.key" :class="{ 'is-today': bar.isToday }">
                  <span class="ov-pop-day">{{ bar.weekday }} <small>{{ bar.shortDate }}</small></span>
                  <span class="ov-pop-val num" :class="{ 'is-ot': bar.overtime, 'ov-muted': bar.minutes === 0 }">
                    {{ bar.minutes > 0 ? `${bar.hoursText}h` : '未打卡' }}
                    <em v-if="bar.overtimeMin > 0" class="ov-pop-ot">+{{ hoursLabel(bar.overtimeMin) }}h</em>
                  </span>
                </li>
              </ul>
            </div>
          </Transition>
        </div>

        <!-- 4. 今日流水 -->
        <div
          class="ov-tile-wrap"
          @mouseenter="openPopover('tx')"
          @mouseleave="scheduleClose('tx')"
          @focusin="openPopover('tx')"
          @focusout="scheduleClose('tx')"
        >
          <router-link class="ov-tile ov-tile-col" to="/ledger/transactions">
            <div class="ov-tile-label">
              <span>今日流水</span>
              <span class="ov-muted num">{{ todayTx.count }} 笔</span>
            </div>
            <div class="ov-tx-val num" :class="todayTx.expense > 0 ? 'is-expense' : todayTx.income > 0 ? 'is-income' : ''">
              {{ todayTxHeadline }}
            </div>
            <div class="ov-tile-sub ov-truncate">
              {{ todayTxSub }}
            </div>
          </router-link>

          <Transition name="ov-pop">
            <div v-if="activePopover === 'tx'" class="ov-popover ov-popover-top ov-popover-right" role="tooltip">
              <div class="ov-pop-head">
                <b>今日流水</b>
                <span class="num">{{ todayTx.count }} 笔</span>
              </div>
              <ul v-if="todayTxPreview.length" class="ov-pop-list">
                <li v-for="row in todayTxPreview" :key="row.id">
                  <span class="ov-pop-title">{{ row.label }}</span>
                  <strong class="ov-pop-amt num" :class="row.tone">{{ row.amountText }}</strong>
                </li>
              </ul>
              <p v-else class="ov-pop-empty">今日暂无记账流水</p>
              <div v-if="todayTx.rows.length > todayTxPreview.length" class="ov-pop-more">
                还有 {{ todayTx.rows.length - todayTxPreview.length }} 笔 · 点击卡片查看全部
              </div>
            </div>
          </Transition>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'
import { useAppStore } from '../../stores/app.js'
import { useLedgerStore } from '../../stores/ledger.js'
import { useTasksStore } from '../../stores/tasks.js'
import { useWorktimeStore } from '../../stores/worktime.js'
import { scheduledOn, dayState } from '../habits/habitUtils.js'
import { CALC } from '../../utils/calc.js'
import {
  budgetExecutions, compactMoney, completedTasksOnDay, dateKeyOf, hoursLabel, monthKeyOf,
  periodSummary, taskBuckets, worktimeStats
} from './homeMetrics.js'

defineProps({ editing: Boolean })

const appStore = useAppStore()
const ledgerStore = useLedgerStore()
const tasksStore = useTasksStore()
const worktimeStore = useWorktimeStore()

const gradId = `ov-grad-${Math.random().toString(36).slice(2, 8)}`
const expGradId = `ov-exp-grad-${Math.random().toString(36).slice(2, 8)}`
const today = new Date()
const todayKey = dateKeyOf(today)
const monthKey = monthKeyOf(today)
const monthLabel = `${today.getMonth() + 1} 月`
const WEEKDAY_NAMES = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

// 悬浮浮窗状态（桌面悬停/键盘聚焦展示，延迟 120ms 防抖关闭）
const activePopover = ref('')
let closeTimer = null

function openPopover(key) {
  if (closeTimer) {
    clearTimeout(closeTimer)
    closeTimer = null
  }
  activePopover.value = key
}

function scheduleClose(key) {
  if (closeTimer) clearTimeout(closeTimer)
  closeTimer = setTimeout(() => {
    if (activePopover.value === key) activePopover.value = ''
    closeTimer = null
  }, 120)
}

onBeforeUnmount(() => {
  if (closeTimer) clearTimeout(closeTimer)
})

// 单调平滑三次贝塞尔路径（防止 0 基线处下凹过冲）
function smoothCurvePath(points, minY = 6, maxY = 58) {
  if (!points.length) return ''
  if (points.length === 1) return `M${points[0].x.toFixed(1)},${points[0].y.toFixed(1)}`
  const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v))
  let d = `M${points[0].x.toFixed(1)},${points[0].y.toFixed(1)}`
  for (let i = 0; i < points.length - 1; i += 1) {
    const p0 = points[Math.max(0, i - 1)]
    const p1 = points[i]
    const p2 = points[i + 1]
    const p3 = points[Math.min(points.length - 1, i + 2)]
    const tension = 0.22
    const cp1x = p1.x + (p2.x - p0.x) * tension
    const cp1y = clamp(p1.y + (p2.y - p0.y) * tension, minY, maxY)
    const cp2x = p2.x - (p3.x - p1.x) * tension
    const cp2y = clamp(p2.y - (p3.y - p1.y) * tension, minY, maxY)
    d += ` C${cp1x.toFixed(1)},${cp1y.toFixed(1)} ${cp2x.toFixed(1)},${cp2y.toFixed(1)} ${p2.x.toFixed(1)},${p2.y.toFixed(1)}`
  }
  return d
}

// 1. 本月收支 & 近 14 日趋势
const monthSummary = computed(() => periodSummary(ledgerStore.transactions, `${monthKey}-01`, `${monthKey}-31`))

const savingRateLabel = computed(() => {
  const { income, expense, net } = monthSummary.value
  if (income <= 0 && expense <= 0) return '本月暂无流水'
  if (income <= 0) return '仅支出'
  const rate = Math.round((net / income) * 100)
  return rate >= 0 ? `结余率 ${rate}%` : `超支 ${Math.abs(rate)}%`
})

const hoveredDayIndex = ref(-1)

const recent14 = computed(() => {
  const list = []
  for (let offset = -13; offset <= 0; offset += 1) {
    const d = new Date(today)
    d.setDate(d.getDate() + offset)
    const key = dateKeyOf(d)
    const sum = periodSummary(ledgerStore.transactions, key, key)
    list.push({
      key,
      shortDate: offset === 0 ? '今日' : key.slice(5).replace('-', '/'),
      income: sum.income,
      expense: sum.expense
    })
  }
  return list
})

const sparkPeak = computed(() => Math.max(0, ...recent14.value.map(r => Math.max(r.income, r.expense))))

const sparkTicks = computed(() => {
  const rows = recent14.value
  if (rows.length < 14) return []
  return [rows[0].shortDate, rows[4].shortDate, rows[9].shortDate, '今日']
})

const hoveredDay = computed(() => hoveredDayIndex.value >= 0 ? recent14.value[hoveredDayIndex.value] || null : null)

const sparkPaths = computed(() => {
  const rows = recent14.value
  const maxVal = Math.max(1, ...rows.map(r => Math.max(r.income, r.expense)))
  const w = 252
  const h = 48
  const baseY = 64
  const step = rows.length > 1 ? w / (rows.length - 1) : w
  const xAt = i => 4 + (rows.length > 1 ? i * step : w)
  const yAt = v => baseY - (v / maxVal) * h
  const incPts = rows.map((r, i) => ({ x: xAt(i), y: yAt(r.income) }))
  const expPts = rows.map((r, i) => ({ x: xAt(i), y: yAt(r.expense) }))
  const incomeLine = smoothCurvePath(incPts, 10, baseY)
  const expenseLine = smoothCurvePath(expPts, 10, baseY)
  const endX = xAt(rows.length - 1).toFixed(1)
  const incomeArea = `${incomeLine} L${endX},${baseY} L4,${baseY} Z`
  const expenseArea = `${expenseLine} L${endX},${baseY} L4,${baseY} Z`
  const points = rows.map((r, i) => ({
    key: r.key,
    x: Number(xAt(i).toFixed(1)),
    incY: Number(yAt(r.income).toFixed(1)),
    expY: Number(yAt(r.expense).toFixed(1)),
    hitX: Number(Math.max(0, xAt(i) - step / 2).toFixed(1)),
    hitW: Number(step.toFixed(1))
  }))
  return { incomeLine, expenseLine, incomeArea, expenseArea, points }
})

const hoveredPoint = computed(() => hoveredDayIndex.value >= 0 ? sparkPaths.value.points[hoveredDayIndex.value] || null : null)

// 2. 今日流水
const todayTx = computed(() => {
  const rows = (ledgerStore.transactions || []).filter(t => t && !t.deleted && String(t.occurredOn || '').startsWith(todayKey))
  let income = 0
  let expense = 0
  let top = null
  for (const row of rows) {
    const amt = Number(row.amount) || 0
    if (row.kind === 'INCOME' || row.kind === 'BORROW_IN' || row.kind === 'COLLECT_DEBT') income += amt
    else if (row.kind === 'EXPENSE' || row.kind === 'LEND_OUT' || row.kind === 'REPAY_DEBT') {
      expense += amt
      if (!top || amt > Number(top.amount || 0)) top = row
    }
  }
  if (!top && rows.length) top = rows[0]
  return { count: rows.length, income, expense, top, rows }
})

const todayTxPreview = computed(() => todayTx.value.rows.slice(0, 6).map(row => {
  const isIn = ['INCOME', 'BORROW_IN', 'COLLECT_DEBT'].includes(row.kind)
  const isOut = ['EXPENSE', 'LEND_OUT', 'REPAY_DEBT'].includes(row.kind)
  const label = row.note || row.categoryName || row.payee || (isIn ? '收入' : isOut ? '支出' : '转账')
  const sign = isIn ? '+' : isOut ? '−' : ''
  return {
    id: row.id || `${row.occurredOn}-${row.amount}-${label}`,
    label,
    tone: isIn ? 'is-income' : isOut ? 'is-expense' : 'ov-muted',
    amountText: `${sign}¥${exactMoney(row.amount)}`
  }
}))

const todayNetLabel = computed(() => {
  const { income, expense } = todayTx.value
  if (expense > 0) return `-¥${compact(expense)}`
  if (income > 0) return `+¥${compact(income)}`
  return '¥0'
})

const todayTxHeadline = computed(() => {
  const { income, expense } = todayTx.value
  if (expense > 0) return `-¥${exactMoney(expense)}`
  if (income > 0) return `+¥${exactMoney(income)}`
  return '¥0.00'
})

const todayTxSub = computed(() => {
  const top = todayTx.value.top
  if (!top) return '今日暂无记账 · 点击记一笔 →'
  const label = top.note || top.categoryName || (top.kind === 'INCOME' ? '收入' : '支出')
  return `最大一笔 · ${label} ¥${exactMoney(top.amount)}`
})

// 3. 今日任务 & 习惯
const ringCircumference = 2 * Math.PI * 20
const taskSummary = computed(() => {
  const buckets = taskBuckets(tasksStore.tasks, today)
  const completedTodayList = completedTasksOnDay(tasksStore.tasks, today)
  const overdueList = buckets.overdue || []
  const todayIds = new Set(buckets.today.map(t => t.id))
  const pendingList = [...overdueList.filter(t => !todayIds.has(t.id)), ...buckets.today]
  const remaining = pendingList.length
  const total = remaining + completedTodayList.length
  return {
    done: completedTodayList.length,
    remaining,
    total,
    overdue: overdueList.length,
    pendingList,
    overdueSet: new Set(overdueList.map(t => t.id)),
    completedList: completedTodayList
  }
})

const todayTaskPreview = computed(() => {
  const pending = taskSummary.value.pendingList.map(t => ({
    id: t.id,
    title: t.title || '未命名任务',
    done: false,
    overdue: taskSummary.value.overdueSet.has(t.id)
  }))
  const done = taskSummary.value.completedList.map(t => ({
    id: t.id,
    title: t.title || '未命名任务',
    done: true,
    overdue: false
  }))
  return [...pending, ...done].slice(0, 6)
})

const taskRingOffset = computed(() => {
  const { done, total } = taskSummary.value
  if (total <= 0) return 0
  const ratio = Math.min(1, Math.max(0, done / total))
  return ringCircumference * (1 - ratio)
})

const habitSummary = computed(() => {
  const due = (tasksStore.habits || []).filter(h => !h.deleted && !h.archived && scheduledOn(h, todayKey))
  const done = due.filter(h => dayState(h, tasksStore.habitCheckins, todayKey, todayKey) === 'done').length
  return { done, total: due.length }
})

// 4. 月度预算
const budgetMain = computed(() => {
  const rows = budgetExecutions(ledgerStore.budgets, ledgerStore.transactions, ledgerStore.categories, monthKey)
  return rows.find(r => r.total) || rows[0] || null
})

const budgetPercent = computed(() => budgetMain.value ? Math.round(budgetMain.value.ratio * 100) : 0)
const budgetWidth = computed(() => Math.min(100, Math.max(budgetMain.value && budgetPercent.value > 0 ? 4 : 0, budgetPercent.value)))
const budgetPercentLabel = computed(() => budgetMain.value ? `已用 ${budgetPercent.value}%` : '未设定')
const budgetTone = computed(() => {
  if (!budgetMain.value) return 'is-muted'
  if (budgetPercent.value >= 100) return 'is-neg'
  if (budgetPercent.value >= 80) return 'is-warn'
  return ''
})

const dailyBudgetAllowance = computed(() => {
  if (!budgetMain.value || budgetMain.value.remaining <= 0) return 0
  const totalDays = CALC.daysInMonth(monthKey)
  const daysLeft = Math.max(1, totalDays - today.getDate() + 1)
  return budgetMain.value.remaining / daysLeft
})

// 5. 本周工时（周一至周日 7 柱）
const weekStats = computed(() => worktimeStats({
  records: worktimeStore.records || {},
  settings: worktimeStore.settings || {},
  holidays: appStore.holidays || {},
  range: 'week',
  today
}))

const weekHoursLabel = computed(() => hoursLabel(weekStats.value.totalMin))

const weekBars = computed(() => {
  const keys = CALC.weekKeysTo(today)
  const start = new Date(`${keys[0]}T00:00:00`)
  const full7 = Array.from({ length: 7 }, (_, i) => {
    const d = new Date(start)
    d.setDate(start.getDate() + i)
    return dateKeyOf(d)
  })
  const std = Math.max(60, weekStats.value.standardMin || 480)
  const records = worktimeStore.records || {}
  const settings = worktimeStore.settings || {}
  const mins = full7.map(key => CALC.actualMin(records[key], settings))
  const maxMin = Math.max(std, ...mins)
  return full7.map((key, idx) => {
    const minutes = mins[idx]
    return {
      key,
      weekday: WEEKDAY_NAMES[idx] || '',
      shortDate: key.slice(5).replace('-', '/'),
      minutes,
      hoursText: minutes > 0 ? Number((minutes / 60).toFixed(1)) : '0',
      overtimeMin: Math.max(0, minutes - std),
      isToday: key === todayKey,
      overtime: minutes > std,
      height: minutes > 0 ? Math.max(20, Math.round((minutes / maxMin) * 100)) : 16
    }
  })
})

const todayWorkHours = computed(() => {
  const rec = weekBars.value.find(b => b.isToday)
  return rec && rec.minutes > 0 ? Number((rec.minutes / 60).toFixed(1)) : 0
})

function compact(value) { return compactMoney(value) }
function exactMoney(value) {
  return Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
function signedMoney(value) {
  const num = Number(value) || 0
  const prefix = num > 0 ? '+' : num < 0 ? '−' : ''
  return `${prefix}¥${compactMoney(Math.abs(num))}`
}
</script>

<style scoped>
.ov-card {
  position: relative;
  z-index: 6;
  padding: 22px 24px;
  border: 1px solid rgba(255, 245, 232, 0.11);
  border-radius: var(--card-radius, 20px);
  background:
    radial-gradient(58% 92% at 10% 0%, var(--anchor-glow, rgba(235, 156, 120, 0.24)), transparent 64%),
    linear-gradient(180deg, var(--anchor-bg, #2b2722) 0%, var(--anchor-bg-2, #1e1b18) 100%);
  color: var(--anchor-ink, #faf7f2);
  box-shadow:
    0 2px 4px rgba(0, 0, 0, 0.22),
    0 16px 36px -10px rgba(24, 18, 12, 0.36),
    inset 0 1px 0 rgba(255, 248, 236, 0.12),
    inset 0 -3px 0 var(--anchor-lip, #12100e);
}
.ov-grid {
  display: grid;
  grid-template-columns: minmax(0, 5fr) minmax(0, 7fr);
  gap: 20px;
  align-items: stretch;
}
.ov-hero {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 14px;
  padding: 4px 18px 4px 2px;
  border-right: 1px solid rgba(255, 245, 232, 0.10);
  color: inherit;
  text-decoration: none;
  border-radius: 12px;
  transition: opacity 0.15s ease;
}
.ov-hero:hover .ov-chart-well {
  border-color: rgba(238, 165, 136, 0.38);
  background: rgba(255, 248, 236, 0.04);
}
.ov-hero-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: 12px;
  color: var(--anchor-muted, #b6aea2);
}
.ov-badge {
  padding: 2px 9px;
  border-radius: 999px;
  background: rgba(242, 139, 125, 0.16);
  color: var(--anchor-income, #f28b7d);
  font-size: 11px;
  font-weight: 650;
}
.ov-badge.is-neg {
  background: rgba(120, 212, 166, 0.16);
  color: var(--anchor-expense, #78d4a6);
}
.ov-net {
  margin-top: 8px;
  font-size: clamp(28px, 3vw, 36px);
  font-weight: 700;
  line-height: 1.12;
  letter-spacing: -0.02em;
  color: var(--anchor-ink, #faf7f2);
}
.ov-net.is-income { color: var(--anchor-ink, #faf7f2); }
.ov-net.is-expense { color: var(--anchor-expense, #78d4a6); }
.ov-hero-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
  margin-top: 8px;
  font-size: 12px;
}
.ov-hero-meta .is-income { color: var(--anchor-income, #f28b7d); }
.ov-hero-meta .is-expense { color: var(--anchor-expense, #78d4a6); }
.ov-hero-meta .is-muted { color: var(--anchor-muted, #b6aea2); }

.ov-chart-well {
  padding: 10px 12px 9px;
  border: 1px solid rgba(255, 245, 232, 0.09);
  border-radius: 14px;
  background: rgba(12, 10, 8, 0.38);
  box-shadow: inset 0 2px 5px rgba(0, 0, 0, 0.36);
  transition: border-color 0.15s ease, background-color 0.15s ease;
}
.ov-chart-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 4px;
  font-size: 11px;
}
.ov-chart-legend {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  color: var(--anchor-muted, #b6aea2);
}
.ov-chart-legend span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.ov-chart-legend i {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
}
.ov-chart-legend i.is-income { background: var(--anchor-income, #f28b7d); }
.ov-chart-legend i.is-expense { background: var(--anchor-expense, #78d4a6); }
.ov-chart-readout {
  display: inline-flex;
  align-items: baseline;
  gap: 7px;
  font-size: 11px;
  color: var(--anchor-ink, #faf7f2);
}
.ov-chart-readout b { font-weight: 650; }
.ov-chart-readout .is-income { color: var(--anchor-income, #f28b7d); }
.ov-chart-readout .is-expense { color: var(--anchor-expense, #78d4a6); }
.ov-chart-readout .is-muted { color: var(--anchor-muted, #b6aea2); }
.ov-spark { width: 100%; height: 64px; display: block; }
.ov-chart-foot {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-top: 3px;
  font-size: 10.5px;
  color: var(--anchor-muted, #b6aea2);
}

.ov-tiles {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.ov-tile-wrap {
  position: relative;
  min-width: 0;
  display: flex;
}
.ov-tile {
  flex: 1;
  min-width: 0;
  padding: 14px 15px;
  border: 1px solid rgba(255, 245, 232, 0.09);
  border-radius: 15px;
  background: rgba(12, 10, 8, 0.38);
  box-shadow: inset 0 2px 5px rgba(0, 0, 0, 0.34);
  color: var(--anchor-ink, #faf7f2);
  text-decoration: none;
  transition: border-color 0.15s ease, background-color 0.15s ease;
}
.ov-tile:hover {
  border-color: rgba(238, 165, 136, 0.42);
  background: rgba(255, 248, 236, 0.05);
}
.ov-tile:focus-visible,
.ov-hero:focus-visible {
  outline: 2px solid var(--anchor-accent, #e89a7a);
  outline-offset: 2px;
}
.ov-tile-row { display: flex; align-items: center; gap: 13px; }
.ov-tile-col { display: flex; flex-direction: column; justify-content: space-between; gap: 8px; }
.ov-ring { flex: 0 0 auto; }
.ov-tile-copy { min-width: 0; flex: 1; display: flex; flex-direction: column; gap: 3px; }
.ov-tile-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
  color: var(--anchor-muted, #b6aea2);
}
.ov-arrow { opacity: 0.7; }
.ov-tile-main { font-size: 14px; font-weight: 700; color: var(--anchor-ink, #faf7f2); }
.ov-tile-main em { font-style: normal; }
.ov-tile-main .is-warn,
.ov-em.is-warn { color: #e9c077; }
.ov-em.is-neg { color: #ef9282; }
.ov-em.is-pos { color: var(--anchor-pos, #82d4a8); }
.ov-em { color: var(--anchor-accent, #e89a7a); font-weight: 650; }
.ov-tx-val.is-income,
.ov-pop-amt.is-income { color: var(--anchor-income, #f28b7d); }
.ov-tx-val.is-expense,
.ov-pop-amt.is-expense { color: var(--anchor-expense, #78d4a6); }
.ov-em.is-muted,
.ov-muted,
.ov-tile-sub { color: var(--anchor-muted, #b6aea2); font-size: 11.5px; }
.ov-truncate { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

.ov-bar-track {
  height: 9px;
  border-radius: 999px;
  background: rgba(255, 248, 236, 0.10);
  overflow: hidden;
}
.ov-bar-fill {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, var(--anchor-expense, #78d4a6), var(--anchor-accent, #e89a7a));
}
.ov-bar-fill.is-warn { background: linear-gradient(90deg, #e9c077, var(--anchor-accent, #e89a7a)); }
.ov-bar-fill.is-neg { background: #ef9282; }

.ov-bars {
  display: flex;
  align-items: flex-end;
  gap: 5px;
  height: 30px;
}
.ov-bar-col {
  flex: 1;
  border-radius: 4px 4px 2px 2px;
  background: rgba(255, 248, 236, 0.24);
}
.ov-bar-col.is-ot { background: var(--anchor-accent, #e89a7a); }
.ov-bar-col.is-today { background: var(--anchor-pos, #82d4a8); }
.ov-bar-col.is-empty { background: rgba(255, 248, 236, 0.08); }

.ov-tx-val {
  font-size: 18px;
  font-weight: 700;
  line-height: 1.2;
  color: var(--anchor-ink, #faf7f2);
}
.ov-tile-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 11.5px;
}

/* 悬浮详情浮窗 */
.ov-popover {
  position: absolute;
  z-index: 40;
  top: calc(100% + 10px);
  left: 0;
  width: min(292px, calc(100vw - 36px));
  padding: 13px 14px;
  border: 1px solid rgba(255, 245, 232, 0.16);
  border-radius: 14px;
  background: rgba(30, 26, 22, 0.96);
  backdrop-filter: blur(14px);
  color: var(--anchor-ink, #faf7f2);
  box-shadow: 0 18px 42px -12px rgba(0, 0, 0, 0.56), inset 0 1px 0 rgba(255, 248, 236, 0.12);
  pointer-events: none;
}
.ov-popover-top {
  top: auto;
  bottom: calc(100% + 10px);
}
.ov-popover-right {
  left: auto;
  right: 0;
}
.ov-pop-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  padding-bottom: 8px;
  margin-bottom: 8px;
  border-bottom: 1px solid rgba(255, 245, 232, 0.10);
  font-size: 12px;
}
.ov-pop-head b { font-size: 12.5px; color: var(--anchor-ink, #faf7f2); }
.ov-pop-head span { font-size: 11px; color: var(--anchor-muted, #b6aea2); }
.ov-pop-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.ov-pop-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
  line-height: 1.35;
}
.ov-pop-list li.is-done .ov-pop-title {
  text-decoration: line-through;
  color: var(--anchor-muted, #b6aea2);
}
.ov-pop-list li.is-today {
  padding: 3px 6px;
  margin: -3px -6px;
  border-radius: 7px;
  background: rgba(255, 248, 236, 0.08);
}
.ov-pop-dot {
  flex: 0 0 6px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
}
.ov-pop-dot.is-active { background: var(--anchor-accent, #e89a7a); }
.ov-pop-dot.is-done { background: var(--anchor-pos, #82d4a8); }
.ov-pop-dot.is-warn { background: #e9c077; }
.ov-pop-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--anchor-ink, #faf7f2);
}
.ov-pop-day {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  color: var(--anchor-ink, #faf7f2);
}
.ov-pop-day small {
  color: var(--anchor-muted, #b6aea2);
  font-size: 11px;
}
.ov-pop-val {
  font-weight: 650;
  color: var(--anchor-ink, #faf7f2);
}
.ov-pop-val.is-ot { color: var(--anchor-accent, #e89a7a); }
.ov-pop-ot {
  margin-left: 5px;
  font-style: normal;
  font-size: 11px;
  color: var(--anchor-accent, #e89a7a);
}
.ov-pop-amt {
  flex: 0 0 auto;
  font-size: 12px;
  font-weight: 650;
}
.ov-pop-empty {
  margin: 4px 0 2px;
  font-size: 12px;
  color: var(--anchor-muted, #b6aea2);
}
.ov-pop-more {
  margin-top: 8px;
  padding-top: 7px;
  border-top: 1px dashed rgba(255, 245, 232, 0.10);
  font-size: 11px;
  color: var(--anchor-muted, #b6aea2);
}

.ov-pop-enter-active,
.ov-pop-leave-active {
  transition: opacity 0.14s ease, transform 0.14s var(--ease-tactile, ease);
}
.ov-pop-enter-from,
.ov-pop-leave-to {
  opacity: 0;
  transform: translateY(4px);
}

@media (max-width: 1024px) {
  .ov-grid { grid-template-columns: 1fr; gap: 16px; }
  .ov-hero { padding: 0 0 14px; border-right: 0; border-bottom: 1px solid rgba(255, 245, 232, 0.10); border-radius: 0; }
}
@media (max-width: 640px) {
  .ov-card { padding: 18px 16px; }
  .ov-tiles { grid-template-columns: 1fr; gap: 10px; }
  .ov-popover { display: none; }
}
</style>
