<template>
  <TabsRoot v-model="selectedReportModel" as-child>
    <header class="report-tabbar">
      <TabsList as-child aria-label="已添加报表">
        <nav ref="reportTabsRef" class="report-tabs">
          <div
            v-for="item in visibleReportOptions"
            :key="item.value"
            class="report-tab-item"
            :class="{
              active: selectedReport === item.value,
              dragging: draggingReportKey === item.value,
              'drag-over': dragOverReportKey === item.value && draggingReportKey !== item.value
            }"
            draggable="true"
            @dragstart="handleReportDragStart(item.value, $event)"
            @dragover.prevent="handleReportDragOver(item.value, $event)"
            @drop.prevent="handleReportDrop(item.value, $event)"
            @dragend="handleReportDragEnd"
          >
            <TabsTrigger as-child :value="item.value">
              <button type="button" class="report-tab-label">{{ item.label }}</button>
            </TabsTrigger>
          </div>
        </nav>
      </TabsList>
      <div ref="libraryRef" class="report-library-anchor">
        <button type="button" class="report-library-button" aria-label="报表库" title="报表库" :aria-expanded="libraryOpen" @click="toggleLibrary">
          <Grid />
        </button>
        <div v-if="libraryOpen" class="report-library-popover">
          <div class="library-popover-head">
            <div><b>报表库</b><span>选择要显示在顶部的报表</span></div>
            <button type="button" aria-label="关闭报表库" @click="libraryOpen = false"><Close /></button>
          </div>
          <div class="library-grid">
            <button
              v-for="item in reportOptions"
              :key="item.value"
              type="button"
              class="library-report-item"
              :class="{ added: reportTabKeys.has(item.value) }"
              @click="emit('toggle-tab', item.value)"
            >
              <span><b>{{ item.label }}</b><small>{{ item.description }}</small></span>
              <span
                class="library-report-action"
                :aria-label="reportTabKeys.has(item.value) ? '移除报表' : '添加报表'"
                :title="reportTabKeys.has(item.value) ? '移除报表' : '添加报表'"
              >
                <Remove v-if="reportTabKeys.has(item.value)" aria-hidden="true" />
                <Plus v-else aria-hidden="true" />
              </span>
            </button>
          </div>
        </div>
      </div>
    </header>
  </TabsRoot>

  <div class="report-content-heading">
    <div>
      <h1>{{ activeReport.label }}</h1>
      <span>{{ bookName || '当前账本' }} · {{ transactionCount }} 笔流水</span>
    </div>
    <div class="report-heading-actions">
      <LedgerActionIcon action="download" label="导出当前报表图片" :disabled="reportExporting" @click="emit('export-image')" />
      <LedgerActionIcon action="pdf" label="导出当前报表 PDF" :disabled="reportExporting" @click="emit('export-pdf')" />
    </div>
    <div ref="datePickerRef" class="date-picker-anchor">
      <div class="date-trigger">
        <button type="button" :aria-label="rangeScope === 'year' ? '上一年' : rangeScope === 'custom' ? '上一个同长度周期' : '上个月'" @click="emit('shift-period', -1)"><ArrowLeft /></button>
        <button type="button" class="date-trigger-label" :aria-expanded="datePickerOpen" @click="toggleDatePicker">{{ displayPeriodLabel }}</button>
        <button type="button" :aria-label="rangeScope === 'year' ? '下一年' : rangeScope === 'custom' ? '下一个同长度周期' : '下个月'" @click="emit('shift-period', 1)"><ArrowRight /></button>
      </div>
      <div v-if="datePickerOpen" class="date-picker-popover">
        <div class="date-mode-switch">
          <button type="button" :class="{ active: pickerMode === 'year' }" @click="setPickerMode('year')">按年</button>
          <button type="button" :class="{ active: pickerMode === 'month' }" @click="setPickerMode('month')">按月</button>
          <button type="button" :class="{ active: pickerMode === 'custom' }" @click="setPickerMode('custom')">自定义</button>
        </div>
        <template v-if="pickerMode === 'custom'">
          <div class="custom-date-range">
            <label>开始日期<TactileDatePicker v-model="draftCustomFrom" :max="draftCustomTo" size="sm" aria-label="开始日期" /></label>
            <span aria-hidden="true">—</span>
            <label>结束日期<TactileDatePicker v-model="draftCustomTo" :min="draftCustomFrom" size="sm" aria-label="结束日期" /></label>
          </div>
          <div class="custom-date-actions">
            <button type="button" @click="cancelCustomRange">取消</button>
            <button type="button" class="primary" :disabled="!validCustomRange" @click="applyCustomRange">应用范围</button>
          </div>
        </template>
        <template v-else-if="pickerMode === 'year'">
          <div class="picker-period-head">
            <button type="button" aria-label="上一个十年" @click="decadeStart -= 10"><ArrowLeft /></button>
            <b>{{ decadeStart }}–{{ decadeStart + 9 }}年</b>
            <button type="button" aria-label="下一个十年" @click="decadeStart += 10"><ArrowRight /></button>
          </div>
          <div class="picker-year-grid">
            <button
              v-for="year in pickerYears"
              :key="year"
              type="button"
              :class="{ active: rangeScope === 'year' && period === String(year), current: year === nowYear }"
              @click="selectYear(year)"
            >
              {{ year === nowYear ? '本年' : year }}
            </button>
          </div>
        </template>
        <template v-else>
          <div class="picker-period-head">
            <button type="button" aria-label="上一年" @click="monthPickerYear--"><ArrowLeft /></button>
            <b>{{ monthPickerYear }}年</b>
            <button type="button" aria-label="下一年" @click="monthPickerYear++"><ArrowRight /></button>
          </div>
          <div class="picker-month-grid">
            <button
              v-for="month in 12"
              :key="month"
              type="button"
              :class="{ active: period === `${monthPickerYear}-${String(month).padStart(2, '0')}` }"
              @click="selectMonth(month)"
            >
              {{ month }}月
            </button>
          </div>
        </template>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { TabsList, TabsRoot, TabsTrigger } from 'reka-ui'
