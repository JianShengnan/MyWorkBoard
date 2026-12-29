<template>
  <div ref="rootRef" class="ttp-root" :class="{ 'is-sm': size === 'sm', 'is-disabled': disabled }">
    <button
      ref="triggerRef"
      type="button"
      class="ttp-trigger num"
      :class="{ 'is-open': open, 'is-placeholder': !modelValue }"
      :disabled="disabled"
      :aria-expanded="open"
      aria-haspopup="dialog"
      :aria-label="ariaLabel || `选择时间，当前 ${displayLabel}`"
      @click="toggle"
    >
      <span class="ttp-value">{{ displayLabel }}</span>
      <Clock :size="14" class="ttp-icon" aria-hidden="true" />
    </button>

    <Teleport to="body">
      <div
        v-if="open"
        ref="panelRef"
        class="ttp-popover"
        role="dialog"
        :aria-label="ariaLabel || '选择时间'"
        :style="panelStyle"
      >
        <div class="ttp-head">
          <span>选择时间</span>
          <strong class="ttp-preview num">{{ selectedHour }}:{{ selectedMinute }}</strong>
        </div>

        <div class="ttp-columns">
          <div class="ttp-col">
            <div class="ttp-col-label">时</div>
            <div ref="hourListRef" class="ttp-scroll" role="listbox" aria-label="小时">
              <button
                v-for="h in HOURS"
                :key="h"
                type="button"
                role="option"
                class="ttp-opt num"
                :class="{ 'is-active': h === selectedHour }"
                :aria-selected="h === selectedHour"
                :data-hour="h"
                @click="pickHour(h)"
              >
                {{ h }}
              </button>
            </div>
          </div>

          <div class="ttp-col-divider" aria-hidden="true">:</div>

          <div class="ttp-col">
            <div class="ttp-col-label">分</div>
            <div ref="minuteListRef" class="ttp-scroll" role="listbox" aria-label="分钟">
              <button
                v-for="m in MINUTES"
                :key="m"
                type="button"
                role="option"
                class="ttp-opt num"
                :class="{ 'is-active': m === selectedMinute }"
                :aria-selected="m === selectedMinute"
                :data-minute="m"
                @click="pickMinute(m)"
              >
                {{ m }}
              </button>
            </div>
          </div>
        </div>

        <div class="ttp-foot">
          <button type="button" class="ttp-done" @click="confirm">确定</button>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Clock } from 'lucide-vue-next'

const props = defineProps({
  modelValue: { type: String, default: '' },
  placeholder: { type: String, default: '选择时间' },
  disabled: Boolean,
  ariaLabel: { type: String, default: '' },
  size: { type: String, default: 'md' }
})
const emit = defineEmits(['update:modelValue', 'change'])

const HOURS = Array.from({ length: 24 }, (_, i) => String(i).padStart(2, '0'))
const MINUTES = ['00', '15', '30', '45']

const rootRef = ref(null)
const triggerRef = ref(null)
const panelRef = ref(null)
const hourListRef = ref(null)
const minuteListRef = ref(null)
const open = ref(false)
const panelStyle = ref({})

function parseHm(value) {
  const match = /^(\d{1,2}):(\d{2})$/.exec(String(value || '').trim())
  if (!match) return { hour: '09', minute: '00' }
  const h = Math.min(23, Math.max(0, Number(match[1])))
  const rawMin = Math.min(59, Math.max(0, Number(match[2])))
  // 对齐到最近的 15 分钟档用于高亮
  const nearest = MINUTES.reduce((best, cur) =>
    Math.abs(Number(cur) - rawMin) < Math.abs(Number(best) - rawMin) ? cur : best, '00')
  return { hour: String(h).padStart(2, '0'), minute: nearest }
}

const initial = parseHm(props.modelValue)
const selectedHour = ref(initial.hour)
const selectedMinute = ref(initial.minute)

watch(() => props.modelValue, val => {
  if (val) {
    const parsed = parseHm(val)
    selectedHour.value = parsed.hour
    selectedMinute.value = parsed.minute
  }
})

const displayLabel = computed(() => props.modelValue || props.placeholder)

function emitCurrent() {
  const next = `${selectedHour.value}:${selectedMinute.value}`
  emit('update:modelValue', next)
  emit('change', next)
}

