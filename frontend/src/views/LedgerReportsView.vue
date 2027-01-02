<template>
  <section ref="reportExportRef" class="ledger-reports">
    <ReportToolbar
      v-model:selected-report="selectedReport"
      :report-options="REPORT_OPTIONS"
      :visible-report-keys="visibleReportKeys"
      :visible-report-options="visibleReportOptions"
      :active-report="activeReport"
      :book-name="ledger.currentBook?.name || ''"
      :transaction-count="reportRows.length"
      :report-exporting="reportExporting"
      :range-scope="rangeScope"
      :period="period"
      :custom-from="customFrom"
      :custom-to="customTo"
      :display-period-label="displayPeriodLabel"
      :now-year="nowYear"
      @toggle-tab="toggleReportTab"
      @reorder-tabs="visibleReportKeys = $event"
      @export-image="exportReportImage"
      @export-pdf="exportReportPdf"
      @shift-period="shiftPeriod"
      @select-year="selectYear"
      @select-month="selectMonth"
      @apply-custom-range="applyCustomRange"
    />

    <LoadingOverlay :open="reportsLoading || aiLoading || reportExporting" :label="aiLoading ? '正在等待大模型分析月报…' : reportExporting ? '正在生成报表文件…' : '正在加载报表…'" />

    <Transition name="report-panel" mode="out-in">
      <ReportBasicTab
        v-if="selectedReport === 'basic'"
        v-model:expense-category-level="expenseCategoryLevel"
        v-model:income-category-level="incomeCategoryLevel"
        :summary="summary"
        :transaction-count="reportRows.length"
        :basic-expense-category-rows="basicExpenseCategoryRows"
        :basic-income-category-rows="basicIncomeCategoryRows"
        :total-assets="totalAssets"
        :total-liabilities="totalLiabilities"
        :asset-account-option="assetAccountOption"
        :liability-account-option="liabilityAccountOption"
        :basic-cashflow-trend-option="basicCashflowTrendOption"
        :trend-granularity="trendGranularity"
        @select-entity="openEntityTransactions"
      />
      <ReportCategoryTab
        v-else-if="selectedReport === 'category'"
        v-model:expense-category-level="expenseCategoryLevel"
        v-model:income-category-level="incomeCategoryLevel"
        :summary="summary"
        :basic-expense-category-rows="basicExpenseCategoryRows"
        :basic-income-category-rows="basicIncomeCategoryRows"
        :category-expense-donut-option="categoryExpenseDonutOption"
        :category-income-donut-option="categoryIncomeDonutOption"
        @select-category="openCategoryTransactions"
      />
      <ReportAccountTab
        v-else-if="selectedReport === 'account'"
        :period-net-assets="periodNetAssets"
        :period-total-assets="periodTotalAssets"
        :period-total-liabilities="periodTotalLiabilities"
        :period-balance-scope-label="periodBalanceScopeLabel"
        :period-asset-accounts="periodAssetAccounts"
        :period-liability-accounts="periodLiabilityAccounts"
        :net-asset-trend-option="netAssetTrendOption"
        @select-entity="openEntityTransactions"
      />
      <ReportMerchantTab
        v-else-if="selectedReport === 'merchant'"
        :summary="summary"
        :merchant-headline="merchantHeadline"
        :merchant-expense-rows="merchantExpenseRows"
        :merchant-income-rows="merchantIncomeRows"
        :merchant-expense-donut-option="merchantExpenseDonutOption"
        :merchant-income-donut-option="merchantIncomeDonutOption"
        @select-entity="openEntityTransactions"
      />
      <ReportMonthTab
        v-else-if="selectedReport === 'month'"
        :summary="summary"
        :previous-summary="previousSummary"
        :book-name="ledger.currentBook?.name || ''"
        :display-period-label="displayPeriodLabel"
        :range-scope="rangeScope"
        :range-label="rangeLabel"
        :trend-granularity="trendGranularity"
        :online="ledger.online"
        :ai-analysis="aiAnalysis"
        :ai-loading="aiLoading"
        :ai-error="aiError"
        :month-narrative="monthNarrative"
        :top-expenses="topExpenses"
        :top-incomes="topIncomes"
        :active-categories="activeCategories"
        :month-expense-rows="monthExpenseRows"
        :month-income-rows="monthIncomeRows"
        :month-expense-donut-option="monthExpenseDonutOption"
        :month-income-donut-option="monthIncomeDonutOption"
        :period-trend-option="periodTrendOption"
        @analyze="analyzeMonth"
        @select-entity="openEntityTransactions"
        @select-category="openCategoryTransactions"
      />
      <ReportFlowCategoryTab
        v-else-if="selectedReport === 'income-category'"
        key="income-category"
        mode="income"
        v-model:category-level="incomeCategoryLevel"
        :summary="summary"
        :category-rows="incomeManagementCategoryRows"
        :category-donut-option="incomeManagementCategoryOption"
        :merchant-rows="merchantIncomeRows"
        :merchant-donut-option="merchantIncomeDonutOption"
        :merchant-count-option="incomeMerchantCountOption"
        :debt-summary="receivableSummary"
        @select-category="openCategoryTransactions"
        @select-entity="openEntityTransactions"
      />
      <ReportFlowCategoryTab
        v-else-if="selectedReport === 'expense-category'"
        key="expense-category"
        mode="expense"
        v-model:category-level="expenseCategoryLevel"
        :summary="summary"
        :category-rows="costManagementCategoryRows"
        :category-donut-option="costManagementCategoryOption"
        :merchant-rows="merchantExpenseRows"
        :merchant-donut-option="merchantExpenseDonutOption"
        :merchant-count-option="expenseMerchantCountOption"
        :debt-summary="payableSummary"
        :refund-count="refundRows.length"
        :refund-merchant-count-option="refundMerchantCountOption"
        @select-category="openCategoryTransactions"
        @select-entity="openEntityTransactions"
      />
      <ReportAccountDetailTab
        v-else-if="selectedReport === 'account-detail'"
        :period-total-assets="periodTotalAssets"
        :period-total-liabilities="periodTotalLiabilities"
        :period-net-assets="periodNetAssets"
        :account-book-flow="accountBookFlow"
        :period-asset-accounts="periodAssetAccounts"
        :period-liability-accounts="periodLiabilityAccounts"
        :asset-detail-donut-option="assetDetailDonutOption"
        :liability-detail-donut-option="liabilityDetailDonutOption"
        :account-inflow-option="accountInflowOption"
        :account-outflow-option="accountOutflowOption"
        :account-netflow-option="accountNetflowOption"
        :receivable-summary="receivableSummary"
        :payable-summary="payableSummary"
        @select-entity="openEntityTransactions"
      />
      <ReportMemberTab
        v-else-if="selectedReport === 'member'"
        :summary="summary"
        :transaction-count="reportRows.length"
        :member-rows="memberRows"
        :member-expense-rows="memberExpenseRows"
        :member-income-rows="memberIncomeRows"
        :member-count-option="memberCountOption"
        :member-expense-donut-option="memberExpenseDonutOption"
        :member-income-donut-option="memberIncomeDonutOption"
        @select-entity="openEntityTransactions"
      />
      <ReportProjectTab
        v-else-if="selectedReport === 'project-category'"
        key="project-category"
        mode="category"
        :project-summary="projectSummary"
        :project-rows="projectRows"
        :project-income-rows="projectIncomeRows"
        :project-expense-rows="projectExpenseRows"
        :project-margin-rows="projectMarginRows"
        :project-income-donut-option="projectIncomeDonutOption"
        :project-expense-donut-option="projectExpenseDonutOption"
        :project-margin-donut-option="projectMarginDonutOption"
        @select-entity="openEntityTransactions"
      />
      <ReportProjectTab
        v-else-if="selectedReport === 'project'"
        key="project"
        mode="margin"
        :project-summary="projectSummary"
        :project-rows="projectRows"
        :project-income-rows="projectIncomeRows"
        :project-expense-rows="projectExpenseRows"
        :project-margin-rows="projectMarginRows"
        :project-income-donut-option="projectIncomeDonutOption"
        :project-expense-donut-option="projectExpenseDonutOption"
        :project-margin-donut-option="projectMarginDonutOption"
        @select-entity="openEntityTransactions"
      />
    </Transition>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import '../styles/ledger-reports.css'
