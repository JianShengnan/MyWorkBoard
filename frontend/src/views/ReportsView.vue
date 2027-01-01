<template>
  <div class="reports-page">
    <header class="hero no-print">
      <div class="hero-top">
        <div class="hero-label">{{ period === 'MONTH' ? '月度总览' : '每周总览' }}</div>
        <div class="hero-tabs">
          <button type="button" :class="{ active: period === 'WEEK' }" @click="switchPeriod('WEEK')">周报</button>
          <button type="button" :class="{ active: period === 'MONTH' }" @click="switchPeriod('MONTH')">月报</button>
        </div>
      </div>
      <h1 class="editorial-serif">{{ headline }}</h1>
      <p class="hero-sub">
        {{ label }}<template v-if="report?.partial"> · 本期进行中，统计截至今天</template>
      </p>
      <div class="hero-actions">
        <button class="hero-btn" type="button" @click="shift(-1)">上一{{ unit }}</button>
        <button class="hero-btn" type="button" :disabled="isCurrent" @click="shift(1)">下一{{ unit }}</button>
        <button class="hero-btn" type="button" :disabled="loading" @click="reload">刷新</button>
        <button class="hero-btn" type="button" @click="exportPdf">导出 PDF</button>
      </div>
    </header>

    <p v-if="error" class="hint error no-print">{{ error }}</p>

    <template v-if="report">
      <section class="summary">
        <div class="section-head">
          <h2>本期总结</h2>
          <button v-if="summary.content" class="mini-btn no-print" type="button" :disabled="summaryBusy"
            @click="regenerate">{{ summaryBusy ? '重新生成中…' : '重新生成' }}</button>
        </div>
        <p v-if="summary.content" class="summary-text">{{ summary.content }}</p>
        <p v-else-if="summaryBusy" class="summary-text placeholder">正在根据本期数据生成总结…</p>
        <p v-else class="summary-text placeholder">
          还没有总结。<button class="link-btn no-print" type="button" @click="regenerate">立即生成</button>
        </p>
      </section>

      <section class="kpi-grid">
        <div v-for="item in kpis" :key="item.label" class="kpi">
          <span class="kpi-label">{{ item.label }}</span>
          <b class="kpi-value editorial-serif num">{{ item.value }}</b>
          <span class="kpi-note">
            {{ item.note }}
            <i v-if="item.delta !== null" :class="['delta', item.delta >= 0 ? 'up' : 'down']">
              {{ item.delta >= 0 ? '+' : '' }}{{ item.delta }}%
            </i>
          </span>
        </div>
      </section>

      <section class="block">
        <div class="section-head">
          <h2>任务</h2>
          <span class="section-note">按完成时间统计，含重复任务的每日实例</span>
        </div>
        <div class="chart-row">
          <div ref="taskChart" class="chart"></div>
          <ul class="bar-list">
            <li v-for="row in report.taskLists" :key="row.label">
              <span class="bar-name">{{ row.label }}</span>
              <span class="bar-track"><i :style="{ width: percent(row.value, maxTask) }"></i></span>
              <span class="bar-value">{{ row.value }}</span>
            </li>
            <li v-if="!report.taskLists.length" class="hint">本期没有完成的任务</li>
          </ul>
        </div>
        <ul v-if="report.taskItems.length" class="item-list">
          <li v-for="(item, index) in report.taskItems" :key="index" @click="go(item.link)">
            <span class="item-title">{{ item.title }}</span>
            <span class="item-meta">{{ item.meta }}</span>
          </li>
        </ul>
        <router-link class="more-link no-print" to="/tasks/all">去任务列表 →</router-link>
      </section>

      <section class="block">
        <div class="section-head">
          <h2>支出</h2>
          <span class="section-note">只统计支出与收入，账户间转账已排除</span>
        </div>
        <div class="chart-row">
          <div ref="expenseChart" class="chart"></div>
          <ul class="bar-list">
            <li v-for="row in report.expenseCategories" :key="row.label">
              <span class="bar-name">{{ row.label }}</span>
              <span class="bar-track"><i :style="{ width: percent(row.value, maxExpense) }"></i></span>
              <span class="bar-value">¥{{ money(row.value) }}</span>
            </li>
            <li v-if="!report.expenseCategories.length" class="hint">本期没有支出记录</li>
          </ul>
        </div>
        <ul v-if="report.expenseItems.length" class="item-list">
          <li v-for="(item, index) in report.expenseItems" :key="index" @click="go(item.link)">
            <span class="item-title">{{ item.title }}</span>
            <span class="item-note">{{ item.note }}</span>
            <span class="item-meta">{{ item.meta }}</span>
          </li>
        </ul>
        <router-link class="more-link no-print" to="/ledger/transactions">去账本流水 →</router-link>
      </section>

      <section class="block">
        <div class="section-head">
          <h2>工时</h2>
          <span class="section-note">净工时 = 起止时间 − 午休 − 其他休息</span>
        </div>
        <div ref="workChart" class="chart wide"></div>
        <ul v-if="report.workItems.length" class="item-list compact">
          <li v-for="(item, index) in report.workItems" :key="index" @click="go(item.link)">
            <span class="item-title">{{ item.title }}</span>
            <span class="item-note">{{ item.note }}</span>
            <span class="item-meta">{{ item.meta }}</span>
          </li>
        </ul>
        <router-link class="more-link no-print" to="/records">去工时记录 →</router-link>
      </section>

      <section class="block">
        <div class="section-head">
          <h2>习惯</h2>
          <span class="section-note">只统计打卡记录，未记录的不计入分母</span>
        </div>
        <div class="chart-row">
          <div ref="habitChart" class="chart"></div>
          <ul class="bar-list">
            <li v-for="row in report.habitStats" :key="row.label">
              <span class="bar-name">{{ row.label }}</span>
              <span class="bar-track"><i :style="{ width: percent(row.value, maxHabit) }"></i></span>
              <span class="bar-value">{{ row.value }} / {{ row.count }}</span>
            </li>
            <li v-if="!report.habitStats.length" class="hint">本期没有打卡记录</li>
          </ul>
        </div>
      </section>

      <section class="block">
        <div class="section-head">
          <h2>专注</h2>
          <span class="section-note">只统计已完成的专注，单位为分钟</span>
        </div>
        <div class="chart-row">
          <div ref="focusChart" class="chart"></div>
          <ul class="item-list inline">
            <li v-for="(item, index) in report.focusItems.slice(0, 6)" :key="index" @click="go(item.link)">
              <span class="item-title">{{ item.title }}</span>
              <span class="item-meta">{{ item.meta }}</span>
            </li>
            <li v-if="!report.focusItems.length" class="hint">本期没有专注记录</li>
          </ul>
        </div>
      </section>

      <section class="block">
        <div class="section-head">
          <h2>倒数日</h2>
          <span class="section-note">本期内到期与未来 30 天内即将到来</span>
        </div>
        <ul v-if="report.countdownItems.length" class="item-list inline">
          <li v-for="(item, index) in report.countdownItems" :key="index" @click="go(item.link)">
            <span class="item-title">{{ item.title }}</span>
            <span class="item-note">{{ item.note }}</span>
            <span class="item-meta">{{ item.meta }}</span>
          </li>
        </ul>
        <p v-else class="hint">没有临近的倒数日</p>
        <router-link class="more-link no-print" to="/tasks/countdowns">去倒数日 →</router-link>
      </section>

      <section v-if="external && external.length" class="block external">
        <div class="section-head">
          <h2>生活与其他</h2>
          <span class="section-note">由 WorkBuddy 从邮箱、音乐、GitHub 等处补充</span>
        </div>
        <div class="external-grid">
          <article v-for="group in external" :key="group.key" class="external-card">
            <h3>{{ group.title }}</h3>
            <p v-if="group.text" class="external-text">{{ group.text }}</p>
            <ul v-if="group.items && group.items.length">
              <li v-for="(row, index) in group.items" :key="index">
                <span>{{ row.title }}</span>
                <b>{{ row.meta }}</b>
              </li>
            </ul>
          </article>
        </div>
      </section>

      <p class="footer-note">数据来自 WorkBoard 自建站 · 生成于 {{ generatedAt }}</p>
    </template>

    <p v-else-if="!error" class="hint">正在汇总数据…</p>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { BarChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, MarkLineComponent, TooltipComponent } from 'echarts/components'
