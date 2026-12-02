import test from 'node:test'
import assert from 'node:assert/strict'
import { buildWorktimeBarOption, hourSegments, hoursAxis, formatHours } from './worktimeChart.js'

test('纵轴按 3~4 段取整，8h 与 12h 落在刻度线上', () => {
  assert.deepEqual(hoursAxis(12.5), { max: 16, interval: 4 })
  assert.deepEqual(hoursAxis(8), { max: 9, interval: 3 })
  assert.deepEqual(hoursAxis(0), { max: 8, interval: 2 })
  // 月度汇总量级大时按整十/整百切档，不要出现 137 这种怪刻度
  assert.deepEqual(hoursAxis(89.5), { max: 120, interval: 30 })
  assert.deepEqual(hoursAxis(186), { max: 240, interval: 60 })
})

test('堆叠分段：超标准的部分单独成段，总高仍是实际工时', () => {
  const rows = [{ total: 8 }, { total: 12.5 }, { total: null }]
  const segments = hourSegments(rows, 7.5)
  assert.deepEqual(segments, [
    { base: 7.5, over: 0.5 },
    { base: 7.5, over: 5 },
    { base: null, over: null }
  ])
  // 没有标准工时时全部算作工时（按月聚合的场景）
  assert.deepEqual(hourSegments([{ total: 20 }], 0), [{ base: 20, over: 0 }])
})

test('柱状配置：从 0 起算、按峰值定轴、附标准工时参考线', () => {
  const option = buildWorktimeBarOption({
    rows: [
      { label: '12/01', total: 8, overtime: 0.5 },
      { label: '12/02', total: 12.5, overtime: 5 }
    ],
    standardHours: 7.5
  })
  assert.equal(option.yAxis.min, 0)
  assert.equal(option.yAxis.max, 16)
  assert.equal(option.series[0].type, 'bar')
  assert.equal(option.series[0].stack, 'hours')
  assert.deepEqual(option.series[0].data.map(item => item.value), [7.5, 7.5])
  assert.deepEqual(option.series[1].data.map(item => item.value), [0.5, 5])
  assert.equal(option.series[0].markLine.data[0].yAxis, 7.5)
  // 两个柱子足够宽，数值标签显示
  assert.equal(option.series[1].label.show, true)
})

test('没有标准工时时不画参考线，柱子太多时不显示数值标签', () => {
  const option = buildWorktimeBarOption({
    rows: Array.from({ length: 31 }, (_, index) => ({ label: `${index + 1}`, total: 8 + (index % 4) })),
    standardHours: 0
  })
  assert.equal(option.series[0].markLine, undefined)
  assert.equal(option.series[1].label.show, false)
  assert.equal(formatHours(7.5), '7.5')
  assert.equal(formatHours(8), '8')
})
