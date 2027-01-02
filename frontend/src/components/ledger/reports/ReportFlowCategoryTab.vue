<template>
  <div v-if="mode === 'income'" class="management-dashboard-grid">
    <div class="statistics-column">
      <Card class="statistics-distribution-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>收入统计及分布</h2>
            <div class="statistics-card-tools">
              <div class="level-switch" aria-label="收入分类层级">
                <button type="button" :class="{ active: categoryLevel === 'primary' }" @click="emit('update:categoryLevel', 'primary')">一级</button>
                <button type="button" :class="{ active: categoryLevel === 'secondary' }" @click="emit('update:categoryLevel', 'secondary')">二级</button>
              </div>
              <span>总收入 <strong class="income">¥{{ money(summary.income) }}</strong></span>
            </div>
          </div>
        </template>
        <LedgerReportChart :option="categoryDonutOption" aria-label="收入分类分布图" height="330px" @chart-click="emit('select-category', 'INCOME', categoryLevel, $event.data)" />
        <CategoryRanking :rows="categoryRows" kind="INCOME" :level="categoryLevel" clickable :limit="8" @select="emit('select-category', 'INCOME', categoryLevel, $event)" />
      </Card>

      <Card class="statistics-count-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>销售单量（客户明细）</h2>
            <span>收入笔数 <strong>{{ summary.incomeCount }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="merchantCountOption" aria-label="销售单量客户明细图" height="280px" @chart-click="emit('select-entity', 'merchant', $event.data)" />
      </Card>
    </div>

    <div class="statistics-column">
      <Card class="statistics-distribution-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>销售收入（客户明细）</h2>
            <span>总收入 <strong class="income">¥{{ money(summary.income) }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="merchantDonutOption" aria-label="销售收入客户分布图" height="330px" @chart-click="emit('select-entity', 'merchant', $event.data)" />
        <MerchantRanking :rows="merchantRows" kind="income" clickable @select="emit('select-entity', 'merchant', $event)" />
      </Card>

      <Card class="statistics-debt-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>当期应收款项统计</h2>
            <span>余额 <strong>¥{{ money(debtSummary.balance) }}</strong></span>
          </div>
        </template>
        <div class="statistics-debt-row">
          <LedgerResourceIcon icon="cash" type="account" color="#55bfc0" />
          <b>应收款项</b>
          <span><small>余额</small><strong>¥{{ money(debtSummary.balance) }}</strong><small>流入 ¥{{ money(debtSummary.inflow) }}</small></span>
        </div>
      </Card>
    </div>
  </div>

  <div v-else class="management-dashboard-grid">
    <div class="statistics-column">
      <Card class="statistics-distribution-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>成本统计及分布</h2>
            <div class="statistics-card-tools">
              <div class="level-switch" aria-label="支出分类层级">
                <button type="button" :class="{ active: categoryLevel === 'primary' }" @click="emit('update:categoryLevel', 'primary')">一级</button>
                <button type="button" :class="{ active: categoryLevel === 'secondary' }" @click="emit('update:categoryLevel', 'secondary')">二级</button>
              </div>
              <span>总支出 <strong class="expense">¥{{ money(summary.expense) }}</strong></span>
            </div>
          </div>
        </template>
        <LedgerReportChart :option="categoryDonutOption" aria-label="成本分类分布图" height="330px" @chart-click="emit('select-category', 'EXPENSE', categoryLevel, $event.data)" />
        <CategoryRanking :rows="categoryRows" kind="EXPENSE" :level="categoryLevel" clickable :limit="8" @select="emit('select-category', 'EXPENSE', categoryLevel, $event)" />
      </Card>

      <Card class="statistics-count-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>支出单量（商家明细）</h2>
            <span>支出笔数 <strong>{{ summary.expenseCount }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="merchantCountOption" aria-label="支出单量商家明细图" height="280px" @chart-click="emit('select-entity', 'merchant', $event.data)" />
      </Card>

      <Card class="statistics-debt-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>当期应付款项统计</h2>
            <span>余额 <strong>¥{{ money(debtSummary.balance) }}</strong></span>
          </div>
        </template>
        <div class="statistics-debt-row">
          <LedgerResourceIcon icon="bank-card" type="account" color="#55bfc0" />
          <b>应付款项</b>
          <span><small>余额</small><strong>¥{{ money(debtSummary.balance) }}</strong><small>流入 ¥{{ money(debtSummary.inflow) }}</small></span>
        </div>
      </Card>
    </div>

    <div class="statistics-column">
      <Card class="statistics-distribution-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>成本统计（商家明细）</h2>
            <span>总支出 <strong class="expense">¥{{ money(summary.expense) }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="merchantDonutOption" aria-label="成本商家分布图" height="330px" @chart-click="emit('select-entity', 'merchant', $event.data)" />
        <MerchantRanking :rows="merchantRows" kind="expense" clickable @select="emit('select-entity', 'merchant', $event)" />
      </Card>

      <Card class="statistics-count-card refund-count-card">
        <template #header>
          <div class="statistics-card-head">
            <h2>退款单量（商家明细）</h2>
            <span>记账笔数 <strong>{{ refundCount }}</strong></span>
          </div>
        </template>
        <LedgerReportChart :option="refundMerchantCountOption" aria-label="退款单量商家明细图" height="250px" @chart-click="emit('select-entity', 'merchant', $event.data)" />
      </Card>
    </div>
  </div>
</template>

<script setup>
import Card from '../../ui/Card.vue'
import LedgerReportChart from '../LedgerReportChart.vue'
import LedgerResourceIcon from '../LedgerResourceIcon.vue'
import { CategoryRanking, MerchantRanking } from './ReportRankings.js'
import { money } from './ledgerReportMetrics.js'

defineProps({
  mode: { type: String, required: true },
  summary: { type: Object, required: true },
  categoryLevel: { type: String, required: true },
  categoryRows: { type: Array, required: true },
  categoryDonutOption: { type: Object, required: true },
  merchantRows: { type: Array, required: true },
  merchantDonutOption: { type: Object, required: true },
  merchantCountOption: { type: Object, required: true },
  debtSummary: { type: Object, required: true },
  refundCount: { type: Number, default: 0 },
  refundMerchantCountOption: { type: Object, default: () => ({}) }
})

const emit = defineEmits(['update:categoryLevel', 'select-category', 'select-entity'])
</script>
