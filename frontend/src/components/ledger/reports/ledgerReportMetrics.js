import { categoryColor, stableResourceColor } from '../chartPalette.js'
import { isLiabilityAccount } from '../ledgerAccounting.js'

export const INCOME_KINDS = new Set(['INCOME', 'BORROW_IN', 'COLLECT_DEBT'])
export const EXPENSE_KINDS = new Set(['EXPENSE', 'LEND_OUT', 'REPAY_DEBT'])

export const REPORT_OPTIONS = [
  { value: 'basic', label: '基础统计', description: '汇总收支、分类、趋势、账户和预算执行。' },
  { value: 'category', label: '分类', description: '对比收入与支出分类的金额、笔数和占比。' },
  { value: 'account', label: '账户', description: '查看资产、负债、净资产和账户收支。' },
  { value: 'merchant', label: '商家', description: '分析消费商家排行、占比与单笔均值。' },
  { value: 'month', label: '月报', description: '集中查看本期收支、每日趋势、预算与大额流水。' },
  { value: 'expense-category', label: '支出分类', description: '查看指定支出分类的走势、账户与明细。' },
  { value: 'income-category', label: '收入分类', description: '查看指定收入分类的走势、账户与明细。' },
  { value: 'account-detail', label: '账户详情', description: '深入查看单个账户的余额、流入、流出和对方。' },
  { value: 'member', label: '成员', description: '比较账本成员的支出金额、笔数与占比。' },
  { value: 'project-category', label: '项目分类', description: '从项目和分类两个维度交叉汇总流水。' },
  { value: 'project', label: '项目', description: '查看指定项目的收支趋势、分类、账户和流水。' }
]
export const REPORT_KEYS = new Set(REPORT_OPTIONS.map(item => item.value))
export const DEFAULT_REPORT_TABS = [
  'basic',
  'category',
  'account',
  'merchant',
  'month',
  'expense-category',
  'income-category',
  'account-detail'
]

