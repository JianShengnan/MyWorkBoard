<template>
  <section class="ledger-page conflict-page">
    <LoadingOverlay :open="busy" :label="busyLabel" />
    <div class="page-heading conflict-heading">
      <div>
        <h1 class="editorial-serif">冲突处理</h1>
        <p class="muted">本地改动与服务端改动撞在同一批字段上时才需要你裁决；两边改的不是同一批字段的冲突会被自动合并。</p>
      </div>
      <div class="conflict-heading-actions">
        <button type="button" class="conflict-button" :disabled="busy" @click="recheck">重新检查</button>
        <button v-if="conflicts.length" type="button" class="conflict-button" :disabled="busy" @click="resolveAllWithServer">全部采用服务端</button>
      </div>
    </div>

    <div class="conflict-summary" role="status">
      <span v-if="conflicts.length" class="danger">待处理 {{ stats.total }} 条</span>
      <span v-else class="ok">没有待处理冲突</span>
      <span v-for="group in stats.byType" :key="group.type">{{ group.label }} {{ group.count }}</span>
      <span v-if="lastCheckedAt" class="muted">检查于 {{ lastCheckedAt }}</span>
    </div>

    <p v-if="loadError" class="conflict-error" role="alert">{{ loadError }}</p>

    <Empty v-if="!conflicts.length && !busy" description="本地数据与服务端已一致，没有需要你裁决的记录" />

    <article v-for="conflict in conflicts" :id="anchorId(conflict)" :key="conflict.id" class="conflict-card" :class="{ blink: focusedId === conflict.id }">
      <header class="conflict-card-head">
        <div class="conflict-card-title">
          <span class="conflict-type">{{ entityTypeLabel(conflict.operation?.entityType) }}</span>
          <strong>{{ conflictHeadline(conflict) }}</strong>
          <small>{{ formatMoment(conflict.createdAt) }} 提交的改动</small>
        </div>
        <p class="conflict-advice" :class="{ warn: hasFieldConflict(conflict) }">{{ conflictAdvice(conflict, rowsOf(conflict)) }}</p>
      </header>

      <div v-if="rowsOf(conflict).length" class="conflict-table-wrap"><table class="conflict-table">
        <thead>
          <tr>
            <th scope="col">字段</th>
            <th scope="col">上次同步</th>
            <th scope="col">本地</th>
            <th scope="col">服务端</th>
            <th v-if="canMerge(conflict)" scope="col" class="conflict-choice-head">保留</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rowsOf(conflict)" :key="row.field" :class="{ conflicting: row.conflicting, touched: row.localChanged || row.serverChanged }">
            <th scope="row">{{ row.label }}<i v-if="row.conflicting" class="conflict-flag">两边都改</i></th>
            <td data-label="上次同步">{{ row.base }}</td>
            <td data-label="本地" :class="{ local: row.localChanged }">{{ row.local }}</td>
            <td data-label="服务端" :class="{ server: row.serverChanged }">{{ row.server }}</td>
            <td v-if="canMerge(conflict)" class="conflict-choice">
              <template v-if="row.localOwn">
                <label><input type="radio" :name="`choice-${conflict.id}-${row.field}`" :checked="choiceOf(conflict, row.field) === 'local'" @change="setChoice(conflict, row.field, 'local')" />本地</label>
                <label><input type="radio" :name="`choice-${conflict.id}-${row.field}`" :checked="choiceOf(conflict, row.field) === 'server'" @change="setChoice(conflict, row.field, 'server')" />服务端</label>
              </template>
              <span v-else class="conflict-inherit" title="本地这次改动没有携带这个字段，只能沿用服务端">沿用服务端</span>
            </td>
          </tr>
        </tbody>
      </table></div>
      <p v-else class="conflict-no-fields">这条记录没有可对照的字段差异，按整体取舍即可。</p>

      <footer class="conflict-card-actions">
        <button type="button" class="conflict-button" :disabled="busy" @click="resolve(conflict, 'server')">采用服务端版本</button>
        <button type="button" class="conflict-button" :disabled="busy" @click="resolve(conflict, 'local')">保留本地并重试</button>
        <button v-if="canMerge(conflict)" type="button" class="conflict-button primary" :disabled="busy" @click="resolveMerged(conflict)">按所选合并后重试</button>
      </footer>
    </article>

    <section v-if="rejected.length" class="conflict-rejected">
      <h2>被服务端拒绝的改动（{{ rejected.length }}）</h2>
      <p class="muted">拒绝通常是权限或数据校验不通过，重试无效，可导出后人工核对。</p>
      <div v-for="item in rejected" :key="item.id" class="conflict-rejected-row">
        <span>{{ entityTypeLabel(item.operation?.entityType) }}</span>
        <strong>{{ conflictHeadline(item) }}</strong>
        <small>{{ item.result?.message || '服务端未接受此操作' }}</small>
      </div>
      <button type="button" class="conflict-button" :disabled="busy" @click="exportRejected">导出拒绝记录</button>
    </section>
  </section>
