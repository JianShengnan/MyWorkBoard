<template>
  <div class="bsp-root">
    <button
      ref="triggerEl"
      type="button"
      class="bsp-trigger"
      :class="[size === 'sm' ? 'is-sm' : '', { 'is-open': open }]"
      :disabled="disabled"
      :aria-label="ariaLabel"
      :aria-expanded="open"
      aria-haspopup="listbox"
      @click="toggle"
    >
      <span class="bsp-value">{{ selectedLabel }}</span>
      <ChevronDown class="bsp-chevron" :size="15" aria-hidden="true" />
    </button>

    <Teleport to="body">
      <div
        v-if="open"
        ref="menuEl"
        class="bsp-popover"
        :style="popoverStyle"
        role="listbox"
        :aria-label="ariaLabel"
        @pointerdown.stop
        @click.stop
      >
        <div class="bsp-col bsp-primary-col">
          <button
            type="button"
            class="bsp-item"
            :class="{ 'is-selected': !selectedId }"
            role="option"
            :aria-selected="!selectedId"
            @mouseenter="hoveredParentId = ''"
            @click="choose('')"
          >
            <Check v-if="!selectedId" class="bsp-check" :size="14" aria-hidden="true" />
            <span v-else class="bsp-check-spacer" aria-hidden="true" />
            <span class="bsp-label">月度总预算</span>
          </button>

          <div v-if="groups.length" class="bsp-divider" aria-hidden="true" />

          <button
            v-for="group in groups"
            :key="group.id"
            type="button"
            class="bsp-item"
            :class="{
              'is-active': activeParentId === group.id,
              'is-selected': selectedId === group.id || activeChildBelongsTo(group.id)
            }"
            role="option"
            :aria-selected="selectedId === group.id"
            @mouseenter="hoveredParentId = group.id"
            @focus="hoveredParentId = group.id"
            @click="onPrimaryClick(group)"
          >
            <Check v-if="selectedId === group.id" class="bsp-check" :size="14" aria-hidden="true" />
            <span v-else class="bsp-check-spacer" aria-hidden="true" />
            <span class="bsp-label">{{ group.name }}</span>
            <ChevronRight v-if="group.children.length" class="bsp-arrow" :size="14" aria-hidden="true" />
          </button>

          <p v-if="!groups.length" class="bsp-empty">暂无支出分类</p>
        </div>

        <div v-if="activeGroup && activeGroup.children.length" class="bsp-col bsp-secondary-col">
          <button
            type="button"
            class="bsp-item is-parent-all"
            :class="{ 'is-selected': selectedId === activeGroup.id }"
            role="option"
            :aria-selected="selectedId === activeGroup.id"
            @click="choose(activeGroup.id)"
          >
            <Check v-if="selectedId === activeGroup.id" class="bsp-check" :size="14" aria-hidden="true" />
            <span v-else class="bsp-check-spacer" aria-hidden="true" />
            <span class="bsp-label">整个「{{ activeGroup.name }}」</span>
          </button>

          <div class="bsp-divider" aria-hidden="true" />

          <button
            v-for="child in activeGroup.children"
            :key="child.id"
            type="button"
            class="bsp-item"
            :class="{ 'is-selected': selectedId === child.id }"
            role="option"
            :aria-selected="selectedId === child.id"
            @click="choose(child.id)"
          >
            <Check v-if="selectedId === child.id" class="bsp-check" :size="14" aria-hidden="true" />
            <span v-else class="bsp-check-spacer" aria-hidden="true" />
            <span class="bsp-label">{{ child.name }}</span>
          </button>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { Check, ChevronDown, ChevronRight } from 'lucide-vue-next'

const props = defineProps({
  modelValue: { type: [String, Number], default: '' },
  categories: { type: Array, default: () => [] },
  placeholder: { type: String, default: '月度总预算' },
  size: { type: String, default: 'default' },
  disabled: Boolean,
  ariaLabel: { type: String, default: '预算范围' }
})
const emit = defineEmits(['update:modelValue', 'change'])

const open = ref(false)
const hoveredParentId = ref('')
const triggerEl = ref(null)
const menuEl = ref(null)
const popoverStyle = ref({})

