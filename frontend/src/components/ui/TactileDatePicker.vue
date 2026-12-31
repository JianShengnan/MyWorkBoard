<template>
  <div ref="rootRef" class="tdp-root" :class="{ 'is-sm': size === 'sm', 'is-disabled': disabled }">
    <button
      ref="triggerRef"
      type="button"
      class="tdp-trigger num"
      :class="{ 'is-open': open, 'is-placeholder': !modelValue }"
      :disabled="disabled"
      :aria-expanded="open"
      aria-haspopup="dialog"
      :aria-label="ariaLabel || `选择日期，当前 ${displayLabel}`"
      @click="toggle"
    >
      <span class="tdp-value">{{ displayLabel }}</span>
      <Calendar :size="14" class="tdp-icon" aria-hidden="true" />
    </button>

    <Teleport to="body">
      <div
        v-if="open"
        ref="panelRef"
        class="tdp-popover"
        role="dialog"
        :aria-label="ariaLabel || '选择日期'"
        :style="panelStyle"
      >
        <div class="tdp-head">
          <button type="button" class="tdp-nav" aria-label="上一年" title="上一年" @click="shiftYear(-1)">
            <ChevronsLeft :size="14" aria-hidden="true" />
          </button>
          <button type="button" class="tdp-nav" aria-label="上个月" title="上个月" @click="shiftMonth(-1)">
            <ChevronLeft :size="15" aria-hidden="true" />
          </button>
          <strong class="tdp-title num">{{ panelYear }}年{{ String(panelMonth).padStart(2, '0') }}月</strong>
          <button type="button" class="tdp-nav" aria-label="下个月" title="下个月" @click="shiftMonth(1)">
            <ChevronRight :size="15" aria-hidden="true" />
          </button>
          <button type="button" class="tdp-nav" aria-label="下一年" title="下一年" @click="shiftYear(1)">
            <ChevronsRight :size="14" aria-hidden="true" />
          </button>
        </div>

        <div class="tdp-weekdays" aria-hidden="true">
          <span v-for="w in WEEKDAYS" :key="w">{{ w }}</span>
        </div>

        <div class="tdp-grid">
          <button
            v-for="cell in cells"
            :key="cell.iso"
            type="button"
            class="tdp-day num"
            :class="{
              'is-other': !cell.inMonth,
              'is-today': cell.iso === todayIso,
              'is-active': cell.iso === modelValue
            }"
            :disabled="isDisabled(cell.iso)"
            @click="pick(cell.iso)"
          >
            {{ cell.day }}
          </button>
        </div>

        <div class="tdp-foot">
          <button v-if="clearable && modelValue" type="button" class="tdp-foot-btn is-muted" @click="clear">清除</button>
          <span v-else></span>
          <button type="button" class="tdp-foot-btn" :disabled="isDisabled(todayIso)" @click="pick(todayIso)">今天</button>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Calendar, ChevronLeft, ChevronRight, ChevronsLeft, ChevronsRight } from 'lucide-vue-next'

const props = defineProps({
  modelValue: { type: String, default: '' },
  placeholder: { type: String, default: '选择日期' },
  min: { type: String, default: '' },
  max: { type: String, default: '' },
  clearable: Boolean,
  disabled: Boolean,
  ariaLabel: { type: String, default: '' },
  size: { type: String, default: 'md' }
})
const emit = defineEmits(['update:modelValue', 'change'])

const WEEKDAYS = ['一', '二', '三', '四', '五', '六', '日']
const rootRef = ref(null)
const triggerRef = ref(null)
const panelRef = ref(null)
const open = ref(false)
const panelStyle = ref({})

function localToday() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

const todayIso = localToday()

function parseIso(val) {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(val || ''))
  if (!match) {
    const d = new Date()
    return { year: d.getFullYear(), month: d.getMonth() + 1, day: d.getDate() }
  }
  return { year: Number(match[1]), month: Number(match[2]), day: Number(match[3]) }
}

