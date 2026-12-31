<template>
  <div ref="rootRef" class="mp-wrap">
    <button class="mp-step" type="button" aria-label="上个月" title="上个月" @click="step(-1)">
      <ChevronLeft :size="16" aria-hidden="true" />
    </button>
    <button
      class="mp-trigger num"
      type="button"
      :aria-expanded="open"
      aria-haspopup="dialog"
      :aria-label="`选择月份，当前 ${displayLabel}`"
      @click="toggle"
    >
      <span>{{ displayLabel }}</span>
      <Calendar :size="14" aria-hidden="true" />
    </button>
    <button class="mp-step" type="button" aria-label="下个月" title="下个月" @click="step(1)">
      <ChevronRight :size="16" aria-hidden="true" />
    </button>

    <div v-if="open" class="mp-popover" role="dialog" aria-label="选择年月">
      <div class="mp-pop-head">
        <button class="mp-year-btn" type="button" aria-label="上一年" @click="panelYear -= 1">
          <ChevronLeft :size="15" aria-hidden="true" />
        </button>
        <strong class="num">{{ panelYear }} 年</strong>
        <button class="mp-year-btn" type="button" aria-label="下一年" @click="panelYear += 1">
          <ChevronRight :size="15" aria-hidden="true" />
        </button>
      </div>
      <div class="mp-grid">
        <button
          v-for="m in 12"
          :key="m"
          type="button"
          class="mp-month num"
          :class="{ 'is-active': isSelected(m), 'is-current': isCurrentMonth(m) }"
          @click="pick(m)"
        >
          {{ m }} 月
        </button>
      </div>
      <div class="mp-pop-foot">
        <button type="button" class="mp-today" @click="pickToday">回到本月</button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Calendar, ChevronLeft, ChevronRight } from 'lucide-vue-next'

const props = defineProps({
  modelValue: { type: String, required: true }
})
const emit = defineEmits(['update:modelValue'])

const rootRef = ref(null)
const open = ref(false)

function parseYm(value) {
  const [y, m] = String(value || '').split('-').map(Number)
  const now = new Date()
  return {
    year: Number.isFinite(y) && y > 1900 ? y : now.getFullYear(),
    month: Number.isFinite(m) && m >= 1 && m <= 12 ? m : now.getMonth() + 1
  }
}

const parsed = computed(() => parseYm(props.modelValue))
const panelYear = ref(parsed.value.year)
watch(parsed, v => { panelYear.value = v.year })

const displayLabel = computed(() => `${parsed.value.year}年${String(parsed.value.month).padStart(2, '0')}月`)

const now = new Date()
const nowYear = now.getFullYear()
const nowMonth = now.getMonth() + 1

function formatYm(year, month) {
  return `${year}-${String(month).padStart(2, '0')}`
}

function step(delta) {
  const { year, month } = parsed.value
  const d = new Date(year, month - 1 + delta, 1)
  emit('update:modelValue', formatYm(d.getFullYear(), d.getMonth() + 1))
}

function toggle() {
  open.value = !open.value
  if (open.value) panelYear.value = parsed.value.year
}

function pick(month) {
  emit('update:modelValue', formatYm(panelYear.value, month))
  open.value = false
}

function pickToday() {
  const d = new Date()
  emit('update:modelValue', formatYm(d.getFullYear(), d.getMonth() + 1))
  open.value = false
}

function isSelected(month) {
  return panelYear.value === parsed.value.year && month === parsed.value.month
}

function isCurrentMonth(month) {
  return panelYear.value === nowYear && month === nowMonth
}

function onDocPointerDown(event) {
  if (!open.value) return
  if (rootRef.value && !rootRef.value.contains(event.target)) open.value = false
}
function onKeydown(event) {
  if (open.value && event.key === 'Escape') open.value = false
}

onMounted(() => {
  document.addEventListener('pointerdown', onDocPointerDown)
  document.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', onDocPointerDown)
  document.removeEventListener('keydown', onKeydown)
})
</script>

<style scoped>
.mp-wrap {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 3px;
  border: 1px solid var(--line);
  border-radius: 13px;
  background: var(--well-bg);
  box-shadow: var(--well-shadow);
}
.mp-step,
.mp-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 32px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: transparent;
  color: var(--ink2);
  cursor: pointer;
  transition: background-color .14s ease, color .14s ease, border-color .14s ease;
}
.mp-step { width: 32px; padding: 0; }
.mp-trigger { gap: 7px; padding: 0 11px; font-size: 13.5px; font-weight: 650; color: var(--ink); white-space: nowrap; }
.mp-trigger svg { color: var(--muted); }
.mp-step:hover,
.mp-trigger:hover,
.mp-trigger[aria-expanded="true"] {
  background: linear-gradient(180deg, var(--btn-surface-top, var(--card)), var(--btn-surface-bot, var(--paper)));
  border-color: var(--line);
  color: var(--ink);
  box-shadow: inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, .82)), 0 1px 3px rgba(0, 0, 0, .08);
}
.mp-popover {
  position: absolute;
  top: calc(100% + 8px);
  left: 0;
  z-index: 90;
  width: 248px;
  max-width: calc(100vw - 24px);
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 16px;
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow), 0 18px 40px -10px rgba(24, 18, 12, 0.24);
}
@media (max-width: 640px) {
  .mp-popover {
    position: fixed;
    top: auto;
    left: 50%;
    bottom: calc(16px + env(safe-area-inset-bottom));
    transform: translateX(-50%);
    width: min(320px, calc(100vw - 24px));
    z-index: 210;
  }
}
.mp-pop-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.mp-pop-head strong { font-size: 14px; color: var(--ink); }
.mp-year-btn {
  display: grid;
  width: 28px;
  height: 28px;
  place-items: center;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--well-bg);
  color: var(--ink2);
}
.mp-year-btn:hover { color: var(--ink); border-color: var(--line2); }
.mp-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 6px;
}
.mp-month {
  height: 34px;
  padding: 0;
  border: 1px solid transparent;
  border-radius: 9px;
  background: var(--well-bg);
  color: var(--ink2);
  font-size: 12.5px;
  font-weight: 600;
}
.mp-month:hover { border-color: var(--line2); color: var(--ink); }
.mp-month.is-current { border-color: color-mix(in srgb, var(--tactile-accent) 40%, var(--line)); color: var(--accent-ink, var(--tactile-accent)); }
.mp-month.is-active {
  border-color: transparent;
  background: linear-gradient(180deg, var(--accent-top, var(--tactile-accent)), var(--accent-bot, var(--tactile-accent)));
  color: var(--on-accent, #fff);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .3), 0 2px 0 var(--accent-lip, color-mix(in srgb, var(--tactile-accent) 68%, #000));
}
.mp-pop-foot {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid var(--line);
}
.mp-today {
  padding: 4px 10px;
  border: 0;
  border-radius: 8px;
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink, var(--tactile-accent));
  font-size: 12px;
  font-weight: 650;
}
</style>
