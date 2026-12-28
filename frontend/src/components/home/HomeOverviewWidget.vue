<template>
  <section class="ov-card" aria-label="工作台总览">
    <div class="ov-grid">
      <!-- 左侧：本月收支脉搏 + 近 14 日趋势微图（整区可点击跳转账本报表） -->
      <router-link class="ov-hero" to="/ledger/reports">
        <div class="ov-hero-top">
          <div class="ov-hero-head">
            <span>{{ monthLabel }}收支脉搏</span>
            <span class="ov-badge" :class="{ 'is-neg': monthSummary.net < 0 }">
              {{ savingRateLabel }}
            </span>
          </div>
          <div class="ov-net editorial-serif num" :class="{ 'is-neg': monthSummary.net < 0 }">
            {{ signedMoney(monthSummary.net) }}
          </div>
          <div class="ov-hero-meta num">
            <span class="is-pos">收入 ¥{{ compact(monthSummary.income) }}</span>
            <span class="is-neg">支出 ¥{{ compact(monthSummary.expense) }}</span>
            <span class="is-muted">今日 {{ todayNetLabel }}</span>
          </div>
        </div>

        <div class="ov-chart-well">
          <svg viewBox="0 0 260 64" class="ov-spark" aria-hidden="true">
            <defs>
              <linearGradient :id="gradId" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stop-color="var(--anchor-pos)" stop-opacity="0.34" />
                <stop offset="100%" stop-color="var(--anchor-pos)" stop-opacity="0" />
              </linearGradient>
            </defs>
            <path :d="sparkPaths.incomeArea" :fill="`url(#${gradId})`" />
            <path :d="sparkPaths.incomeLine" fill="none" stroke="var(--anchor-pos)" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" />
            <path :d="sparkPaths.expenseLine" fill="none" stroke="var(--anchor-accent)" stroke-width="1.8" stroke-dasharray="3 3" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
          <div class="ov-chart-foot">
            <span>{{ sparkRange.start }}</span>
            <span>近 14 日收支趋势 · 查看报表 →</span>
            <span>今日</span>
          </div>
        </div>
      </router-link>

      <!-- 右侧：2×2 深色内凹微仪表，每格独立可点击跳转 -->
      <div class="ov-tiles">
        <!-- 1. 今日任务 -->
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
              <em v-if="taskSummary.overdue > 0" class="is-neg"> · {{ taskSummary.overdue }} 逾期</em>
            </div>
            <div class="ov-tile-sub">
              {{ habitSummary.total > 0 ? `习惯打卡 ${habitSummary.done}/${habitSummary.total}` : '点击进入今日清单' }}
            </div>
          </div>
        </router-link>

        <!-- 2. 月度预算 -->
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

        <!-- 3. 本周工时 -->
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

        <!-- 4. 今日流水 -->
        <router-link class="ov-tile ov-tile-col" to="/ledger/transactions">
          <div class="ov-tile-label">
            <span>今日流水</span>
            <span class="ov-muted num">{{ todayTx.count }} 笔</span>
          </div>
          <div class="ov-tx-val num" :class="todayTx.expense > 0 ? 'is-neg' : todayTx.income > 0 ? 'is-pos' : ''">
            {{ todayTxHeadline }}
          </div>
          <div class="ov-tile-sub ov-truncate">
            {{ todayTxSub }}
          </div>
        </router-link>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { useAppStore } from '../../stores/app.js'
import { useLedgerStore } from '../../stores/ledger.js'
import { useTasksStore } from '../../stores/tasks.js'
import { useWorktimeStore } from '../../stores/worktime.js'
import { scheduledOn, dayState } from '../habits/habitUtils.js'
import { CALC } from '../../utils/calc.js'
import {
  budgetExecutions, compactMoney, dateKeyOf, hoursLabel, monthKeyOf,
  periodSummary, taskBuckets, worktimeStats
} from './homeMetrics.js'

defineProps({ editing: Boolean })

const appStore = useAppStore()
const ledgerStore = useLedgerStore()
const tasksStore = useTasksStore()
const worktimeStore = useWorktimeStore()

const gradId = `ov-grad-${Math.random().toString(36).slice(2, 8)}`
const today = new Date()
const todayKey = dateKeyOf(today)
const monthKey = monthKeyOf(today)
const monthLabel = `${today.getMonth() + 1} 月`

// 1. 本月收支 & 近 14 日趋势
const monthSummary = computed(() => periodSummary(ledgerStore.transactions, `${monthKey}-01`, `${monthKey}-31`))

const savingRateLabel = computed(() => {
  const { income, expense, net } = monthSummary.value
  if (income <= 0 && expense <= 0) return '本月暂无流水'
  if (income <= 0) return '仅支出'
  const rate = Math.round((net / income) * 100)
  return rate >= 0 ? `结余率 ${rate}%` : `超支 ${Math.abs(rate)}%`
})

const recent14 = computed(() => {
  const list = []
  for (let offset = -13; offset <= 0; offset += 1) {
    const d = new Date(today)
    d.setDate(d.getDate() + offset)
    const key = dateKeyOf(d)
    const sum = periodSummary(ledgerStore.transactions, key, key)
    list.push({ key, income: sum.income, expense: sum.expense })
  }
  return list
})

