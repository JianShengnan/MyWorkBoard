import test from 'node:test'
import assert from 'node:assert/strict'
import {
  buildCategoryTransactionQuery,
  buildEntityTransactionQuery,
  buildMonthNarrative,
  categoryRankingRows,
  comparisonText,
  completeTimeSeries,
  computePreviousRangeDates,
  computeRangeDates,
  merchantHeadlineOf,
  merchantRankingRows,
  payableSummaryOf,
  receivableSummaryOf,
  refundRowsOf,
  resourceRankingRows,
  summarize,
  summarizeAccount
} from './ledgerReportMetrics.js'

test('summarize includes debt cashflow kinds and excludes transfers', () => {
  const rows = [
    { kind: 'INCOME', amount: 1000 },
    { kind: 'BORROW_IN', amount: 200 },
    { kind: 'COLLECT_DEBT', amount: 150 },
    { kind: 'EXPENSE', amount: 400 },
    { kind: 'LEND_OUT', amount: 100 },
    { kind: 'REPAY_DEBT', amount: 50 },
    { kind: 'TRANSFER', amount: 9999 }
  ]
  const result = summarize(rows)
  assert.deepEqual(result, {
    income: 1350,
    expense: 550,
    net: 800,
    incomeCount: 3,
    expenseCount: 3
  })
})

test('summarizeAccount handles transfers in and out relative to accountId', () => {
  const rows = [
    { kind: 'TRANSFER', storedKind: 'TRANSFER_OUT', accountId: 'a1', targetAccountId: 'a2', amount: 300 },
    { kind: 'TRANSFER', storedKind: 'TRANSFER_IN', accountId: 'a1', amount: 120 },
    { kind: 'INCOME', accountId: 'a1', amount: 500 },
    { kind: 'EXPENSE', accountId: 'a1', amount: 100 }
  ]
  assert.deepEqual(summarizeAccount(rows, 'a1'), {
    income: 620,
    expense: 400,
    net: 220,
    incomeCount: 2,
    expenseCount: 2
  })
})

test('categoryRankingRows rolls up primary and secondary levels with shares summing to 100', () => {
  const categories = [
    { id: 'c1', name: '餐饮', kind: 'EXPENSE' },
    { id: 'c1a', name: '午餐', kind: 'EXPENSE', parentId: 'c1' },
    { id: 'c2', name: '交通', kind: 'EXPENSE' }
  ]
  const rows = [
    { kind: 'EXPENSE', amount: 60, categoryId: 'c1a', categoryName: '午餐', parentCategoryId: 'c1', parentCategoryName: '餐饮' },
    { kind: 'EXPENSE', amount: 40, categoryId: 'c2', categoryName: '交通' }
  ]
  const primary = categoryRankingRows(rows, categories, 'EXPENSE', 'primary')
  assert.equal(primary.length, 2)
  assert.equal(primary[0].name, '餐饮')
  assert.equal(primary[0].share, 60)
  assert.equal(primary[1].name, '交通')
  assert.equal(primary[0].share + primary[1].share, 100)

  const secondary = categoryRankingRows(rows, categories, 'EXPENSE', 'secondary')
  assert.equal(secondary[0].name, '午餐')
  assert.equal(secondary[0].parentId, 'c1')
})

test('merchantRankingRows and merchantHeadlineOf aggregate properly and fall back to 无商家', () => {
  const expense = merchantRankingRows([
    { kind: 'EXPENSE', amount: 50, merchantId: 'm1', merchantName: '咖啡店' },
    { kind: 'EXPENSE', amount: 30, payee: '' }
  ], [{ id: 'm1', name: '咖啡店' }])
  assert.equal(expense[0].name, '咖啡店')
  assert.equal(expense[1].name, '无商家')
  assert.equal(expense[1].color, '#e1b455')
  assert.equal(merchantHeadlineOf(expense, []).name, '咖啡店')
  assert.equal(merchantHeadlineOf([], []).name, '无商家')
})

test('resourceRankingRows handles member/project and unassigned fallback', () => {
  const rows = resourceRankingRows([
    { kind: 'EXPENSE', amount: 80, projectId: 'p1', projectName: '旅行' },
    { kind: 'INCOME', amount: 120 }
  ], 'project', { activeProjects: [{ id: 'p1', name: '旅行' }] })
  assert.equal(rows[0].name, '未指定项目')
  assert.equal(rows[0].income, 120)
  assert.equal(rows[1].name, '旅行')
  assert.equal(rows[1].expense, 80)
})

