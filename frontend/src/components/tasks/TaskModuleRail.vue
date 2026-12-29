<template>
  <aside class="task-module-rail" aria-label="任务功能导航">
    <RouterLink class="task-rail-avatar" to="/" aria-label="返回个人工作台" title="个人工作台">{{ userInitial }}</RouterLink>
    <nav>
      <RouterLink v-for="item in items" :key="item.to" :to="item.to" :aria-label="item.label" :title="item.label" :class="{ active: active(item) }">
        <component :is="item.icon" aria-hidden="true" />
      </RouterLink>
      <button type="button" class="task-rail-search" aria-label="搜索" title="搜索（Ctrl+K）" @click="openSearch">
        <Search aria-hidden="true" />
      </button>
    </nav>
    <div class="task-rail-bottom">
      <button type="button" class="task-rail-theme" :aria-label="themeLabel" :title="themeLabel" @click="app.toggleTheme()">
        <Sun v-if="app.theme === 'dark'" aria-hidden="true" />
        <Moon v-else aria-hidden="true" />
      </button>
      <button type="button" class="task-rail-sync" :class="{ 'is-syncing': tasks.syncing, 'has-error': tasks.syncError, 'has-pending': tasks.pending }" :aria-label="syncLabel" :title="syncLabel" :aria-busy="tasks.syncing" :disabled="!tasks.online || tasks.syncing || !tasks.accountScope" @mousedown.prevent @click="requestSync">
        <RefreshCw aria-hidden="true" />
        <b v-if="tasks.pending && !tasks.syncing">{{ tasks.pending > 99 ? '99+' : tasks.pending }}</b>
        <i v-else-if="tasks.syncError && !tasks.syncing" aria-hidden="true"></i>
      </button>
      <RouterLink to="/tasks/inbox-notify" aria-label="任务提醒" title="任务提醒"><Bell aria-hidden="true" /><b v-if="inbox.unread">{{ inbox.unread > 99 ? '99+' : inbox.unread }}</b></RouterLink>
      <RouterLink to="/tasks/app-settings" aria-label="设置" title="设置"><Settings aria-hidden="true" /></RouterLink>
    </div>
  </aside>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Bell, CalendarDays, CalendarHeart, ChartPie, CheckSquare2, CircleDot, LayoutGrid, Moon, RefreshCw, Search, Settings, Sun, Target } from 'lucide-vue-next'
import { useAppStore } from '../../stores/app.js'
import { useTaskInboxStore } from '../../stores/taskInbox.js'
import { useTasksStore } from '../../stores/tasks.js'
import { openTaskSearch } from '../../utils/searchBus.js'

const route = useRoute()
const app = useAppStore()
const inbox = useTaskInboxStore()
const tasks = useTasksStore()
const userInitial = computed(() => String(app.authUser?.nickname || app.authUser?.username || '我').slice(0, 1))
const syncLabel = computed(() => !tasks.online
  ? '离线，变更保存在本机'
  : tasks.syncing
    ? `正在同步${tasks.pending ? ` ${tasks.pending} 项变更` : ''}`
    : tasks.syncError
      ? `${tasks.syncError}，点击重试`
      : tasks.pending
        ? `${tasks.pending} 项待同步，点击立即同步`
        : '已同步，点击检查更新')
const themeLabel = computed(() => (app.theme === 'dark' ? '切换为日间模式' : '切换为夜间模式'))
function requestSync() {
  const event = new Event('task:manual-sync', { cancelable: true })
  window.dispatchEvent(event)
  if (!event.defaultPrevented) void tasks.syncNow()
}
// 顺序与滴答一致：任务 → 日历 → 四象限 → 专注 → 习惯 → 倒数纪念日；搜索是弹窗，单独一个按钮
const items = [
  { to: '/tasks/today', label: '任务', icon: CheckSquare2, matches: ['/tasks/inbox', '/tasks/today', '/tasks/tomorrow', '/tasks/next7', '/tasks/all', '/tasks/completed', '/tasks/abandoned', '/tasks/trash', '/tasks/list/', '/tasks/tag/', '/tasks/filter/', '/tasks/timeline', '/tasks/search'] },
  { to: '/tasks/calendar', label: '日历', icon: CalendarDays },
  { to: '/tasks/quadrant', label: '四象限', icon: LayoutGrid },
  { to: '/tasks/focus', label: '专注', icon: CircleDot, matches: ['/tasks/focus'] },
  { to: '/tasks/focus/stats', label: '统计', icon: ChartPie, matches: ['/tasks/focus/stats'] },
  { to: '/tasks/habits', label: '习惯', icon: Target },
  { to: '/tasks/countdowns', label: '倒数纪念日', icon: CalendarHeart }
]
function openSearch() {
  openTaskSearch()
}
function active(item) {
  return (item.matches || [item.to]).some(path => {
    // '/' 必须精确匹配，否则 startsWith('/') 会让 AI 入口在任何页面都高亮
    if (path === '/') return route.path === '/'
    return path.endsWith('/') ? route.path.startsWith(path) : route.path === path
  })
}
</script>