import * as echarts from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { apiReport, apiReportSummary } from '../../packages/api-client/src/index.js'

echarts.use([BarChart, PieChart, GridComponent, LegendComponent, MarkLineComponent, TooltipComponent, CanvasRenderer])

const router = useRouter()
const route = useRoute()
const period = ref('WEEK')
const anchor = ref(new Date())
const report = ref(null)
const external = ref(null)
const summary = reactive({ content: '', cached: false })
const summaryBusy = ref(false)
const loading = ref(false)
const error = ref('')
const charts = []
let themeObserver

/**
 * 图表画在 canvas 上，读不到 CSS 变量也不会随主题重绘，
 * 因此颜色一律现读主题令牌，读不到才退回兜底值。
 */
function tokenColor(name, fallback) {
  const value = getComputedStyle(document.documentElement).getPropertyValue(`--${name}`).trim()
  return value || fallback
}
const el = { task: ref(null), expense: ref(null), work: ref(null), habit: ref(null), focus: ref(null) }
const taskChart = el.task, expenseChart = el.expense, workChart = el.work, habitChart = el.habit, focusChart = el.focus

const PALETTE = ['#1D9E75', '#378ADD', '#BA7517', '#D4537E', '#7F77DD', '#E24B4A', '#639922', '#888780']