test('receivable, payable and refund summaries compute expected balances', () => {
  const rows = [
    { kind: 'LEND_OUT', amount: 500 },
    { kind: 'COLLECT_DEBT', amount: 200 },
    { kind: 'BORROW_IN', amount: 1000 },
    { kind: 'REPAY_DEBT', amount: 300 },
    { kind: 'REFUND', amount: 40 }
  ]
  assert.deepEqual(receivableSummaryOf(rows), { balance: 300, inflow: 200 })
  assert.deepEqual(payableSummaryOf(rows), { balance: 700, inflow: 1000 })
  assert.equal(refundRowsOf(rows).length, 1)
})

test('completeTimeSeries fills missing days and months across scopes', () => {
  const monthSeries = completeTimeSeries(
    [{ kind: 'EXPENSE', occurredOn: '2026-02-03', amount: 25 }],
    { rangeScope: 'month', period: '2026-02', rangeDates: computeRangeDates('month', '2026-02'), granularity: 'day' }
  )
  assert.equal(monthSeries.length, 28)
  assert.equal(monthSeries[2].expense, 25)
  assert.equal(monthSeries[0].expense, 0)

  const yearSeries = completeTimeSeries(
    [{ kind: 'INCOME', occurredOn: '2026-05-01', amount: 100 }],
    { rangeScope: 'year', period: '2026', rangeDates: computeRangeDates('year', '2026'), granularity: 'month' }
  )
  assert.equal(yearSeries.length, 12)
  assert.equal(yearSeries[4].income, 100)

  const customSeries = completeTimeSeries(
    [{ kind: 'INCOME', occurredOn: '2026-01-15', amount: 50 }],
    {
      rangeScope: 'custom',
      period: '2026-01',
      rangeDates: { from: '2026-01-10', to: '2026-04-20' },
      granularity: 'month'
    }
  )
  assert.deepEqual(customSeries.map(item => item.key), ['2026-01', '2026-02', '2026-03', '2026-04'])
})

test('computePreviousRangeDates and comparisonText handle month, year, and custom scopes', () => {
  assert.deepEqual(computePreviousRangeDates('month', '2026-01', { from: '2026-01-01', to: '2026-01-31' }), {
    from: '2025-12-01',
    to: '2025-12-31'
  })
  assert.deepEqual(computePreviousRangeDates('year', '2026', { from: '2026-01-01', to: '2026-12-31' }), {
    from: '2025-01-01',
    to: '2025-12-31'
  })
  assert.deepEqual(computePreviousRangeDates('custom', '2026-05', { from: '2026-05-10', to: '2026-05-19' }), {
    from: '2026-04-30',
    to: '2026-05-09'
  })
  assert.equal(comparisonText(150, 100, 'month'), '比上月 +50.00%')
  assert.equal(comparisonText(80, 100, 'year'), '比上年 -20.00%')
  assert.equal(comparisonText(0, 0, 'custom'), '与上期持平')
})

test('transaction query builders preserve primary/secondary category and __payable__ routing', () => {
  const rangeDates = { from: '2026-03-01', to: '2026-03-31' }
  assert.deepEqual(
    buildCategoryTransactionQuery('EXPENSE', 'secondary', { categoryId: 'c2' }, rangeDates),
    { from: '2026-03-01', to: '2026-03-31', secondaryCategoryId: 'c2', source: 'expense-category-report' }
  )
  assert.deepEqual(
    buildEntityTransactionQuery('account', { id: '__payable__', syntheticPayable: true }, { rangeDates, selectedReport: 'account' }),
    { kind: 'BORROW_IN', source: 'account-report' }
  )
  assert.equal(
    buildEntityTransactionQuery('merchant', { name: '无商家' }, { rangeDates, selectedReport: 'merchant' }),
    null
  )
})

test('buildMonthNarrative formats empty, surplus, and deficit states', () => {
  assert.match(buildMonthNarrative([], { net: 0 }, []), /还没有流水/)
  assert.match(
    buildMonthNarrative([{ id: 1 }], { net: 500 }, [{ name: '餐饮', share: 42.5 }]),
    /本期结余 ¥500\.00.*餐饮.*42\.5%/
  )
  assert.match(
    buildMonthNarrative([{ id: 1 }], { net: -120 }, []),
    /净流出/
  )
})