import { ArrowLeft, ArrowRight, Close, Grid, Plus, Remove } from '../../../icons.js'
import TactileDatePicker from '../../ui/TactileDatePicker.vue'
import LedgerActionIcon from '../LedgerActionIcon.vue'
import { queryDate } from './ledgerReportMetrics.js'

const props = defineProps({
  selectedReport: { type: String, required: true },
  reportOptions: { type: Array, required: true },
  visibleReportKeys: { type: Array, required: true },
  visibleReportOptions: { type: Array, required: true },
  activeReport: { type: Object, required: true },
  bookName: { type: String, default: '' },
  transactionCount: { type: Number, default: 0 },
  reportExporting: { type: Boolean, default: false },
  rangeScope: { type: String, required: true },
  period: { type: String, required: true },
  customFrom: { type: String, required: true },
  customTo: { type: String, required: true },
  displayPeriodLabel: { type: String, required: true },
  nowYear: { type: Number, required: true }
})

const emit = defineEmits([
  'update:selectedReport',
  'toggle-tab',
  'reorder-tabs',
  'export-image',
  'export-pdf',
  'shift-period',
  'select-year',
  'select-month',
  'apply-custom-range'
])

const selectedReportModel = computed({
  get: () => props.selectedReport,
  set: value => emit('update:selectedReport', value)
})
const reportTabKeys = computed(() => new Set(props.visibleReportKeys))

const reportTabsRef = ref(null)
const libraryRef = ref(null)
const libraryOpen = ref(false)
const datePickerRef = ref(null)
const datePickerOpen = ref(false)
const pickerMode = ref(props.rangeScope)
const draftCustomFrom = ref(props.customFrom)
const draftCustomTo = ref(props.customTo)
const decadeStart = ref(Math.floor(Number(props.period.slice(0, 4)) / 10) * 10)
const pickerYears = computed(() => Array.from({ length: 10 }, (_, index) => decadeStart.value + index))
const monthPickerYear = ref(Number(props.period.slice(0, 4)))
const draggingReportKey = ref('')
const dragOverReportKey = ref('')
const validCustomRange = computed(() => Boolean(queryDate(draftCustomFrom.value) && queryDate(draftCustomTo.value) && draftCustomFrom.value <= draftCustomTo.value))