import { message } from '../services/message.js'
import LoadingOverlay from '../components/ledger/LoadingOverlay.vue'
import ReportToolbar from '../components/ledger/reports/ReportToolbar.vue'
import ReportBasicTab from '../components/ledger/reports/ReportBasicTab.vue'
import ReportCategoryTab from '../components/ledger/reports/ReportCategoryTab.vue'
import ReportAccountTab from '../components/ledger/reports/ReportAccountTab.vue'
import ReportAccountDetailTab from '../components/ledger/reports/ReportAccountDetailTab.vue'
import ReportMerchantTab from '../components/ledger/reports/ReportMerchantTab.vue'
import ReportMonthTab from '../components/ledger/reports/ReportMonthTab.vue'
import ReportFlowCategoryTab from '../components/ledger/reports/ReportFlowCategoryTab.vue'
import ReportMemberTab from '../components/ledger/reports/ReportMemberTab.vue'
import ReportProjectTab from '../components/ledger/reports/ReportProjectTab.vue'
import { accountBalancesAt, liabilityEntries, monthlyNetAssetTrend, totalLedgerAssets, totalLedgerLiabilities } from '../components/ledger/ledgerAccounting'
import { apiLedgerMonthlyAnalysis, apiListLedgerBudgets } from '../../packages/api-client/src/index.js'
import { useLedgerStore } from '../stores/ledger'
import {
  DEFAULT_REPORT_TABS,
  REPORT_KEYS,
  REPORT_OPTIONS,
  accountBalanceRows,
  accountFlowRowsOf,
  accountRankingRows,
  aiTransactionPayload,
  buildCategoryTransactionQuery,
  buildEntityTransactionQuery,
  buildMonthNarrative,
  categoryRankingRows,
  completeTimeSeries,
  computePreviousRangeDates,
  computeRangeDates,
  computeTrendGranularity,
  currentMonthIso,
  daysBetween,
  formatChineseDate,
  isExpense,
  isIncome,
  isReportLiabilityAccount,
  merchantHeadlineOf,
  merchantRankingRows,
  normalizePeriod,
  payableSummaryOf,
  queryDate,
  receivableSummaryOf,
  refundRowsOf,
  resourceRankingRows,
  shiftDate,
  summarize,
  timeSeries,
  todayIso
} from '../components/ledger/reports/ledgerReportMetrics.js'
import {
  accountDonutOption,
  accountFlowBarOption,
  categoryDonutOption,
  horizontalBarOption,
  merchantCountBarOption,
  merchantDonutOption,
  netWorthTrendOption,
  resourceCountBarOption,
  resourceDonutOption,
  trendOption
} from '../components/ledger/reports/ledgerReportCharts.js'
import { exportReportAsImage, exportReportAsPdf } from '../components/ledger/reports/ledgerReportExport.js'