function pickHour(h) {
  selectedHour.value = h
  emitCurrent()
}

function pickMinute(m) {
  selectedMinute.value = m
  emitCurrent()
}

function confirm() {
  emitCurrent()
  open.value = false
}

function updatePosition() {
  const el = triggerRef.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  const popW = 220
  const popH = 294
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
    const parsed = parseHm(props.modelValue)
    selectedHour.value = parsed.hour
    selectedMinute.value = parsed.minute
    await nextTick()
    updatePosition()
    hourListRef.value?.querySelector('.ttp-opt.is-active')?.scrollIntoView({ block: 'center' })
    minuteListRef.value?.querySelector('.ttp-opt.is-active')?.scrollIntoView({ block: 'center' })
  }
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
.ttp-root {
  position: relative;
  display: inline-flex;
  width: 100%;
  min-width: 0;
}
.ttp-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  min-width: 104px;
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
.ttp-root.is-sm .ttp-trigger {
  height: 32px;
  min-width: 92px;
  padding: 0 9px;
  border-radius: 10px;
  font-size: 12px;
}
.ttp-trigger:hover:not(:disabled) {
  border-color: var(--line2);
}
.ttp-trigger.is-open,
.ttp-trigger:focus-visible {
  outline: none;
  border-color: var(--tactile-accent, var(--accent));
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--tactile-accent, var(--accent)) 18%, transparent);
}
.ttp-trigger:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.ttp-trigger.is-placeholder .ttp-value {
  color: var(--muted);
  font-weight: 450;
}
.ttp-icon {
  flex: none;
  color: var(--muted);
}
</style>

<style>
.ttp-popover {
  position: fixed;
  z-index: 2600;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 16px;
  background: linear-gradient(180deg, var(--surface-top, var(--card)), var(--surface-bot, var(--card)));
  color: var(--ink);
  box-shadow: 0 20px 44px -12px rgba(24, 18, 12, 0.28), 0 4px 12px rgba(0, 0, 0, 0.08);
}
.ttp-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 10px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--line);
  font-size: 12px;
  font-weight: 600;
  color: var(--muted);
}
.ttp-preview {
  font-size: 15px;
  font-weight: 700;
  color: var(--ink);
}
.ttp-columns {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 12px minmax(0, 1fr);
  align-items: stretch;
  gap: 4px;
}
.ttp-col {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.ttp-col-label {
  margin-bottom: 5px;
  text-align: center;
  font-size: 11px;
  font-weight: 600;
  color: var(--muted);
}
.ttp-col-divider {
  display: grid;
  place-items: center;
  padding-top: 18px;
  color: var(--muted);
  font-weight: 700;
}
.ttp-scroll {
  display: flex;
  flex-direction: column;
  gap: 4px;
  height: 176px;
  overflow-y: auto;
  padding: 4px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--well-bg, var(--paper));
  box-shadow: var(--well-shadow);
  scroll-snap-type: y proximity;
  overscroll-behavior: contain;
}
.ttp-opt {
  flex: none;
  height: 32px;
  min-height: 32px;
  min-width: 0;
  padding: 0;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: var(--ink2);
  font-size: 13px;
  font-weight: 550;
  cursor: pointer;
  scroll-snap-align: center;
  transition: background 0.12s ease, color 0.12s ease;
}
.ttp-opt:hover {
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
}
.ttp-opt.is-active {
  background: linear-gradient(180deg, var(--accent-top, var(--tactile-accent, var(--accent))), var(--accent-bot, var(--tactile-accent, var(--accent))));
  color: var(--on-accent, #fff);
  font-weight: 700;
  box-shadow: 0 2px 6px -2px color-mix(in srgb, var(--tactile-accent, var(--accent)) 55%, transparent);
}
.ttp-foot {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid var(--line);
}
.ttp-done {
  height: 30px;
  min-height: 30px;
  padding: 0 14px;
  border: 0;
  border-radius: 9px;
  background: linear-gradient(180deg, var(--accent-top, var(--tactile-accent, var(--accent))), var(--accent-bot, var(--tactile-accent, var(--accent))));
  color: var(--on-accent, #fff);
  font-size: 12px;
  font-weight: 650;
  cursor: pointer;
}
</style>
