<template>
  <button
    :type="type"
    class="ledger-action-icon"
    :class="[`action-${action}`, { destructive }]"
    :aria-label="label"
    :title="label"
    :disabled="disabled"
  >
    <component :is="icon" aria-hidden="true" />
    <span class="lai-label" aria-hidden="true"><span class="lai-label-inner">{{ label }}</span></span>
  </button>
</template>

<script setup>
import { computed } from 'vue'
import {
  ArrowLeft, ArrowRight, Check, Close, CopyDocument, Delete, Download, Document,
  EditPen, Filter, Grid, Hide, MagicStick, Operation, Plus, Refresh, RefreshLeft,
  Setting, Switch, Upload, View
} from '../../icons.js'

const props = defineProps({
  action: { type: String, required: true },
  label: { type: String, required: true },
  type: { type: String, default: 'button' },
  disabled: Boolean
})
const icons = {
  add: Plus, edit: EditPen, delete: Delete, copy: CopyDocument, download: Download, pdf: Document,
  show: View, hide: Hide, switch: Switch, restore: RefreshLeft, refresh: Refresh,
  grid: Grid, ai: MagicStick, layout: Setting, manage: Operation, filter: Filter,
  upload: Upload,
  previous: ArrowLeft, next: ArrowRight, confirm: Check, close: Close
}
const icon = computed(() => icons[props.action] || Grid)
const destructive = computed(() => props.action === 'delete')
</script>

<style scoped>
.ledger-action-icon {
  display: inline-grid;
  place-items: center;
  flex: 0 0 32px;
  width: 32px;
  height: 32px;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: linear-gradient(180deg, var(--btn-surface-top), var(--btn-surface-bot));
  color: var(--ink2);
  box-shadow:
    0 2px 0 var(--btn-lip),
    0 3px 6px -2px rgba(42, 34, 24, 0.10),
    inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.72));
  cursor: pointer;
  transition:
    background .18s var(--ease-tactile, ease),
    color .18s var(--ease-tactile, ease),
    border-color .18s var(--ease-tactile, ease),
    box-shadow .16s var(--ease-tactile, ease),
    transform .14s var(--ease-tactile, ease);
}
.ledger-action-icon svg { width: 16px; height: 16px; flex: 0 0 auto; transition: transform .16s var(--ease-tactile, ease); }
.lai-label-inner { overflow: hidden; white-space: nowrap; }
.ledger-action-icon:hover:not(:disabled) {
  border-color: color-mix(in srgb, var(--tactile-accent, var(--accent)) 42%, var(--line));
  background: linear-gradient(180deg, var(--surface-top), var(--tactile-accent-soft, var(--accent-soft)));
  color: var(--accent-ink, var(--tactile-accent, var(--accent)));
  transform: translateY(-1px);
  box-shadow:
    0 3px 0 var(--btn-lip),
    0 6px 12px -4px rgba(42, 34, 24, 0.14),
    inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.72));
}
.ledger-action-icon:active:not(:disabled) {
  transform: translateY(1.5px);
  box-shadow:
    0 0.5px 0 var(--btn-lip),
    inset 0 1px 2px rgba(0, 0, 0, 0.08);
}
.ledger-action-icon:hover:not(:disabled) svg { transform: scale(1.06); }
.ledger-action-icon.destructive:hover:not(:disabled) {
  border-color: color-mix(in srgb, var(--down) 45%, var(--line));
  background: var(--expense-soft, color-mix(in srgb, var(--down) 9%, var(--card)));
  color: var(--down);
}
.ledger-action-icon:focus-visible { outline: 2px solid var(--tactile-accent, var(--accent)); outline-offset: 2px; }
.ledger-action-icon:disabled { opacity: .45; cursor: not-allowed; box-shadow: none; }
@media (prefers-reduced-motion: reduce) {
  .ledger-action-icon, .ledger-action-icon svg { transition: none; }
  .ledger-action-icon:hover:not(:disabled), .ledger-action-icon:active:not(:disabled), .ledger-action-icon:hover:not(:disabled) svg { transform: none; }
}
</style>