const ledger = useLedgerStore()
const route = useRoute()
const router = useRouter()
const nowYear = new Date().getFullYear()
const currentMonth = currentMonthIso()

const selectedReport = ref(REPORT_KEYS.has(String(route.query.report)) ? String(route.query.report) : 'basic')
const rangeScope = ref(['year', 'month', 'custom'].includes(String(route.query.scope)) ? String(route.query.scope) : 'month')
const period = ref(normalizePeriod(route.query.period, rangeScope.value, currentMonth))
const visibleReportKeys = ref(loadReportTabs())
if (!visibleReportKeys.value.includes(selectedReport.value)) visibleReportKeys.value.push(selectedReport.value)
const visibleReportOptions = computed(() => visibleReportKeys.value
  .map(key => REPORT_OPTIONS.find(item => item.value === key))
  .filter(Boolean))
const customFrom = ref(queryDate(route.query.from) || `${currentMonth}-01`)
const customTo = ref(queryDate(route.query.to) || todayIso())
const expenseCategoryLevel = ref('primary')
const incomeCategoryLevel = ref('primary')
const remoteBudgets = ref([])
const aiAnalysis = ref(null)
const aiLoading = ref(false)
const aiError = ref('')
const reportsLoading = ref(true)
const reportExportRef = ref(null)
const reportExporting = ref(false)
let reportsLoadingSafetyTimer
let budgetRequestId = 0

function loadReportTabs() {
  try {
    const saved = JSON.parse(localStorage.getItem('ledger-report-tabs-v1') || '[]')
    if (!Array.isArray(saved)) return [...DEFAULT_REPORT_TABS]
    const valid = [...new Set(saved.map(String).filter(key => REPORT_KEYS.has(key)))]
    return valid.length ? valid : [...DEFAULT_REPORT_TABS]
  } catch {
    return [...DEFAULT_REPORT_TABS]
  }
}

