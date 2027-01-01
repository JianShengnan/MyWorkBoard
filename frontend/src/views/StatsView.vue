<template>
  <section class="worktime-page stats-page">
    <div class="page-heading">
      <div>
        <h1 class="editorial-serif">统计</h1>
      </div>
    </div>

    <div class="card stats-filter">
      <div class="stats-filter-head">
        <div>
          <h2>自定义统计</h2>
          <p class="muted">按任意时间段查看工时、加班、工资与时薪</p>
        </div>
        <div class="stats-filter-controls">
          <TactileSelect :model-value="activeQuick" class="range-select" :options="rangeSelectOptions" aria-label="选择统计范围" @update:model-value="onSelectRange" />
          <TactileSelect v-model="granularity" class="range-select" :options="granularityOptions" aria-label="选择分组粒度" />
        </div>
      </div>
      <div class="stats-filter-range">
        <span class="filter-range num">{{ formatDate(startDate) }} – {{ formatDate(endDate) }}</span>
        <Button size="sm" variant="ghost" @click="openCustom">自定义范围</Button>
      </div>
    </div>

    <Dialog v-model:open="customDlg" title="自定义统计范围">
      <div class="custom-dates">
        <label>开始日期<TactileDatePicker v-model="customStart" :max="customEnd" aria-label="开始日期" /></label>
        <label>结束日期<TactileDatePicker v-model="customEnd" :min="customStart" aria-label="结束日期" /></label>
      </div>
      <template #footer>
        <Button variant="ghost" @click="customDlg = false">取消</Button>
        <Button @click="applyCustom">确定</Button>
      </template>
    </Dialog>

    <div class="card period-card">
      <div class="period-head">
        <div class="t">统计结果</div>
        <div class="range num">{{ formatDate(startDate) }} – {{ formatDate(endDate) }}</div>
      </div>
      <div class="rate-pair">
        <div class="rate-box">
          <div class="v num dim">{{ stats.baseRate > 0 ? stats.baseRate.toFixed(2) : '—' }}</div>
          <div class="l">基准时薪</div>
        </div>
        <div class="rate-box">
          <div class="v num rate-accent">{{ stats.realRate > 0 ? stats.realRate.toFixed(2) : '—' }}</div>
          <div class="l">实际时薪</div>
        </div>
      </div>
      <div class="grid4">
        <div class="stat"><div class="v num">{{ stats.days }}</div><div class="l">上班天数</div></div>
        <div class="stat"><div class="v num">{{ hours(stats.totalMin) }}h</div><div class="l">工作时长</div></div>
        <div class="stat"><div class="v num" :class="stats.otMin >= 0 ? 'warn' : 'up'">{{ signed(stats.otMin) }}</div><div class="l">{{ stats.otMin >= 0 ? '加班' : '少于标准' }}</div></div>
        <div class="stat"><div class="v num">{{ stats.earned > 0 ? money(Math.round(stats.earned)) : '—' }}</div><div class="l">预计工资</div></div>
      </div>
    </div>

    <div class="card chart-card">
      <div class="chart-title">
        <div>
          <h2>时长趋势</h2>
          <p class="muted">{{ chartGranularity === 'month' ? '每月' : '每日' }}总工时与加班时长，柱高从 0 起算</p>
        </div>
        <div class="chart-legend">
          <span><span class="dot total"></span>工时</span>
          <span><span class="dot ot"></span>加班</span>
          <span v-if="standardHours > 0"><span class="dot standard"></span>标准 {{ standardHours }}h</span>
        </div>
      </div>
      <div class="chart-scroll">
        <LedgerReportChart :option="chartOption" aria-label="工时趋势图" height="300px" :show-table="false" @chart-click="onChartClick" />
      </div>
      <details class="chart-data-table">
        <summary>查看工时趋势数据</summary>
        <div class="chart-data-scroll"><table><caption>工时趋势结构化数据</caption><thead><tr><th>日期</th><th>总工时</th><th>加班</th></tr></thead><tbody><tr v-for="item in chartData" :key="item.key"><td>{{ item.key }}</td><td>{{ item.total.toFixed(1) }} 小时</td><td>{{ item.ot.toFixed(1) }} 小时</td></tr></tbody></table></div>
      </details>
      <div v-if="selected" class="selected-detail">
        <div class="d-head">已选中 · {{ selected.label }}</div>
        <div class="d-grid">
          <div class="d-item"><div class="k">总工时</div><div class="v num">{{ selected.total.toFixed(1) }}h</div></div>
          <div class="d-item"><div class="k">加班</div><div class="v num" :class="selected.ot > 0 ? 'warn' : ''">{{ selected.ot.toFixed(1) }}h</div></div>
          <div class="d-item"><div class="k">上班时间</div><div class="v num">{{ selected.start || '—' }}</div></div>
          <div class="d-item"><div class="k">下班时间</div><div class="v num">{{ selected.end || '—' }}</div></div>
        </div>
      </div>
    </div>

    <div class="hint" v-html="periodTip"></div>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { message } from '../services/message.js'
