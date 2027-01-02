<template>
  <div class="month-dashboard-grid">
    <div class="month-column">
      <Card class="month-summary-card">
        <div class="month-summary-banner">
          <div class="month-summary-head">
            <h2>月度小结</h2>
            <LedgerActionIcon
              action="ai"
              :label="aiLoading ? '分析中' : 'DeepSeek 分析'"
              :disabled="aiLoading || !online || rangeScope !== 'month'"
              @click="emit('analyze')"
            />
          </div>
          <small>结余</small>
          <strong :class="summary.net >= 0 ? 'income' : 'expense'">¥{{ money(summary.net) }}</strong>
          <div class="month-summary-values">
            <span>总支出 <b class="expense">¥{{ money(summary.expense) }}</b></span>
            <i></i>
            <span>总收入 <b class="income">¥{{ money(summary.income) }}</b></span>
          </div>
        </div>
        <div class="month-narrative">
          <h3>{{ aiAnalysis?.headline || `${bookName || '当前账本'}的${displayPeriodLabel}` }}</h3>
          <p>{{ aiAnalysis?.summary || monthNarrative }}</p>
          <div v-if="aiAnalysis?.suggestions?.length" class="ai-advice-list">
            <span v-for="item in aiAnalysis.suggestions" :key="item">{{ item }}</span>
          </div>
          <p v-if="aiError" class="month-ai-error">{{ aiError }}</p>
          <small v-else-if="rangeScope !== 'month'">切换到按月查看后可使用 DeepSeek 月度分析</small>
          <small v-else-if="!online">离线状态下暂不可调用 DeepSeek，不影响本地报表</small>
        </div>
      </Card>

      <Card class="month-top-card">
        <template #header><h2>最大的3笔支出</h2></template>
        <p>本期最大一笔支出 <b class="expense">¥{{ money(topExpenses[0]?.amount) }}</b>，可从账户、分类或商家继续查看流水。</p>
        <TransactionSpotlight :rows="topExpenses" kind="expense" :active-categories="activeCategories" @select-entity="emit('select-entity', $event.type, $event.item)" />
      </Card>

      <Card class="month-top-card">
        <template #header><h2>最高的3笔收入</h2></template>
        <p>本期最高一笔收入 <b class="income">¥{{ money(topIncomes[0]?.amount) }}</b>，点击实体可查看对应明细。</p>
        <TransactionSpotlight :rows="topIncomes" kind="income" :active-categories="activeCategories" @select-entity="emit('select-entity', $event.type, $event.item)" />
      </Card>

      <ReportCard :title="trendGranularity === 'month' ? '月度收支趋势图' : '每日收支趋势图'" :subtitle="rangeLabel">
        <LedgerReportChart :option="periodTrendOption" aria-label="月报收支趋势图" height="360px" />
      </ReportCard>
    </div>

    <div class="month-column">
      <Card class="month-compare-card">
        <div class="month-compare-row">
          <span><i class="expense-dot">↓</i><b>{{ rangeScope === 'year' ? '本年支出' : rangeScope === 'custom' ? '所选范围支出' : '本月支出' }}</b></span>
          <span>总支出 <strong class="expense">¥{{ money(summary.expense) }}</strong><small>{{ comparisonText(summary.expense, previousSummary.expense, rangeScope) }}</small></span>
        </div>
        <div class="month-compare-row">
          <span><i class="income-dot">↑</i><b>{{ rangeScope === 'year' ? '本年收入' : rangeScope === 'custom' ? '所选范围收入' : '本月收入' }}</b></span>
          <span>总收入 <strong class="income">¥{{ money(summary.income) }}</strong><small>{{ comparisonText(summary.income, previousSummary.income, rangeScope) }}</small></span>
        </div>
      </Card>

      <Card class="month-distribution-card">
        <template #header><h2>支出分布</h2></template>
        <LedgerReportChart :option="monthExpenseDonutOption" aria-label="月报支出分布图" height="360px" @chart-click="emit('select-category', 'EXPENSE', 'primary', $event.data)" />
        <CategoryRanking :rows="monthExpenseRows" kind="EXPENSE" level="primary" clickable :limit="5" @select="emit('select-category', 'EXPENSE', 'primary', $event)" />
      </Card>

      <Card class="month-distribution-card">
        <template #header><h2>收入来源</h2></template>
        <LedgerReportChart :option="monthIncomeDonutOption" aria-label="月报收入来源图" height="340px" @chart-click="emit('select-category', 'INCOME', 'primary', $event.data)" />
        <CategoryRanking :rows="monthIncomeRows" kind="INCOME" level="primary" clickable :limit="5" @select="emit('select-category', 'INCOME', 'primary', $event)" />
      </Card>
    </div>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerActionIcon from '../LedgerActionIcon.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import { CategoryRanking, ReportCard, TransactionSpotlight } from './ReportRankings.js'
import { comparisonText, money } from './ledgerReportMetrics.js'

defineProps({
  summary: { type: Object, required: true },
  previousSummary: { type: Object, required: true },
  bookName: { type: String, default: '' },
  displayPeriodLabel: { type: String, default: '' },
  rangeScope: { type: String, required: true },
  rangeLabel: { type: String, default: '' },
  trendGranularity: { type: String, required: true },
  online: { type: Boolean, default: true },
  aiAnalysis: { type: Object, default: null },
  aiLoading: { type: Boolean, default: false },
  aiError: { type: String, default: '' },
  monthNarrative: { type: String, default: '' },
  topExpenses: { type: Array, required: true },
  topIncomes: { type: Array, required: true },
  activeCategories: { type: Array, required: true },
  monthExpenseRows: { type: Array, required: true },
  monthIncomeRows: { type: Array, required: true },
  monthExpenseDonutOption: { type: Object, required: true },
  monthIncomeDonutOption: { type: Object, required: true },
  periodTrendOption: { type: Object, required: true }
})

const emit = defineEmits(['analyze', 'select-entity', 'select-category'])
</script>
