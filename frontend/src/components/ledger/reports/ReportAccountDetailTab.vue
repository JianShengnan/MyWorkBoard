<template>
  <div class="account-detail-grid">
    <div class="account-detail-column">
      <Card class="book-account-overview">
        <template #header><h2>账本账户概况</h2></template>
        <AccountOverviewRow label="账本总资产" :value="periodTotalAssets" tone="income" icon="wallet" />
        <AccountOverviewRow label="账本总负债" :value="periodTotalLiabilities" tone="expense" icon="bank-card" />
        <AccountOverviewRow label="账本净资产" :value="periodNetAssets" :tone="periodNetAssets >= 0 ? 'income' : 'expense'" icon="coin" />
        <AccountOverviewRow label="当期净流入" :value="accountBookFlow.net" :tone="accountBookFlow.net >= 0 ? 'income' : 'expense'" icon="cash" />
      </Card>

      <Card class="account-distribution-card">
        <template #header><h2>负债类账户</h2></template>
        <LedgerReportChart :option="liabilityDetailDonutOption" aria-label="负债类账户占比图" height="320px" @chart-click="emit('select-entity', 'account', $event.data)" />
        <AccountRanking :rows="periodLiabilityAccounts" kind="liability" clickable @select="emit('select-entity', 'account', $event)" />
      </Card>

      <Card class="debt-summary-card">
        <template #header><div><h2>当期应收款统计</h2><span>余额 <strong class="income">¥{{ money(receivableSummary.balance) }}</strong></span></div></template>
        <div class="debt-summary-row">
          <LedgerResourceIcon icon="cash" type="account" color="#4dbfb9" />
          <span><b>应收款项</b><small>借出与收债流水</small></span>
          <span><b>余额 ¥{{ money(receivableSummary.balance) }}</b><small>流入 ¥{{ money(receivableSummary.inflow) }}</small></span>
        </div>
      </Card>
    </div>

    <div class="account-detail-column">
      <Card class="account-distribution-card asset-detail-card">
        <template #header><h2>资产类账户</h2></template>
        <LedgerReportChart :option="assetDetailDonutOption" aria-label="资产类账户占比图" height="320px" @chart-click="emit('select-entity', 'account', $event.data)" />
        <AccountRanking :rows="periodAssetAccounts" kind="asset" clickable @select="emit('select-entity', 'account', $event)" />
      </Card>

      <Card class="account-flow-card">
        <template #header><h2>各账户流入流出统计</h2></template>
        <div class="account-flow-chart"><h3><i class="expense-dot">↓</i>各账户流入柱状图</h3><LedgerReportChart :option="accountInflowOption" aria-label="各账户流入柱状图" height="230px" @chart-click="emit('select-entity', 'account', $event.data)" /></div>
        <div class="account-flow-chart"><h3><i class="income-dot">↑</i>各账户流出柱状图</h3><LedgerReportChart :option="accountOutflowOption" aria-label="各账户流出柱状图" height="230px" @chart-click="emit('select-entity', 'account', $event.data)" /></div>
        <div class="account-flow-chart"><h3><i class="balance-dot">◇</i>各账户净流入柱状图</h3><LedgerReportChart :option="accountNetflowOption" aria-label="各账户净流入柱状图" height="230px" @chart-click="emit('select-entity', 'account', $event.data)" /></div>
      </Card>

      <Card class="debt-summary-card">
        <template #header><div><h2>当期应付款统计</h2><span>余额 <strong class="expense">¥{{ money(payableSummary.balance) }}</strong></span></div></template>
        <div class="debt-summary-row">
          <LedgerResourceIcon icon="bank-card" type="account" color="#55bcae" />
          <span><b>应付款项</b><small>借入与还债流水</small></span>
          <span><b>余额 ¥{{ money(payableSummary.balance) }}</b><small>流入 ¥{{ money(payableSummary.inflow) }}</small></span>
        </div>
      </Card>
    </div>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import LedgerResourceIcon from '../LedgerResourceIcon.vue'
import { AccountOverviewRow, AccountRanking } from './ReportRankings.js'
import { money } from './ledgerReportMetrics.js'

defineProps({
  periodTotalAssets: { type: Number, default: 0 },
  periodTotalLiabilities: { type: Number, default: 0 },
  periodNetAssets: { type: Number, default: 0 },
  accountBookFlow: { type: Object, required: true },
  periodAssetAccounts: { type: Array, required: true },
  periodLiabilityAccounts: { type: Array, required: true },
  assetDetailDonutOption: { type: Object, required: true },
  liabilityDetailDonutOption: { type: Object, required: true },
  accountInflowOption: { type: Object, required: true },
  accountOutflowOption: { type: Object, required: true },
  accountNetflowOption: { type: Object, required: true },
  receivableSummary: { type: Object, required: true },
  payableSummary: { type: Object, required: true }
})

const emit = defineEmits(['select-entity'])
</script>
