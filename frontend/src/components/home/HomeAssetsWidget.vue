<template>
  <HomeWidgetFrame variant="anchor" title="家庭净资产" :meta="metaLabel" more-label="资产报表" more-to="/ledger/reports" :editing="editing">
    <div v-if="!overview.count" class="as-empty">
      <b>还没有账户</b>
      <span>在账本里添加银行卡、现金或信用卡后，这里按余额汇总</span>
      <router-link class="as-empty-link" to="/ledger">去账本添加 →</router-link>
    </div>

    <div
      v-else
      class="as-body"
      :class="{ 'is-pinned': pinned }"
      tabindex="0"
      role="button"
      :aria-pressed="pinned"
      aria-label="切换本月收支与资产负债拆解"
      @click="pinned = !pinned"
      @keydown.enter.prevent="pinned = !pinned"
      @keydown.space.prevent="pinned = !pinned"
    >
      <div class="as-hero">
        <div class="as-net-value editorial-serif num" :class="{ 'is-negative': overview.net < 0 }">
          {{ signed(overview.net) }}
        </div>
        <div class="as-ratio">
          <div class="as-ratio-head">
            <span>{{ ratioLabel }}</span>
            <span class="num">{{ topAccountLabel }}</span>
          </div>
          <div class="as-ratio-track">
            <i :style="{ width: `${assetSharePercent}%` }" />
          </div>
        </div>
      </div>

      <div class="as-flip-slot">
        <div class="as-face main">
          <div>
            <small>本月收入</small>
            <b class="num is-pos">+{{ compactExact(monthSummary.income) }}</b>
          </div>
          <div class="is-right">
            <small>本月支出</small>
            <b class="num">−{{ compactExact(monthSummary.expense) }}</b>
          </div>
        </div>
        <div class="as-face alt">
          <div>
            <small>总资产（{{ overview.count }} 账户）</small>
            <b class="num">{{ compact(overview.assets) }}</b>
          </div>
          <div class="is-right">
            <small>负债</small>
            <b class="num is-accent">{{ overview.liabilities > 0 ? `−${compact(overview.liabilities)}` : '¥0' }}</b>
          </div>
        </div>
      </div>
    </div>
  </HomeWidgetFrame>
</template>

<script setup>
import { computed, ref } from 'vue'
import HomeWidgetFrame from './HomeWidgetFrame.vue'
import { useLedgerStore } from '../../stores/ledger.js'
import { assetOverview } from './homeAssets.js'
import { monthKeyOf, periodSummary } from './homeMetrics.js'

defineProps({ editing: Boolean })

const ledgerStore = useLedgerStore()
const pinned = ref(false)

const overview = computed(() => assetOverview(ledgerStore.accounts, ledgerStore.transactions, {
  today: new Date(),
  limit: 3
}))

const monthSummary = computed(() => {
  const monthKey = monthKeyOf(new Date())
  return periodSummary(ledgerStore.transactions, `${monthKey}-01`, `${monthKey}-31`)
})

const metaLabel = computed(() => {
  const { count, liabilities } = overview.value
  if (!count) return '按账户余额汇总'
  return liabilities > 0 ? `${count} 个账户 · 悬停翻转拆解` : `${count} 个账户 · 实时同步`
})

const assetSharePercent = computed(() => {
  const total = overview.value.assets + overview.value.liabilities
  if (total <= 0) return 100
  return Math.max(8, Math.min(100, Math.round((overview.value.assets / total) * 100)))
})

const ratioLabel = computed(() => overview.value.liabilities > 0 ? `资产占比 ${assetSharePercent.value}%` : '无负债 · 结构健康')
const topAccountLabel = computed(() => {
  const first = overview.value.rows[0]
  return first ? `${first.name} ${signed(first.balance)}` : '转账不计入收支'
})

/** 卡片窄，五位数以上折成「万」，避免金额把账户名挤没 */
function compact(value) {
  const amount = Math.abs(Number(value || 0))
  const text = amount >= 10000 ? `${(amount / 10000).toFixed(1)} 万` : amount.toLocaleString('zh-CN', { maximumFractionDigits: 0 })
  return `¥${text}`
}

function compactExact(value) {
  const amount = Math.abs(Number(value || 0))
  return `¥${Math.round(amount).toLocaleString('zh-CN')}`
}

function signed(value) {
  const amount = Number(value || 0)
  return `${amount < 0 ? '−' : ''}${compact(amount)}`
}
</script>

<style scoped>
.as-body {
  display: flex;
  height: 100%;
  min-height: 0;
  flex-direction: column;
  justify-content: space-between;
  gap: 16px;
  cursor: pointer;
}
.as-body:focus-visible {
  outline: 2px solid var(--anchor-accent);
  outline-offset: 4px;
  border-radius: 12px;
}
.as-hero { display: flex; flex-direction: column; gap: 14px; margin: auto 0; }
.as-net-value {
  color: var(--anchor-ink);
  font-size: clamp(30px, 2.6vw, 38px);
  font-weight: 700;
  letter-spacing: -.02em;
  line-height: 1.08;
  text-shadow: 0 2px 10px rgba(0, 0, 0, .28);
}
.as-net-value.is-negative { color: var(--anchor-accent); }

.as-ratio { display: flex; flex-direction: column; gap: 6px; }
.as-ratio-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  color: var(--anchor-muted);
  font-size: 11.5px;
}
.as-ratio-head span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.as-ratio-track {
  height: 6px;
  border-radius: 999px;
  background: rgba(0, 0, 0, .34);
  box-shadow: inset 0 1px 2px rgba(0, 0, 0, .5);
  overflow: hidden;
}
.as-ratio-track i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, var(--anchor-pos), var(--anchor-accent));
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .35);
}

/* 固定 58px 原位翻转底栏：0px 高度变化 */
.as-flip-slot {
  position: relative;
  height: 58px;
  min-height: 58px;
  max-height: 58px;
  padding-top: 14px;
  border-top: 1px solid rgba(255, 255, 255, .11);
  overflow: hidden;
}
.as-face {
  position: absolute;
  inset: 14px 0 0 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  transition: opacity 240ms var(--ease-tactile, ease), transform 260ms var(--ease-tactile, ease);
}
.as-face small { display: block; color: var(--anchor-muted); font-size: 11.5px; }
.as-face b { display: block; margin-top: 2px; color: var(--anchor-ink); font-size: 16px; font-weight: 650; }
.as-face b.is-pos { color: var(--anchor-pos); }
.as-face b.is-accent { color: var(--anchor-accent); }
.as-face .is-right { text-align: right; }
.as-face.alt { opacity: 0; transform: translateY(10px); }

.as-body:hover .as-face.main,
.as-body:focus-visible .as-face.main,
.as-body.is-pinned .as-face.main { opacity: 0; transform: translateY(-10px); }
.as-body:hover .as-face.alt,
.as-body:focus-visible .as-face.alt,
.as-body.is-pinned .as-face.alt { opacity: 1; transform: translateY(0); }

.as-empty { display: grid; gap: 6px; padding: 24px 6px; color: var(--anchor-muted); font-size: 12.5px; text-align: center; }
.as-empty b { color: var(--anchor-ink); font-size: 14px; }
.as-empty-link { color: var(--anchor-accent); font-weight: 650; text-decoration: none; }

@media (prefers-reduced-motion: reduce) {
  .as-face { transition: none !important; transform: none !important; }
}
</style>
