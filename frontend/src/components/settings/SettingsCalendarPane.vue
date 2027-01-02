<template>
  <div class="calendar-pane-stack">
  <div class="card set-group calendar-feed">
    <h2>日历订阅</h2>
    <p class="hint">
      把「未完成且有截止时间」的任务导出成 iCalendar（.ics），订阅到苹果日历或 Outlook。
      订阅是只读的：外部日历会定期自己来拉，改完任务不用重新订阅。
    </p>

    <div class="row">
      <div class="lbl">
        包含任务描述
        <small>任务备注会写进事件详情；默认关闭，避免敏感内容进第三方日历</small>
      </div>
      <div class="ctl">
        <SettingSwitch :model-value="includeDescription" label="包含任务描述" :disabled="savingDescription"
          @update:model-value="toggleDescription" />
      </div>
    </div>

    <div class="row">
      <div class="lbl">
        包含账本流水
        <small>把近 90 天收支与借贷流水写进订阅日历；默认关闭，避免金额明细暴露给第三方日历</small>
      </div>
      <div class="ctl">
        <SettingSwitch :model-value="includeLedger" label="包含账本流水" :disabled="savingLedger"
          @update:model-value="toggleLedger" />
      </div>
    </div>

    <div class="row">
      <div class="lbl">
        订阅地址
        <small v-if="feed.active">已生成 {{ feed.hint }}<template v-if="lastAccessed"> · 最近拉取 {{ lastAccessed }}</template></small>
        <small v-else>还没有生成，生成后才能添加订阅</small>
      </div>
      <div class="ctl">
        <Button v-if="!feed.active" size="sm" :disabled="busy" @click="create">{{ busy ? '生成中…' : '生成订阅地址' }}</Button>
        <template v-else>
          <Button size="sm" variant="ghost" :disabled="busy" @click="rotate">重新生成</Button>
          <Button size="sm" variant="danger" :disabled="busy" @click="revoke">撤销</Button>
        </template>
      </div>
    </div>

    <div v-if="url" class="feed-url">
      <code ref="codeRef">{{ url }}</code>
      <Button size="sm" variant="ghost" @click="copy">复制</Button>
    </div>
    <p v-else-if="feed.active" class="hint">
      这条地址是旧版本生成的，服务端只留了摘要，无法回显。点「重新生成」会得到一条随时可查看的新地址，旧地址立即失效。
    </p>
    <p v-else class="hint">还没有生成地址。生成后可以随时回到这里查看和复制。</p>

    <ol class="feed-steps">
      <li><b>苹果日历</b>：文件 → 新建日历订阅 → 粘贴地址。</li>
      <li><b>Outlook</b>：添加日历 → 从 Internet 订阅 → 粘贴地址。</li>
    </ol>
    <p class="hint">
      同步周期由客户端决定（苹果/Outlook 通常几小时）；提醒时间随任务的提醒设置一起导出，
      所以订阅端也会按点弹提醒。
    </p>
  </div>

  <div class="card set-group caldav">
    <h2>日历同步（CalDAV）</h2>
    <p class="hint">
      CalDAV 是日历的通用协议，iPhone 日历、安卓的 DAVx5、Windows 的 Thunderbird 都原生支持。
      任务、倒数日，以及每天的工时/专注/流水会写进这个日历——后三者合成一条「MM-DD 记录」，点开即为当天明细。
    </p>

    <div class="row">
      <div class="lbl">
        服务器地址
        <small>添加日历时填这个地址与下面的用户名</small>
      </div>
      <div class="ctl">
        <code class="caldav-url">{{ cd.url || '服务端未配置' }}</code>
      </div>
    </div>

    <div class="row">
      <div class="lbl">
        账号
        <small>密码由部署时生成，填写在客户端的「密码」一栏</small>
      </div>
      <div class="ctl"><code>{{ cd.username || '-' }}</code></div>
    </div>

    <div class="row">
      <div class="lbl">
        同步状态
        <small v-if="cd.enabled">
          已开启 · {{ cd.lastEventCount }} 个事件<template v-if="cd.lastSyncedAt"> · 最近同步 {{ formatTime(cd.lastSyncedAt) }}</template>
        </small>
        <small v-else>未开启</small>
      </div>
      <div class="ctl">
        <Button size="sm" variant="ghost" :disabled="cdBusy" @click="syncCaldav">
          {{ cdBusy ? '同步中…' : '立即同步' }}
        </Button>
        <SettingSwitch :model-value="cd.enabled" label="启用" :disabled="cdBusy"
          @update:model-value="toggleCaldav" />
      </div>
    </div>

    <p v-if="cd.lastError" class="hint error">上次同步失败：{{ cd.lastError }}</p>

    <div class="feed-steps">
      <p class="hint"><b>添加方法</b></p>
      <ol>
        <li><b>iPhone / Mac</b>：设置 → 日历 → 账户 → 添加账户 → 其他 → 「添加 CalDAV 账户」→ 服务器填上面的地址，用户名密码照填。</li>
        <li><b>安卓</b>：装 DAVx5 → 添加账户 → 选「使用 URL 和用户名登录」→ 填上面的地址与账号。</li>
        <li><b>Windows</b>：Thunderbird → 新建日历 → 「位于网络上」→ 填地址与账号。</li>
      </ol>
      <p class="hint">
        双向同步：在客户端改**标题或日期**会回写到任务（每 5 分钟检查一次）；完成状态、优先级等字段仍以网站为准。
      </p>
    </div>
  </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import Button from '../ui/Button.vue'