function persistReportTabs() {
  try {
    localStorage.setItem('ledger-report-tabs-v1', JSON.stringify(visibleReportKeys.value))
  } catch {
    // Storage can be unavailable in privacy mode; the in-memory tabs still work.
  }
}

function toggleReportTab(key) {
  if (visibleReportKeys.value.includes(key)) {
    if (visibleReportKeys.value.length <= 1) return
    const index = visibleReportKeys.value.indexOf(key)
    if (index < 0) return
    visibleReportKeys.value.splice(index, 1)
    if (selectedReport.value === key) {
      selectedReport.value = visibleReportKeys.value[Math.min(index, visibleReportKeys.value.length - 1)]
    }
    return
  }
  visibleReportKeys.value.push(key)
  selectedReport.value = key
}

function shiftPeriod(step) {
  if (rangeScope.value === 'year') {
    period.value = String(Number(period.value) + step)
    return
  }
  if (rangeScope.value === 'custom') {
    const duration = daysBetween(rangeDates.value.from, rangeDates.value.to) + 1
    customFrom.value = shiftDate(rangeDates.value.from, duration * step)
    customTo.value = shiftDate(rangeDates.value.to, duration * step)
    syncRangeQuery()
    return
  }
  const [year, month] = period.value.split('-').map(Number)
  const target = new Date(year, month - 1 + step, 1)
  period.value = `${target.getFullYear()}-${String(target.getMonth() + 1).padStart(2, '0')}`
}

function selectYear(year) {
  rangeScope.value = 'year'
  period.value = String(year)
}

function selectMonth({ year, month }) {
  rangeScope.value = 'month'
  period.value = `${year}-${String(month).padStart(2, '0')}`
}

function applyCustomRange({ from, to }) {
  customFrom.value = from
  customTo.value = to
  rangeScope.value = 'custom'
  syncRangeQuery()
}

function syncRangeQuery() {
  router.replace({
    path: route.path,
    query: {
      ...route.query,
      report: selectedReport.value,
      scope: rangeScope.value,
      period: period.value,
      ...(rangeScope.value === 'custom' ? { from: customFrom.value, to: customTo.value } : { from: undefined, to: undefined })
    }
  })
}

function openCategoryTransactions(kind, level, item) {
  const query = buildCategoryTransactionQuery(kind, level, item, rangeDates.value)
  if (query) router.push({ path: '/ledger/transactions', query })
}

function openEntityTransactions(type, item) {
  const query = buildEntityTransactionQuery(type, item, { rangeDates: rangeDates.value, selectedReport: selectedReport.value })
  if (query) router.push({ path: '/ledger/transactions', query })
}

async function exportReportImage() {
  if (reportExporting.value) return
  reportExporting.value = true
  try {
    await exportReportAsImage(reportExportRef.value, `ledger-report-${selectedReport.value}-${period.value}.png`)
    message.success('报表图片已生成')
  } catch (error) {
    message.error(error.message || '报表图片导出失败')
  } finally {
    reportExporting.value = false
  }
}

async function exportReportPdf() {
  if (reportExporting.value) return
  reportExporting.value = true
  try {
    await exportReportAsPdf(reportExportRef.value)
    message.success('已打开 PDF 打印窗口，请选择“存储为 PDF”')
  } catch (error) {
    message.error(error.message || '报表 PDF 导出失败')
  } finally {
    reportExporting.value = false
  }
}

function startReportsLoading() {
  window.clearTimeout(reportsLoadingSafetyTimer)
  reportsLoading.value = true
  reportsLoadingSafetyTimer = window.setTimeout(() => { reportsLoading.value = false }, 5000)
}

function finishReportsLoading() {
  window.clearTimeout(reportsLoadingSafetyTimer)
  reportsLoading.value = false
}

const activeReport = computed(() => REPORT_OPTIONS.find(item => item.value === selectedReport.value) || REPORT_OPTIONS[0])
const rangeDates = computed(() => computeRangeDates(rangeScope.value, period.value, customFrom.value, customTo.value))
const displayPeriodLabel = computed(() => rangeScope.value === 'year'
  ? `${period.value}年`
  : rangeScope.value === 'custom'
    ? `${rangeDates.value.from.replaceAll('-', '/')} — ${rangeDates.value.to.replaceAll('-', '/')}`
    : `${period.value.slice(0, 4)}年${Number(period.value.slice(5))}月`)
