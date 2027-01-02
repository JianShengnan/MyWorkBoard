<template>
  <div class="basic-dashboard-grid">
    <div class="basic-report-column">
      <Card class="flow-overview-card">
        <div class="flow-summary-banner">
          <span>账本流水统计</span>
          <small>结余</small>
          <strong :class="summary.net >= 0 ? 'income' : 'expense'">¥{{ money(summary.net) }}</strong>
          <div class="flow-summary-values">
            <span>总收入 <b class="income">¥{{ money(summary.income) }}</b></span>
            <i></i>
            <span>总支出 <b class="expense">¥{{ money(summary.expense) }}</b></span>
          </div>
        </div>
        <div class="milestone-row">
          <span class="milestone-icon">▥</span>
          <b>记账里程碑</b>
          <span>记账笔数 <strong>{{ transactionCount }}</strong></span>
        </div>
      </Card>

      <Card class="ranking-card">
        <template #header>
          <div class="ranking-card-head">
            <h2>支出分布</h2>
            <div class="level-switch" aria-label="支出分类层级">
              <button type="button" :class="{ active: expenseCategoryLevel === 'primary' }" @click="emit('update:expenseCategoryLevel', 'primary')">一级</button>
              <button type="button" :class="{ active: expenseCategoryLevel === 'secondary' }" @click="emit('update:expenseCategoryLevel', 'secondary')">二级</button>
            </div>
          </div>
        </template>
        <CategoryRanking :rows="basicExpenseCategoryRows" kind="EXPENSE" :level="expenseCategoryLevel" />
      </Card>

      <ReportCard title="资产类账户统计" :subtitle="`资产 ¥${money(totalAssets)}`">
        <LedgerReportChart :option="assetAccountOption" aria-label="资产类账户统计图" height="300px" @chart-click="emit('select-entity', 'account', $event.data)" />
      </ReportCard>
    </div>

    <div class="basic-report-column">
      <Card class="ranking-card income-ranking-card">
        <template #header>
          <div class="ranking-card-head">
            <h2>收入来源</h2>
            <div class="level-switch" aria-label="收入分类层级">
              <button type="button" :class="{ active: incomeCategoryLevel === 'primary' }" @click="emit('update:incomeCategoryLevel', 'primary')">一级</button>
              <button type="button" :class="{ active: incomeCategoryLevel === 'secondary' }" @click="emit('update:incomeCategoryLevel', 'secondary')">二级</button>
            </div>
          </div>
        </template>
        <CategoryRanking :rows="basicIncomeCategoryRows" kind="INCOME" :level="incomeCategoryLevel" />
      </Card>

      <ReportCard :title="trendGranularity === 'month' ? '月度收支趋势' : '每日收支趋势'" subtitle="收入与支出">
        <LedgerReportChart :option="basicCashflowTrendOption" aria-label="收支趋势图" height="430px" />
      </ReportCard>

      <ReportCard title="负债类账户统计" :subtitle="`负债 ¥${money(totalLiabilities)}`">
        <LedgerReportChart :option="liabilityAccountOption" aria-label="负债类账户统计图" height="300px" @chart-click="emit('select-entity', 'account', $event.data)" />
      </ReportCard>
    </div>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import { CategoryRanking, ReportCard } from './ReportRankings.js'
import { money } from './ledgerReportMetrics.js'

defineProps({
  summary: { type: Object, required: true },
  transactionCount: { type: Number, default: 0 },
  expenseCategoryLevel: { type: String, required: true },
  incomeCategoryLevel: { type: String, required: true },
  basicExpenseCategoryRows: { type: Array, required: true },
  basicIncomeCategoryRows: { type: Array, required: true },
  totalAssets: { type: Number, default: 0 },
  totalLiabilities: { type: Number, default: 0 },
  assetAccountOption: { type: Object, required: true },
  liabilityAccountOption: { type: Object, required: true },
  basicCashflowTrendOption: { type: Object, required: true },
  trendGranularity: { type: String, required: true }
})

const emit = defineEmits(['update:expenseCategoryLevel', 'update:incomeCategoryLevel', 'select-entity'])
</script>