const sparkRange = computed(() => ({
  start: recent14.value[0]?.key.slice(5).replace('-', '/') || ''
}))

const sparkPaths = computed(() => {
  const rows = recent14.value
  const maxVal = Math.max(1, ...rows.map(r => Math.max(r.income, r.expense)))
  const w = 252
  const h = 48
  const xAt = i => 4 + (rows.length > 1 ? (i / (rows.length - 1)) * w : w)
  const yAt = v => 56 - Math.round((v / maxVal) * h)
  const incPts = rows.map((r, i) => `${xAt(i).toFixed(1)},${yAt(r.income)}`)
  const expPts = rows.map((r, i) => `${xAt(i).toFixed(1)},${yAt(r.expense)}`)
  const incomeLine = `M${incPts.join(' L')}`
  const expenseLine = `M${expPts.join(' L')}`
  const incomeArea = `${incomeLine} L${xAt(rows.length - 1).toFixed(1)},60 L4,60 Z`
  return { incomeLine, expenseLine, incomeArea }
})

// 2. 今日流水
const todayTx = computed(() => {
  const rows = (ledgerStore.transactions || []).filter(t => t && !t.deleted && String(t.occurredOn || '').startsWith(todayKey))
  let income = 0
  let expense = 0
  let top = null
  for (const row of rows) {
    const amt = Number(row.amount) || 0
    if (row.kind === 'INCOME') income += amt
    else if (row.kind === 'EXPENSE') {
      expense += amt
      if (!top || amt > Number(top.amount || 0)) top = row
    }
  }
  if (!top && rows.length) top = rows[0]
  return { count: rows.length, income, expense, top }
})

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
  const completedToday = (tasksStore.tasks || []).filter(t => {
    if (!t || t.deleted || t.status !== 'COMPLETED') return false
    return String(t.completedAt || t.updatedAt || '').slice(0, 10) === todayKey
  }).length
  const remaining = buckets.today.length
  const total = remaining + completedToday
  return { done: completedToday, remaining, total, overdue: buckets.overdue.length }
})

const taskRingOffset = computed(() => {
  const { done, total } = taskSummary.value
  if (total <= 0) return 0
  const ratio = Math.min(1, Math.max(0, done / total))
  return ringCircumference * (1 - ratio)
})

const habitSummary = computed(() => {
  const due = (tasksStore.habits || []).filter(h => !h.archived && scheduledOn(h, todayKey))
  const done = due.filter(h => dayState(h, tasksStore.habitLogsByHabit?.[h.id] || [], todayKey) === 'COMPLETED').length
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
  // 补齐一周 7 天（周一到周日）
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
      minutes,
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
  background: rgba(130, 212, 168, 0.16);
  color: var(--anchor-pos, #82d4a8);
  font-size: 11px;
  font-weight: 650;
}
.ov-badge.is-neg {
  background: rgba(235, 138, 122, 0.18);
  color: #ef9282;
}
.ov-net {
  margin-top: 8px;
  font-size: clamp(28px, 3vw, 36px);
  font-weight: 700;
  line-height: 1.12;
  letter-spacing: -0.02em;
  color: var(--anchor-ink, #faf7f2);
}
.ov-net.is-neg { color: #ef9282; }
.ov-hero-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
  margin-top: 8px;
  font-size: 12px;
}
.ov-hero-meta .is-pos { color: var(--anchor-pos, #82d4a8); }
.ov-hero-meta .is-neg { color: #ef9282; }
.ov-hero-meta .is-muted { color: var(--anchor-muted, #b6aea2); }

.ov-chart-well {
  padding: 10px 12px 9px;
  border: 1px solid rgba(255, 245, 232, 0.09);
  border-radius: 14px;
  background: rgba(12, 10, 8, 0.38);
  box-shadow: inset 0 2px 5px rgba(0, 0, 0, 0.36);
  transition: border-color 0.15s ease, background-color 0.15s ease;
}
.ov-spark { width: 100%; height: 58px; display: block; }
.ov-chart-foot {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-top: 4px;
  font-size: 11px;
  color: var(--anchor-muted, #b6aea2);
}

.ov-tiles {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.ov-tile {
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
.ov-tile-main .is-neg,
.ov-tx-val.is-neg,
.ov-em.is-neg { color: #ef9282; }
.ov-tx-val.is-pos,
.ov-em.is-pos { color: var(--anchor-pos, #82d4a8); }
.ov-em { color: var(--anchor-accent, #e89a7a); font-weight: 650; }
.ov-em.is-warn { color: #e9c077; }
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
  background: linear-gradient(90deg, var(--anchor-pos, #82d4a8), var(--anchor-accent, #e89a7a));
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

@media (max-width: 1024px) {
  .ov-grid { grid-template-columns: 1fr; gap: 16px; }
  .ov-hero { padding: 0 0 14px; border-right: 0; border-bottom: 1px solid rgba(255, 245, 232, 0.10); border-radius: 0; }
}
@media (max-width: 640px) {
  .ov-card { padding: 18px 16px; }
  .ov-tiles { grid-template-columns: 1fr; gap: 10px; }
}
</style>
