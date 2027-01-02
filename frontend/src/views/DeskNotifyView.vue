<template>
  <div class="desk-view">
    <header class="desk-head">
      <div class="desk-title">
        <h1>通知面板</h1>
        <p class="hint">
          订阅同一个 ntfy 主题，收到任务提醒时这里实时滚动，并弹出系统通知。
          这个页面开着就能收，可以固定成浏览器标签页或安装成独立窗口。
        </p>
      </div>
      <div class="desk-actions">
        <Button v-if="permission !== 'granted'" size="sm" @click="askPermission">
          允许桌面通知
        </Button>
        <Button size="sm" variant="ghost" :disabled="!items.length" @click="clear">清空</Button>
      </div>
    </header>

    <div v-if="!topic" class="desk-empty">
      <p>还没有可用的 ntfy 主题。</p>
      <p class="hint">先去「设置 → 推送通知 → ntfy」填好服务器与主题，回到这里就会自动连接。</p>
    </div>

    <template v-else>
      <div class="desk-bar">
        <span class="desk-dot" :class="state === 'open' ? 'is-on' : (state === 'error' ? 'is-bad' : 'is-off')"></span>
        <span>{{ stateText }}</span>
        <span class="desk-sep">·</span>
        <span>{{ maskedTopic }}</span>
        <span class="desk-sep">·</span>
        <span>{{ items.length }} 条</span>
        <button v-if="state === 'error'" class="desk-retry no-print" type="button" @click="retry">重试实时连接</button>
        <span v-if="permission !== 'granted'" class="desk-warn">桌面通知未授权，只能在本页查看</span>
      </div>
      <p v-if="state === 'error' && errorText" class="desk-diag">{{ errorText }}</p>

      <ul v-if="items.length" class="desk-list">
        <li v-for="item in items" :key="item.id" class="desk-item" @click="open(item)">
          <div class="desk-item-head">
            <b>{{ item.title || '通知' }}</b>
            <time>{{ clock(item.time) }}</time>
          </div>
          <p v-if="item.message">{{ item.message }}</p>
          <div v-if="item.tags && item.tags.length" class="desk-tags">
            <span v-for="tag in item.tags" :key="tag">{{ tag }}</span>
          </div>
        </li>
      </ul>
      <p v-else class="hint desk-waiting">等待第一条通知……</p>
    </template>
  </div>
</template>

<script setup>
import { openExternalUrl } from '../utils/fileDownload.js'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import Button from '../components/ui/Button.vue'
import { apiListPushChannels } from '../../packages/api-client/src/index.js'

const server = ref('')
const topic = ref('')
const items = ref([])
const state = ref('idle')
const errorText = ref('')
const permission = ref(typeof Notification === 'undefined' ? 'unsupported' : Notification.permission)
let source = null
let pollTimer = null
let openTimer = null
let lastSeen = 0

const stateText = computed(() => {
  if (state.value === 'open') return '已连接（实时）'
  if (state.value === 'error') return '实时连接不可用，已切换为轮询'
  if (state.value === 'connecting') return '连接中…'
  return '未连接'
})

const maskedTopic = computed(() => {
  const value = topic.value
  if (!value) return ''
  return value.length <= 8 ? value : `${value.slice(0, 8)}…`
})

async function loadChannel() {
  try {
    const channels = await apiListPushChannels()
    const ntfy = (channels || []).find(row => row.kind === 'NTFY' && row.ready)
    if (!ntfy) return
    server.value = (ntfy.config?.server || 'https://ntfy.sh').replace(/\/+$/, '')
    topic.value = ntfy.config?.topic || ''
  } catch {
    // 未登录或后端不可用时保持空态，由页面提示引导
  }
}

function connect() {
  if (!topic.value) return
  state.value = 'connecting'
  errorText.value = ''
  // since=1h：打开页面时先补近一小时的缓存，否则空白一片要等下一次提醒
  const url = `${server.value}/${encodeURIComponent(topic.value)}/sse?since=1h`
  if (typeof EventSource === 'undefined') {
    degrade('当前浏览器不支持实时连接')
    return
  }
  source = new EventSource(url)
  // 有些网络会「握手成功但迟迟收不到 open」，只看 onerror 会一直停在「连接中」
  openTimer = setTimeout(() => {
    if (state.value !== 'open') degrade('5 秒内没有建立实时连接')
  }, 5000)
  source.onopen = () => {
    clearTimeout(openTimer)
    state.value = 'open'
    errorText.value = ''
    stopPolling()
  }
  source.onerror = () => degrade('实时连接中断')
  source.onmessage = event => {
    if (!event.data) return
    let payload
    try {
      payload = JSON.parse(event.data)
    } catch {
      return
    }
    // ntfy 的 SSE 会发 keepalive/open 事件，只有 message 才是一条真通知
    if (payload.event !== 'message') return
    push(payload)
  }
}

/** 实时连不上时的兜底：每 15 秒拉一次增量，延迟高但不会再漏通知。 */
function degrade(reason) {
  clearTimeout(openTimer)
  if (state.value === 'error') return
  state.value = 'error'
  errorText.value = `${reason}；已改为每 15 秒轮询（点「重试」可恢复实时）`
  startPolling()
}

function startPolling() {
  if (pollTimer) return
  pollTimer = setInterval(pollOnce, 15000)
  pollOnce()
}

function stopPolling() {
  if (!pollTimer) return
  clearInterval(pollTimer)
  pollTimer = null
}