const unit = computed(() => (period.value === 'MONTH' ? '月' : '周'))
const label = computed(() => report.value?.label || '')
const isCurrent = computed(() => !report.value || Boolean(report.value.partial) || inFuture())
const generatedAt = computed(() => {
  if (!report.value) return ''
  return new Date().toLocaleString('zh-CN', { hour12: false }).replace(/\//g, '-')
})

function inFuture() {
  if (!report.value) return false
  return new Date(report.value.start + 'T00:00:00') > new Date()
}

const headline = computed(() => {
  const kpi = report.value?.kpi
  if (!kpi) return '周期记录'
  if (kpi.completed === 0) return `这${unit.value}还没有完成的任务`
  return `完成 ${kpi.completed} 项，净工时 ${kpi.netHours} 小时`
})

const kpis = computed(() => {
  const kpi = report.value?.kpi
  if (!kpi) return []
  const prev = report.value?.previous
  const d = (current, before) => {
    if (!before || before === 0) return null
    return Math.round(((current - before) / before) * 100)
  }
  return [
    { label: '完成任务', value: `${kpi.completed}`, note: `新建 ${kpi.created}`, delta: d(kpi.completed, prev?.completed) },
    { label: '支出', value: `¥${money(kpi.expense)}`, note: `${kpi.expenseCount} 笔`, delta: d(kpi.expense, prev?.expense) },
    { label: '收入', value: `¥${money(kpi.income)}`, note: `结余 ¥${money(kpi.income - kpi.expense)}`, delta: null },
    { label: '净工时', value: `${kpi.netHours}h`, note: `出勤 ${kpi.workDays} 天`, delta: d(kpi.netHours, prev?.netHours) },
    { label: '加班', value: `${Math.round(kpi.overtimeMinutes / 6) / 10}h`, note: '超出 7.5h 基准', delta: null },
    { label: '习惯', value: `${kpi.habitRate}%`, note: `完成 ${kpi.habitDone} · 缺卡 ${kpi.habitMiss}`, delta: d(kpi.habitRate, prev?.habitRate) },
    { label: '专注', value: `${kpi.focusHours}h`, note: `${kpi.focusSessions} 次`, delta: d(kpi.focusHours, prev?.focusHours) }
  ]
})

const maxTask = computed(() => Math.max(1, ...(report.value?.taskLists || []).map(row => row.value)))
const maxExpense = computed(() => Math.max(1, ...(report.value?.expenseCategories || []).map(row => row.value)))
const maxHabit = computed(() => Math.max(1, ...(report.value?.habitStats || []).map(row => row.value)))

function money(value) {
  return Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 0, maximumFractionDigits: 2 })
}

function percent(value, max) {
  return `${Math.max(3, Math.round((value / max) * 100))}%`
}

function go(link) {
  if (link) router.push(link)
}

function exportPdf() {
  window.print()
}

