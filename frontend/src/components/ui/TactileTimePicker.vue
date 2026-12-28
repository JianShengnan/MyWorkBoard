<template>
  <div ref="rootRef" class="ttp-root" :class="{ 'is-sm': size === 'sm', 'is-disabled': disabled }">
    <button
      ref="triggerRef"
      type="button"
      class="ttp-trigger num"
      :class="{ 'is-open': open, 'is-placeholder': !modelValue }"
      :disabled="disabled"
      :aria-expanded="open"
      aria-haspopup="listbox"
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
        role="listbox"
        :aria-label="ariaLabel || '选择时间（每半小时）'"
        :style="panelStyle"
      >
        <div class="ttp-head">
          <span>选择时间</span>
          <small>每半小时一档</small>
        </div>
        <div ref="gridRef" class="ttp-grid">
          <button
            v-for="slot in slots"
            :key="slot"
            type="button"
            role="option"
            class="ttp-slot num"
            :class="{ 'is-active': slot === modelValue }"
            :aria-selected="slot === modelValue"
            :data-slot="slot"
            @click="pick(slot)"
          >
            {{ slot }}
          </button>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { Clock } from 'lucide-vue-next'

const props = defineProps({
  modelValue: { type: String, default: '' },
  placeholder: { type: String, default: '选择时间' },
  stepMinutes: { type: Number, default: 30 },
  disabled: Boolean,
  ariaLabel: { type: String, default: '' },
  size: { type: String, default: 'md' }
})
const emit = defineEmits(['update:modelValue', 'change'])

const rootRef = ref(null)
const triggerRef = ref(null)
const panelRef = ref(null)
const gridRef = ref(null)
const open = ref(false)
const panelStyle = ref({})

const slots = computed(() => {
  const step = Math.max(5, Math.min(60, Number(props.stepMinutes) || 30))
  const list = []
  for (let m = 0; m < 24 * 60; m += step) {
    const hh = String(Math.floor(m / 60)).padStart(2, '0')
    const mm = String(m % 60).padStart(2, '0')
    list.push(`${hh}:${mm}`)
  }
  return list
})

const displayLabel = computed(() => props.modelValue || props.placeholder)

function updatePosition() {
  const el = triggerRef.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  const popW = 264
  const popH = 264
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
    await nextTick()
    updatePosition()
    const activeEl = gridRef.value?.querySelector('.ttp-slot.is-active')
      || gridRef.value?.querySelector('[data-slot="09:00"]')
    activeEl?.scrollIntoView({ block: 'center' })
  }
}

function pick(slot) {
  emit('update:modelValue', slot)
  emit('change', slot)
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
  padding-bottom: 7px;
  border-bottom: 1px solid var(--line);
  font-size: 12.5px;
  font-weight: 650;
  color: var(--ink);
}
.ttp-head small {
  font-size: 11px;
  font-weight: 500;
  color: var(--muted);
}
.ttp-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 5px;
  max-height: 206px;
  overflow-y: auto;
  padding-right: 2px;
}
.ttp-slot {
  height: 31px;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--well-bg, var(--paper));
  color: var(--ink2);
  font-size: 12px;
  font-weight: 550;
  cursor: pointer;
  transition: background 0.12s ease, border-color 0.12s ease, color 0.12s ease;
}
.ttp-slot:hover {
  border-color: color-mix(in srgb, var(--tactile-accent, var(--accent)) 48%, var(--line));
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
}
.ttp-slot.is-active {
  border-color: transparent;
  background: linear-gradient(180deg, var(--accent-top, var(--tactile-accent, var(--accent))), var(--accent-bot, var(--tactile-accent, var(--accent))));
  color: var(--on-accent, #fff);
  font-weight: 700;
  box-shadow: 0 2px 6px -2px color-mix(in srgb, var(--tactile-accent, var(--accent)) 55%, transparent);
}
</style>
