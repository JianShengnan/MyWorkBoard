<template>
  <section class="oauth-page">
    <div class="oauth-card">
      <div class="oauth-head">
        <div class="oauth-mark">MCP</div>
        <span class="oauth-proto">OAuth 2.1 · PKCE</span>
      </div>
      <h1 class="editorial-serif">授权外部应用</h1>
      <p v-if="loading" class="muted">正在核对授权请求…</p>
      <div v-else-if="error" class="error" role="alert">{{ error }}</div>
      <template v-else-if="preview">
        <div class="client"><b>{{ preview.clientName }}</b><span>{{ callbackOrigin }}</span></div>
        <p class="muted">该应用申请访问你的个人工作台。批准后可随时在“设置 → 外部 Agent / MCP”撤销。</p>
        <div class="scope-list">
          <label v-for="scope in preview.scopes" :key="scope"><span>✓</span><div><b>{{ scopeLabel(scope) }}</b><small>{{ scopeDescription(scope) }}</small></div></label>
        </div>
        <fieldset v-if="preview.books?.length">
          <legend>允许访问的账本</legend>
          <label v-for="book in preview.books" :key="book.id"><input v-model="selectedBookIds" type="checkbox" :value="book.id" />{{ book.name }}</label>
          <small>至少选择一个账本。后续新增账本不会自动加入本次授权。</small>
        </fieldset>
        <div class="security"><b>安全说明</b><span>本站只接受登记过的精确回调地址，必须使用 PKCE S256；外部应用不会获得你的登录密码。</span></div>
        <div class="actions"><Button variant="ghost" :disabled="busy" @click="decide(false)">拒绝</Button><Button :disabled="busy || (preview.books?.length && !selectedBookIds.length)" @click="decide(true)">{{ busy ? '处理中…' : '允许访问' }}</Button></div>
      </template>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import Button from '../components/ui/Button.vue'
import { apiDecideMcpOAuthAuthorization, apiPreviewMcpOAuthAuthorization } from '../../packages/api-client/src/index.js'

const route = useRoute()
const loading = ref(true), busy = ref(false), error = ref(''), preview = ref(null), selectedBookIds = ref([])
const request = computed(() => ({
  response_type: String(route.query.response_type || ''), client_id: String(route.query.client_id || ''),
  redirect_uri: String(route.query.redirect_uri || ''), scope: String(route.query.scope || ''),
  state: route.query.state == null ? null : String(route.query.state), code_challenge: String(route.query.code_challenge || ''),
  code_challenge_method: String(route.query.code_challenge_method || ''), resource: String(route.query.resource || '')
}))
const commandRequest = computed(() => ({ responseType: request.value.response_type, clientId: request.value.client_id,
  redirectUri: request.value.redirect_uri, scope: request.value.scope, state: request.value.state,
  codeChallenge: request.value.code_challenge, codeChallengeMethod: request.value.code_challenge_method,
  resource: request.value.resource }))
const callbackOrigin = computed(() => {
  const raw = preview.value?.redirectUri || ''
  try {
    const parsed = new URL(raw)
    if (parsed.origin && parsed.origin !== 'null') return parsed.origin
    return `${parsed.protocol}//${parsed.host}${parsed.pathname}`
  } catch {
    return raw
  }
})
const labels = { 'mcp:ledger:read': '查询账本', 'mcp:ledger:prepare': '准备账本操作', 'mcp:ledger:commit': '提交低风险账本操作', 'mcp:worktime:read': '查询工时', 'mcp:worktime:prepare': '准备工时操作', 'mcp:worktime:commit': '提交低风险工时操作', 'mcp:task:read': '查询任务', 'mcp:task:prepare': '准备任务操作', 'mcp:task:commit': '提交低风险任务操作' }
function scopeLabel(value) { return labels[value] || value }
function scopeDescription(value) { return value.endsWith(':read') ? '只读取当前数据' : value.endsWith(':prepare') ? '生成预览和站内确认，不直接写入' : '仅提交已经在本站批准的 R2 操作' }
async function load() { loading.value = true; try { preview.value = await apiPreviewMcpOAuthAuthorization(request.value); selectedBookIds.value = [...(preview.value.selectedBookIds || [])] } catch (e) { error.value = e?.response?.data?.detail || '授权请求无效或已过期' } finally { loading.value = false } }
async function decide(approved) { if (busy.value) return; busy.value = true; try { const result = await apiDecideMcpOAuthAuthorization({ request: commandRequest.value, approved, bookIds: selectedBookIds.value }); window.location.assign(result.redirectUrl) } catch (e) { error.value = e?.response?.data?.detail || '授权处理失败'; busy.value = false } }
onMounted(load)
</script>

