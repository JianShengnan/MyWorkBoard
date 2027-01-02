import test from 'node:test'
import assert from 'node:assert/strict'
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
} from './ledgerReportCharts.js'

test('chart builders use tactile semantic tokens and never emit raw $accent', () => {
  const options = [
    trendOption([{ key: '2026-03-01', income: 100, expense: 40, net: 60 }]),
    accountFlowBarOption([
      { id: 'a1', name: '银行卡', income: 500, expense: 200, net: 300 },
      { id: 'a2', name: '信用卡', income: 0, expense: 150, net: -150 }
    ], 'net', '$tactile-accent', true),
    merchantCountBarOption([{ merchantId: 'm1', name: '咖啡店', count: 3 }], '$tactile-accent'),
    resourceCountBarOption([{ memberId: 'u1', name: '本人', count: 5 }], 'memberId'),
    horizontalBarOption([{ id: 'a1', name: '银行卡', amount: 1200 }], '$income'),
    netWorthTrendOption([{ key: '2026-03', value: 1000 }])
  ]
  const serialized = JSON.stringify(options)
  assert.doesNotMatch(serialized, /"\$accent"/)
  assert.match(serialized, /"\$tactile-accent"/)
  assert.match(serialized, /"\$income"/)
  assert.match(serialized, /"\$expense"/)
})

test('accountFlowBarOption colors negative signed net values with $expense and attaches accountId', () => {
  const option = accountFlowBarOption([
    { id: 'a1', name: '储蓄卡', net: 300 },
    { id: 'a2', name: '信用卡', net: -150 }
  ], 'net', '$tactile-accent', true)
  const data = option.series[0].data
  assert.equal(data[0].accountId, 'a1')
  assert.deepEqual(data[0].itemStyle.borderRadius, [4, 4, 0, 0])
  assert.equal(data[1].accountId, 'a2')
  assert.equal(data[1].itemStyle.color, '$expense')
  assert.deepEqual(data[1].itemStyle.borderRadius, [0, 0, 4, 4])
})

test('donut builders preserve click-through entity IDs', () => {
  assert.equal(
    categoryDonutOption([{ name: '餐饮', amount: 100, categoryId: 'c1', color: '#e05a47' }]).series[0].data[0].categoryId,
    'c1'
  )
  assert.equal(
    merchantDonutOption([{ name: '超市', amount: 80, merchantId: 'm1' }]).series[0].data[0].merchantId,
    'm1'
  )
  assert.equal(
    accountDonutOption([{ id: 'a1', name: '支付宝', amount: 500, color: '#2b7d59' }]).series[0].data[0].accountId,
    'a1'
  )
  assert.equal(
    resourceDonutOption([{ name: '项目A', amount: 200, projectId: 'p1' }], 'projectId').series[0].data[0].projectId,
    'p1'
  )
})
