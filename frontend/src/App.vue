<template>
  <ToastViewport />
  <PwaUpdatePrompt />
  <LoadingOverlay :open="!store.ready || navigationLoading" :label="!store.ready ? '正在初始化工作台…' : '正在切换页面…'" />
  <div v-if="store.ready" class="app-shell" :class="{ 'is-home': isHome }">
    <LoginView v-if="store.authRequired" />
    <template v-else>
      <TaskModuleRail v-if="isTasks" />
      <header ref="topbarRef" class="workspace-topbar" :class="{ 'task-domain-topbar': isTasks }">
        <router-link class="workspace-brand" to="/" aria-label="返回拾序首页"><span class="workspace-brand-mark"><House aria-hidden="true" /></span><b>拾序</b></router-link>
        <template v-if="!isHome">
          <span class="workspace-nav-divider" aria-hidden="true"></span>
          <router-link class="workspace-return" to="/"><ArrowLeft aria-hidden="true" />返回</router-link>
          <span class="workspace-module-label">{{ moduleLabel }}</span>
          <nav class="workspace-module-nav" :aria-label="`${moduleLabel}二级导航`">
            <router-link v-for="item in moduleNav" :key="item.key" :to="item.to" :class="{ active: isNavActive(item) }">{{ item.label }}</router-link>
          </nav>
        </template>
        <div class="workspace-top-actions">
          <router-link v-if="focus.current" class="top-text-button focus-mini" to="/tasks/focus" aria-label="打开进行中的专注" title="打开专注"><Timer aria-hidden="true" /><b>{{ focus.displayLabel }}</b><span>{{ focus.current.taskTitle || focus.current.habitTitle || '专注中' }}</span></router-link>
          <button class="top-text-button" type="button" :aria-label="store.theme === 'dark' ? '切换为亮色模式' : '切换为暗色模式'" :title="store.theme === 'dark' ? '切换为亮色模式' : '切换为暗色模式'" @click="store.toggleTheme()"><Sun v-if="store.theme === 'dark'" aria-hidden="true" /><Moon v-else aria-hidden="true" /><span class="top-label-wrap"><span class="top-label">{{ store.theme === 'dark' ? '浅色模式' : '深色模式' }}</span></span></button>
          <router-link class="top-text-button notification-link" to="/tasks/inbox-notify" aria-label="任务提醒" title="任务提醒"><Bell aria-hidden="true" /><span class="top-label-wrap"><span class="top-label">提醒</span></span><b v-if="taskInbox.unread" class="notification-badge">{{ taskInbox.unread > 99 ? '99+' : taskInbox.unread }}</b></router-link>
          <router-link class="top-text-button mobile-overflow-action" to="/approvals" aria-label="审批中心" title="审批中心"><ShieldCheck aria-hidden="true" /><span class="top-label-wrap"><span class="top-label">审批</span></span></router-link>
          <router-link class="top-text-button mobile-overflow-action" to="/reports" aria-label="报表" title="周报 / 月报"><ChartColumn aria-hidden="true" /><span class="top-label-wrap"><span class="top-label">报表</span></span></router-link>
          <router-link class="top-text-button mobile-overflow-action" to="/desk" aria-label="通知面板" title="通知面板"><MonitorSmartphone aria-hidden="true" /><span class="top-label-wrap"><span class="top-label">通知面板</span></span></router-link>
          <router-link class="top-text-button mobile-overflow-action" to="/tools/mortgage" aria-label="工具箱" title="工具箱"><Wrench aria-hidden="true" /><span class="top-label-wrap"><span class="top-label">工具箱</span></span></router-link>
          <router-link class="top-text-button" to="/settings" aria-label="设置" title="设置"><Setting aria-hidden="true" /><span class="top-label-wrap"><span class="top-label">设置</span></span></router-link>
          <div ref="mobileMoreRef" class="mobile-topbar-more-wrap">
            <button
              class="top-text-button mobile-topbar-more-trigger"
              type="button"
              aria-label="更多入口"
              title="更多入口"
              :aria-expanded="mobileMoreOpen"
              @click.stop="mobileMoreOpen = !mobileMoreOpen"
            ><Ellipsis aria-hidden="true" /></button>
            <div v-if="mobileMoreOpen" class="mobile-topbar-more-menu" role="menu" aria-label="更多模块入口">
              <router-link class="mobile-topbar-more-item" to="/approvals" role="menuitem" @click="mobileMoreOpen = false"><ShieldCheck aria-hidden="true" /><span>审批中心</span></router-link>
              <router-link class="mobile-topbar-more-item" to="/reports" role="menuitem" @click="mobileMoreOpen = false"><ChartColumn aria-hidden="true" /><span>周报 / 月报</span></router-link>
              <router-link class="mobile-topbar-more-item" to="/desk" role="menuitem" @click="mobileMoreOpen = false"><MonitorSmartphone aria-hidden="true" /><span>通知面板</span></router-link>
              <router-link class="mobile-topbar-more-item" to="/tools/mortgage" role="menuitem" @click="mobileMoreOpen = false"><Wrench aria-hidden="true" /><span>工具箱</span></router-link>
            </div>
          </div>
          <span class="workspace-avatar" aria-label="当前用户">{{ userInitial }}</span>
        </div>
      </header>
      <main class="app-main">
        <div v-if="showBasis" class="page-toolbar"><div class="basis-seg" aria-label="工资口径"><button :class="{ on: basis === 'pre' }" type="button" @click="setBasis('pre')">税前</button><button :class="{ on: basis === 'post' }" type="button" @click="setBasis('post')">税后</button></div></div>
        <div class="page-content"><router-view v-slot="{ Component }"><KeepAlive :include="cachedViews" :max="4"><component :is="Component" :key="routerViewKey" /></KeepAlive></router-view></div>
      </main>
      <BottomNav v-if="!isHome && !isExternalFlow" ref="bottomNavRef" />
      <FloatingAgentAssistant v-if="!isAgentRoute && store.authUser && !store.offlineSession" />
      <TaskSearchDialog />
    </template>
  </div>