watch(() => props.customFrom, value => { draftCustomFrom.value = value })
watch(() => props.customTo, value => { draftCustomTo.value = value })
watch(() => props.period, value => {
  monthPickerYear.value = Number(String(value).slice(0, 4))
})
watch(() => props.selectedReport, async () => {
  await nextTick()
  reportTabsRef.value?.querySelector('[data-state="active"]')?.scrollIntoView({ behavior: 'smooth', block: 'nearest', inline: 'nearest' })
})

function toggleLibrary() {
  libraryOpen.value = !libraryOpen.value
  datePickerOpen.value = false
}

function toggleDatePicker() {
  datePickerOpen.value = !datePickerOpen.value
  libraryOpen.value = false
  pickerMode.value = props.rangeScope
  draftCustomFrom.value = props.customFrom
  draftCustomTo.value = props.customTo
  monthPickerYear.value = Number(props.period.slice(0, 4))
  decadeStart.value = Math.floor(Number(props.period.slice(0, 4)) / 10) * 10
}

function setPickerMode(mode) {
  pickerMode.value = mode
  if (mode === 'year') decadeStart.value = Math.floor(Number(props.period.slice(0, 4)) / 10) * 10
  else if (mode === 'month') monthPickerYear.value = Number(props.period.slice(0, 4))
}

function cancelCustomRange() {
  draftCustomFrom.value = props.customFrom
  draftCustomTo.value = props.customTo
  datePickerOpen.value = false
}

function applyCustomRange() {
  if (!validCustomRange.value) return
  emit('apply-custom-range', { from: draftCustomFrom.value, to: draftCustomTo.value })
  datePickerOpen.value = false
}

function selectYear(year) {
  emit('select-year', year)
  datePickerOpen.value = false
}

function selectMonth(month) {
  emit('select-month', { year: monthPickerYear.value, month })
  datePickerOpen.value = false
}

function handleReportDragStart(key, event) {
  draggingReportKey.value = key
  dragOverReportKey.value = ''
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    event.dataTransfer.setData('text/plain', key)
  }
}

function handleReportDragOver(key, event) {
  if (!draggingReportKey.value || draggingReportKey.value === key) return
  dragOverReportKey.value = key
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
}

function handleReportDrop(targetKey, event) {
  const sourceKey = draggingReportKey.value || event.dataTransfer?.getData('text/plain')
  if (!sourceKey || sourceKey === targetKey) {
    handleReportDragEnd()
    return
  }
  const sourceIndex = props.visibleReportKeys.indexOf(sourceKey)
  const targetIndex = props.visibleReportKeys.indexOf(targetKey)
  if (sourceIndex < 0 || targetIndex < 0) {
    handleReportDragEnd()
    return
  }
  const nextKeys = [...props.visibleReportKeys]
  nextKeys.splice(sourceIndex, 1)
  nextKeys.splice(nextKeys.indexOf(targetKey), 0, sourceKey)
  emit('reorder-tabs', nextKeys)
  handleReportDragEnd()
}

function handleReportDragEnd() {
  draggingReportKey.value = ''
  dragOverReportKey.value = ''
}

function handleDocumentPointerDown(event) {
  if (libraryOpen.value && libraryRef.value && !libraryRef.value.contains(event.target)) libraryOpen.value = false
  if (datePickerOpen.value && datePickerRef.value && !datePickerRef.value.contains(event.target)) datePickerOpen.value = false
}

function handleDocumentKeydown(event) {
  if (event.key !== 'Escape') return
  libraryOpen.value = false
  datePickerOpen.value = false
}

onMounted(() => {
  document.addEventListener('pointerdown', handleDocumentPointerDown)
  document.addEventListener('keydown', handleDocumentKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', handleDocumentPointerDown)
  document.removeEventListener('keydown', handleDocumentKeydown)
})
</script>