const selectedId = computed(() => String(props.modelValue ?? '').trim())

const expenseCategories = computed(() => (
  (props.categories || []).filter(c => c && !c.deleted && (!c.kind || c.kind === 'EXPENSE'))
))

const categoryById = computed(() => new Map(expenseCategories.value.map(c => [String(c.id), c])))

const groups = computed(() => {
  const primaries = expenseCategories.value.filter(c => !c.parentId)
  const childrenByParent = new Map()
  for (const c of expenseCategories.value) {
    if (!c.parentId) continue
    const parentKey = String(c.parentId)
    if (!childrenByParent.has(parentKey)) childrenByParent.set(parentKey, [])
    childrenByParent.get(parentKey).push({ id: String(c.id), name: c.name })
  }
  const result = []
  const seen = new Set()
  for (const parent of primaries) {
    const id = String(parent.id)
    seen.add(id)
    result.push({
      id,
      name: parent.name,
      children: childrenByParent.get(id) || []
    })
  }
  for (const c of expenseCategories.value) {
    const id = String(c.id)
    if (!seen.has(id) && !c.parentId) {
      seen.add(id)
      result.push({ id, name: c.name, children: childrenByParent.get(id) || [] })
    }
  }
  return result
})

const selectedParentId = computed(() => {
  if (!selectedId.value) return ''
  const cat = categoryById.value.get(selectedId.value)
  if (!cat) return ''
  return cat.parentId ? String(cat.parentId) : String(cat.id)
})

const activeParentId = computed(() => hoveredParentId.value || selectedParentId.value)
const activeGroup = computed(() => groups.value.find(g => g.id === activeParentId.value) || null)

const selectedLabel = computed(() => {
  if (!selectedId.value) return '月度总预算'
  const cat = categoryById.value.get(selectedId.value)
  if (!cat) return props.placeholder || '月度总预算'
  if (cat.parentId) {
    const parent = categoryById.value.get(String(cat.parentId))
    return parent ? `${parent.name} / ${cat.name}` : cat.name
  }
  return cat.name
})

function activeChildBelongsTo(parentId) {
  if (!selectedId.value) return false
  const cat = categoryById.value.get(selectedId.value)
  return Boolean(cat?.parentId && String(cat.parentId) === parentId)
}

function updatePosition() {
  const trigger = triggerEl.value
  if (!trigger) return
  const rect = trigger.getBoundingClientRect()
  const vw = window.innerWidth
  const vh = window.innerHeight
  const pad = 8
  const hasSecondCol = Boolean(activeGroup.value?.children?.length)
  const estWidth = hasSecondCol ? Math.min(392, vw - pad * 2) : Math.min(Math.max(rect.width, 196), vw - pad * 2)
  const estHeight = 280
  let left = rect.left
  if (left + estWidth > vw - pad) left = Math.max(pad, vw - estWidth - pad)
  const spaceBelow = vh - rect.bottom - pad
  const top = spaceBelow >= 200 || spaceBelow >= rect.top - pad
    ? rect.bottom + 6
    : Math.max(pad, rect.top - Math.min(estHeight, rect.top - pad) - 6)
  popoverStyle.value = {
    left: `${Math.round(left)}px`,
    top: `${Math.round(top)}px`,
    minWidth: `${Math.round(Math.min(rect.width, vw - pad * 2))}px`,
    maxWidth: `${Math.round(vw - pad * 2)}px`
  }
}

async function toggle() {
  if (props.disabled) return
  if (open.value) {
    close()
    return
  }
  hoveredParentId.value = selectedParentId.value
  open.value = true
  await nextTick()
  updatePosition()
}

function close() {
  open.value = false
}

function choose(value) {
  const next = String(value ?? '')
  emit('update:modelValue', next)
  emit('change', next)
  close()
}

function onPrimaryClick(group) {
  if (!group.children.length) {
    choose(group.id)
    return
  }
  if (hoveredParentId.value !== group.id) {
    hoveredParentId.value = group.id
    void nextTick(updatePosition)
    return
  }
  choose(group.id)
}

function onDocumentPointerDown(event) {
  if (!open.value) return
  const target = event.target
  if (triggerEl.value?.contains(target) || menuEl.value?.contains(target)) return
  close()
}