import Button from '../components/ui/Button.vue'
import Input from '../components/ui/Input.vue'
import Dialog from '../components/ui/Dialog.vue'
import LedgerReportChart from '../components/ledger/LedgerReportChart.vue'
import TactileSelect from '../components/ui/TactileSelect.vue'
import TactileDatePicker from '../components/ui/TactileDatePicker.vue'
import { useAppStore } from '../stores/app'
import { useWorktimeStore } from '../stores/worktime.js'
import { CALC } from '../utils/calc'
import { useDayClock } from '../utils/dayClock.js'
import { buildWorktimeBarOption } from '../utils/worktimeChart.js'

const appStore = useAppStore()
const store = useWorktimeStore()
watch(() => appStore.ready, value => { if (value) void store.ensureLoaded().catch(() => {}) }, { immediate: true })
const now = ref(new Date())
const todayKey = computed(() => CALC.dateKey(now.value))
const startDate = ref(CALC.dateKey(CALC.monday(now.value)))
const endDate = ref(todayKey.value)
const activeQuick = ref('week')
const granularity = ref('day')
const selected = ref(null)

const hours = CALC.fmtHours
const money = CALC.fmtMoney
const signed = CALC.fmtSigned

const rangeOptions = [
  { key: 'week', label: '本周' },
  { key: 'month', label: '本月' },
  { key: 'year', label: '本年' },
  { key: 'lastWeek', label: '上周' },
  { key: 'lastMonth', label: '上月' },
  { key: 'lastYear', label: '去年' },
  { key: 'custom', label: '自定义范围…' }
]
const rangeSelectOptions = rangeOptions.map(item => ({ value: item.key, label: item.label }))
const granularityOptions = [
  { value: 'day', label: '按日' },
  { value: 'month', label: '按月' }
]

const customDlg = ref(false)
const customStart = ref('')
const customEnd = ref('')
const toInputDate = date => CALC.dateKey(date)

function applyPreset(key) {
  const current = new Date(now.value)
  let start, end
  if (key === 'week' || key === 'lastWeek') {
    const monday = CALC.monday(current)
    start = key === 'week' ? monday : CALC.addDays(monday, -7)
    end = key === 'week' ? current : CALC.addDays(monday, -1)
  } else if (key === 'month' || key === 'lastMonth') {
    const first = CALC.monthFirst(current)
    start = key === 'month' ? first : new Date(current.getFullYear(), current.getMonth() - 1, 1)
    end = key === 'month' ? current : new Date(current.getFullYear(), current.getMonth(), 0)
  } else {
    const year = current.getFullYear() - (key === 'lastYear' ? 1 : 0)
    start = new Date(year, 0, 1)
    end = key === 'year' ? current : new Date(year, 11, 31)
  }
  startDate.value = toInputDate(start)
  endDate.value = toInputDate(end)
  activeQuick.value = key
  selected.value = null
}

function onSelectRange(key) {
  if (key === 'custom') { openCustom(); return }
  applyPreset(key)
}

// 跨天：只有「本周 / 本月 / 本年」这类相对预设需要跟着日期顺延，
// 自定义区间和「上周 / 上月 / 去年」是用户指定的历史窗口，保持不动。
const { dayKey } = useDayClock()
watch(dayKey, () => {
  now.value = new Date()
  if (['week', 'month', 'year'].includes(activeQuick.value)) applyPreset(activeQuick.value)
})

