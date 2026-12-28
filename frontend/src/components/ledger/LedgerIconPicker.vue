<template>
  <fieldset class="ledger-icon-picker">
    <div class="lip-head">
      <legend>{{ label }}</legend>
      <span v-if="selectedOption" class="lip-current">{{ selectedOption.label }}</span>
    </div>
    <div v-if="showSearch" class="lip-search">
      <input
        v-model.trim="query"
        type="search"
        class="lip-search-input"
        placeholder="搜索图标（如：餐饮、房租、交通、宠物、医疗）"
        aria-label="搜索图标"
      />
    </div>
    <div class="lip-grid" :class="{ 'is-scrollable': showSearch }">
      <button
        v-for="option in filteredOptions"
        :key="option.value"
        type="button"
        :class="{ active: modelValue === option.value }"
        :aria-pressed="modelValue === option.value"
        :aria-label="option.label"
        :title="option.label"
        @click="$emit('update:modelValue', option.value)"
      >
        <component :is="option.component" />
        <span v-if="showSearch" class="lip-item-label">{{ option.label }}</span>
      </button>
      <p v-if="!filteredOptions.length" class="lip-empty">未找到匹配图标，换个关键词试试</p>
    </div>
  </fieldset>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ledgerIconOptionsFor } from './resourceIcons'

const props = defineProps({
  modelValue: { type: String, default: '' },
  label: { type: String, default: '图标' },
  type: { type: String, default: 'other' }
})
defineEmits(['update:modelValue'])

const query = ref('')
const iconOptions = computed(() => ledgerIconOptionsFor(props.type))
const showSearch = computed(() => iconOptions.value.length > 18)
const selectedOption = computed(() => iconOptions.value.find(item => item.value === props.modelValue) || null)

const filteredOptions = computed(() => {
  const q = query.value.toLowerCase()
  if (!q) return iconOptions.value
  return iconOptions.value.filter(option =>
    option.label.toLowerCase().includes(q)
    || option.value.toLowerCase().includes(q)
    || String(option.group || '').toLowerCase().includes(q)
    || String(option.keywords || '').toLowerCase().includes(q)
  )
})
</script>

<style scoped>
.ledger-icon-picker {
  margin: 0;
  padding: 0;
  border: 0;
}
.lip-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}
.ledger-icon-picker legend {
  padding: 0;
  color: var(--ink2);
  font-size: 12px;
  font-weight: 600;
}
.lip-current {
  color: var(--muted);
  font-size: 11.5px;
}
.lip-search {
  margin-bottom: 8px;
}
.lip-search-input {
  width: 100%;
  height: 34px;
  padding: 0 11px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--well-bg, var(--paper));
  box-shadow: var(--well-shadow);
  color: var(--ink);
  font: inherit;
  font-size: 12px;
}
.lip-search-input:focus {
  outline: none;
  border-color: var(--tactile-accent, var(--accent));
}
.lip-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 6px;
}
.lip-grid.is-scrollable {
  grid-template-columns: repeat(5, minmax(0, 1fr));
  max-height: 224px;
  overflow-y: auto;
  padding: 6px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--well-bg, var(--paper));
  box-shadow: var(--well-shadow);
}
.ledger-icon-picker button {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  min-height: 44px;
  align-items: center;
  justify-content: center;
  padding: 6px 4px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: linear-gradient(180deg, var(--btn-surface-top, var(--card)), var(--btn-surface-bot, var(--paper)));
  color: var(--ink2);
  font-size: 11px;
  cursor: pointer;
  transition: border-color 0.14s ease, background 0.14s ease, color 0.14s ease, transform 0.12s ease;
}
.ledger-icon-picker button:hover {
  border-color: color-mix(in srgb, var(--tactile-accent, var(--accent)) 48%, var(--line));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
  transform: translateY(-1px);
}
.ledger-icon-picker button.active {
  border-color: color-mix(in srgb, var(--tactile-accent, var(--accent)) 62%, var(--line));
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
  font-weight: 650;
}
.ledger-icon-picker svg {
  width: 17px;
  height: 17px;
  flex: none;
}
.lip-item-label {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 10.5px;
  line-height: 1.15;
}
.lip-empty {
  grid-column: 1 / -1;
  margin: 16px 0;
  text-align: center;
  color: var(--muted);
  font-size: 12px;
}
@media (max-width: 560px) {
  .lip-grid,
  .lip-grid.is-scrollable {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}
</style>