const rangeLabel = computed(() => rangeScope.value === 'year'
  ? `${period.value} 年 1 月 1 日 — 12 月 31 日`
  : rangeScope.value === 'custom'
    ? `${formatChineseDate(rangeDates.value.from)} — ${formatChineseDate(rangeDates.value.to)}`
    : `${Number(period.value.slice(5))} 月 1 日 — ${Number(rangeDates.value.to.slice(-2))} 日`)
const periodBalanceScopeLabel = computed(() => rangeDates.value.to >= todayIso()
  ? '当前余额口径'
  : `截至 ${formatChineseDate(rangeDates.value.to)}`)
const trendGranularity = computed(() => computeTrendGranularity(rangeScope.value, rangeDates.value))

const activeAccounts = computed(() => ledger.accounts.filter(item => !item.deleted && !item.hidden))
const activeCategories = computed(() => ledger.categories.filter(item => !item.deleted && !item.hidden))
const activeMerchants = computed(() => ledger.merchants.filter(item => !item.deleted && !item.hidden))
const activeProjects = computed(() => ledger.projects.filter(item => !item.deleted && !item.hidden))
const assetAccounts = computed(() => activeAccounts.value.filter(item => !isReportLiabilityAccount(item)))
const liabilityAccounts = computed(() => activeAccounts.value.filter(item => isReportLiabilityAccount(item)))

const reportRows = computed(() => ledger.transactions.filter(item =>
  !item.deleted && String(item.occurredOn || '') >= rangeDates.value.from && String(item.occurredOn || '') <= rangeDates.value.to))
const summary = computed(() => summarize(reportRows.value))
const totalAssets = computed(() => totalLedgerAssets(activeAccounts.value, ledger.transactions))
const totalLiabilities = computed(() => totalLedgerLiabilities(activeAccounts.value, ledger.transactions))
const periodAccountBalances = computed(() => accountBalancesAt(activeAccounts.value, ledger.transactions, rangeDates.value.to))
const periodAssetAccounts = computed(() => accountRankingRows(periodAccountBalances.value.filter(item => !item.liability && Number(item.balance || 0) > 0)))
const periodLiabilityAccounts = computed(() => accountRankingRows(liabilityEntries(periodAccountBalances.value, ledger.transactions, rangeDates.value.to)))
const periodTotalAssets = computed(() => totalLedgerAssets(periodAccountBalances.value, ledger.transactions, rangeDates.value.to))
const periodTotalLiabilities = computed(() => periodLiabilityAccounts.value.reduce((total, item) => total + item.amount, 0))
const periodNetAssets = computed(() => periodTotalAssets.value - periodTotalLiabilities.value)
const netAssetTrendRows = computed(() => rangeScope.value !== 'year'
  ? [{ key: rangeDates.value.to.slice(0, 7), value: periodNetAssets.value }]
  : monthlyNetAssetTrend(activeAccounts.value, ledger.transactions, period.value))

const basicExpenseCategoryRows = computed(() => categoryRankingRows(reportRows.value, activeCategories.value, 'EXPENSE', expenseCategoryLevel.value))
const basicIncomeCategoryRows = computed(() => categoryRankingRows(reportRows.value, activeCategories.value, 'INCOME', incomeCategoryLevel.value))
const incomeManagementCategoryRows = basicIncomeCategoryRows
const costManagementCategoryRows = basicExpenseCategoryRows
const monthExpenseRows = computed(() => categoryRankingRows(reportRows.value, activeCategories.value, 'EXPENSE', 'primary'))
const monthIncomeRows = computed(() => categoryRankingRows(reportRows.value, activeCategories.value, 'INCOME', 'primary'))
const merchantExpenseRows = computed(() => merchantRankingRows(reportRows.value.filter(isExpense), activeMerchants.value))
const merchantIncomeRows = computed(() => merchantRankingRows(reportRows.value.filter(isIncome), activeMerchants.value))
const merchantHeadline = computed(() => merchantHeadlineOf(merchantExpenseRows.value, merchantIncomeRows.value))
const memberRows = computed(() => resourceRankingRows(reportRows.value, 'member', { activeProjects: activeProjects.value, activeMembers: ledger.activeMembers }))
const memberExpenseRows = computed(() => resourceRankingRows(reportRows.value.filter(isExpense), 'member', { activeProjects: activeProjects.value, activeMembers: ledger.activeMembers }))
const memberIncomeRows = computed(() => resourceRankingRows(reportRows.value.filter(isIncome), 'member', { activeProjects: activeProjects.value, activeMembers: ledger.activeMembers }))
const projectRows = computed(() => resourceRankingRows(reportRows.value, 'project', { activeProjects: activeProjects.value, activeMembers: ledger.activeMembers }))
const projectIncomeRows = computed(() => resourceRankingRows(reportRows.value.filter(isIncome), 'project', { activeProjects: activeProjects.value, activeMembers: ledger.activeMembers }))
const projectExpenseRows = computed(() => resourceRankingRows(reportRows.value.filter(isExpense), 'project', { activeProjects: activeProjects.value, activeMembers: ledger.activeMembers }))
const projectMarginRows = computed(() => projectRows.value.filter(item => item.income || item.expense).map(item => ({ ...item, amount: Math.abs(item.net), displayAmount: item.net })))
const projectSummary = summary
const topExpenses = computed(() => reportRows.value.filter(isExpense).sort((a, b) => Number(b.amount || 0) - Number(a.amount || 0)).slice(0, 3))
const topIncomes = computed(() => reportRows.value.filter(isIncome).sort((a, b) => Number(b.amount || 0) - Number(a.amount || 0)).slice(0, 3))
const previousRangeDates = computed(() => computePreviousRangeDates(rangeScope.value, period.value, rangeDates.value))
const previousRows = computed(() => ledger.transactions.filter(item =>
  !item.deleted && String(item.occurredOn || '') >= previousRangeDates.value.from && String(item.occurredOn || '') <= previousRangeDates.value.to))