function openCustom() {
  customStart.value = startDate.value
  customEnd.value = endDate.value
  customDlg.value = true
}

function applyCustom() {
  if (!customStart.value || !customEnd.value || customStart.value > customEnd.value) {
    message.warning('请选择有效的日期范围')
    return
  }
  startDate.value = customStart.value
  endDate.value = customEnd.value
  activeQuick.value = 'custom'
  customDlg.value = false
  selected.value = null
}

function formatDate(value) { return value ? value.replaceAll('-', '/') : '—' }

const rangeDates = computed(() => CALC.rangeKeys(startDate.value, endDate.value))
const chartGranularity = computed(() => granularity.value)
const annualRange = computed(() => ['year', 'lastYear'].includes(activeQuick.value) || rangeDates.value.length >= 300)
const stats = computed(() => CALC.periodStats(
  rangeDates.value,
  store.records,
  store.settings,
  store.settings.basis,
  0,
  appStore.holidays,
  ym => CALC.monthSalary(store.settings.salaries, store.settings, store.settings.basis, ym)
))

const chartData = computed(() => {
  if (chartGranularity.value === 'month') {
    const months = {}
    for (const key of rangeDates.value) {
      const ym = key.slice(0, 7)
      const rec = store.records[key] || {}
      const minutes = CALC.actualMin(rec, store.settings)
      const off = appStore.holidays && CALC.dayType(key, appStore.holidays) === 'off'
      const ot = rec.id ? Number(rec.overtimeMin || 0) : (minutes > 0 ? (off ? minutes : Math.max(0, minutes - CALC.stdWorkMin(store.settings))) : 0)
      if (!months[ym]) months[ym] = { key: ym, label: annualRange.value ? `${Number(ym.slice(5))}月` : ym.replace('-', '/'), total: 0, ot: 0, start: '', end: '' }
      months[ym].total += minutes / 60
      months[ym].ot += ot / 60
    }
    return Object.values(months)
  }
  return rangeDates.value.map(key => {
    const minutes = CALC.actualMin(store.records[key], store.settings)
    const rec = store.records[key] || {}
    const off = appStore.holidays && CALC.dayType(key, appStore.holidays) === 'off'
    const ot = rec.id ? Number(rec.overtimeMin || 0) : (minutes > 0 ? (off ? minutes : Math.max(0, minutes - CALC.stdWorkMin(store.settings))) : 0)
    const day = Number(key.slice(8))
    return { key, label: annualRange.value ? (day === 1 ? `${Number(key.slice(5, 7))}月` : '') : key.slice(5), total: minutes / 60, ot: ot / 60, start: rec.start || '', end: rec.end || '' }
  })
})

const periodTip = computed(() => stats.value.days === 0
  ? '<span class="chip">统计提示</span><br>当前时间段暂无打卡记录。'
  : `<span class="chip">统计提示</span><br>共打卡 <b>${stats.value.days}</b> 天，累计工作 <b>${hours(stats.value.totalMin)}h</b>，累计加班 <b>${hours(Math.max(0, stats.value.otMin))}h</b>，应付工资 <b>${money(Math.round(stats.value.earned))}</b>。`)

/** 按日统计时的标准工时（小时）；按月聚合不画参考线 */
const standardHours = computed(() => {
  if (chartGranularity.value === 'month') return 0
  const minutes = CALC.stdWorkMin(store.settings)
  return minutes > 0 ? Math.round(minutes / 6) / 10 : 0
})

const chartOption = computed(() => buildWorktimeBarOption({
  rows: chartData.value.map(item => ({ label: item.label, total: item.total, overtime: item.ot })),
  standardHours: standardHours.value,
  // 一个月的柱子放不下数字标签，只在点数少（周/自定义短区间）时标数值
  labelLimit: 14,
  labelInterval: annualRange.value ? 0 : undefined
}))

function onChartClick(params) {
  const item = chartData.value[params?.dataIndex]
  if (item) selected.value = item
}
</script>