</template>

<script setup>
import { downloadBlob } from '../utils/fileDownload.js'
import { computed, onMounted, reactive, ref } from 'vue'
import Empty from '../components/ui/Empty.vue'
import LoadingOverlay from '../components/ledger/LoadingOverlay.vue'
import { message } from '../services/message.js'
import { useLedgerStore } from '../stores/ledger'
import {
  buildConflictRows,
  conflictAdvice,
  conflictHeadline,
  conflictStats,
  defaultChoices,
  entityTypeLabel,
  isDeleteOperation,
  mergedPayload,
  serverEntityMissing,
  sortConflicts,
  visibleConflictRows
} from './ledgerConflictModel.js'

const ledgerStore = useLedgerStore()
const busy = ref(false)
const busyLabel = ref('正在处理冲突…')
const loadError = ref('')
const lastCheckedAt = ref('')
const focusedId = ref('')
// 每条冲突的逐字段裁决，键为冲突 id；不预置全部行，按需读取默认值
const choices = reactive({})

const conflicts = computed(() => sortConflicts(ledgerStore.conflicts))
const rejected = computed(() => ledgerStore.rejected || [])
const stats = computed(() => conflictStats(conflicts.value))
const context = computed(() => ({
  accounts: ledgerStore.accounts,
  categories: ledgerStore.categories,
  roles: ledgerStore.roles
}))
// 冲突列表与流水量都不小，按 id 缓存三栏差异，避免每次渲染都重算 8000+ 次比较
const rowsCache = new Map()
function rowsOf(conflict) {
  if (!rowsCache.has(conflict.id)) {
    rowsCache.set(conflict.id, visibleConflictRows(buildConflictRows(conflict, context.value)))
  }
  return rowsCache.get(conflict.id)
}
function hasFieldConflict(conflict) {
  return rowsOf(conflict).some(row => row.conflicting)
}
function canMerge(conflict) {
  return !isDeleteOperation(conflict) && !serverEntityMissing(conflict) && rowsOf(conflict).length > 0
}
function choiceOf(conflict, field) {
  return choices[conflict.id]?.[field] || defaultChoices(rowsOf(conflict))[field] || 'server'
}
function setChoice(conflict, field, side) {
  choices[conflict.id] = { ...defaultChoices(rowsOf(conflict)), ...(choices[conflict.id] || {}), [field]: side }
}
function anchorId(conflict) {
  return `conflict-${conflict.id}`
}
function formatMoment(value) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '时间未知'
  return `${date.getFullYear()}/${String(date.getMonth() + 1).padStart(2, '0')}/${String(date.getDate()).padStart(2, '0')} ${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}

async function refresh() {
  rowsCache.clear()
  lastCheckedAt.value = formatMoment(new Date().toISOString())
}

async function recheck() {
  if (busy.value) return
  busy.value = true
  busyLabel.value = '正在与服务端核对…'
  try {
    await ledgerStore.syncNow()
    await ledgerStore.hydrate()
    await refresh()
    message.success(conflicts.value.length ? `还有 ${conflicts.value.length} 条冲突需要处理` : '冲突已全部处理完')
  } catch (error) {
    loadError.value = error?.response?.data?.detail || error?.message || '核对失败，请稍后重试'
  } finally {
    busy.value = false
  }
}

/**
 * 统一走这条路径处理冲突：先落到本地库，再触发一轮同步。
 * 采用服务端版本后本地这条改动就被丢弃，不需要再推；保留本地/合并则会带着新 revision 重推。
 */
async function apply(conflict, strategy, payload) {
  if (busy.value) return
  busy.value = true
  busyLabel.value = strategy === 'server' ? '正在采用服务端版本…' : '正在重试本地改动…'
  try {
    await ledgerStore.resolveConflict(conflict.id, strategy, payload)
    await ledgerStore.syncNow()
    await ledgerStore.hydrate()
    await refresh()
    message.success(strategy === 'server' ? '已采用服务端版本' : '已按你的选择重试')
  } catch (error) {
    loadError.value = error?.response?.data?.detail || error?.message || '冲突处理失败，本地数据仍保留'
  } finally {
    busy.value = false
  }
}

function resolve(conflict, strategy) {
  return apply(conflict, strategy)
}

async function resolveMerged(conflict) {
  const merged = mergedPayload(rowsOf(conflict), choices[conflict.id] || defaultChoices(rowsOf(conflict)))
  // 一个字段都没选本地，等价于整条采用服务端；走 merged 会多推一次空变更，白涨一个版本号
  if (!Object.keys(merged).length) return apply(conflict, 'server')
  return apply(conflict, 'merged', merged)
}

async function resolveAllWithServer() {
  if (busy.value) return
  busy.value = true
  busyLabel.value = '正在批量采用服务端版本…'
  let done = 0
  try {
    for (const conflict of [...conflicts.value]) {
      await ledgerStore.resolveConflict(conflict.id, 'server')
      done += 1
    }
    await ledgerStore.syncNow()
    await ledgerStore.hydrate()
    await refresh()
    message.success(`已采用服务端版本处理 ${done} 条冲突`)
  } catch (error) {
    loadError.value = error?.response?.data?.detail || error?.message || '批量处理中断，已处理的条目不会回滚'
  } finally {
    busy.value = false
  }
}

async function exportRejected() {
  try {
    const content = await ledgerStore.exportRejected()
    await downloadBlob(new Blob([content], { type: 'application/json' }), `ledger-rejected-${ledgerStore.currentBookId || 'unknown'}.json`)
    message.success('拒绝记录已导出')
  } catch (error) {
    message.error(error.message || '导出失败')
  }
}

onMounted(async () => {
  busy.value = true
  busyLabel.value = '正在读取本机待同步改动…'
  try {
    // 进入页面先跑一轮同步：能自动合并的冲突在这一步就会消失，用户只在真冲突上做选择
    // 账本 store 由各账本页各自初始化（App 不统一 init）：直接打开本页时
    // currentBookId 还是空的，不先 init 就会读到 0 条冲突，页面假死成「没有冲突」。
    await ledgerStore.init({ waitForRemote: false })
    // 能自动合并的冲突在这一步就会被吃掉，用户只剩真冲突需要裁决
    if (ledgerStore.online) await ledgerStore.syncNow()
    await ledgerStore.hydrate()
    await refresh()
    const id = String(new URLSearchParams(window.location.search).get('id') || '')
    if (id) focusedId.value = id
  } catch (error) {
    loadError.value = error?.response?.data?.detail || error?.message || '读取冲突失败'
  } finally {
    busy.value = false
  }
})
</script>

<style scoped>
.conflict-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 18px }
.conflict-heading h1 { margin: 0 0 6px; font-size: 32px; line-height: 1.15; font-weight: 700 }
.conflict-heading-actions { display: flex; gap: 8px; flex-wrap: wrap }
.conflict-button { min-height: 36px; padding: 6px 14px; border: 1px solid var(--line); border-radius: 12px; background: linear-gradient(180deg, var(--btn-surface-top), var(--btn-surface-bot)); color: var(--ink2); font-size: 12px; font-weight: 600; box-shadow: 0 2px 0 var(--btn-lip), inset 0 1px 0 var(--btn-top-highlight, rgba(255, 255, 255, 0.72)); transition: transform .14s var(--ease-tactile, ease), border-color .16s ease, color .16s ease, background .16s ease }
.conflict-button:not(.primary):hover:not(:disabled) { border-color: color-mix(in srgb, var(--tactile-accent, var(--accent)) 42%, var(--line)); background: linear-gradient(180deg, var(--surface-top), var(--tactile-accent-soft, var(--accent-soft))); color: var(--accent-ink, var(--tactile-accent, var(--accent))); transform: translateY(-1px) }
.conflict-button:active:not(:disabled) { transform: translateY(1.5px); box-shadow: 0 0.5px 0 var(--btn-lip) }
.conflict-button:disabled { opacity: .5; cursor: not-allowed; box-shadow: none }
.conflict-button.primary { border-color: color-mix(in srgb, var(--accent-lip, var(--tactile-accent, #b85d3b)) 45%, transparent); background: linear-gradient(180deg, var(--accent-top, var(--tactile-accent, #b85d3b)), var(--accent-bot, var(--tactile-accent, #b85d3b))); color: var(--on-accent, #fff); box-shadow: 0 3px 0 var(--accent-lip, #7d391f), inset 0 1px 0 rgba(255, 255, 255, 0.28) }
.conflict-button.primary:hover:not(:disabled) { filter: brightness(.95); transform: translateY(-1px); color: var(--on-accent, #fff) }
.conflict-summary { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 14px; margin: 0 0 18px; padding: 12px 18px; border: 1px solid var(--line); border-radius: 16px; background: linear-gradient(180deg, var(--surface-top), var(--surface-bot)); box-shadow: var(--card-shadow); font-size: 12px; color: var(--ink2) }
.conflict-summary .danger { color: var(--warn); font-weight: 700 }
.conflict-summary .ok { color: var(--tactile-income, #2e7755); font-weight: 650 }
.conflict-summary .muted { margin-left: auto }
.conflict-error { margin: 0 0 14px; padding: 10px 14px; border: 1px solid color-mix(in srgb, var(--warn) 34%, var(--line)); border-radius: 12px; background: color-mix(in srgb, var(--warn) 8%, var(--card)); color: var(--warn); font-size: 12px }
.conflict-card { margin-bottom: 18px; border: 1px solid var(--line); border-radius: var(--card-radius, 20px); background: linear-gradient(180deg, var(--surface-top), var(--surface-bot)); box-shadow: var(--card-shadow); overflow: hidden }
.conflict-card.blink { box-shadow: 0 0 0 2px color-mix(in srgb, var(--tactile-accent, var(--accent)) 55%, transparent), var(--card-shadow) }
.conflict-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 14px; padding: 16px 20px 12px; border-bottom: 1px solid var(--line) }
.conflict-card-title { display: flex; align-items: baseline; flex-wrap: wrap; gap: 8px; min-width: 0 }
.conflict-type { padding: 2px 9px; border-radius: 999px; background: var(--tactile-accent-soft, var(--accent-soft)); color: var(--accent-ink, var(--tactile-accent, var(--ink2))); font-size: 11px; font-weight: 700 }
.conflict-card-title strong { font-size: 14px; color: var(--ink) }
.conflict-card-title small { color: var(--muted); font-size: 11px }
.conflict-advice { margin: 0; max-width: 46%; color: var(--muted); font-size: 12px; text-align: right }
.conflict-advice.warn { color: var(--warn); font-weight: 650 }
.conflict-table-wrap { width: 100%; overflow-x: auto; -webkit-overflow-scrolling: touch; }
.conflict-table { width: 100%; border-collapse: collapse; font-size: 12px }
.conflict-table th, .conflict-table td { padding: 10px 14px; border-bottom: 1px solid var(--line); text-align: left; vertical-align: top }
.conflict-table thead th { color: var(--muted); font-size: 11px; font-weight: 650; background: var(--well-bg) }
.conflict-table tbody th { color: var(--ink2); font-weight: 650; white-space: nowrap }
.conflict-table td { color: var(--muted) }
.conflict-table tr.touched td.local, .conflict-table tr.touched td.server { color: var(--ink) }
.conflict-table tr.conflicting { background: color-mix(in srgb, var(--warn) 8%, var(--card)) }
.conflict-table tr.conflicting td.local, .conflict-table tr.conflicting td.server { font-weight: 700; color: var(--warn) }
.conflict-flag { display: inline-block; margin-left: 6px; padding: 1px 6px; border-radius: 999px; background: color-mix(in srgb, var(--warn) 16%, var(--card)); color: var(--warn); font-size: 10px; font-style: normal; font-weight: 700 }
.conflict-choice { white-space: nowrap }
.conflict-choice label { display: inline-flex; align-items: center; gap: 3px; margin-right: 8px; color: var(--ink2); font-size: 11px; cursor: pointer }
.conflict-choice input { accent-color: var(--tactile-accent, var(--accent)); margin: 0 }
.conflict-inherit { color: var(--dim); font-size: 11px; }
.conflict-no-fields { margin: 0; padding: 14px 20px; color: var(--muted); font-size: 12px }
.conflict-card-actions { display: flex; flex-wrap: wrap; gap: 8px; padding: 14px 20px; background: var(--well-bg) }
.conflict-rejected { margin-top: 22px; padding: 18px 20px; border: 1px dashed var(--line2); border-radius: 18px; background: linear-gradient(180deg, var(--surface-top), var(--surface-bot)); box-shadow: var(--card-shadow) }
.conflict-rejected h2 { margin: 0 0 4px; font-size: 14px; color: var(--ink) }
.conflict-rejected p { margin: 0 0 10px; font-size: 12px }
.conflict-rejected-row { display: flex; flex-wrap: wrap; gap: 8px; padding: 8px 0; border-top: 1px solid var(--line); font-size: 12px; color: var(--ink2) }
.conflict-rejected-row small { color: var(--muted) }
@media (max-width: 767px) {
  .conflict-heading { flex-direction: column }
  .conflict-advice { max-width: none; text-align: left }
  .conflict-card-head { flex-direction: column; gap: 6px }
  .conflict-table thead { display: none }
  .conflict-table, .conflict-table tbody, .conflict-table tr, .conflict-table th, .conflict-table td { display: block; width: 100% }
  .conflict-table tr { padding: 8px 0; border-bottom: 1px solid var(--line) }
  .conflict-table th, .conflict-table td { border: 0; padding: 2px 14px }
  .conflict-table td::before { content: attr(data-label); display: inline-block; min-width: 62px; color: var(--muted) }
  .conflict-choice-head, .conflict-choice { padding-left: 14px }
  .conflict-card-actions .conflict-button { flex: 1 1 auto }
}
@media (prefers-reduced-motion: reduce) {
  .conflict-button { transition: none }
  .conflict-button:hover:not(:disabled), .conflict-button:active:not(:disabled) { transform: none }
}
</style>
