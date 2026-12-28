<template>
  <div class="ledger-report-chart-wrap">
    <div ref="chartRef" class="ledger-report-chart" :style="{ height }" :aria-label="ariaLabel" role="img"></div>
    <details v-if="showTable && tableRows.length" class="chart-data-table">
      <summary>查看图表数据</summary>
      <div class="chart-data-scroll"><table><caption>{{ ariaLabel }}</caption><thead><tr><th>项目</th><th v-for="name in seriesNames" :key="name">{{ name }}</th></tr></thead><tbody><tr v-for="row in tableRows" :key="row.label"><td>{{ row.label }}</td><td v-for="(value, index) in row.values" :key="index">{{ value }}</td></tr></tbody></table></div>
    </details>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import {
  GridComponent,
  LegendComponent,
  MarkLineComponent,
  TooltipComponent
} from 'echarts/components'
import * as echarts from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  GridComponent,
  LegendComponent,
  // 工时趋势的「标准工时」参考线靠它，缺了会静默不画
  MarkLineComponent,
  TooltipComponent,
  CanvasRenderer
])

const props = defineProps({
  option: { type: Object, required: true },
  ariaLabel: { type: String, default: '账本报表图表' },
  height: { type: String, default: '280px' },
  showTable: { type: Boolean, default: true }
})
const emit = defineEmits(['chart-click'])

const chartRef = ref(null)
let chart
let resizeObserver
let themeObserver

const seriesList = computed(() => Array.isArray(props.option?.series) ? props.option.series : [])
const seriesNames = computed(() => seriesList.value.map((series, index) => series.name || `系列 ${index + 1}`))
const tableRows = computed(() => {
  const axis = Array.isArray(props.option?.xAxis) ? props.option.xAxis[0] : props.option?.xAxis
  const labels = Array.isArray(axis?.data) ? axis.data : []
  if (!labels.length || !seriesList.value.length) return []
  return labels.map((label, index) => ({
    label,
    values: seriesList.value.map(series => {
      const raw = Array.isArray(series.data) ? series.data[index] : null
      const value = raw && typeof raw === 'object' ? raw.value : raw
      return Array.isArray(value) ? value.join(' / ') : (value ?? '—')
    })
  }))
})

/**
 * 把 option 里所有 `$token` 字符串解析成当前主题的 CSS 变量值。
 * 以前是写死一张映射表，新增一个颜色令牌（比如 $warn）忘了登记就会被当成非法颜色丢掉，
 * 表现为「这一段不显示」而不是报错。现在按 token 名直接读 --<name>，不用再维护白名单。
 */
function tokenColors(option) {
  const names = new Set()
  const walk = value => {
    if (typeof value === 'string') {
      if (value.startsWith('$') && value.length > 1) names.add(value.slice(1))
      return
    }
    if (Array.isArray(value)) { value.forEach(walk); return }
    if (value && typeof value === 'object') Object.values(value).forEach(walk)
  }
  walk(option)
  const style = getComputedStyle(document.documentElement)
  const colors = {}
  names.forEach(name => {
    const value = style.getPropertyValue(`--${name}`).trim()
    if (value) colors[`$${name}`] = value
  })
  // 兜底：--line / --muted 这类基础变量在极端情况下没读到也不要把非法颜色传给 ECharts
  return colors
}

function resolveTokens(value, colors) {
  if (typeof value === 'string') return colors[value] || value
  if (Array.isArray(value)) return value.map(item => resolveTokens(item, colors))
  if (value && typeof value === 'object') {
    return Object.fromEntries(Object.entries(value).map(([key, item]) => [key, resolveTokens(item, colors)]))
  }
  return value
}

async function render() {
  await nextTick()
  if (!chartRef.value?.clientWidth || !chartRef.value?.clientHeight) return
  if (!chart) {
    chart = echarts.init(chartRef.value)
    chart.on('click', params => emit('chart-click', params))
  }
  const resolved = resolveTokens(props.option, tokenColors(props.option))
  const reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
  chart.setOption({
    animation: true,
    animationDuration: reducedMotion ? 0 : 520,
    animationDurationUpdate: reducedMotion ? 0 : 320,
    animationEasing: 'cubicOut',
    animationEasingUpdate: 'cubicOut',
    ...resolved
  }, true)
  chart.resize()
}

watch(() => props.option, render, { deep: true })

onMounted(() => {
  resizeObserver = new ResizeObserver(() => chart?.resize())
  resizeObserver.observe(chartRef.value)
  themeObserver = new MutationObserver(render)
  // 只盯 class 会漏掉「同为亮色、只换 data-theme / data-palette」的切换，那种情况下画布里的旧灰色不会更新
  themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'data-theme', 'data-palette'] })
  render()
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  themeObserver?.disconnect()
  chart?.dispose()
})
</script>

<style scoped>
.ledger-report-chart {
  width: 100%;
  min-width: 0;
}
.ledger-report-chart-wrap { min-width: 0 }
</style>
