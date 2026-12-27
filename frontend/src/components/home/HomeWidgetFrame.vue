<template>
  <div class="hw-perspective" :class="{ 'is-anchor-wrap': variant === 'anchor' }">
    <section
      ref="cardRef"
      class="hw"
      :class="[`is-${variant}`, `tone-${tone}`, { 'is-editing': editing }]"
      :style="anchorStyle"
      @mousemove="onPointerMove"
      @mouseleave="onPointerLeave"
    >
      <div v-if="variant === 'anchor'" class="hw-anchor-shine" aria-hidden="true" />
      <span v-if="variant === 'card'" class="hw-bookmark" aria-hidden="true" />

      <header v-if="variant === 'tear'" class="hw-tear-top">
        <span class="hw-tear-title">{{ title }}</span>
        <div class="hw-tear-right">
          <slot name="actions" />
          <span v-if="count !== '' && count !== null && count !== undefined" class="hw-tear-count num">{{ count }}</span>
          <span v-else class="hw-pin-dots" aria-hidden="true"><i /><i /></span>
          <span v-if="editing" class="hw-drag" title="按住拖动调整顺序" aria-hidden="true"><GripVertical :size="14" /></span>
        </div>
      </header>

      <header v-else class="hw-head">
        <div class="hw-title">
          <div class="hw-title-row">
            <h2>{{ title }}</h2>
            <span v-if="count !== '' && count !== null && count !== undefined" class="hw-count num">{{ count }}</span>
          </div>
          <small v-if="meta && variant === 'anchor'" class="hw-anchor-meta">{{ meta }}</small>
        </div>
        <div class="hw-actions">
          <slot name="actions" />
          <router-link v-if="moreTo" class="hw-corner-link" :to="moreTo" :aria-label="moreLabel || '查看全部'" :title="moreLabel || '查看全部'">
            <span v-if="moreLabel" class="hw-cl-wrap"><span class="hw-cl-text">{{ moreLabel }}</span></span>
            <span aria-hidden="true">→</span>
          </router-link>
          <span v-if="editing" class="hw-drag" title="按住拖动调整顺序" aria-hidden="true"><GripVertical :size="15" /></span>
        </div>
      </header>

      <div class="hw-body"><slot /></div>

      <div v-if="$slots.well" class="hw-well">
        <div class="hw-well-inner"><slot name="well" /></div>
      </div>
      <footer v-else-if="$slots.footer" class="hw-foot"><slot name="footer" /></footer>
    </section>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { GripVertical } from 'lucide-vue-next'
import { computeCardTilt, NEUTRAL_TILT } from './tactileTilt.js'

const props = defineProps({
  title: { type: String, required: true },
  kicker: { type: String, default: '' },
  meta: { type: String, default: '' },
  count: { type: [String, Number], default: '' },
  variant: { type: String, default: 'card' },
  tone: { type: String, default: 'accent' },
  moreLabel: { type: String, default: '' },
  moreTo: { type: [String, Object], default: '' },
  editing: Boolean
})

const cardRef = ref(null)
const tilt = ref(NEUTRAL_TILT)

const anchorStyle = computed(() => {
  if (props.variant !== 'anchor') return undefined
  return {
    '--mx': `${tilt.value.glareX}%`,
    '--my': `${tilt.value.glareY}%`,
    transform: tilt.value.transform || undefined
  }
})

function prefersReducedMotion() {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function'
    && window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

function onPointerMove(event) {
  if (props.variant !== 'anchor' || props.editing || !cardRef.value) return
  tilt.value = computeCardTilt(event.clientX, event.clientY, cardRef.value.getBoundingClientRect(), {
    reducedMotion: prefersReducedMotion()
  })
}

function onPointerLeave() {
  if (props.variant !== 'anchor') return
  tilt.value = NEUTRAL_TILT
}
</script>

<style scoped>
.hw-perspective { height: 100%; min-width: 0; }
.hw-perspective.is-anchor-wrap { perspective: 900px; }

.hw {
  position: relative;
  display: flex;
  height: 100%;
  min-width: 0;
  flex-direction: column;
  overflow: hidden;
  padding: 20px 22px 16px;
  border: 1px solid var(--line);
  border-radius: var(--card-radius, 20px);
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow);
  transition: box-shadow 240ms var(--ease-tactile, ease), transform 220ms var(--ease-tactile, ease), border-color 180ms ease;
}
.hw.is-card:hover { box-shadow: var(--card-shadow-hover); }
.hw.is-editing { border-style: dashed; border-color: color-mix(in srgb, var(--accent) 48%, var(--line)); }

