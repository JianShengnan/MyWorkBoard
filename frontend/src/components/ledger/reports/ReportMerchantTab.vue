<template>
  <div class="merchant-dashboard-grid">
    <Card class="merchant-summary-card">
      <template #header><h2>商家收支统计</h2></template>
      <div class="merchant-summary-content">
        <div class="merchant-summary-identity">
          <LedgerResourceIcon :icon="merchantHeadline.icon" type="merchant" :color="merchantHeadline.color" />
          <span><b>{{ merchantHeadline.name }}</b><small>商家名称</small></span>
        </div>
        <div class="merchant-summary-values">
          <span>总收入 <strong class="income">¥{{ money(summary.income) }}</strong></span>
          <span>总支出 <strong class="expense">¥{{ money(summary.expense) }}</strong></span>
        </div>
      </div>
    </Card>

    <Card class="merchant-distribution-card merchant-expense-card">
      <template #header>
        <div class="merchant-distribution-head">
          <h2>商家支出分布</h2>
          <div>
            <span>总支出 <strong class="expense">¥{{ money(summary.expense) }}</strong></span>
            <span>记账笔数 <b>{{ summary.expenseCount }}</b></span>
          </div>
        </div>
      </template>
      <LedgerReportChart :option="merchantExpenseDonutOption" aria-label="商家支出分布图" height="390px" @chart-click="emit('select-entity', 'merchant', $event.data)" />
      <MerchantRanking :rows="merchantExpenseRows" kind="expense" clickable @select="emit('select-entity', 'merchant', $event)" />
    </Card>

    <Card class="merchant-distribution-card merchant-income-card">
      <template #header>
        <div class="merchant-distribution-head">
          <h2>商家收入分布</h2>
          <div>
            <span>总收入 <strong class="income">¥{{ money(summary.income) }}</strong></span>
            <span>收入笔数 <b>{{ summary.incomeCount }}</b></span>
          </div>
        </div>
      </template>
      <LedgerReportChart :option="merchantIncomeDonutOption" aria-label="商家收入分布图" height="390px" @chart-click="emit('select-entity', 'merchant', $event.data)" />
      <MerchantRanking :rows="merchantIncomeRows" kind="income" clickable @select="emit('select-entity', 'merchant', $event)" />
    </Card>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import LedgerResourceIcon from '../LedgerResourceIcon.vue'
import { MerchantRanking } from './ReportRankings.js'
import { money } from './ledgerReportMetrics.js'

defineProps({
  summary: { type: Object, required: true },
  merchantHeadline: { type: Object, required: true },
  merchantExpenseRows: { type: Array, required: true },
  merchantIncomeRows: { type: Array, required: true },
  merchantExpenseDonutOption: { type: Object, required: true },
  merchantIncomeDonutOption: { type: Object, required: true }
})

const emit = defineEmits(['select-entity'])
</script>