const previousSummary = computed(() => summarize(previousRows.value))
const monthNarrative = computed(() => buildMonthNarrative(reportRows.value, summary.value, monthExpenseRows.value))
const accountFlowRows = computed(() => accountFlowRowsOf(activeAccounts.value, reportRows.value))
const refundRows = computed(() => refundRowsOf(reportRows.value))
const accountBookFlow = computed(() => ({
  income: accountFlowRows.value.reduce((total, item) => total + item.income, 0),
  expense: accountFlowRows.value.reduce((total, item) => total + item.expense, 0),
  net: accountFlowRows.value.reduce((total, item) => total + item.net, 0)
}))
const receivableSummary = computed(() => receivableSummaryOf(reportRows.value))
const payableSummary = computed(() => payableSummaryOf(reportRows.value))

const budgetMonth = computed(() => rangeScope.value === 'month' ? period.value : rangeScope.value === 'custom' ? rangeDates.value.from.slice(0, 7) : `${period.value}-${currentMonth.slice(5)}`)
const budgetRows = computed(() => remoteBudgets.value.length ? remoteBudgets.value : ledger.budgets.filter(item => item.monthKey === budgetMonth.value))
const budgetTotal = computed(() => {
  const total = budgetRows.value.find(item => item.scope === 'TOTAL' || !item.categoryId)
  const rows = total ? [total] : budgetRows.value
  return rows.reduce((sum, item) => sum + Number(item.budget || 0), 0)
})
const budgetSpent = computed(() => {
  const total = budgetRows.value.find(item => item.scope === 'TOTAL' || !item.categoryId)
  const rows = total ? [total] : budgetRows.value
  return rows.reduce((sum, item) => sum + Number(item.spent || 0), 0)
})