/* 4.5px 手账书签色条 */
.hw-bookmark {
  position: absolute;
  top: 20px;
  left: 0;
  width: 4.5px;
  height: 24px;
  border-radius: 0 5px 5px 0;
  background: var(--tactile-accent, var(--accent));
  box-shadow: 1px 1px 4px rgba(0, 0, 0, .14);
}
.hw.tone-income .hw-bookmark { background: var(--tactile-income, var(--up)); }
.hw.tone-cat-1 .hw-bookmark { background: var(--cat-1-fg); }
.hw.tone-cat-2 .hw-bookmark { background: var(--cat-2-fg); }
.hw.tone-cat-3 .hw-bookmark { background: var(--cat-3-fg); }
.hw.tone-cat-4 .hw-bookmark { background: var(--cat-4-fg); }
.hw.tone-cat-5 .hw-bookmark { background: var(--cat-5-fg); }

/* 深色锚点焦点卡 */
.hw.is-anchor {
  padding: 22px;
  border-radius: 22px;
  border-color: rgba(255, 255, 255, .10);
  background: linear-gradient(155deg, var(--anchor-bg) 0%, var(--anchor-bg-2) 100%);
  color: var(--anchor-ink);
  box-shadow: 0 4px 0 var(--anchor-lip), 0 18px 36px -10px rgba(0, 0, 0, .38), inset 0 1px 0 rgba(255, 255, 255, .16);
  transform-style: preserve-3d;
}
.hw-anchor-shine {
  position: absolute;
  inset: 0;
  pointer-events: none;
  background: radial-gradient(240px circle at var(--mx, 80%) var(--my, 20%), var(--anchor-glow), transparent 68%);
}
.hw.is-anchor .hw-head,
.hw.is-anchor .hw-body,
.hw.is-anchor .hw-foot { position: relative; z-index: 1; }
.hw.is-anchor .hw-title h2 { color: var(--anchor-muted); font-size: 13px; font-weight: 560; }
.hw-anchor-meta { display: block; margin-top: 2px; color: var(--anchor-muted); font-size: 11.5px; opacity: .78; }
.hw.is-anchor .hw-corner-link { color: var(--anchor-muted); }
.hw.is-anchor:hover .hw-corner-link,
.hw.is-anchor .hw-corner-link:hover { background: rgba(255, 255, 255, .12); color: var(--anchor-ink); }

/* 撕页台历便签卡 */
.hw.is-tear {
  padding: 0;
  border-radius: 17px;
}
.hw.is-tear:hover {
  transform: translateY(-3px);
  box-shadow: var(--card-shadow-hover);
}
.hw-tear-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 9px 14px;
  font-size: 12.5px;
  font-weight: 650;
  border-bottom: 1px dashed rgba(0, 0, 0, .09);
  background: var(--cat-1-bg);
  color: var(--cat-1-fg);
}
.hw.is-tear.tone-cat-2 .hw-tear-top,
.hw.is-tear.tone-income .hw-tear-top { background: var(--cat-2-bg); color: var(--cat-2-fg); }
.hw.is-tear.tone-cat-3 .hw-tear-top { background: var(--cat-3-bg); color: var(--cat-3-fg); }
.hw.is-tear.tone-cat-4 .hw-tear-top { background: var(--cat-4-bg); color: var(--cat-4-fg); }
.hw.is-tear.tone-cat-5 .hw-tear-top { background: var(--cat-5-bg); color: var(--cat-5-fg); }
.hw.is-tear.tone-accent .hw-tear-top { background: var(--accent-soft); color: var(--accent-ink); }
.hw-tear-title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.hw-tear-right { display: inline-flex; align-items: center; gap: 6px; flex-shrink: 0; }
.hw-tear-count { font-size: 12px; font-weight: 650; }
.hw-pin-dots { display: inline-flex; gap: 5px; align-items: center; }
.hw-pin-dots i { width: 5px; height: 5px; border-radius: 50%; background: currentColor; opacity: .35; box-shadow: inset 0 1px 1px rgba(0, 0, 0, .3); }
.hw.is-tear .hw-body { padding: 14px 16px 14px; }
.hw.is-tear .hw-foot { margin: 0 16px 12px; padding-top: 9px; }