// 注意：不能用 toISOString().slice(0,10)。本地 00:00 在东八区是 UTC 前一天 16:00，
// 直接取前 10 位会把周一的柱子画到周日，整条 x 轴左移一天。
function localDate(date) {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

function daysBetween(start, end) {
  const base = new Date(start + 'T00:00:00')
  const last = new Date(end + 'T00:00:00')
  const total = Math.round((last - base) / 86400000) + 1
  return Array.from({ length: Math.max(1, total) }, (_, index) => {
    const day = new Date(base)
    day.setDate(base.getDate() + index)
    return localDate(day)
  })
}

function dayLabel(date) {
  const parts = date.split('-')
  return `${Number(parts[1])}/${Number(parts[2])}`
}

function seriesFor(points, days) {
  const map = new Map((points || []).map(point => [point.date, point.value]))
  return days.map(day => map.get(day) ?? 0)
}

function baseOption() {
  return {
    grid: { left: 6, right: 6, top: 22, bottom: 4, containLabel: true },
    tooltip: {
      trigger: 'axis',
      backgroundColor: tokenColor('card', '#fcfbf8'),
      borderColor: tokenColor('line2', '#d5d0c7'),
      textStyle: { color: tokenColor('ink', '#1f1d1a'), fontSize: 12 }
    },
    textStyle: { fontSize: 11 },
    xAxis: {
      type: 'category', axisLine: { show: false }, axisTick: { show: false },
      axisLabel: { color: tokenColor('chart-axis', '#5f6775'), fontSize: 10, interval: 'auto' }
    },
    yAxis: {
      type: 'value', splitLine: { lineStyle: { color: tokenColor('chart-grid', '#e2e6ee'), type: 'dashed' } },
      axisLabel: { color: tokenColor('chart-axis', '#5f6775'), fontSize: 10 }
    }
  }
}

function mount(target, option) {
  if (!target) return
  const reduceMotion = typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
  const chart = echarts.init(target)
  chart.setOption(reduceMotion ? { ...option, animation: false, animationDuration: 0 } : option)
  charts.push(chart)
}

function renderCharts() {
  charts.splice(0).forEach(chart => chart.dispose())
  const days = daysBetween(report.value.start, report.value.end)
  const labels = days.map(dayLabel)
  const colorIncome = tokenColor('tactile-income', PALETTE[0])
  const colorExpense = tokenColor('down', PALETTE[5])
  const colorAccent = tokenColor('tactile-accent', PALETTE[2])
  const colorFocus = tokenColor('cat-4-fg', PALETTE[4])
  const colorWarn = tokenColor('warn', PALETTE[2])
  const colorEmpty = tokenColor('line2', '#D3D1C7')
  const tipStyle = {
    backgroundColor: tokenColor('card', '#fcfbf8'),
    borderColor: tokenColor('line2', '#d5d0c7'),
    textStyle: { color: tokenColor('ink', '#1f1d1a'), fontSize: 12 }
  }

  mount(taskChart.value, {
    ...baseOption(),
    xAxis: { ...baseOption().xAxis, data: labels },
    series: [{ type: 'bar', name: '完成任务', data: seriesFor(report.value.taskDaily, days),
      itemStyle: { color: colorIncome, borderRadius: [5, 5, 0, 0] }, barMaxWidth: 22 }]
  })

  mount(expenseChart.value, {
    ...baseOption(),
    xAxis: { ...baseOption().xAxis, data: labels },
    series: [{ type: 'bar', name: '支出', data: seriesFor(report.value.expenseDaily, days),
      itemStyle: { color: colorExpense, borderRadius: [5, 5, 0, 0] }, barMaxWidth: 22 }]
  })

  mount(workChart.value, {
    ...baseOption(),
    xAxis: { ...baseOption().xAxis, data: labels },
    series: [{
      type: 'bar', name: '净工时（小时）', data: seriesFor(report.value.workDaily, days),
      itemStyle: { color: colorAccent, borderRadius: [5, 5, 0, 0] }, barMaxWidth: 28,
      markLine: {
        silent: true, symbol: 'none', lineStyle: { color: colorWarn, type: 'dashed' },
        data: [{ yAxis: 7.5, label: { position: 'insideEndTop', formatter: '基准 7.5h', fontSize: 10, color: tokenColor('chart-axis', '#5f6775') } }]
      }
    }]
  })

  const done = report.value.kpi.habitDone
  const miss = report.value.kpi.habitMiss
  mount(habitChart.value, {
    tooltip: { trigger: 'item', formatter: '{b}：{c}', ...tipStyle },
    legend: { bottom: 0, textStyle: { fontSize: 10, color: tokenColor('chart-axis', '#5f6775') } },
    series: [{
      type: 'pie', radius: ['52%', '74%'], center: ['50%', '44%'], label: { show: false },
      itemStyle: { borderWidth: 0 },
      data: done + miss === 0
        ? [{ value: 1, name: '无记录', itemStyle: { color: colorEmpty } }]
        : [
            { value: done, name: '完成', itemStyle: { color: colorIncome } },
            { value: miss, name: '缺卡', itemStyle: { color: colorExpense } }
          ]
    }]
  })

  mount(focusChart.value, {
    ...baseOption(),
    xAxis: { ...baseOption().xAxis, data: labels },
    series: [{
      type: 'bar', name: '专注（分钟）', data: seriesFor(report.value.focusDaily, days),
      itemStyle: { color: colorFocus, borderRadius: [5, 5, 0, 0] }, barMaxWidth: 26
    }]
  })
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const iso = localDate(anchor.value)
    const payload = await apiReport(period.value, iso)
    report.value = payload?.report || payload
    summary.content = payload?.summary?.content || ''
    summary.cached = Boolean(payload?.summary?.cached)
    external.value = report.value?.external || null
    await nextTick()
    renderCharts()
    if (!summary.content) fetchSummary(false)
  } catch (exception) {
    error.value = exception?.response?.data?.detail || '报表加载失败'
  } finally {
    loading.value = false
  }
}