function onDocumentKeyDown(event) {
  if (event.key === 'Escape' && open.value) {
    event.stopPropagation()
    close()
  }
}

watch(activeGroup, () => {
  if (open.value) void nextTick(updatePosition)
})

watch(open, isOpen => {
  if (isOpen) {
    window.addEventListener('pointerdown', onDocumentPointerDown, true)
    window.addEventListener('keydown', onDocumentKeyDown, true)
    window.addEventListener('resize', updatePosition)
    window.addEventListener('scroll', updatePosition, true)
  } else {
    window.removeEventListener('pointerdown', onDocumentPointerDown, true)
    window.removeEventListener('keydown', onDocumentKeyDown, true)
    window.removeEventListener('resize', updatePosition)
    window.removeEventListener('scroll', updatePosition, true)
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('pointerdown', onDocumentPointerDown, true)
  window.removeEventListener('keydown', onDocumentKeyDown, true)
  window.removeEventListener('resize', updatePosition)
  window.removeEventListener('scroll', updatePosition, true)
})
</script>

<style scoped>
.bsp-root {
  display: block;
  width: 100%;
  min-width: 0;
}
.bsp-trigger {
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
  background: var(--well-bg, var(--paper));
  box-shadow: var(--well-shadow, none);
  color: var(--ink);
  font-size: 13.5px;
  font-weight: 500;
  text-align: left;
  outline: none;
  cursor: pointer;
  transition: border-color .15s ease, box-shadow .15s ease, background-color .15s ease;
}
.bsp-trigger.is-sm {
  height: 32px;
  padding: 0 9px 0 11px;
  border-radius: 9px;
  font-size: 12.5px;
}
.bsp-trigger:hover:not(:disabled) {
  border-color: var(--line2);
}
.bsp-trigger:focus-visible,
.bsp-trigger.is-open {
  background: var(--card);
  border-color: var(--tactile-accent, var(--accent));
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--tactile-accent, var(--accent)) 18%, transparent);
}
.bsp-trigger:disabled {
  opacity: .5;
  cursor: not-allowed;
}
.bsp-value {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bsp-chevron {
  flex: 0 0 auto;
  color: var(--muted);
  transition: transform .16s ease, color .16s ease;
}
.bsp-trigger.is-open .bsp-chevron {
  transform: rotate(180deg);
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
}
</style>

<style>
.bsp-popover {
  position: fixed;
  z-index: 1400;
  display: flex;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow-hover, 0 14px 36px rgba(15, 23, 42, .16));
  color: var(--ink);
}
.bsp-col {
  display: flex;
  min-width: 176px;
  max-width: 210px;
  max-height: 276px;
  flex: 1 1 auto;
  flex-direction: column;
  gap: 2px;
  overflow-y: auto;
  padding: 5px;
  scrollbar-width: thin;
}
.bsp-secondary-col {
  border-left: 1px solid var(--line);
  background: color-mix(in srgb, var(--paper) 42%, var(--card));
}
.bsp-divider {
  height: 1px;
  flex: none;
  margin: 3px 6px;
  background: var(--line);
}
.bsp-item {
  display: flex;
  width: 100%;
  min-height: 34px;
  flex: none;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: var(--ink);
  font-size: 13px;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
  transition: background-color .12s ease, color .12s ease;
}
.bsp-item:hover,
.bsp-item.is-active {
  background: color-mix(in srgb, var(--tactile-accent-soft, var(--accent-soft)) 72%, var(--card));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
}
.bsp-item.is-selected {
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
  font-weight: 650;
}
.bsp-item.is-parent-all {
  font-size: 12.5px;
  color: var(--ink2);
}
.bsp-check,
.bsp-check-spacer {
  flex: 0 0 14px;
  width: 14px;
  height: 14px;
}
.bsp-check {
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
}
.bsp-label {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bsp-arrow {
  flex: 0 0 auto;
  color: var(--muted);
}
.bsp-empty {
  margin: 8px 0;
  color: var(--muted);
  font-size: 12px;
  text-align: center;
}
@media (max-width: 480px) {
  .bsp-col {
    min-width: 138px;
    max-width: 46vw;
  }
}
</style>
