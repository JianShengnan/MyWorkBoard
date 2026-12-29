<template>
  <Teleport to="body">
    <div
      v-if="open && habit"
      ref="menuEl"
      class="hcm-menu"
      :style="menuStyle"
      role="menu"
      :aria-label="`${habit.name} 操作菜单`"
      @pointerdown.stop
      @click.stop
    >
      <strong>{{ habit.name }}</strong>
      <button type="button" role="menuitem" @click="trigger('open-detail')"><Pencil :size="14" />打开详情</button>
      <button type="button" role="menuitem" @click="trigger('toggle-done')"><CheckCircle2 :size="14" />{{ done ? '取消今天打卡' : '今天打卡' }}</button>
      <button type="button" role="menuitem" @click="trigger('skip')"><Minus :size="14" />今天跳过</button>
      <button type="button" role="menuitem" @click="trigger('mark-missed')"><XCircle :size="14" />标记为未完成</button>
      <button type="button" role="menuitem" @click="trigger('open-log')"><FileText :size="14" />记录日志</button>
      <div class="hcm-divider" aria-hidden="true" />
      <button type="button" role="menuitem" class="danger" @click="trigger('delete')"><Trash2 :size="14" />删除习惯</button>
    </div>
  </Teleport>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { CheckCircle2, FileText, Minus, Pencil, Trash2, XCircle } from 'lucide-vue-next'

const props = defineProps({
  open: Boolean,
  habit: { type: Object, default: null },
  done: Boolean,
  x: { type: Number, default: 0 },
  y: { type: Number, default: 0 }
})

const emit = defineEmits(['close', 'open-detail', 'toggle-done', 'skip', 'mark-missed', 'open-log', 'delete'])

const menuEl = ref(null)
const pos = ref({ x: 0, y: 0 })

const menuStyle = computed(() => ({
  left: `${pos.value.x}px`,
  top: `${pos.value.y}px`
}))

async function clampPosition() {
  const pad = 8
  pos.value = {
    x: Math.max(pad, Math.min(props.x, window.innerWidth - 220)),
    y: Math.max(pad, Math.min(props.y, window.innerHeight - 280))
  }
  await nextTick()
  const el = menuEl.value
  if (!el || !props.open) return
  const rect = el.getBoundingClientRect()
  pos.value = {
    x: Math.max(pad, Math.min(props.x, window.innerWidth - rect.width - pad)),
    y: Math.max(pad, Math.min(props.y, window.innerHeight - rect.height - pad))
  }
}

function trigger(name) {
  const target = props.habit
  emit('close')
  if (target) emit(name, target)
}

function onPointerDown(event) {
  if (!props.open) return
  if (menuEl.value?.contains(event.target)) return
  emit('close')
}

function onKeyDown(event) {
  if (event.key === 'Escape' && props.open) {
    event.stopPropagation()
    emit('close')
  }
}

watch(() => [props.open, props.x, props.y], ([isOpen]) => {
  if (isOpen) {
    void clampPosition()
    window.addEventListener('pointerdown', onPointerDown, true)
    window.addEventListener('keydown', onKeyDown, true)
    window.addEventListener('scroll', onPointerDown, true)
  } else {
    window.removeEventListener('pointerdown', onPointerDown, true)
    window.removeEventListener('keydown', onKeyDown, true)
    window.removeEventListener('scroll', onPointerDown, true)
  }
}, { immediate: true })

onBeforeUnmount(() => {
  window.removeEventListener('pointerdown', onPointerDown, true)
  window.removeEventListener('keydown', onKeyDown, true)
  window.removeEventListener('scroll', onPointerDown, true)
})
</script>

<style>
.hcm-menu {
  position: fixed;
  z-index: 1400;
  display: flex;
  min-width: 196px;
  flex-direction: column;
  gap: 2px;
  padding: 6px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow-hover, 0 16px 40px rgba(15, 23, 42, .18));
  color: var(--ink);
}
.hcm-menu > strong {
  padding: 5px 10px 4px;
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hcm-menu > button {
  display: flex;
  width: 100%;
  min-height: 34px;
  align-items: center;
  gap: 9px;
  padding: 6px 10px;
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
.hcm-menu > button:hover {
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
}
.hcm-menu > button.danger {
  color: var(--down, #b94a39);
}
.hcm-menu > button.danger:hover {
  background: color-mix(in srgb, var(--down, #b94a39) 12%, transparent);
  color: var(--down, #b94a39);
}
.hcm-divider {
  height: 1px;
  margin: 4px 6px;
  background: var(--line);
}
</style>