/* 卡片头与右上角悬停展开链接 */
.hw-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; min-height: 28px; margin-bottom: 14px; }
.hw-title { min-width: 0; }
.hw-title-row { display: flex; align-items: center; gap: 8px; min-width: 0; }
.hw-title h2 { margin: 0; font-size: 15.5px; font-weight: 700; letter-spacing: -.015em; color: var(--ink); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.hw-count {
  min-width: 0;
  max-width: 45%;
  overflow: hidden;
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--well-bg);
  color: var(--muted);
  font-size: 11.5px;
  font-weight: 650;
  text-overflow: ellipsis;
  white-space: nowrap;
  box-shadow: inset 0 1px 2px rgba(0, 0, 0, .06);
}
.hw-actions { display: flex; flex: 0 0 auto; align-items: center; gap: 6px; }
.hw-corner-link {
  display: inline-flex;
  height: 28px;
  align-items: center;
  padding: 0 8px;
  border-radius: 999px;
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  text-decoration: none;
  transition: background 180ms ease, color 180ms ease, padding 220ms var(--ease-tactile, ease);
}
.hw-cl-wrap {
  display: grid;
  grid-template-columns: 0fr;
  opacity: 0;
  margin-right: 0;
  transition: grid-template-columns 240ms var(--ease-tactile, ease), opacity 180ms ease, margin-right 220ms var(--ease-tactile, ease);
}
.hw-cl-text { overflow: hidden; white-space: nowrap; }
.hw:hover .hw-corner-link,
.hw-corner-link:hover,
.hw-corner-link:focus-visible {
  padding: 0 10px;
  background: var(--tactile-accent-soft, var(--accent-soft));
  color: var(--accent-ink);
}
.hw:hover .hw-cl-wrap,
.hw-corner-link:hover .hw-cl-wrap,
.hw-corner-link:focus-visible .hw-cl-wrap {
  grid-template-columns: 1fr;
  opacity: 1;
  margin-right: 4px;
}

.hw-drag { display: grid; width: 26px; height: 26px; place-items: center; border: 1px solid var(--line2); border-radius: 8px; color: var(--muted); cursor: grab; }
.hw-body { min-width: 0; min-height: 0; flex: 1; display: flex; flex-direction: column; }

/* 固定 36px 高度内凹灵动详情槽（零页面抽动） */
.hw-well {
  display: flex;
  height: 36px;
  min-height: 36px;
  max-height: 36px;
  align-items: center;
  margin-top: 12px;
  padding: 0 12px;
  border-radius: 11px;
  background: var(--well-bg);
  box-shadow: var(--well-shadow);
  color: var(--ink2);
  font-size: 12px;
  overflow: hidden;
}
.hw-well-inner {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.hw-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--line);
  color: var(--muted);
  font-size: 12px;
}

/* 共享卡片内 3D 键帽微按钮与内凹分段开关 */
.hw :deep(button.hw-btn), .hw :deep(a.hw-btn) {
  display: inline-flex;
  height: 30px;
  align-items: center;
  gap: 5px;
  padding: 0 11px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: linear-gradient(180deg, var(--btn-surface-top) 0%, var(--btn-surface-bot) 100%);
  color: var(--ink2);
  font-size: 12px;
  font-weight: 600;
  text-decoration: none;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .75), 0 1.5px 0 var(--btn-lip);
  transition: transform 120ms var(--ease-tactile, ease), box-shadow 120ms ease, color 140ms ease;
}
.hw :deep(button.hw-btn:hover), .hw :deep(a.hw-btn:hover) { transform: translateY(-1px); color: var(--ink); }
.hw :deep(button.hw-btn:active), .hw :deep(a.hw-btn:active) { transform: translateY(1.5px); box-shadow: none; }
.hw :deep(button.hw-btn.primary), .hw :deep(a.hw-btn.primary) {
  border-color: transparent;
  background: linear-gradient(180deg, var(--accent-top) 0%, var(--accent-bot) 100%);
  color: var(--on-accent);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .32), 0 2px 0 var(--accent-lip), 0 6px 14px -4px color-mix(in srgb, var(--accent) 44%, transparent);
}
.hw :deep(button.hw-btn.primary:hover), .hw :deep(a.hw-btn.primary:hover) { filter: brightness(1.05); color: var(--on-accent); }
.hw :deep(button.hw-btn.primary:active), .hw :deep(a.hw-btn.primary:active) { transform: translateY(2px); box-shadow: inset 0 2px 3px rgba(0, 0, 0, .2); }
.hw :deep(button.hw-btn.ghost), .hw :deep(a.hw-btn.ghost) { border-color: transparent; background: transparent; box-shadow: none; }

.hw :deep(.hw-seg) {
  display: inline-flex;
  padding: 3px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--well-bg);
  box-shadow: var(--well-shadow);
}
.hw :deep(.hw-seg button) {
  height: 24px;
  padding: 0 10px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  transition: all 150ms ease;
}
.hw :deep(.hw-seg button.active) {
  background: var(--card);
  color: var(--ink);
  box-shadow: 0 1px 3px rgba(0, 0, 0, .10), inset 0 1px 0 rgba(255, 255, 255, .65);
}
.hw :deep(.hw-empty) { display: grid; gap: 6px; padding: 24px 8px; color: var(--muted); font-size: 12.5px; text-align: center; }

@media (prefers-reduced-motion: reduce) {
  .hw, .hw-corner-link, .hw-cl-wrap, .hw :deep(.hw-btn) { transition: none !important; transform: none !important; }
}
</style>
