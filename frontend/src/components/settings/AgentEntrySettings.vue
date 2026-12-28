<template>
  <section class="agent-entry-settings" aria-label="随身 AI 入口设置">
    <h2>随身 AI 入口</h2>
    <p>仅对当前账号、本设备浏览器生效。关闭对话不会隐藏入口；隐藏入口也不会中断正在生成的回复。</p>
    <label>
      <span>显示方式</span>
      <select :value="preferences.mode" @change="setPreferences({ mode: $event.target.value })">
        <option value="floating">悬浮按钮</option>
        <option value="docked">贴边收起</option>
        <option value="hidden">隐藏入口</option>
      </select>
    </label>
    <label>
      <span>停靠位置</span>
      <select :value="preferences.side" @change="setPreferences({ side: $event.target.value })">
        <option value="left">左侧</option>
        <option value="right">右侧</option>
      </select>
    </label>
    <button v-if="preferences.mode === 'hidden'" type="button" @click="setPreferences({ mode: 'docked' })">恢复随身 AI 入口</button>
    <small v-if="!storageAvailable" role="status">浏览器未允许保存，当前选择仅在本次页面有效。</small>
  </section>
</template>

<script setup>
import { useAgentEntryPreferences } from '../../utils/useAgentEntryPreferences.js'

const { preferences, storageAvailable, setPreferences } = useAgentEntryPreferences()
</script>

<style scoped>
.agent-entry-settings {
  --accent: var(--tactile-accent, #b85d3b);
  --accent-soft: var(--tactile-accent-soft, #f7eae4);
  display: grid; gap: 12px; margin-bottom: 20px; padding: 22px 26px;
  border: 1px solid var(--line); border-radius: var(--card-radius, 20px);
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow); color: var(--ink);
}
.agent-entry-settings h2 { margin: 0; font-size: 16px; font-weight: 700 }
.agent-entry-settings p, .agent-entry-settings small { margin: 0; color: var(--muted); font-size: 12px; line-height: 1.6 }
.agent-entry-settings label { display: flex; justify-content: space-between; align-items: center; gap: 16px; font-size: 13.5px; padding-top: 12px; border-top: 1px solid var(--line) }
.agent-entry-settings label > span { flex: 0 0 auto; white-space: nowrap; color: var(--ink) }
.agent-entry-settings select {
  width: auto; min-width: 168px; max-width: 240px; min-height: 38px; padding: 6px 30px 6px 12px;
  border: 1px solid var(--line); border-radius: 11px;
  background-color: var(--well-bg); box-shadow: var(--well-shadow); color: var(--ink); font: inherit; font-size: 13px;
}
.agent-entry-settings button {
  justify-self: start; min-height: 40px; padding: 0 16px; border: 0; border-radius: 12px;
  background: linear-gradient(180deg, var(--accent-top, var(--tactile-accent)) 0%, var(--accent-bot, var(--tactile-accent)) 100%);
  color: var(--on-accent, #fff); font: inherit; font-size: 13px; font-weight: 600;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .3), 0 3px 0 var(--accent-lip, color-mix(in srgb, var(--tactile-accent) 68%, #000));
}
.agent-entry-settings :is(button, select):focus-visible { outline: 2px solid var(--tactile-accent); outline-offset: 2px }
</style>