const categoryExpenseDonutOption = computed(() => categoryDonutOption(basicExpenseCategoryRows.value))
const categoryIncomeDonutOption = computed(() => categoryDonutOption(basicIncomeCategoryRows.value))
const monthExpenseDonutOption = computed(() => categoryDonutOption(monthExpenseRows.value))
const monthIncomeDonutOption = computed(() => categoryDonutOption(monthIncomeRows.value))
const basicCashflowTrendOption = computed(() => trendOption(completeTimeSeries(reportRows.value, {
  rangeScope: rangeScope.value,
  period: period.value,
  rangeDates: rangeDates.value,
  granularity: trendGranularity.value
})))
const netAssetTrendOption = computed(() => netWorthTrendOption(netAssetTrendRows.value))
const periodTrendOption = computed(() => trendOption(timeSeries(reportRows.value, trendGranularity.value)))
const assetAccountOption = computed(() => horizontalBarOption(accountBalanceRows(assetAccounts.value), '$income'))
const liabilityAccountOption = computed(() => horizontalBarOption(accountBalanceRows(liabilityAccounts.value), '$expense'))
const merchantExpenseDonutOption = computed(() => merchantDonutOption(merchantExpenseRows.value))
const merchantIncomeDonutOption = computed(() => merchantDonutOption(merchantIncomeRows.value))
const incomeManagementCategoryOption = computed(() => categoryDonutOption(incomeManagementCategoryRows.value))
const costManagementCategoryOption = computed(() => categoryDonutOption(costManagementCategoryRows.value))
const incomeMerchantCountOption = computed(() => merchantCountBarOption(merchantIncomeRows.value, '$income'))
const expenseMerchantCountOption = computed(() => merchantCountBarOption(merchantExpenseRows.value, '$expense'))
const refundMerchantCountOption = computed(() => merchantCountBarOption(merchantRankingRows(refundRows.value, activeMerchants.value), '$tactile-accent'))
const memberCountOption = computed(() => resourceCountBarOption(memberRows.value, 'memberId'))
const memberExpenseDonutOption = computed(() => resourceDonutOption(memberExpenseRows.value, 'memberId'))
const memberIncomeDonutOption = computed(() => resourceDonutOption(memberIncomeRows.value, 'memberId'))
const projectIncomeDonutOption = computed(() => resourceDonutOption(projectIncomeRows.value, 'projectId'))
const projectExpenseDonutOption = computed(() => resourceDonutOption(projectExpenseRows.value, 'projectId'))
const projectMarginDonutOption = computed(() => resourceDonutOption(projectMarginRows.value, 'projectId'))
const assetDetailDonutOption = computed(() => accountDonutOption(periodAssetAccounts.value))
const liabilityDetailDonutOption = computed(() => accountDonutOption(periodLiabilityAccounts.value))
const accountInflowOption = computed(() => accountFlowBarOption(accountFlowRows.value, 'income', '$income'))
const accountOutflowOption = computed(() => accountFlowBarOption(accountFlowRows.value, 'expense', '$expense'))
const accountNetflowOption = computed(() => accountFlowBarOption(accountFlowRows.value, 'net', '$tactile-accent', true))

async function analyzeMonth() {
  if (!ledger.online) {
    message.warning('离线状态下暂不可调用 DeepSeek')
    return
  }
  if (rangeScope.value !== 'month') {
    message.warning('请先切换到按月查看')
    return
  }
  if (!ledger.currentBookId) return
  aiLoading.value = true
  aiError.value = ''
  try {
    aiAnalysis.value = await apiLedgerMonthlyAnalysis(ledger.currentBookId, {
      period: period.value,
      summary: summary.value,
      previousMonth: previousSummary.value,
      expenseCategories: monthExpenseRows.value,
      incomeCategories: monthIncomeRows.value,
      merchants: merchantExpenseRows.value,
      topExpenses: topExpenses.value.map(item => aiTransactionPayload(item, activeCategories.value)),
      topIncomes: topIncomes.value.map(item => aiTransactionPayload(item, activeCategories.value)),
      budget: { total: budgetTotal.value, spent: budgetSpent.value }
    })
  } catch (error) {
    aiError.value = error.response?.data?.detail || 'DeepSeek 暂时无法完成分析，请稍后重试'
    message.error(aiError.value)
  } finally {
    aiLoading.value = false
  }
}

async function loadBudgets() {
  const requestId = ++budgetRequestId
  const bookId = ledger.currentBookId
  if (!ledger.online || !bookId) {
    remoteBudgets.value = []
    return
  }
  try {
    const rows = await apiListLedgerBudgets(bookId, budgetMonth.value)
    if (requestId === budgetRequestId && String(bookId) === String(ledger.currentBookId)) {
      remoteBudgets.value = rows
    }
  } catch {
    if (requestId === budgetRequestId) remoteBudgets.value = []
  }
}

watch(rangeScope, scope => { period.value = normalizePeriod(period.value, scope, currentMonth) })
watch(visibleReportKeys, persistReportTabs, { deep: true })
watch([selectedReport, rangeScope, period], syncRangeQuery)
watch([rangeScope, period, () => ledger.currentBookId], () => {
  aiAnalysis.value = null
  aiError.value = ''
})
watch([budgetMonth, () => ledger.currentBookId], loadBudgets)

onMounted(async () => {
  startReportsLoading()
  try {
    await ledger.init({ waitForRemote: false })
  } finally {
    finishReportsLoading()
  }
  void loadBudgets()
})

onBeforeUnmount(() => {
  finishReportsLoading()
  budgetRequestId++
})
</script>
