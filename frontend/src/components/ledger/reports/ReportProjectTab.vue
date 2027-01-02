<template>
  <div v-if="mode === 'category'" class="project-category-dashboard-grid">
    <div class="statistics-column">
      <Card class="project-balance-card">
        <div class="project-balance-inner">
          <div class="project-balance-title">
            <LedgerResourceIcon icon="folder" type="project" color="#6d55c4" />
            <b>按项目分类看结余</b>
          </div>
          <span class="project-balance-amount">结余 <strong :class="projectSummary.net >= 0 ? 'income' : 'expense'">¥{{ money(projectSummary.net) }}</strong></span>
        </div>
      </Card>

      <Card class="statistics-distribution-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>收入统计</h2>
            <span>总收入 <strong class="income">¥{{ money(projectSummary.income) }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="projectIncomeDonutOption" aria-label="项目分类收入统计图" height="330px" @chart-click="emit('select-entity', 'project', $event.data)" />
        <ResourceRanking :rows="projectIncomeRows" type="project" clickable @select="emit('select-entity', 'project', $event)" />
      </Card>
    </div>

    <div class="statistics-column">
      <Card class="cashflow-compare-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>收支对比</h2>
            <span>总收入 <strong class="income">¥{{ money(projectSummary.income) }}</strong>　总支出 <strong class="expense">¥{{ money(projectSummary.expense) }}</strong></span>
          </div>
        </template>
        <CashflowCompare :rows="projectRows" type="project" @select="emit('select-entity', 'project', $event)" />
      </Card>

      <Card class="statistics-distribution-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>支出统计</h2>
            <span>总支出 <strong class="expense">¥{{ money(projectSummary.expense) }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="projectExpenseDonutOption" aria-label="项目分类支出统计图" height="330px" @chart-click="emit('select-entity', 'project', $event.data)" />
        <ResourceRanking :rows="projectExpenseRows" type="project" clickable @select="emit('select-entity', 'project', $event)" />
      </Card>
    </div>
  </div>

  <div v-else class="project-dashboard-grid">
    <div class="statistics-column">
      <Card class="project-balance-card">
        <div class="project-balance-inner">
          <div class="project-balance-title">
            <LedgerResourceIcon icon="folder" type="project" color="#6d55c4" />
            <b>总毛利</b>
          </div>
          <span class="project-balance-amount">结余 <strong :class="projectSummary.net >= 0 ? 'income' : 'expense'">¥{{ money(projectSummary.net) }}</strong></span>
        </div>
      </Card>

      <Card class="project-ranking-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>项目收入统计</h2>
            <span>总收入 <strong class="income">¥{{ money(projectSummary.income) }}</strong>　收入笔数 <b>{{ projectSummary.incomeCount }}</b></span>
          </div>
        </template>
        <ResourceRanking :rows="projectIncomeRows" type="project" clickable @select="emit('select-entity', 'project', $event)" />
      </Card>
    </div>

    <div class="statistics-column">
      <Card class="statistics-distribution-card project-margin-card">
        <template #header><h2>项目结余（毛利）统计</h2></template>
        <LedgerReportChart :option="projectMarginDonutOption" aria-label="项目结余毛利统计图" height="330px" @chart-click="emit('select-entity', 'project', $event.data)" />
        <ResourceRanking :rows="projectMarginRows" type="project" value-label="结余" clickable @select="emit('select-entity', 'project', $event)" />
      </Card>

      <Card class="project-ranking-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>项目支出统计</h2>
            <span>总支出 <strong class="expense">¥{{ money(projectSummary.expense) }}</strong>　记账笔数 <b>{{ projectSummary.expenseCount }}</b></span>
          </div>
        </template>
        <ResourceRanking :rows="projectExpenseRows" type="project" clickable @select="emit('select-entity', 'project', $event)" />
      </Card>
    </div>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import LedgerResourceIcon from '../LedgerResourceIcon.vue'
import { CashflowCompare, ResourceRanking } from './ReportRankings.js'
import { money } from './ledgerReportMetrics.js'

defineProps({
  mode: { type: String, required: true },
  projectSummary: { type: Object, required: true },
  projectRows: { type: Array, required: true },
  projectIncomeRows: { type: Array, required: true },
  projectExpenseRows: { type: Array, required: true },
  projectMarginRows: { type: Array, required: true },
  projectIncomeDonutOption: { type: Object, required: true },
  projectExpenseDonutOption: { type: Object, required: true },
  projectMarginDonutOption: { type: Object, required: true }
})

const emit = defineEmits(['select-entity'])
</script>