</template>

<script setup>
import { computed, defineAsyncComponent, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ArrowLeft, House, Setting } from './icons.js'
import { Bell, ChartColumn, Ellipsis, MonitorSmartphone, Moon, ShieldCheck, Sun, Timer, Wrench } from 'lucide-vue-next'
import { ledgerNavigation, navigationItemIsActive, taskNavigation, toolsNavigation, worktimeNavigation } from './config/moduleNavigation.js'
import { useAppStore } from './stores/app'
import { useWorktimeStore } from './stores/worktime.js'
import { useTaskInboxStore } from './stores/taskInbox.js'
import { useTaskFocusStore } from './stores/taskFocus.js'
import { useTasksStore } from './stores/tasks.js'
import BottomNav from './components/BottomNav.vue'
const FloatingAgentAssistant = defineAsyncComponent(() => import('./components/FloatingAgentAssistant.vue'))
const TaskModuleRail = defineAsyncComponent(() => import('./components/tasks/TaskModuleRail.vue'))
const TaskSearchDialog = defineAsyncComponent(() => import('./components/tasks/TaskSearchDialog.vue'))
import LoadingOverlay from './components/ledger/LoadingOverlay.vue'
import ToastViewport from './components/ui/ToastViewport.vue'
import PwaUpdatePrompt from './components/ui/PwaUpdatePrompt.vue'
const LoginView = defineAsyncComponent(() => import('./views/LoginView.vue'))
import router from './router'
import { openTaskSearch } from './utils/searchBus.js'
import { resolveShellMetrics } from './utils/appShellMetrics.js'
import { startDayClock, stopDayClock, useDayClock } from './utils/dayClock.js'

