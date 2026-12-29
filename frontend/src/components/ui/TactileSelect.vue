<template>
  <SelectRoot :model-value="internalValue" :disabled="disabled" @update:model-value="onSelect">
    <SelectTrigger class="ts-trigger" :class="[sizeClass, { 'is-placeholder': isPlaceholder }]" :aria-label="ariaLabel">
      <SelectValue :placeholder="placeholder">{{ selectedLabel }}</SelectValue>
      <ChevronDown class="ts-chevron" :size="15" aria-hidden="true" />
    </SelectTrigger>
    <SelectPortal>
      <SelectContent class="ts-content" position="popper" :side-offset="6" align="start">
        <SelectViewport class="ts-viewport">
          <SelectItem
            v-for="opt in normalizedOptions"
            :key="opt.key"
            class="ts-item"
            :value="opt.token"
            :disabled="opt.disabled"
          >
            <SelectItemIndicator class="ts-check"><Check :size="14" aria-hidden="true" /></SelectItemIndicator>
            <SelectItemText>{{ opt.label }}</SelectItemText>
          </SelectItem>
        </SelectViewport>
      </SelectContent>
    </SelectPortal>
  </SelectRoot>
</template>

<script setup>
import { computed } from 'vue'
import {
  SelectContent, SelectItem, SelectItemIndicator, SelectItemText,
  SelectPortal, SelectRoot, SelectTrigger, SelectValue, SelectViewport
} from 'reka-ui'
import { Check, ChevronDown } from 'lucide-vue-next'

const EMPTY_TOKEN = '__tactile_select_empty__'

const props = defineProps({
  modelValue: { type: [String, Number, Boolean], default: '' },
  options: { type: Array, default: () => [] },
  placeholder: { type: String, default: '请选择' },
  disabled: Boolean,
  size: { type: String, default: 'default' },
  ariaLabel: { type: String, default: undefined }
})
const emit = defineEmits(['update:modelValue', 'change'])

const normalizedOptions = computed(() => props.options.map((opt, idx) => {
  const raw = typeof opt === 'object' && opt !== null ? opt.value : opt
  const label = typeof opt === 'object' && opt !== null ? opt.label : String(opt)
  const str = raw === '' || raw == null ? EMPTY_TOKEN : String(raw)
  return {
    key: `${str}-${idx}`,
    raw,
    token: str,
    label,
    disabled: Boolean(typeof opt === 'object' && opt?.disabled)
  }
}))

const internalValue = computed(() => (
  props.modelValue === '' || props.modelValue == null ? EMPTY_TOKEN : String(props.modelValue)
))

const currentOption = computed(() => normalizedOptions.value.find(o => o.token === internalValue.value))
const selectedLabel = computed(() => currentOption.value ? currentOption.value.label : props.placeholder)
const isPlaceholder = computed(() => !currentOption.value || (currentOption.value.token === EMPTY_TOKEN && !currentOption.value.label))
const sizeClass = computed(() => props.size === 'sm' ? 'is-sm' : '')

function onSelect(token) {
  const hit = normalizedOptions.value.find(o => o.token === token)
  const next = hit ? hit.raw : (token === EMPTY_TOKEN ? '' : token)
  emit('update:modelValue', next)
  emit('change', next)
}
</script>

<style scoped>
.ts-trigger {
  display: inline-flex;
  width: 100%;
  min-width: 0;
  height: 38px;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 0 11px 0 13px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: var(--well-bg);
  box-shadow: var(--well-shadow);
  color: var(--ink);
  font-size: 13.5px;
  font-weight: 500;
  text-align: left;
  outline: none;
  cursor: pointer;
  transition: border-color .15s ease, box-shadow .15s ease, background-color .15s ease;
}
.ts-trigger.is-sm {
  height: 32px;
  padding: 0 9px 0 11px;
  border-radius: 9px;
  font-size: 12.5px;
}
.ts-trigger.is-placeholder { color: var(--muted); }
.ts-trigger:hover:not(:disabled) { border-color: var(--line2); }
.ts-trigger:focus-visible,
.ts-trigger[data-state="open"] {
  background: var(--card);
  border-color: var(--tactile-accent, var(--accent));
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--tactile-accent, var(--accent)) 18%, transparent);
}
.ts-trigger:disabled { opacity: .5; cursor: not-allowed; }
.ts-trigger :deep(> span:first-child) {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ts-chevron { flex: 0 0 auto; color: var(--muted); transition: transform .16s ease; }
.ts-trigger[data-state="open"] .ts-chevron { transform: rotate(180deg); color: var(--accent-ink, var(--tactile-accent)); }
</style>

<style>
.ts-content {
  z-index: 1400;
  min-width: var(--reka-select-trigger-width);
  max-height: min(300px, var(--reka-select-content-available-height, 300px));
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow), 0 16px 36px -8px rgba(24, 18, 12, 0.22);
  color: var(--ink);
}
.ts-viewport {
  padding: 5px;
  max-height: 290px;
  overflow-y: auto;
}
.ts-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 34px;
  padding: 6px 12px 6px 30px;
  border-radius: 9px;
  color: var(--ink2);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  outline: none;
  user-select: none;
  transition: background-color .12s ease, color .12s ease;
}
.ts-item[data-highlighted] {
  background: var(--well-bg);
  color: var(--ink);
}
.ts-item[data-state="checked"] {
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink, var(--tactile-accent));
  font-weight: 650;
}
.ts-item[data-disabled] {
  opacity: .42;
  cursor: not-allowed;
}
.ts-check {
  position: absolute;
  left: 9px;
  display: grid;
  place-items: center;
  color: var(--accent-ink, var(--tactile-accent));
}
</style>
