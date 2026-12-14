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

test('坐标轴与网格使用图表专用令牌，不再沿用 muted / line', () => {
  const option = buildWorktimeBarOption({
    rows: [{ label: '12/01', total: 8 }],
    standardHours: 7.5
  })
  // 暗色下 --muted 配 --line 只有 1.3~1.5:1 的层次，坐标轴要单走一档更亮的令牌；
  // 这两个名字写错会被 ECharts 当成非法颜色静默丢掉（渲染成上一次的填充色）
  assert.equal(option.xAxis.axisLabel.color, '$chart-axis')
  assert.equal(option.yAxis.axisLabel.color, '$chart-axis')
  assert.equal(option.xAxis.axisLine.lineStyle.color, '$chart-axis-line')
  assert.equal(option.yAxis.splitLine.lineStyle.color, '$chart-grid')
})

test('标签多于 10 个时交给 ECharts 自动抽稀，避免挤成一排', () => {
  const rows = count => Array.from({ length: count }, (_, index) => ({ label: `12/${String(index + 1).padStart(2, '0')}`, total: 8 }))
  assert.equal(buildWorktimeBarOption({ rows: rows(7) }).xAxis.axisLabel.interval, 0)
  assert.equal(buildWorktimeBarOption({ rows: rows(14) }).xAxis.axisLabel.interval, 'auto')
  // 显式传入时仍以调用方为准
  assert.equal(buildWorktimeBarOption({ rows: rows(14), labelInterval: 2 }).xAxis.axisLabel.interval, 2)
})
