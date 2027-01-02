<template>
  <div class="member-dashboard-grid">
    <div class="statistics-column">
      <Card class="statistics-count-card member-count-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>成员记账数据</h2>
            <span>记账笔数 <strong>{{ transactionCount }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="memberCountOption" aria-label="成员记账笔数图" height="320px" @chart-click="emit('select-entity', 'member', $event.data)" />
      </Card>

      <Card class="statistics-distribution-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>成员支出统计</h2>
            <span>总支出 <strong class="expense">¥{{ money(summary.expense) }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="memberExpenseDonutOption" aria-label="成员支出统计图" height="330px" @chart-click="emit('select-entity', 'member', $event.data)" />
        <ResourceRanking :rows="memberExpenseRows" type="member" clickable @select="emit('select-entity', 'member', $event)" />
      </Card>
    </div>

    <div class="statistics-column">
      <Card class="cashflow-compare-card">
        <template #header><h2>成员收支对比</h2></template>
        <CashflowCompare :rows="memberRows" type="member" @select="emit('select-entity', 'member', $event)" />
      </Card>

      <Card class="statistics-distribution-card member-income-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>成员收入统计</h2>
            <span>总收入 <strong class="income">¥{{ money(summary.income) }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="memberIncomeDonutOption" aria-label="成员收入统计图" height="330px" @chart-click="emit('select-entity', 'member', $event.data)" />
        <ResourceRanking :rows="memberIncomeRows" type="member" clickable @select="emit('select-entity', 'member', $event)" />
      </Card>
    </div>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import { CashflowCompare, ResourceRanking } from './ReportRankings.js'
import { money } from './ledgerReportMetrics.js'

defineProps({
  summary: { type: Object, required: true },
  transactionCount: { type: Number, default: 0 },
  memberRows: { type: Array, required: true },
  memberExpenseRows: { type: Array, required: true },
  memberIncomeRows: { type: Array, required: true },
  memberCountOption: { type: Object, required: true },
  memberExpenseDonutOption: { type: Object, required: true },
  memberIncomeDonutOption: { type: Object, required: true }
})

const emit = defineEmits(['select-entity'])
</script>
