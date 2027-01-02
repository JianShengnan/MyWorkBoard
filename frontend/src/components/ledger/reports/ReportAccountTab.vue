<template>
  <div class="account-dashboard-grid">
    <Card class="account-overview-card">
      <div class="account-summary-banner">
        <span>账户统计</span>
        <small>净资产</small>
        <strong :class="periodNetAssets >= 0 ? 'income' : 'expense'">¥{{ money(periodNetAssets) }}</strong>
        <div class="account-summary-values">
          <span>资产 <b>¥{{ money(periodTotalAssets) }}</b></span>
          <i></i>
          <span>负债 <b>¥{{ money(periodTotalLiabilities) }}</b></span>
        </div>
      </div>
      <div class="account-trend-panel">
        <LedgerReportChart :option="netAssetTrendOption" aria-label="净资产趋势图" height="210px" />
      </div>
    </Card>

    <Card class="account-ranking-card asset-ranking-card">
      <template #header>
        <div class="account-ranking-head">
          <h2>资产明细</h2>
          <span>资产 <strong>¥{{ money(periodTotalAssets) }}</strong><small>{{ periodBalanceScopeLabel }}</small></span>
        </div>
      </template>
      <AccountRanking :rows="periodAssetAccounts" kind="asset" clickable @select="emit('select-entity', 'account', $event)" />
    </Card>

    <Card class="account-ranking-card liability-ranking-card">
      <template #header>
        <div class="account-ranking-head">
          <h2>负债明细</h2>
          <span>负债 <strong>¥{{ money(periodTotalLiabilities) }}</strong></span>
        </div>
      </template>
      <AccountRanking :rows="periodLiabilityAccounts" kind="liability" clickable @select="emit('select-entity', 'account', $event)" />
    </Card>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import { AccountRanking } from './ReportRankings.js'
import { money } from './ledgerReportMetrics.js'

defineProps({
  periodNetAssets: { type: Number, default: 0 },
  periodTotalAssets: { type: Number, default: 0 },
  periodTotalLiabilities: { type: Number, default: 0 },
  periodBalanceScopeLabel: { type: String, default: '' },
  periodAssetAccounts: { type: Array, required: true },
  periodLiabilityAccounts: { type: Array, required: true },
  netAssetTrendOption: { type: Object, required: true }
})

const emit = defineEmits(['select-entity'])
</script>