async function fetchSummary(force) {
  if (summaryBusy.value) return
  summaryBusy.value = true
  try {
    const iso = report.value?.start || localDate(anchor.value)
    const result = await apiReportSummary(period.value, iso, force)
    summary.content = result?.content || ''
    summary.cached = Boolean(result?.cached)
  } catch {
    summary.content = summary.content || ''
  } finally {
    summaryBusy.value = false
  }
}

function regenerate() {
  fetchSummary(true)
}

function switchPeriod(next) {
  if (period.value === next) return
  period.value = next
  anchor.value = new Date()
  report.value = null
  summary.content = ''
  load()
}

function shift(direction) {
  const next = new Date(anchor.value)
  if (period.value === 'MONTH') {
    next.setDate(1)
    next.setMonth(next.getMonth() + direction)
  } else {
    next.setDate(next.getDate() + direction * 7)
  }
  anchor.value = next
  report.value = null
  summary.content = ''
  load()
}

function reload() {
  load()
}

onMounted(() => {
  if (route.query.period === 'MONTH') period.value = 'MONTH'
  load()
  // canvas 的颜色在 setOption 时就固定了，切明暗必须重建，否则暗色下仍是浅色字
  themeObserver = new MutationObserver(() => {
    if (report.value) renderCharts()
  })
  themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'data-theme', 'data-palette'] })
})
onBeforeUnmount(() => {
  themeObserver?.disconnect()
  charts.splice(0).forEach(chart => chart.dispose())
})
</script>

<style scoped>
.reports-page { display: flex; flex-direction: column; gap: 18px; width: 100%; max-width: 1040px; margin: 0 auto; padding: 6px 0 48px; }
.hero {
  position: relative;
  overflow: hidden;
  padding: 26px 28px;
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 22px;
  background: linear-gradient(155deg, var(--anchor-bg), var(--anchor-bg-2));
  color: var(--anchor-ink);
  box-shadow:
    0 2px 3px rgba(0, 0, 0, 0.18),
    0 12px 26px -6px rgba(24, 20, 16, 0.28),
    0 20px 38px -12px rgba(24, 20, 16, 0.22),
    inset 0 1px 0 rgba(255, 255, 255, 0.16),
    inset 0 -3px 0 var(--anchor-lip);
}
.hero::before {
  content: '';
  position: absolute;
  inset: 0;
  background: radial-gradient(circle at 86% 18%, var(--anchor-glow), transparent 58%);
  pointer-events: none;
}
.hero > * { position: relative; z-index: 1; }
.hero-top { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.hero-label { font-size: 12px; font-weight: 600; letter-spacing: 0.08em; color: var(--anchor-muted); }
.hero-tabs {
  display: inline-flex;
  gap: 3px;
  padding: 3px;
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.08);
}
.hero-tabs button {
  min-height: 28px;
  padding: 3px 15px;
  border: 0;
  border-radius: 999px;
  background: transparent;
  color: var(--anchor-muted);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: background 0.18s var(--ease-tactile, ease), color 0.18s ease, transform 0.14s ease;
}
.hero-tabs button:hover:not(.active) { color: var(--anchor-ink); background: rgba(255, 255, 255, 0.08); }
.hero-tabs button.active {
  background: var(--anchor-ink);
  color: var(--anchor-bg);
  font-weight: 700;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.22);
}
.hero h1 { margin: 12px 0 6px; font-size: clamp(22px, 2.5vw, 28px); font-weight: 700; line-height: 1.35; letter-spacing: -0.01em; color: var(--anchor-ink); }
.hero-sub { margin: 0; font-size: 13px; color: var(--anchor-muted); }
.hero-actions { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 16px; }
.hero-btn {
  min-height: 32px;
  padding: 5px 14px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.08);
  color: var(--anchor-ink);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: background 0.16s var(--ease-tactile, ease), border-color 0.16s ease, transform 0.14s ease;
}
.hero-btn:hover:not(:disabled) { background: rgba(255, 255, 255, 0.16); border-color: rgba(255, 255, 255, 0.3); transform: translateY(-1px); }
.hero-btn:active:not(:disabled) { transform: translateY(1px); }
.hero-btn:disabled { opacity: 0.42; cursor: not-allowed; }
.hero-btn:focus-visible,
.hero-tabs button:focus-visible { outline: 2px solid var(--anchor-accent, var(--anchor-ink)); outline-offset: 2px; }