<style scoped>
.task-module-rail{--accent:var(--tactile-accent,#b85d3b);--accent-soft:var(--tactile-accent-soft,#f7eae4);--accent-contrast:var(--on-accent,#fff);position:fixed;z-index:52;inset:0 auto 0 0;width:50px;display:flex;flex-direction:column;align-items:center;padding:13px 5px 10px;border-right:1px solid var(--line);background:linear-gradient(180deg,var(--surface-top,var(--card)),var(--surface-bot,var(--paper)));box-shadow:2px 0 14px -6px rgba(42,34,24,.12),inset -1px 0 0 var(--btn-top-highlight,rgba(255,255,255,.55))}
.task-rail-avatar{display:grid;width:34px;height:34px;place-items:center;margin-bottom:15px;border-radius:11px;background:linear-gradient(180deg,var(--accent-top,var(--tactile-accent,#b85d3b)),var(--accent-bot,var(--tactile-accent,#b85d3b)));color:var(--on-accent,#fff);font-size:13px;font-weight:800;text-decoration:none;box-shadow:inset 0 1px 0 rgba(255,255,255,.32),0 2.5px 0 var(--accent-lip,#7d391f),0 6px 12px -4px color-mix(in oklab,var(--tactile-accent,#b85d3b) 42%,transparent);transition:transform .14s var(--ease-tactile,ease),filter .15s ease,box-shadow .14s ease}
.task-rail-avatar:hover{transform:translateY(-1px);filter:brightness(1.04)}
.task-rail-avatar:active{transform:translateY(1.5px);box-shadow:inset 0 1px 2px rgba(0,0,0,.2),0 .5px 0 var(--accent-lip,#7d391f)}
.task-module-rail nav,.task-rail-bottom{display:grid;gap:6px;width:100%}.task-module-rail nav{flex:1;align-content:start}.task-module-rail a:not(.task-rail-avatar),.task-rail-sync,.task-rail-search,.task-rail-theme{position:relative;display:grid;width:38px;height:38px;place-items:center;margin:auto;border:1px solid transparent;border-radius:11px;background:transparent;color:var(--muted);text-decoration:none;cursor:pointer;transition:background .15s ease,color .15s ease,border-color .15s ease,box-shadow .15s ease,transform .14s var(--ease-tactile,ease)}.task-module-rail a:not(.task-rail-avatar):hover,.task-rail-sync:hover:not(:disabled),.task-rail-search:hover,.task-rail-theme:hover{border-color:var(--line);background:linear-gradient(180deg,var(--btn-surface-top,var(--card)),var(--btn-surface-bot,var(--paper)));color:var(--ink);transform:translateY(-1px);box-shadow:inset 0 1px 0 var(--btn-top-highlight,rgba(255,255,255,.78)),0 2px 0 var(--btn-lip,var(--line2)),0 4px 10px -3px rgba(42,34,24,.1)}.task-module-rail a:not(.task-rail-avatar):active,.task-rail-sync:active:not(:disabled),.task-rail-search:active,.task-rail-theme:active{transform:translateY(1.5px);box-shadow:inset 0 1px 2px rgba(0,0,0,.14),0 .5px 0 var(--btn-lip,var(--line2))}.task-module-rail a:focus-visible,.task-rail-sync:focus-visible,.task-rail-search:focus-visible,.task-rail-theme:focus-visible{outline:2px solid var(--tactile-accent,var(--accent));outline-offset:2px}.task-module-rail a.active{border-color:color-mix(in oklab,var(--tactile-accent,#b85d3b) 32%,var(--line));background:linear-gradient(180deg,color-mix(in oklab,var(--tactile-accent-soft,var(--accent-soft)) 88%,var(--surface-top,var(--card))),var(--tactile-accent-soft,var(--accent-soft)));color:var(--accent-ink,var(--tactile-accent,#b85d3b));box-shadow:inset 0 1px 0 var(--btn-top-highlight,rgba(255,255,255,.68)),0 2px 0 color-mix(in oklab,var(--tactile-accent,#b85d3b) 24%,var(--btn-lip,var(--line2))),0 5px 12px -4px color-mix(in oklab,var(--tactile-accent,#b85d3b) 28%,transparent)}.task-module-rail svg{width:19px;height:19px}.task-rail-sync:disabled{opacity:.55;cursor:default}.task-rail-sync.has-pending{color:var(--accent-ink,var(--tactile-accent,#b85d3b))}.task-rail-sync.has-error{color:var(--down,#b94a39)}.task-rail-sync.is-syncing svg{animation:task-rail-sync-spin .9s linear infinite}.task-rail-bottom b{position:absolute;top:2px;right:1px;display:grid;min-width:16px;height:16px;place-items:center;padding:0 3px;border-radius:8px;background:var(--down,#b94a39);color:var(--on-accent,#fff);font-size:9px}.task-rail-sync b{position:absolute;top:1px;right:-2px;display:grid;min-width:15px;height:15px;place-items:center;padding:0 3px;border:1px solid var(--surface-top,var(--card));border-radius:9px;background:var(--tactile-accent,#b85d3b);color:var(--on-accent,#fff);font-size:8px}.task-rail-sync i{position:absolute;top:5px;right:5px;width:7px;height:7px;border:1px solid var(--surface-top,var(--card));border-radius:50%;background:var(--down,#b94a39)}@keyframes task-rail-sync-spin{to{transform:rotate(360deg)}}
@media(prefers-reduced-motion:reduce){.task-rail-avatar,.task-module-rail a,.task-rail-sync,.task-rail-search,.task-rail-theme,.task-rail-sync.is-syncing svg{transition:none!important;animation:none!important;transform:none!important}}
@media(max-width:767px){.task-module-rail{display:none}}
</style>