<style scoped>
.oauth-page {
  --accent: var(--tactile-accent, #b85d3b);
  --accent-soft: var(--tactile-accent-soft, #f7eae4);
  --up: var(--tactile-income, #2e7755);
  min-height: calc(100vh - 84px); min-height: calc(100dvh - 84px); display: grid; place-items: center; padding: 28px 16px;
}
.oauth-card {
  width: min(620px, 100%);
  background: linear-gradient(180deg, var(--surface-top, var(--card)) 0%, var(--surface-bot, var(--card)) 100%);
  border: 1px solid var(--line); border-radius: var(--card-radius, 20px);
  padding: 32px; box-shadow: var(--card-shadow); color: var(--ink);
}
.oauth-head { display: flex; align-items: center; gap: 12px; margin-bottom: 20px }
.oauth-mark {
  width: 44px; height: 44px; border-radius: 13px; display: grid; place-items: center;
  background: linear-gradient(180deg, var(--anchor-bg, #2b2722) 0%, var(--anchor-bg-2, #1e1b18) 100%);
  color: var(--anchor-ink, #faf7f2); font-size: 13px; font-weight: 800; letter-spacing: .04em;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .14), 0 2px 0 var(--anchor-lip, #12100e);
}
.oauth-proto {
  padding: 4px 10px; border-radius: 999px; border: 1px solid var(--line);
  background: var(--well-bg); color: var(--ink2); font-size: 11.5px; font-weight: 600;
}
.oauth-card h1 { font-size: 28px; margin: 0 0 14px; color: var(--ink); letter-spacing: -0.02em }
.muted { color: var(--muted); line-height: 1.7; font-size: 13.5px }
.client {
  display: flex; justify-content: space-between; align-items: baseline; gap: 16px;
  padding: 14px 16px; border: 1px solid var(--line); border-radius: 13px;
  background: var(--well-bg); box-shadow: var(--well-shadow);
}
.client b { color: var(--ink); font-size: 14.5px }
.client span { font-size: 12px; color: var(--muted); overflow-wrap: anywhere }
.scope-list { display: grid; gap: 10px; margin: 18px 0 }
.scope-list label {
  display: flex; gap: 12px; padding: 12px 14px;
  border: 1px solid var(--line); border-radius: 13px; background: var(--card);
}
.scope-list label > span { color: var(--tactile-income, var(--up)); font-weight: 700 }
.scope-list b, .scope-list small { display: block }
.scope-list b { color: var(--ink); font-size: 13.5px }
.scope-list small, fieldset small { color: var(--muted); margin-top: 4px; font-size: 12px }
fieldset {
  border: 1px solid var(--line); border-radius: 14px; padding: 14px 16px;
  display: grid; gap: 10px; background: var(--well-bg); box-shadow: var(--well-shadow);
}
fieldset legend { padding: 0 6px; font-weight: 700; color: var(--ink); font-size: 13px }
fieldset label { display: flex; align-items: center; gap: 8px; color: var(--ink2); font-size: 13px }
fieldset input[type="checkbox"] { accent-color: var(--tactile-accent) }
.security {
  display: grid; gap: 4px; margin: 18px 0; padding: 14px 16px;
  border: 1px solid color-mix(in srgb, var(--warn) 42%, var(--line));
  border-radius: 13px; background: color-mix(in srgb, var(--warn) 11%, var(--card));
}
.security b { color: var(--ink); font-size: 13px }
.security span { font-size: 13px; line-height: 1.6; color: var(--ink2) }
.actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 6px }
.error {
  padding: 14px 16px; border: 1px solid color-mix(in srgb, var(--down) 30%, transparent);
  border-radius: 12px; background: color-mix(in srgb, var(--down) 10%, var(--card)); color: var(--down);
}
@media (max-width: 640px) {
  .oauth-card { padding: 22px; border-radius: 18px }
  .client { display: grid }
  .actions > * { flex: 1 }
}
</style>