export function currentMonthIso(date = new Date()) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`
}

export function normalizePeriod(value, scope, fallbackMonth = currentMonthIso()) {
  const text = String(value || '')
  if (scope === 'year') return /^\d{4}$/.test(text) ? text : fallbackMonth.slice(0, 4)
  if (!/^\d{4}-\d{2}$/.test(text)) return fallbackMonth
  const month = Number(text.slice(5))
  return month >= 1 && month <= 12 ? text : fallbackMonth
}

export function todayIso(date = new Date()) {
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
}

export function formatChineseDate(value) {
  const [year, month, day] = String(value || '').split('-').map(Number)
  return `${year} 年 ${month} 月 ${day} 日`
}

export function queryDate(value) {
  const text = Array.isArray(value) ? value[0] : String(value || '')
  return /^\d{4}-\d{2}-\d{2}$/.test(text) ? text : ''
}

export function shiftDate(value, days) {
  const date = new Date(`${value}T00:00:00`)
  date.setDate(date.getDate() + days)
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
}

export function daysBetween(from, to) {
  return Math.max(0, Math.round((new Date(`${to}T00:00:00`) - new Date(`${from}T00:00:00`)) / 86400000))
}

export function endOfMonth(month) {
  const [year, value] = month.split('-').map(Number)
  return `${month}-${String(new Date(year, value, 0).getDate()).padStart(2, '0')}`
}

export function computeRangeDates(rangeScope, period, customFrom, customTo) {
  if (rangeScope === 'year') return { from: `${period}-01-01`, to: `${period}-12-31` }
  if (rangeScope === 'custom') return { from: customFrom, to: customTo }
  return { from: `${period}-01`, to: endOfMonth(period) }
}

export function computePreviousRangeDates(rangeScope, period, rangeDates) {
  if (rangeScope === 'year') {
    const year = String(Number(period) - 1)
    return { from: `${year}-01-01`, to: `${year}-12-31` }
  }
  if (rangeScope === 'custom') {
    const duration = daysBetween(rangeDates.from, rangeDates.to) + 1
    const previousTo = shiftDate(rangeDates.from, -1)
    return { from: shiftDate(previousTo, -(duration - 1)), to: previousTo }
  }
  const [year, month] = period.split('-').map(Number)
  const previous = new Date(year, month - 2, 1)
  const key = `${previous.getFullYear()}-${String(previous.getMonth() + 1).padStart(2, '0')}`
  return { from: `${key}-01`, to: endOfMonth(key) }
}

export function computeTrendGranularity(rangeScope, rangeDates) {
  return rangeScope === 'year' || (rangeScope === 'custom' && daysBetween(rangeDates.from, rangeDates.to) > 93)
    ? 'month'
    : 'day'
}

export function comparisonText(current, previous, rangeScope = 'month') {
  const currentValue = Number(current || 0)
  const previousValue = Number(previous || 0)
  if (!previousValue) return currentValue ? '上期无同类数据' : '与上期持平'
  const percent = (currentValue - previousValue) / previousValue * 100
  const label = rangeScope === 'year' ? '上年' : rangeScope === 'custom' ? '上个同长度周期' : '上月'
  return `比${label} ${percent >= 0 ? '+' : ''}${percent.toFixed(2)}%`
}

export function money(value) {
  return Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

export function isIncome(item) {
  return INCOME_KINDS.has(item?.kind)
}

export function isExpense(item) {
  return EXPENSE_KINDS.has(item?.kind)
}

export function isReportLiabilityAccount(account) {
  return isLiabilityAccount(account)
}

export function summarize(rows = []) {
  const incomeRows = rows.filter(isIncome)
  const expenseRows = rows.filter(isExpense)
  const income = incomeRows.reduce((total, item) => total + Number(item.amount || 0), 0)
  const expense = expenseRows.reduce((total, item) => total + Number(item.amount || 0), 0)
  return { income, expense, net: income - expense, incomeCount: incomeRows.length, expenseCount: expenseRows.length }
}

export function summarizeAccount(rows = [], accountId) {
  let income = 0
  let expense = 0
  let incomeCount = 0
  let expenseCount = 0
  rows.forEach(item => {
    const amount = Number(item.amount || 0)
    const storedKind = String(item.storedKind || '')
    const isTarget = String(item.targetAccountId) === String(accountId)
    if (isIncome(item) || storedKind === 'TRANSFER_IN' || (item.kind === 'TRANSFER' && isTarget)) {
      income += amount
      incomeCount++
    } else if (isExpense(item) || storedKind === 'TRANSFER_OUT' || item.kind === 'TRANSFER') {
      expense += amount
      expenseCount++
    }
  })
  return { income, expense, net: income - expense, incomeCount, expenseCount }
}

export function categoryById(activeCategories = [], id) {
  return activeCategories.find(item => String(item.id) === String(id))
}

export function categoryDisplayName(item, activeCategories = []) {
  const category = categoryById(activeCategories, item?.categoryId)
  return item?.parentCategoryName || categoryById(activeCategories, category?.parentId)?.name || item?.categoryName || category?.name || '未分类'
}

function categoryPaletteIndex(activeCategories, category) {
  if (!category) return -1
  const index = activeCategories
    .filter(item => !item.parentId)
    .findIndex(item => String(item.id) === String(category.id))
  return index >= 0 ? index : undefined
}

export function categoryRankingRows(reportRows = [], activeCategories = [], kind = 'EXPENSE', level = 'primary') {
  const rows = reportRows.filter(kind === 'INCOME' ? isIncome : isExpense)
  const groups = new Map()
  rows.forEach(item => {
    const currentCategory = categoryById(activeCategories, item.categoryId)
    const category = level === 'primary'
      ? categoryById(activeCategories, item.parentCategoryId || currentCategory?.parentId) || currentCategory
      : currentCategory
    const name = level === 'primary'
      ? item.parentCategoryName || category?.name || item.categoryName || '未分类'
      : item.categoryName || category?.name || '未分类'
    const categoryId = category?.id || (level === 'primary' ? item.parentCategoryId : item.categoryId) || ''
    const groupKey = categoryId ? String(categoryId) : `${level}-${name}`
    const parentCategory = level === 'secondary'
      ? categoryById(activeCategories, category?.parentId || item.parentCategoryId)
      : null
    const current = groups.get(groupKey) || {
      categoryId,
      name,
      icon: level === 'primary' ? item.parentCategoryIcon || category?.icon : item.categoryIcon || category?.icon,
      color: level === 'primary' ? item.parentCategoryColor || category?.color : item.categoryColor || category?.color,
      parentId: level === 'secondary' ? category?.parentId || item.parentCategoryId : '',
      parentCategoryName: level === 'secondary' ? item.parentCategoryName : '',
      parentColor: parentCategory?.color || item.parentCategoryColor,
      paletteIndex: level === 'primary' ? categoryPaletteIndex(activeCategories, category) : undefined,
      parentPaletteIndex: level === 'secondary' ? categoryPaletteIndex(activeCategories, parentCategory) : undefined,
      amount: 0,
      count: 0,
      share: 0
    }
    current.amount += Number(item.amount || 0)
    current.count++
    groups.set(groupKey, current)
  })
  const result = [...groups.values()].sort((left, right) => right.amount - left.amount)
  const total = result.reduce((sum, item) => sum + item.amount, 0)
  result.forEach((item, index) => {
    item.share = total ? item.amount / total * 100 : 0
    item.color = categoryColor(item, index)
  })
  return result
}

export function merchantRankingRows(rows = [], activeMerchants = []) {
  const groups = new Map()
  rows.forEach(transaction => {
    const merchant = activeMerchants.find(item => String(item.id) === String(transaction.merchantId || ''))
    const name = transaction.merchantName || transaction.payee || merchant?.name || '无商家'
    const key = transaction.merchantId ? String(transaction.merchantId) : `name:${name}`
    const current = groups.get(key) || {
      key,
      merchantId: transaction.merchantId || merchant?.id || '',
      name,
      icon: transaction.merchantIcon || merchant?.icon || (name === '无商家' ? 'other' : 'shop'),
      color: '',
      amount: 0,
      count: 0,
      share: 0
    }
    current.amount += Number(transaction.amount || 0)
    current.count++
    groups.set(key, current)
  })
  const result = [...groups.values()].sort((left, right) => right.amount - left.amount)
  const total = result.reduce((sum, item) => sum + item.amount, 0)
  result.forEach((item, index) => {
    item.share = total ? item.amount / total * 100 : 0
    item.color = item.name === '无商家' ? '#e1b455' : stableResourceColor(item.key, index)
  })
  return result
}

export function merchantHeadlineOf(expenseRows = [], incomeRows = []) {
  const rows = [...expenseRows, ...incomeRows]
  if (!rows.length) return { name: '无商家', icon: 'other', color: '#e1b455' }
  const totals = new Map()
  rows.forEach(item => {
    const current = totals.get(item.key) || { ...item, amount: 0 }
    current.amount += item.amount
    totals.set(item.key, current)
  })
  return [...totals.values()].sort((left, right) => right.amount - left.amount)[0]
}

export function resourceRankingRows(rows = [], type = 'member', { activeProjects = [], activeMembers = [] } = {}) {
  const isProject = type === 'project'
  const groups = new Map()
  rows.forEach(transaction => {
    const id = isProject ? transaction.projectId : transaction.memberId
    const collection = isProject ? activeProjects : activeMembers
    const resource = collection.find(item => String(item.id) === String(id || ''))
    const name = isProject
      ? transaction.projectName || transaction.project || resource?.name || '未指定项目'
      : transaction.memberName || transaction.member || resource?.displayName || resource?.name || '未指定成员'
    const key = id ? String(id) : `name:${name}`
    const current = groups.get(key) || {
      id: id || '',
      [isProject ? 'projectId' : 'memberId']: id || '',
      name,
      icon: transaction[isProject ? 'projectIcon' : 'memberIcon'] || resource?.icon || (isProject ? 'folder' : 'user'),
      color: transaction[isProject ? 'projectColor' : 'memberColor'] || resource?.color || stableResourceColor(id || name, groups.size),
      amount: 0,
      income: 0,
      expense: 0,
      net: 0,
      count: 0,
      share: 0
    }
    const amount = Number(transaction.amount || 0)
    current.amount += amount
    current.count++
    if (isIncome(transaction)) current.income += amount
    if (isExpense(transaction)) current.expense += amount
    current.net = current.income - current.expense
    groups.set(key, current)
  })
  const result = [...groups.values()].sort((left, right) => right.amount - left.amount)
  const total = result.reduce((sum, item) => sum + item.amount, 0)
  result.forEach(item => { item.share = total ? item.amount / total * 100 : 0 })
  return result
}

export function accountBalanceRows(rows = []) {
  return rows.map((item, index) => ({
    id: item.id,
    name: item.name,
    icon: item.icon,
    color: item.color || stableResourceColor(item.id || item.name, index),
    amount: Math.abs(Number(item.balance || 0))
  })).sort((a, b) => b.amount - a.amount)
}

export function accountRankingRows(rows = []) {
  const result = rows
    .map((item, index) => ({
      ...item,
      amount: item.liability ? Math.abs(Number(item.balance || 0)) : Math.max(0, Number(item.balance || 0)),
      color: item.color || stableResourceColor(item.id || item.name, index),
      share: 0
    }))
    .filter(item => item.amount > 0)
    .sort((left, right) => right.amount - left.amount)
  const total = result.reduce((sum, item) => sum + item.amount, 0)
  result.forEach(item => { item.share = total ? item.amount / total * 100 : 0 })
  return result
}

export function accountFlowRowsOf(activeAccounts = [], reportRows = []) {
  return activeAccounts.map(account => {
    const flow = summarizeAccount(reportRows.filter(item =>
      String(item.accountId) === String(account.id) || String(item.targetAccountId) === String(account.id)), account.id)
    return { ...account, ...flow }
  }).filter(item => item.income || item.expense)
}

export function receivableSummaryOf(reportRows = []) {
  const lent = reportRows.filter(item => item.kind === 'LEND_OUT').reduce((total, item) => total + Number(item.amount || 0), 0)
  const collected = reportRows.filter(item => item.kind === 'COLLECT_DEBT').reduce((total, item) => total + Number(item.amount || 0), 0)
  return { balance: Math.max(0, lent - collected), inflow: collected }
}

export function payableSummaryOf(reportRows = []) {
  const borrowed = reportRows.filter(item => item.kind === 'BORROW_IN').reduce((total, item) => total + Number(item.amount || 0), 0)
  const repaid = reportRows.filter(item => item.kind === 'REPAY_DEBT').reduce((total, item) => total + Number(item.amount || 0), 0)
  return { balance: Math.max(0, borrowed - repaid), inflow: borrowed }
}

export function refundRowsOf(reportRows = []) {
  return reportRows.filter(item => ['REFUND', 'REFUND_IN', 'REFUND_OUT'].includes(String(item.kind || '').toUpperCase()))
}

export function timeSeries(rows = [], granularity = 'day') {
  const map = new Map()
  rows.forEach(item => {
    const key = granularity === 'month' ? String(item.occurredOn).slice(0, 7) : String(item.occurredOn)
    const current = map.get(key) || { key, income: 0, expense: 0, net: 0 }
    if (isIncome(item)) current.income += Number(item.amount || 0)
    if (isExpense(item)) current.expense += Number(item.amount || 0)
    current.net = current.income - current.expense
    map.set(key, current)
  })
  return [...map.values()].sort((left, right) => left.key.localeCompare(right.key))
}

export function completeTimeSeries(rows = [], { rangeScope, period, rangeDates, granularity }) {
  const values = new Map(timeSeries(rows, granularity).map(item => [item.key, item]))
  const keys = []
  if (rangeScope === 'custom') {
    if (granularity === 'month') {
      let [year, month] = rangeDates.from.slice(0, 7).split('-').map(Number)
      const end = rangeDates.to.slice(0, 7)
      while (`${year}-${String(month).padStart(2, '0')}` <= end) {
        keys.push(`${year}-${String(month).padStart(2, '0')}`)
        month++
        if (month > 12) {
          year++
          month = 1
        }
      }
    } else {
      const duration = daysBetween(rangeDates.from, rangeDates.to)
      for (let day = 0; day <= duration; day++) keys.push(shiftDate(rangeDates.from, day))
    }
    return keys.map(key => values.get(key) || { key, income: 0, expense: 0, net: 0 })
  }
  if (granularity === 'month') {
    for (let month = 1; month <= 12; month++) keys.push(`${period}-${String(month).padStart(2, '0')}`)
  } else {
    const days = Number(endOfMonth(period).slice(-2))
    for (let day = 1; day <= days; day++) keys.push(`${period}-${String(day).padStart(2, '0')}`)
  }
  return keys.map(key => values.get(key) || { key, income: 0, expense: 0, net: 0 })
}

export function buildMonthNarrative(reportRows = [], summary = { net: 0 }, monthExpenseRows = []) {
  if (!reportRows.length) return '本期还没有流水。记下第一笔后，这里会自动汇总收支、分类和账户变化。'
  const balanceText = summary.net >= 0
    ? `本期结余 ¥${money(summary.net)}，收入能够覆盖支出。`
    : `本期支出比收入多 ¥${money(Math.abs(summary.net))}，现金流处于净流出状态。`
  const top = monthExpenseRows[0]
  return `${balanceText}${top ? ` 最大支出分类是“${top.name}”，占总支出的 ${top.share.toFixed(1)}%。` : ''}`
}

export function aiTransactionPayload(item, activeCategories = []) {
  return {
    amount: Number(item.amount || 0),
    date: item.occurredOn,
    category: categoryDisplayName(item, activeCategories),
    account: item.accountName || '',
    merchant: item.merchantName || item.payee || ''
  }
}

export function buildCategoryTransactionQuery(kind, level, item, rangeDates) {
  const categoryId = String(item?.categoryId || '')
  if (!categoryId) return null
  return {
    from: rangeDates.from,
    to: rangeDates.to,
    ...(level === 'primary'
      ? { primaryCategoryId: categoryId }
      : { secondaryCategoryId: categoryId }),
    source: kind === 'INCOME' ? 'income-category-report' : 'expense-category-report'
  }
}

export function buildEntityTransactionQuery(type, item, { rangeDates, selectedReport }) {
  if (!item) return null
  const query = {
    from: rangeDates.from,
    to: rangeDates.to,
    source: `${selectedReport}-report`
  }
  if (type === 'category') {
    const categoryId = String(item.categoryId || item.id || '')
    if (!categoryId) return null
    if (item.primaryCategoryId && String(item.primaryCategoryId) !== categoryId) query.secondaryCategoryId = categoryId
    else query.primaryCategoryId = categoryId
  } else if (type === 'account') {
    const id = String(item.accountId || item.id || '')
    if (!id) return null
    if (item.syntheticPayable || id === '__payable__') {
      delete query.from
      delete query.to
      query.kind = 'BORROW_IN'
    } else {
      query.accountId = id
    }
  } else if (type === 'merchant') {
    const id = String(item.merchantId || item.id || '')
    if (id) query.merchantId = id
    else if (item.name && item.name !== '无商家') query.payee = item.name
    else return null
  } else if (type === 'member') {
    const id = String(item.memberId || item.id || '')
    if (id) query.memberId = id
    else if (item.name) query.member = item.name
    else return null
  } else if (type === 'project') {
    const id = String(item.projectId || item.id || '')
    if (id) query.projectId = id
    else if (item.name) query.project = item.name
    else return null
  } else {
    return null
  }
  return query
}