const store = useAppStore()
const worktimeStore = useWorktimeStore()
const taskInbox = useTaskInboxStore()
const focus = useTaskFocusStore()
const tasks = useTasksStore()
const route = useRoute()
// 首页画布与独立的 AI 对话页都按整屏无内边距渲染且不显示底部导航；角落悬浮 AI 仅在独立 AI 对话页隐藏。
const isHome = computed(() => route.path === '/' || route.path.startsWith('/agent/'))
const isAgentRoute = computed(() => route.path.startsWith('/agent/'))
const taskWorkspaceRoutes = new Set(['tasks-inbox', 'tasks-today', 'tasks-tomorrow', 'tasks-next7', 'tasks-board', 'tasks-timeline', 'tasks-filter', 'tasks-shortcut', 'tasks-all', 'tasks-completed', 'tasks-abandoned', 'tasks-trash', 'tasks-list', 'tasks-group', 'tasks-tag', 'tasks-search'])
// 任务域里切换清单/智能视图时，key 必须保持不变。
// 之前用 route.path 做 key，点一次侧栏就会把整个工作区（含 36 个清单的侧栏、日历、详情面板）
// 销毁重建：onMounted 重跑、filters/sidebar-preferences/settings/calendar 五个接口重拉、
// 上千个节点重新挂载。实测 675 行的视图一次切换有 300~660ms 主线程长任务，
// 而重复点同一视图（key 不变）时是 0。
// 看板与时间线也是本组件内的分支（router 重定向到 /tasks/today?workspaceView=...），一并共享。
const cachedViews = ['HomeView']
const routerViewKey = computed(() => {
  if (route.path.startsWith('/tools')) return '/tools'
  if (route.path === '/ledger/reports') return '/ledger/reports'
  return taskWorkspaceRoutes.has(route.name) ? '/tasks/list' : route.fullPath
})
const navigationLoading = ref(false)
let navigationShowTimer
let navigationSafetyTimer
const userInitial = computed(() => String(store.authUser?.nickname || store.authUser?.username || '我').slice(0, 1))
const isLedger = computed(() => route.path.startsWith('/ledger'))
const isTasks = computed(() => route.path.startsWith('/tasks'))
const isTools = computed(() => route.path.startsWith('/tools'))
const isExternalFlow = computed(() => route.path === '/oauth/consent' || route.path === '/mcp/actions/confirm')
const moduleLabel = computed(() => route.path === '/calendar' ? '日历' : isLedger.value ? '账本' : isTasks.value ? '任务' : isTools.value ? '工具箱' : route.path.startsWith('/approvals') ? '审批中心' : route.path === '/settings' ? '设置' : isExternalFlow.value ? '外部授权' : '工时')
const moduleNav = computed(() => route.path === '/calendar' ? [] : isLedger.value ? ledgerNavigation : isTasks.value ? taskNavigation.map(item => item.view ? { ...item, to: { path: route.path, query: { ...route.query, workspaceView: item.view } } } : item) : isTools.value ? toolsNavigation : route.path === '/settings' || route.path.startsWith('/approvals') || isExternalFlow.value ? [] : worktimeNavigation)
function isNavActive(item) { if (item.view) return route.path === item.to.path && route.query.workspaceView === item.view; return item.key === 'task' && route.query.workspaceView ? false : navigationItemIsActive(route, item) }
function onGlobalKeydown(event) {
  if (!route.path.startsWith('/tasks') || event.defaultPrevented) return
  // 富文本编辑器是 contenteditable 的 div，不是 INPUT/TEXTAREA；
  // 只按标签名判断会把编辑器里敲的 n / Ctrl+Z / Ctrl+K 当成全局快捷键吞掉。
  const target = event.target
  if (target?.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target?.tagName)) return
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'z') { event.preventDefault(); tasks.undoLast().catch(() => {}) }
  else if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') { event.preventDefault(); openTaskSearch(route.name === 'tasks-search' ? { q: String(route.query.q || '') } : null) }
  else if (!event.metaKey && !event.ctrlKey && event.key.toLowerCase() === 'n') { event.preventDefault(); window.dispatchEvent(new CustomEvent('task-new-request')) }
}
function clearNavigationTimers() { window.clearTimeout(navigationShowTimer); window.clearTimeout(navigationSafetyTimer) }
function finishNavigationLoading() { clearNavigationTimers(); navigationLoading.value = false }
function startNavigationLoading() {
  clearNavigationTimers()
  // 已缓存/秒开路由不闪全屏遮罩，仅在异步 chunk 超过 180ms 未就绪时提示加载中
  navigationShowTimer = window.setTimeout(() => { navigationLoading.value = true }, 180)
  navigationSafetyTimer = window.setTimeout(() => { navigationLoading.value = false }, 5000)
}
const removeBeforeGuard = router.beforeEach((to, from) => { if (to.path !== from.path) startNavigationLoading() })
const removeAfterGuard = router.afterEach(() => finishNavigationLoading())
const removeErrorGuard = router.onError(() => finishNavigationLoading())
const basis = computed(() => worktimeStore.settings.basis)
const showBasis = computed(() => ['/punch', '/records', '/stats'].includes(route.path))
async function setBasis(value) { if (worktimeStore.settings.basis !== value) await worktimeStore.saveSettings({ basis: value }) }