async function pollOnce() {
  if (!topic.value) return
  const since = lastSeen ? `since=${lastSeen}` : 'since=1h'
  try {
    const response = await fetch(`${server.value}/${encodeURIComponent(topic.value)}/json?poll=1&${since}`)
    if (!response.ok) return
    const text = await response.text()
    for (const line of text.split('\n')) {
      if (!line.trim()) continue
      try {
        const payload = JSON.parse(line)
        if (payload.event === 'message') push(payload)
      } catch {
        // 单行解析失败不影响其余行
      }
    }
  } catch {
    // 网络仍不可用时等下一轮
  }
}

function retry() {
  try { source?.close() } catch {}
  stopPolling()
  state.value = 'idle'
  connect()
}

function push(payload) {
  if (payload.time && payload.time > lastSeen) lastSeen = payload.time
  if (items.value.some(item => item.id === payload.id)) return
  items.value = [payload, ...items.value].slice(0, 100)
  notify(payload)
}

function notify(payload) {
  if (typeof Notification === 'undefined' || Notification.permission !== 'granted') return
  if (typeof document !== 'undefined' && document.visibilityState === 'visible' && document.hasFocus()) {
    // 用户正盯着这个页面时不重复弹系统通知，避免双份
    return
  }
  const note = new Notification(payload.title || 'WorkBoard', {
    body: payload.message || '',
    tag: payload.id,
    icon: '/favicon.svg'
  })
  note.onclick = () => {
    window.focus()
    if (payload.click && /^https?:\/\//i.test(String(payload.click).trim())) openExternalUrl(payload.click)
  }
}

async function askPermission() {
  if (typeof Notification === 'undefined') return
  permission.value = await Notification.requestPermission()
}

function clear() {
  items.value = []
}

function open(item) {
  if (item.click && /^https?:\/\//i.test(String(item.click).trim())) openExternalUrl(item.click)
}

function clock(value) {
  if (!value) return ''
  const date = new Date(value * 1000)
  return date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
}

onMounted(async () => {
  await loadChannel()
  connect()
})

onBeforeUnmount(() => {
  if (source) source.close()
  stopPolling()
  clearTimeout(openTimer)
})
</script>

<style scoped>
.desk-view {
  --accent: var(--tactile-accent, #b85d3b);
  --accent-soft: var(--tactile-accent-soft, #f7eae4);
  --up: var(--tactile-income, #2e7755);
  display: flex; flex-direction: column; gap: 16px; padding: 20px 20px 36px; max-width: 860px; margin: 0 auto;
}
.desk-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.desk-title h1 {
  margin: 0 0 8px; font-family: "Iowan Old Style", "New York", Georgia, "Songti SC", "STSong", serif;
  font-size: clamp(24px, 2.4vw, 30px); font-weight: 700; letter-spacing: -0.02em; color: var(--ink);
}
.desk-actions { display: flex; gap: 8px; flex-shrink: 0; }
.desk-empty {
  padding: 26px 24px; border: 1px solid var(--line); border-radius: var(--card-radius, 20px);
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow);
}
.desk-empty p { margin: 0 0 6px; color: var(--ink); font-weight: 600; }
.desk-empty .hint { margin-top: 0; color: var(--muted); font-weight: 400; }
.desk-bar {
  display: flex; align-items: center; flex-wrap: wrap; gap: 7px; padding: 10px 14px;
  border: 1px solid var(--line); border-radius: 12px;
  background: var(--well-bg); box-shadow: var(--well-shadow); font-size: 12.5px; color: var(--ink2);
}
.desk-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--muted); }
.desk-dot.is-on { background: var(--tactile-income, var(--up)); }
.desk-dot.is-off { background: var(--warn); }
.desk-dot.is-bad { background: var(--down); }
.desk-retry {
  padding: 2px 10px; border: 1px solid var(--line); border-radius: 999px;
  background: linear-gradient(180deg, var(--btn-surface-top), var(--btn-surface-bot));
  color: var(--accent-ink, var(--tactile-accent)); font-size: 11.5px; font-weight: 600; cursor: pointer;
}
.desk-diag { margin: 0; font-size: 12px; color: var(--warn); }
.desk-sep { opacity: 0.45; }
.desk-warn { margin-left: 8px; color: var(--warn); }
.desk-list { display: flex; flex-direction: column; gap: 10px; margin: 0; padding: 0; list-style: none; }
.desk-item {
  padding: 15px 18px; border: 1px solid var(--line); border-radius: 16px;
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  box-shadow: var(--card-shadow); cursor: pointer; transition: border-color .15s ease;
}
.desk-item:hover { border-color: var(--line2); }
.desk-item-head { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; }
.desk-item-head b { font-size: 14px; font-weight: 650; color: var(--ink); }
.desk-item-head time { font-size: 11.5px; color: var(--muted); font-variant-numeric: tabular-nums; flex-shrink: 0; }
.desk-item p { margin: 6px 0 0; font-size: 13px; line-height: 1.65; white-space: pre-wrap; color: var(--ink2); }
.desk-tags { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
.desk-tags span { padding: 2px 8px; border-radius: 999px; background: var(--tactile-accent-soft); font-size: 11px; font-weight: 600; color: var(--accent-ink, var(--tactile-accent)); }
.desk-waiting { padding: 18px 0; }
@media (max-width: 640px) {
  .desk-view { padding: 14px 14px 28px; }
  .desk-head { flex-direction: column; }
}
</style>
