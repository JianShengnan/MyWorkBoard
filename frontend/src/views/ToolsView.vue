<template>
  <main class="tools">
    <header class="tools-head">
      <div>
        <h1 class="editorial-serif">工具箱</h1>
        <p class="tools-sub">常用计算与记录。计算类工具在你的浏览器里完成，不会上传数据。</p>
      </div>
    </header>

    <div class="tools-body">
      <nav class="tools-rail" aria-label="工具列表">
        <router-link
          v-for="tool in tools"
          :key="tool.key"
          :to="tool.to"
          class="tools-rail-item"
          :class="{ on: tool.key === activeTool.key }"
          :aria-current="tool.key === activeTool.key ? 'page' : undefined"
        >
          <component :is="tool.icon" :size="17" aria-hidden="true" />
          <span><b>{{ tool.label }}</b><small>{{ tool.desc }}</small></span>
        </router-link>
      </nav>

      <section class="tools-panel" :aria-label="activeTool.label">
        <component :is="activeTool.panel" />
      </section>
    </div>
  </main>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Calculator, CalendarRange, CigaretteOff, ReceiptText } from 'lucide-vue-next'
import MortgagePanel from '../components/tools/MortgagePanel.vue'
import TaxPanel from '../components/tools/TaxPanel.vue'
import DatePanel from '../components/tools/DatePanel.vue'
import QuitSmokingPanel from '../components/tools/QuitSmokingPanel.vue'

const route = useRoute()

const tools = [
  { key: 'mortgage', label: '房贷', desc: '月供、总利息、提前还款', to: '/tools/mortgage', icon: Calculator, panel: MortgagePanel },
  { key: 'tax', label: '个税', desc: '累计预扣、年终奖对比', to: '/tools/tax', icon: ReceiptText, panel: TaxPanel },
  { key: 'date', label: '日期', desc: '相差天数、推算、工作日', to: '/tools/date', icon: CalendarRange, panel: DatePanel },
  { key: 'quit', label: '戒烟', desc: '恢复倒计时与焦油记录', to: '/tools/quit', icon: CigaretteOff, panel: QuitSmokingPanel }
]

const activeTool = computed(() => tools.find(tool => tool.key === route.params.tool) || tools[0])
</script>