const initial = parseIso(props.modelValue || todayIso)
const panelYear = ref(initial.year)
const panelMonth = ref(initial.month)

watch(() => props.modelValue, val => {
  if (val) {
    const p = parseIso(val)
    panelYear.value = p.year
    panelMonth.value = p.month
  }
})

const displayLabel = computed(() => props.modelValue || props.placeholder)

function formatIso(year, month, day) {
  return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`
}

const cells = computed(() => {
  const year = panelYear.value
  const month = panelMonth.value
  const firstDow = new Date(year, month - 1, 1).getDay()
  const lead = (firstDow + 6) % 7 // 周一为首列
  const daysInMonth = new Date(year, month, 0).getDate()
  const prevMonthDate = new Date(year, month - 1, 0)
  const prevYear = prevMonthDate.getFullYear()
  const prevMonth = prevMonthDate.getMonth() + 1
  const prevDays = prevMonthDate.getDate()
  const nextMonthDate = new Date(year, month, 1)
  const nextYear = nextMonthDate.getFullYear()
  const nextMonth = nextMonthDate.getMonth() + 1

  const out = []
  for (let i = lead - 1; i >= 0; i -= 1) {
    const day = prevDays - i
    out.push({ iso: formatIso(prevYear, prevMonth, day), day, inMonth: false })
  }
  for (let day = 1; day <= daysInMonth; day += 1) {
    out.push({ iso: formatIso(year, month, day), day, inMonth: true })
  }
  const tail = (7 - (out.length % 7)) % 7
  for (let day = 1; day <= tail; day += 1) {
    out.push({ iso: formatIso(nextYear, nextMonth, day), day, inMonth: false })
  }
  return out
})

function isDisabled(iso) {
  if (props.min && iso < props.min) return true
  if (props.max && iso > props.max) return true
  return false
}

function shiftMonth(delta) {
  const d = new Date(panelYear.value, panelMonth.value - 1 + delta, 1)
  panelYear.value = d.getFullYear()
  panelMonth.value = d.getMonth() + 1
}

function shiftYear(delta) {
  panelYear.value += delta
}

function updatePosition() {
  const el = triggerRef.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  const popW = 276
  const popH = 314
  let left = rect.left
  if (left + popW > window.innerWidth - 10) left = Math.max(10, rect.right - popW)
  let top = rect.bottom + 6
  if (top + popH > window.innerHeight - 10 && rect.top - popH - 6 > 10) {
    top = rect.top - popH - 6
  }
  panelStyle.value = { top: `${Math.round(top)}px`, left: `${Math.round(left)}px`, width: `${popW}px` }
}

async function toggle() {
  if (props.disabled) return
  open.value = !open.value
  if (open.value) {
    const p = parseIso(props.modelValue || todayIso)
    panelYear.value = p.year
    panelMonth.value = p.month
    await nextTick()
    updatePosition()
  }
}

function pick(iso) {
  if (isDisabled(iso)) return
  emit('update:modelValue', iso)
  emit('change', iso)
  open.value = false
}

function clear() {
  emit('update:modelValue', '')
  emit('change', '')
  open.value = false
}

function onDocPointerDown(event) {
  if (!open.value) return
  const t = event.target
  if (rootRef.value?.contains(t) || panelRef.value?.contains(t)) return
  open.value = false
}

function onKeydown(event) {
  if (open.value && event.key === 'Escape') open.value = false
}

function onViewportChange() {
  if (open.value) updatePosition()
}

onMounted(() => {
  document.addEventListener('pointerdown', onDocPointerDown)
  document.addEventListener('keydown', onKeydown)
  window.addEventListener('resize', onViewportChange)
  window.addEventListener('scroll', onViewportChange, true)
})

onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', onDocPointerDown)
  document.removeEventListener('keydown', onKeydown)
  window.removeEventListener('resize', onViewportChange)
  window.removeEventListener('scroll', onViewportChange, true)
})
</script>

<style scoped>
.tdp-root {
  position: relative;
  display: inline-flex;
  width: 100%;
  min-width: 0;
}
.tdp-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  min-width: 128px;
  height: 36px;
  padding: 0 11px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--well-bg, var(--paper));
  box-shadow: var(--well-shadow);
  color: var(--ink);
  font: inherit;
  font-size: 13px;
  font-weight: 550;
  cursor: pointer;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}
.tdp-root.is-sm .tdp-trigger {
  height: 32px;
  min-width: 116px;
  padding: 0 9px;
  border-radius: 10px;
  font-size: 12px;
}
.tdp-trigger:hover:not(:disabled) {
  border-color: var(--line2);
}
.tdp-trigger.is-open,
.tdp-trigger:focus-visible {
  outline: none;
  border-color: var(--tactile-accent, var(--accent));
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--tactile-accent, var(--accent)) 18%, transparent);
}
.tdp-trigger:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.tdp-trigger.is-placeholder .tdp-value {
  color: var(--muted);
  font-weight: 450;
}
.tdp-value {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tdp-icon {
  flex: none;
  color: var(--muted);
}
@media (max-width: 480px) {
  .tdp-trigger,
  .tdp-root.is-sm .tdp-trigger {
    min-width: 0;
  }
}
</style>

<style>
.tdp-popover {
  max-width: calc(100vw - 24px);
  position: fixed;
  z-index: 2600;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 16px;
  background: linear-gradient(180deg, var(--surface-top, var(--card)), var(--surface-bot, var(--card)));
  color: var(--ink);
  box-shadow: 0 20px 44px -12px rgba(24, 18, 12, 0.28), 0 4px 12px rgba(0, 0, 0, 0.08);
}
.tdp-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  margin-bottom: 10px;
}
.tdp-title {
  flex: 1;
  text-align: center;
  font-size: 13px;
  font-weight: 700;
  color: var(--ink);
}
.tdp-nav {
  display: inline-grid;
  place-items: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: var(--ink2);
  cursor: pointer;
}
.tdp-nav:hover {
  border-color: var(--line);
  background: var(--well-bg, var(--paper));
  color: var(--ink);
}
.tdp-weekdays {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  margin-bottom: 4px;
  text-align: center;
  font-size: 11px;
  font-weight: 600;
  color: var(--muted);
}
.tdp-weekdays span {
  padding: 4px 0;
}
.tdp-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 3px;
}
.tdp-day {
  display: inline-grid;
  place-items: center;
  height: 32px;
  padding: 0;
  border: 1px solid transparent;
  border-radius: 9px;
  background: transparent;
  color: var(--ink);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: background 0.12s ease, border-color 0.12s ease, color 0.12s ease;
}
.tdp-day:hover:not(:disabled) {
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
}
.tdp-day.is-other {
  color: var(--muted);
  opacity: 0.55;
}
.tdp-day.is-today:not(.is-active) {
  border-color: color-mix(in srgb, var(--tactile-accent, var(--accent)) 45%, var(--line));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
  font-weight: 700;
}
.tdp-day.is-active {
  background: linear-gradient(180deg, var(--accent-top, var(--tactile-accent, var(--accent))), var(--accent-bot, var(--tactile-accent, var(--accent))));
  color: var(--on-accent, #fff);
  font-weight: 700;
  box-shadow: 0 2px 6px -2px color-mix(in srgb, var(--tactile-accent, var(--accent)) 55%, transparent);
}
.tdp-day:disabled {
  opacity: 0.28;
  cursor: not-allowed;
}
.tdp-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid var(--line);
}
.tdp-foot-btn {
  padding: 4px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
  font-size: 12px;
  font-weight: 650;
  cursor: pointer;
}
.tdp-foot-btn:hover:not(:disabled) {
  background: var(--tactile-accent-soft, var(--accent-soft));
}
.tdp-foot-btn.is-muted {
  color: var(--muted);
  font-weight: 500;
}
.tdp-foot-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
</style>