// 应用外壳高度：顶栏是 sticky、底栏是 fixed，各页面又各自写死 calc(100dvh - 88px) / - 64px，
// 手机上加起来经常差 8~24px（露白或压住底栏）。这里实测真实外框高度（含 safe-area）写进
// CSS 变量，需要避让的浮层（如随身 AI 入口）直接引用，不再猜像素。
const topbarRef = ref(null)
const bottomNavRef = ref(null)
const mobileMoreRef = ref(null)
const mobileMoreOpen = ref(false)
function onMobileMoreOutside(event) {
  if (!mobileMoreOpen.value) return
  if (mobileMoreRef.value && !mobileMoreRef.value.contains(event.target)) mobileMoreOpen.value = false
}
let shellObserver = null
function shellBoundingRect(element) {
  return element?.nodeType === 1 ? element.getBoundingClientRect() : null
}
function applyShellMetrics() {
  if (typeof document === 'undefined') return
  const metrics = resolveShellMetrics({
    topbarRect: shellBoundingRect(topbarRef.value),
    bottomNavRect: shellBoundingRect(bottomNavRef.value?.$el)
  })
  const root = document.documentElement
  root.style.setProperty('--app-topbar-h', `${metrics.topbarHeight}px`)
  root.style.setProperty('--app-bottombar-h', `${metrics.bottomNavHeight}px`)
}
function observeShellElements() {
  if (typeof ResizeObserver !== 'undefined') {
    if (!shellObserver) shellObserver = new ResizeObserver(applyShellMetrics)
    shellObserver.disconnect()
    for (const element of [topbarRef.value, bottomNavRef.value?.$el]) if (element?.nodeType === 1) shellObserver.observe(element)
  }
  applyShellMetrics()
}
// 外壳整体由 store.ready 控制，底栏又随路由/登录态出现或消失，元素换掉就得重新挂监听
watch([() => store.ready, () => store.authRequired, isHome, isExternalFlow], async () => { await nextTick(); observeShellElements() })
// 底栏是否渲染由路由决定（日历路由没有二级导航、任务域有），BottomNav 内部 v-if 换节点时
// 外层组件不会重建，只靠上面的 watch 会让 --app-bottombar-h 停在旧值，所以路由变化也重新量一次
watch(() => route.fullPath, async () => { mobileMoreOpen.value = false; await nextTick(); observeShellElements() })

let activeShellSessionKey = ''
function syncShellSession() {
  const userId = store.authUser?.id
  const offline = store.offlineSession
  if (userId && !offline) {
    const key = `${userId}:online`
    if (activeShellSessionKey === key) return
    if (activeShellSessionKey) {
      taskInbox.disconnect()
      focus.reset()
    }
    activeShellSessionKey = key
    void Promise.all([taskInbox.refreshUnreadOnly(), focus.refreshCurrentOnly()])
    taskInbox.connect()
  } else {
    activeShellSessionKey = ''
    taskInbox.disconnect()
    focus.reset()
  }
}

onMounted(async () => { window.addEventListener('keydown', onGlobalKeydown); document.addEventListener('pointerdown', onMobileMoreOutside); observeShellElements(); startDayClock(); await store.init(); syncShellSession() })
watch(() => [store.authUser?.id, store.offlineSession], syncShellSession)
/**
 * 跨天刷新：定时器只负责把日期翻页，这里补上「数据层」的部分。
 * 重复任务的下一实例由后端每 30 秒扫描生成，零点刚过那次拉取可能还拿不到，
 * 所以零点后立刻同步一次，再在 1 分钟后补一次（页面不可见时由 tasks store 的
 * visibilitychange 兜底）。
 */
let dayChangeRefreshTimer
const { dayKey: clockDayKey } = useDayClock()
function refreshDayScopedData() {
  if (!store.authUser || store.offlineSession) return
  void tasks.refreshServer().catch(() => {})
  void worktimeStore.fetch().catch(() => {})
  void taskInbox.refresh().catch(() => {})
}
watch(clockDayKey, (nextKey, previousKey) => {
  window.clearTimeout(dayChangeRefreshTimer)
  worktimeStore.rollDefaultDay(previousKey, nextKey)
  refreshDayScopedData()
  dayChangeRefreshTimer = window.setTimeout(refreshDayScopedData, 60 * 1000)
})
onBeforeUnmount(() => { window.clearTimeout(dayChangeRefreshTimer); window.removeEventListener('keydown', onGlobalKeydown); document.removeEventListener('pointerdown', onMobileMoreOutside); shellObserver?.disconnect(); shellObserver = null; document.documentElement.style.removeProperty('--app-topbar-h'); document.documentElement.style.removeProperty('--app-bottombar-h'); taskInbox.disconnect(); stopDayClock(); finishNavigationLoading(); removeBeforeGuard(); removeAfterGuard(); removeErrorGuard() })
</script>

<style scoped>
.page-enter-active,.page-leave-active { transition: opacity .22s ease, transform .22s ease }.page-enter-from { opacity:0; transform:translateY(8px) }.page-leave-to { opacity:0; transform:translateY(-4px) }
@media (prefers-reduced-motion:reduce) { .page-enter-active,.page-leave-active { transition:none } }
</style>