.summary {
  padding: 20px 22px;
  border: 1px solid var(--line);
  border-radius: var(--card-radius, 20px);
  background: linear-gradient(180deg, var(--surface-top), var(--surface-bot));
  box-shadow: var(--card-shadow);
}
.summary-text { margin: 0; font-size: 14px; line-height: 1.85; color: var(--ink); }
.summary-text.placeholder { color: var(--muted); }
.mini-btn {
  min-height: 28px;
  padding: 3px 12px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: linear-gradient(180deg, var(--btn-surface-top), var(--btn-surface-bot));
  color: var(--ink2);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  box-shadow: inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.72)), 0 1.5px 0 var(--btn-lip);
  transition: transform 0.14s var(--ease-tactile, ease), border-color 0.16s ease, color 0.16s ease;
}
.mini-btn:hover:not(:disabled) { transform: translateY(-1px); border-color: var(--line2); color: var(--ink); }
.mini-btn:active:not(:disabled) { transform: translateY(1px); }
.mini-btn:disabled { opacity: 0.45; cursor: not-allowed; }
.link-btn { border: 0; background: none; color: var(--accent-ink, var(--tactile-accent, var(--accent))); font-size: inherit; font-weight: 600; cursor: pointer; text-decoration: underline; }

.kpi-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(136px, 1fr)); gap: 12px; }
.kpi {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 16px 16px 15px 18px;
  border: 1px solid var(--line);
  border-radius: 18px;
  background: linear-gradient(180deg, var(--surface-top), var(--surface-bot));
  box-shadow: var(--card-shadow);
}
.kpi::before {
  content: '';
  position: absolute;
  left: 0;
  top: 14px;
  bottom: 14px;
  width: 3.5px;
  border-radius: 0 3px 3px 0;
  background: var(--tactile-accent, var(--accent));
  opacity: 0.72;
}
.kpi:nth-child(1)::before { background: var(--tactile-income, #2e7755); }
.kpi:nth-child(2)::before { background: var(--down, #b94a39); }
.kpi:nth-child(3)::before { background: var(--tactile-income, #2e7755); }
.kpi:nth-child(5)::before { background: var(--warn, #c07a28); }
.kpi:nth-child(6)::before { background: var(--tactile-income, #2e7755); }
.kpi:nth-child(7)::before { background: var(--cat-4-fg, #6d578c); }
.kpi-label { font-size: 12px; font-weight: 600; color: var(--muted); }
.kpi-value { font-size: 22px; font-weight: 700; line-height: 1.2; color: var(--ink); letter-spacing: -0.015em; }
.kpi-note { font-size: 12px; color: var(--muted); }
.delta { font-style: normal; margin-left: 4px; font-weight: 600; }
.delta.up { color: var(--tactile-income, #2e7755); }
.delta.down { color: var(--down, #b94a39); }

.block {
  padding: 20px 22px 22px;
  border: 1px solid var(--line);
  border-radius: var(--card-radius, 20px);
  background: linear-gradient(180deg, var(--surface-top), var(--surface-bot));
  box-shadow: var(--card-shadow);
}
.section-head { display: flex; align-items: baseline; justify-content: space-between; flex-wrap: wrap; gap: 10px; margin-bottom: 14px; }
.section-head h2 { margin: 0; font-size: 16px; font-weight: 700; color: var(--ink); letter-spacing: -0.015em; }
.section-note { font-size: 12px; color: var(--muted); }
.chart-row { display: grid; grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr); gap: 20px; align-items: center; }
.chart { width: 100%; height: 204px; }
.chart.wide { height: 196px; }

.bar-list { display: flex; flex-direction: column; gap: 9px; margin: 0; padding: 0; list-style: none; }
.bar-list li { display: grid; grid-template-columns: 84px minmax(0, 1fr) auto; align-items: center; gap: 10px; font-size: 12.5px; }
.bar-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--ink2); font-weight: 500; }
.bar-track { height: 7px; border-radius: 999px; background: var(--well-bg); box-shadow: var(--well-shadow); overflow: hidden; }
.bar-track i { display: block; height: 100%; border-radius: 999px; background: linear-gradient(90deg, var(--accent-top, var(--tactile-accent)), var(--accent-bot, var(--tactile-accent))); }
.bar-value { font-variant-numeric: tabular-nums; font-weight: 600; color: var(--ink); }

.item-list.inline { margin-top: 0; border-top: 0; }
.item-list { display: flex; flex-direction: column; margin: 14px 0 0; padding: 0; list-style: none; border-top: 1px dashed var(--line); }
.item-list li {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 9px 10px;
  border-bottom: 1px dashed var(--line);
  border-radius: 10px;
  font-size: 13px;
  color: var(--ink);
  cursor: pointer;
  transition: background 0.14s ease;
}
.item-list li:hover { background: var(--well-bg); }
.item-title { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.item-note { max-width: 42%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--muted); font-size: 12px; }
.item-meta { flex-shrink: 0; color: var(--muted); font-size: 12px; font-variant-numeric: tabular-nums; }
.more-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 12px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
  text-decoration: none;
}
.more-link:hover { text-decoration: underline; }

.external-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px; }
.external-card {
  padding: 14px 16px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--well-bg);
  box-shadow: var(--well-shadow);
}
.external-card h3 { margin: 0 0 6px; font-size: 13px; font-weight: 650; color: var(--ink); }
.external-text { margin: 0; font-size: 12.5px; line-height: 1.7; color: var(--muted); }
.external-card ul { display: flex; flex-direction: column; gap: 5px; margin: 8px 0 0; padding: 0; list-style: none; }
.external-card li { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; color: var(--ink2); }
.external-card li b { font-weight: 600; color: var(--ink); }

.footer-note { margin: 4px 0 0; text-align: center; font-size: 12px; color: var(--muted); }
.hint.error { color: var(--down, #b94a39); }

@media (max-width: 760px) {
  .reports-page { padding: 0 0 40px; gap: 14px; }
  .hero { padding: 20px 18px; border-radius: 18px; }
  .hero-tabs button,
  .hero-btn,
  .mini-btn { min-height: 40px; }
  .summary, .block { padding: 16px 16px 18px; }
  .chart-row { grid-template-columns: minmax(0, 1fr); }
  .chart { height: 176px; }
  .item-note { display: none; }
}

@media (prefers-reduced-motion: reduce) {
  .hero-btn,
  .hero-tabs button,
  .mini-btn,
  .item-list li { transition: none !important; transform: none !important; }
}

@media print {
  .no-print { display: none !important; }
  .reports-page {
    max-width: none;
    padding: 0;
    gap: 12px;
    --ink: #1f1d1a;
    --ink2: #57524a;
    --muted: #6f675d;
    --surface-top: #ffffff;
    --surface-bot: #ffffff;
    --well-bg: #f6f3ee;
    --line: rgba(45, 38, 28, 0.14);
  }
  .hero { background: #2b2723 !important; color: #f5f1ea !important; -webkit-print-color-adjust: exact; print-color-adjust: exact; }
  .block, .summary, .kpi { break-inside: avoid; box-shadow: none !important; }
  .chart { height: 170px; }
}
</style>
