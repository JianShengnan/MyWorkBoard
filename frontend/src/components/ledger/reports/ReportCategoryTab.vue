<template>
  <div class="category-statistics-grid">
    <Card class="category-statistics-card">
      <template #header>
        <div class="category-statistics-head">
          <h2>支出分类统计</h2>
          <div class="category-statistics-total">
            <span>总支出 <strong class="expense">¥{{ money(summary.expense) }}</strong></span>
            <span>记账笔数 <b>{{ summary.expenseCount }}</b></span>
          </div>
        </div>
        <div class="category-level-row">
          <span>分类层级</span>
          <div class="level-switch" aria-label="支出分类层级">
            <button type="button" :class="{ active: expenseCategoryLevel === 'primary' }" @click="emit('update:expenseCategoryLevel', 'primary')">一级分类</button>
            <button type="button" :class="{ active: expenseCategoryLevel === 'secondary' }" @click="emit('update:expenseCategoryLevel', 'secondary')">二级分类</button>
          </div>
        </div>
      </template>
      <LedgerReportChart
        :option="categoryExpenseDonutOption"
        aria-label="支出分类占比图，点击分类查看流水明细"
        height="350px"
        @chart-click="emit('select-category', 'EXPENSE', expenseCategoryLevel, $event.data)"
      />
      <CategoryRanking
        :rows="basicExpenseCategoryRows"
        kind="EXPENSE"
        :level="expenseCategoryLevel"
        clickable
        @select="emit('select-category', 'EXPENSE', expenseCategoryLevel, $event)"
      />
    </Card>

    <Card class="category-statistics-card">
      <template #header>
        <div class="category-statistics-head">
          <h2>收入分类统计</h2>
          <div class="category-statistics-total">
            <span>总收入 <strong class="income">¥{{ money(summary.income) }}</strong></span>
            <span>收入笔数 <b>{{ summary.incomeCount }}</b></span>
          </div>
        </div>
        <div class="category-level-row">
          <span>分类层级</span>
          <div class="level-switch" aria-label="收入分类层级">
            <button type="button" :class="{ active: incomeCategoryLevel === 'primary' }" @click="emit('update:incomeCategoryLevel', 'primary')">一级分类</button>
            <button type="button" :class="{ active: incomeCategoryLevel === 'secondary' }" @click="emit('update:incomeCategoryLevel', 'secondary')">二级分类</button>
          </div>
        </div>
      </template>
      <LedgerReportChart
        :option="categoryIncomeDonutOption"
        aria-label="收入分类占比图，点击分类查看流水明细"
        height="350px"
        @chart-click="emit('select-category', 'INCOME', incomeCategoryLevel, $event.data)"
      />
      <CategoryRanking
        :rows="basicIncomeCategoryRows"
        kind="INCOME"
        :level="incomeCategoryLevel"
        clickable
        @select="emit('select-category', 'INCOME', incomeCategoryLevel, $event)"
      />
    </Card>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import { CategoryRanking } from './ReportRankings.js'
import { money } from './ledgerReportMetrics.js'

defineProps({
  summary: { type: Object, required: true },
  expenseCategoryLevel: { type: String, required: true },
  incomeCategoryLevel: { type: String, required: true },
  basicExpenseCategoryRows: { type: Array, required: true },
  basicIncomeCategoryRows: { type: Array, required: true },
  categoryExpenseDonutOption: { type: Object, required: true },
  categoryIncomeDonutOption: { type: Object, required: true }
})

const emit = defineEmits(['update:expenseCategoryLevel', 'update:incomeCategoryLevel', 'select-category'])
</script>