<style scoped>
.tools {
  --accent: var(--tactile-accent, #b85d3b);
  --accent-soft: var(--tactile-accent-soft, #f7eae4);
  --up: var(--tactile-income, #2e7755);
  display: flex;
  min-height: 100%;
  flex-direction: column;
  gap: 18px;
  padding: 22px 30px 48px;
  color: var(--ink);
}
.tools-head h1 { margin: 0 0 6px; font-size: clamp(26px, 2.6vw, 32px); font-weight: 700; letter-spacing: -.02em; }
.tools-sub { margin: 0; max-width: 560px; color: var(--muted); font-size: 13px; line-height: 1.6; }

.tools-body { display: grid; grid-template-columns: 236px minmax(0, 1fr); gap: 18px; align-items: start; }

.tools-rail { display: flex; flex-direction: column; gap: 6px; position: sticky; top: 12px; }
.tools-rail-item {
  display: flex; align-items: center; gap: 10px; padding: 11px 13px;
  border: 1px solid transparent; border-radius: 14px;
  color: var(--ink2); text-decoration: none;
  transition: background .15s ease, border-color .15s ease, color .15s ease, box-shadow .15s ease;
}
.tools-rail-item span { display: flex; min-width: 0; flex-direction: column; gap: 2px; }
.tools-rail-item b { font-size: 13.5px; font-weight: 650; color: var(--ink); }
.tools-rail-item small { color: var(--muted); font-size: 11px; line-height: 1.3; }
.tools-rail-item:hover { background: var(--well-bg); color: var(--ink); }
.tools-rail-item.on {
  border-color: color-mix(in srgb, var(--tactile-accent) 32%, var(--line));
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow);
  color: var(--ink);
}
.tools-rail-item.on svg { color: var(--accent-ink, var(--tactile-accent)); }

.tools-panel { min-width: 0; }

/* 面板共享样式：面板组件只写语义类名，视觉在这里统一，避免多份复制。 */
.tools-panel :deep(.tool-card) {
  display: grid; gap: 14px; padding: 20px 22px;
  border: 1px solid var(--line); border-radius: var(--card-radius, 20px);
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow);
}
.tools-panel :deep(.tool-card + .tool-card) { margin-top: 16px; }
.tools-panel :deep(.tool-card > header) { display: flex; flex-wrap: wrap; align-items: baseline; gap: 8px; }
.tools-panel :deep(.tool-card h2) { margin: 0; font-size: 16px; font-weight: 700; color: var(--ink); }
.tools-panel :deep(.tool-card header small) { color: var(--muted); font-size: 12px; }

.tools-panel :deep(.tool-grid) { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 10px; }
.tools-panel :deep(.tool-field) { display: flex; min-width: 0; flex-direction: column; gap: 5px; }
.tools-panel :deep(.tool-field > span) { color: var(--ink2); font-size: 12px; font-weight: 600; }
.tools-panel :deep(.tool-field input),
.tools-panel :deep(.tool-field select) {
  width: 100%; min-width: 0; height: 38px; padding: 0 11px;
  border: 1px solid var(--line); border-radius: 11px;
  background-color: var(--well-bg); box-shadow: var(--well-shadow); color: var(--ink); font-size: 13px;
}
.tools-panel :deep(.tool-field select) { padding-right: 28px; }
.tools-panel :deep(.tool-field input:focus),
.tools-panel :deep(.tool-field select:focus) {
  border-color: var(--tactile-accent); background-color: var(--card);
  outline: none; box-shadow: 0 0 0 3px color-mix(in srgb, var(--tactile-accent) 18%, transparent);
}

.tools-panel :deep(.tool-segmented) {
  display: inline-flex; justify-self: start; flex-wrap: wrap; gap: 4px; padding: 4px;
  border: 1px solid var(--line); border-radius: 12px; background: var(--well-bg); box-shadow: var(--well-shadow);
}
.tools-panel :deep(.tool-segmented button) {
  min-width: 0; padding: 6px 12px; border: 0; border-radius: 8px;
  background: transparent; color: var(--ink2); font-size: 12px; font-weight: 600; cursor: pointer;
}
.tools-panel :deep(.tool-segmented button.on) {
  background: linear-gradient(180deg, var(--btn-surface-top), var(--btn-surface-bot));
  color: var(--ink); font-weight: 700;
  box-shadow: inset 0 1px 0 var(--btn-top-highlight), 0 1px 3px rgba(0,0,0,.1);
}

.tools-panel :deep(.tool-stats) { display: grid; grid-template-columns: repeat(auto-fit, minmax(130px, 1fr)); gap: 10px; }
.tools-panel :deep(.tool-stat) {
  display: grid; gap: 4px; padding: 12px 14px; border: 1px solid var(--line); border-radius: 13px;
  background: var(--well-bg); box-shadow: var(--well-shadow);
}
.tools-panel :deep(.tool-stat b) { font-size: 18px; font-weight: 700; font-variant-numeric: tabular-nums; color: var(--ink); }
.tools-panel :deep(.tool-stat span) { color: var(--muted); font-size: 11.5px; }
.tools-panel :deep(.tool-stat.is-accent b) { color: var(--accent-ink, var(--tactile-accent)); }

.tools-panel :deep(.tool-table-wrap) { overflow-x: auto; border: 1px solid var(--line); border-radius: 12px; }
.tools-panel :deep(table.tool-table) { width: 100%; border-collapse: collapse; font-size: 12px; font-variant-numeric: tabular-nums; }
.tools-panel :deep(table.tool-table th),
.tools-panel :deep(table.tool-table td) { padding: 8px 10px; border-bottom: 1px solid var(--line); text-align: right; white-space: nowrap; }
.tools-panel :deep(table.tool-table tbody tr:last-child td) { border-bottom: 0; }
.tools-panel :deep(table.tool-table th:first-child),
.tools-panel :deep(table.tool-table td:first-child) { text-align: left; }
.tools-panel :deep(table.tool-table th) { color: var(--muted); font-weight: 600; background: var(--well-bg); }

.tools-panel :deep(.tool-disclaimer) { margin: 8px 0 0; color: var(--muted); font-size: 11.5px; line-height: 1.6; }
.tools-panel :deep(.tool-error) { margin: 0; color: var(--down); font-size: 12px; }
.tools-panel :deep(.tool-hint) { margin: 0; color: var(--muted); font-size: 12px; line-height: 1.6; }
.tools-panel :deep(.tool-row) { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.tools-panel :deep(.tool-btn) {
  min-width: 0; min-height: 36px; padding: 0 14px; border: 1px solid var(--line); border-radius: 11px;
  background: linear-gradient(180deg, var(--btn-surface-top), var(--btn-surface-bot)); color: var(--ink2);
  font-size: 12.5px; font-weight: 600; cursor: pointer;
  box-shadow: inset 0 1px 0 var(--btn-top-highlight), 0 2px 0 var(--btn-lip);
}
.tools-panel :deep(.tool-btn:hover:not(:disabled)) { color: var(--ink); border-color: var(--line2); }
.tools-panel :deep(.tool-btn.is-primary) {
  border-color: transparent;
  background: linear-gradient(180deg, var(--accent-top, var(--tactile-accent)) 0%, var(--accent-bot, var(--tactile-accent)) 100%);
  color: var(--on-accent, #fff); font-weight: 650;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .3), 0 3px 0 var(--accent-lip, color-mix(in srgb, var(--tactile-accent) 68%, #000));
}
.tools-panel :deep(.tool-btn:disabled) { opacity: .45; cursor: not-allowed; }

@media (max-width: 900px) {
  .tools { padding: 16px 16px 96px; }
  .tools-body { grid-template-columns: minmax(0, 1fr); gap: 12px; }
  .tools-rail {
    position: static; display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 6px; overflow: visible;
  }
  .tools-rail-item { min-width: 0; padding: 9px 6px; gap: 5px; justify-content: center; border-color: var(--line); background: var(--well-bg); }
  .tools-rail-item span { min-width: 0; }
  .tools-rail-item b { font-size: 12.5px; white-space: nowrap; }
  .tools-rail-item svg { width: 15px; height: 15px; flex: 0 0 auto; }
  .tools-rail-item small { display: none; }
}
@media (max-width: 360px) {
  .tools-rail-item { flex-direction: column; gap: 3px; padding: 6px 2px; }
  .tools-rail-item b { font-size: 11.5px; }
}
</style>