import SettingSwitch from './SettingSwitch.vue'
import { message } from '../../services/message.js'
import { copyText } from '../../utils/clipboard.js'
import { apiCalDavStatus, apiCalDavSync, apiCalDavToggle } from '../../../packages/api-client/src/index.js'
import {
  apiCreateTaskFeedToken, apiGetTaskFeedToken, apiGetTaskSettings,
  apiRevokeTaskFeedToken, apiRotateTaskFeedToken, apiUpdateTaskSettings
} from '../../../packages/api-client/src/index.js'

const feed = reactive({ active: false, hint: '', createdAt: null, lastAccessedAt: null })
const url = ref('')
const codeRef = ref(null)
const busy = ref(false)
const includeDescription = ref(false)
const savingDescription = ref(false)
const includeLedger = ref(false)
const savingLedger = ref(false)
let settingsRevision = null

function formatTime(value) {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return date.toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

const lastAccessed = ref('')

async function load() {
  try {
    const data = await apiGetTaskFeedToken()
    feed.active = Boolean(data?.active)
    feed.hint = data?.hint || ''
    feed.createdAt = data?.createdAt || null
    feed.lastAccessedAt = data?.lastAccessedAt || null
    lastAccessed.value = formatTime(data?.lastAccessedAt)
    // 地址随状态一起返回，刷新页面后仍能看到并复制，不必重新生成
    if (data?.url) url.value = data.url
    if (!feed.active) url.value = ''
  } catch {
    // 后端还没升级到带订阅接口的版本时，整块保持空态，不影响其它设置
  }
}

async function loadSettings() {
  try {
    const data = await apiGetTaskSettings()
    includeDescription.value = Boolean(data?.feedIncludeDescription)
    includeLedger.value = Boolean(data?.feedIncludeLedger)
    settingsRevision = data?.revision ?? null
  } catch {
    // 设置接口不可用时开关保持关闭，不影响订阅地址本身
  }
}

async function toggleLedger(next) {
  if (savingLedger.value) return
  const previous = includeLedger.value
  includeLedger.value = next
  savingLedger.value = true
  try {
    const saved = await apiUpdateTaskSettings({ feedIncludeLedger: next }, settingsRevision)
    includeLedger.value = Boolean(saved?.feedIncludeLedger)
    settingsRevision = saved?.revision ?? settingsRevision
    message.success(next ? '订阅会包含近 90 天账本流水' : '订阅不再包含账本流水')
  } catch (error) {
    includeLedger.value = previous
    message.error(error?.response?.data?.detail || '保存失败，请稍后重试')
  } finally {
    savingLedger.value = false
  }
}

async function toggleDescription(next) {
  if (savingDescription.value) return
  const previous = includeDescription.value
  includeDescription.value = next
  savingDescription.value = true
  try {
    const saved = await apiUpdateTaskSettings({ feedIncludeDescription: next }, settingsRevision)
    includeDescription.value = Boolean(saved?.feedIncludeDescription)
    settingsRevision = saved?.revision ?? settingsRevision
    message.success(next ? '订阅会带上任务描述' : '订阅不再带任务描述')
  } catch (error) {
    includeDescription.value = previous
    message.error(error?.response?.data?.detail || '保存失败，请稍后重试')
  } finally {
    savingDescription.value = false
  }
}

async function create() {
  busy.value = true
  try {
    const data = await apiCreateTaskFeedToken()
    url.value = data?.url || ''
    await load()
    message.success('订阅地址已生成，复制后去日历里添加')
  } catch (error) {
    message.error(error?.response?.data?.detail || '生成订阅地址失败')
  } finally {
    busy.value = false
  }
}

async function rotate() {
  if (!window.confirm('重新生成会让旧地址立即失效，已订阅的日历要重新粘贴新地址。确定继续？')) return
  busy.value = true
  try {
    const data = await apiRotateTaskFeedToken()
    url.value = data?.url || ''
    await load()
    message.success('已换成新地址，记得去日历里更新订阅')
  } catch (error) {
    message.error(error?.response?.data?.detail || '重新生成失败')
  } finally {
    busy.value = false
  }
}

async function revoke() {
  if (!window.confirm('撤销后所有已订阅的日历都会拉不到任务。确定撤销？')) return
  busy.value = true
  try {
    await apiRevokeTaskFeedToken()
    url.value = ''
    await load()
    message.success('已撤销订阅地址')
  } catch (error) {
    message.error(error?.response?.data?.detail || '撤销失败')
  } finally {
    busy.value = false
  }
}

async function copy() {
  try {
    await copyText(url.value)
    message.success('已复制')
  } catch {
    // 剪贴板被浏览器策略拦住时，至少把地址选中，用户按一次 Cmd/Ctrl+C 就能带走
    const node = codeRef.value
    if (node && typeof window !== 'undefined' && window.getSelection) {
      const range = document.createRange()
      range.selectNodeContents(node)
      const selection = window.getSelection()
      selection.removeAllRanges()
      selection.addRange(range)
      message.error('浏览器拦截了自动复制，地址已选中，请按 Cmd/Ctrl + C')
      return
    }
    message.error('复制失败，请手动选中地址')
  }
}

// ---------------------------------------------------------------- CalDAV

const cd = reactive({
  configured: false, enabled: false, url: '', username: '',
  lastSyncedAt: null, lastEventCount: 0, lastError: null
})
const cdBusy = ref(false)

async function loadCaldav() {
  try {
    Object.assign(cd, await apiCalDavStatus())
  } catch {
    // 后端版本较旧时保持未配置状态，不打断页面
  }
}

async function syncCaldav() {
  if (cdBusy.value) return
  cdBusy.value = true
  try {
    const result = await apiCalDavSync()
    await loadCaldav()
    message.success(`已同步 ${result?.total ?? 0} 个事件（新增 ${result?.created ?? 0}、更新 ${result?.updated ?? 0}）`)
  } catch (error) {
    await loadCaldav()
    message.error(error?.response?.data?.detail || '同步失败，请稍后重试')
  } finally {
    cdBusy.value = false
  }
}

async function toggleCaldav(value) {
  if (cdBusy.value) return
  cdBusy.value = true
  try {
    Object.assign(cd, await apiCalDavToggle(value))
    message.success(value ? '已开启日历同步' : '已关闭日历同步')
  } catch (error) {
    await loadCaldav()
    message.error(error?.response?.data?.detail || '保存失败')
  } finally {
    cdBusy.value = false
  }
}

onMounted(() => {
  load()
  loadSettings()
  loadCaldav()
})
</script>

<style scoped>
.calendar-pane-stack { display: flex; flex-direction: column; gap: 16px; }
.calendar-feed .hint { margin: 0 0 12px; color: var(--muted); font-size: 12px; line-height: 1.7; }
.feed-url {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 4px 0 10px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: var(--well-bg);
  box-shadow: var(--well-shadow);
}
.feed-url code {
  flex: 1;
  min-width: 0;
  font-size: 11.5px;
  line-height: 1.5;
  word-break: break-all;
  color: var(--ink);
}
.feed-steps {
  margin: 12px 0 10px;
  padding-left: 18px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.9;
}
.caldav-url { display: inline-block; max-width: 100%; overflow-wrap: anywhere; font-size: 12px; }
.feed-steps b { color: var(--ink); font-weight: 600; }
.caldav .hint.error { margin: 0 0 12px; color: var(--down); font-size: 12px; line-height: 1.7; }
@media (max-width: 900px) {
  .feed-url { flex-direction: column; align-items: stretch; }
  .feed-url :deep(button) { min-height: 36px; }
}
</style>
