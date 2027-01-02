import { categorySeries, resourceSeries, stableResourceColor } from '../chartPalette.js'
import { money } from './ledgerReportMetrics.js'

function axisChartBase(categories) {
  return {
    grid: { left: 12, right: 22, top: 18, bottom: 12, containLabel: true },
    tooltip: { trigger: 'axis', valueFormatter: value => `¥${money(value)}` },
    xAxis: { type: 'value', axisLabel: { color: '$chart-axis', fontSize: 10 }, splitLine: { lineStyle: { color: '$chart-grid', type: 'dashed' } } },
    yAxis: { type: 'category', data: categories, axisTick: { show: false }, axisLine: { show: false }, axisLabel: { color: '$chart-axis', fontSize: 11, width: 104, overflow: 'truncate' } }
  }
}

export function horizontalBarOption(rows = [], color, limit = 10) {
  const values = rows.slice(0, limit).reverse()
  return {
    ...axisChartBase(values.map(item => item.name)),
    series: [{
      type: 'bar',
      data: values.map((item, index) => ({
        ...item,
        value: item.amount,
        itemStyle: {
          color: item.color || (color && !String(color).startsWith('$') ? color : stableResourceColor(item.id || item.name, index)),
          borderRadius: [0, 5, 5, 0]
        }
      })),
      barMaxWidth: 14
    }]
  }
}

export function accountDonutOption(rows = []) {
  return {
    tooltip: { trigger: 'item', formatter: item => `${item.name}<br/>¥${money(item.value)} · ${item.percent}%` },
    series: [{
      type: 'pie',
      cursor: 'pointer',
      radius: ['43%', '67%'],
      center: ['50%', '48%'],
      minAngle: 2,
      padAngle: 1,
      avoidLabelOverlap: true,
      label: {
        color: '$chart-axis',
        fontSize: 11,
        formatter: item => `${item.name} ${item.percent.toFixed(2)}%`,
        width: 118,
        overflow: 'truncate'
      },
      labelLine: { length: 13, length2: 9, smooth: true },
      itemStyle: { borderColor: '$card', borderWidth: 2, borderRadius: 3 },
      emphasis: { scaleSize: 7 },
      data: rows.map(item => ({
        name: item.name,
        value: item.amount,
        accountId: item.id,
        itemStyle: { color: item.color, borderColor: '$card', borderWidth: 2 }
      }))
    }]
  }
}

export function accountFlowBarOption(rows = [], field, color, signed = false) {
  return {
    grid: { left: 12, right: 18, top: 24, bottom: 18, containLabel: true },
    tooltip: { trigger: 'axis', valueFormatter: value => `¥${money(value)}` },
    xAxis: {
      type: 'category',
      data: rows.map(item => item.name),
      axisTick: { show: false },
      axisLine: { lineStyle: { color: '$chart-axis-line' } },
      axisLabel: { color: '$chart-axis', fontSize: 10, width: 72, overflow: 'truncate' }
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: '$chart-axis', fontSize: 10 },
      splitLine: { lineStyle: { color: '$chart-grid', type: 'dashed' } }
    },
    series: [{
      type: 'bar',
      cursor: 'pointer',
      barMaxWidth: 38,
      data: rows.map((item, index) => ({
        value: Number(item[field] || 0),
        accountId: item.id,
        name: item.name,
        itemStyle: {
          color: signed && Number(item[field] || 0) < 0 ? '$expense' : item.color || (String(color).startsWith('$') ? stableResourceColor(item.id || item.name, index) : color),
          borderRadius: Number(item[field] || 0) >= 0 ? [4, 4, 0, 0] : [0, 0, 4, 4]
        }
      }))
    }]
  }
}

export function categoryDonutOption(rows = []) {
  const colors = categorySeries(rows)
  return {
    color: colors,
    tooltip: {
      trigger: 'item',
      formatter: item => `${item.name}<br/>¥${money(item.value)} · ${item.percent}%`
    },
    series: [{
      type: 'pie',
      cursor: 'pointer',
      radius: ['45%', '67%'],
      center: ['50%', '47%'],
      minAngle: 2,
      padAngle: 1,
      avoidLabelOverlap: true,
      label: {
        show: true,
        color: '$chart-axis',
        fontSize: 11,
        formatter: item => `${item.name}  ${item.percent.toFixed(1)}%`,
        overflow: 'truncate',
        width: 116
      },
      labelLine: { length: 15, length2: 10, smooth: 0.2 },
      itemStyle: { borderColor: '$card', borderWidth: 2, borderRadius: 3 },
      emphasis: { scaleSize: 7 },
      data: rows.map((item, index) => ({
        name: item.name,
        value: item.amount,
        categoryId: item.categoryId,
        itemStyle: { color: item.color || colors[index % colors.length], borderColor: '$card', borderWidth: 2 }
      }))
    }]
  }
}

export function merchantDonutOption(rows = []) {
  const colors = resourceSeries(rows)
  return {
    color: colors,
    tooltip: {
      trigger: 'item',
      formatter: item => `${item.name}<br/>¥${money(item.value)} · ${item.percent}%`
    },
    series: [{
      type: 'pie',
      radius: ['45%', '67%'],
      center: ['50%', '47%'],
      minAngle: 2,
      padAngle: 1,
      avoidLabelOverlap: true,
      label: {
        show: true,
        color: '$chart-axis',
        fontSize: 11,
        formatter: item => `${item.name}  ${item.percent.toFixed(1)}%`,
        overflow: 'truncate',
        width: 116
      },
      labelLine: { length: 15, length2: 10, smooth: 0.2 },
      itemStyle: { borderColor: '$card', borderWidth: 2, borderRadius: 3 },
      emphasis: { scaleSize: 7 },
      data: rows.map((item, index) => ({
        name: item.name,
        value: item.amount,
        merchantId: item.merchantId,
        itemStyle: { color: item.color || colors[index % colors.length], borderColor: '$card', borderWidth: 2 }
      }))
    }]
  }
}

export function resourceDonutOption(rows = [], idField) {
  const colors = resourceSeries(rows)
  return {
    color: colors,
    tooltip: { trigger: 'item', formatter: item => `${item.name}<br/>¥${money(item.value)} · ${item.percent}%` },
    series: [{
      type: 'pie',
      cursor: 'pointer',
      radius: ['45%', '67%'],
      center: ['50%', '47%'],
      minAngle: 2,
      padAngle: 1,
      avoidLabelOverlap: true,
      label: {
        show: true,
        color: '$chart-axis',
        fontSize: 11,
        formatter: item => `${item.name}  ${item.percent.toFixed(1)}%`,
        overflow: 'truncate',
        width: 116
      },
      labelLine: { length: 15, length2: 10, smooth: 0.2 },
      itemStyle: { borderColor: '$card', borderWidth: 2, borderRadius: 3 },
      emphasis: { scaleSize: 7 },
      data: rows.map((item, index) => ({
        name: item.name,
        value: Math.abs(Number(item.amount || item.displayAmount || 0)),
        [idField]: item[idField],
        itemStyle: { color: item.color || colors[index % colors.length], borderColor: '$card', borderWidth: 2 }
      }))
    }]
  }
}

export function resourceCountBarOption(rows = [], idField) {
  const values = rows.slice(0, 10)
  return {
    grid: { left: 16, right: 18, top: 28, bottom: 30, containLabel: true },
    tooltip: { trigger: 'axis', valueFormatter: value => `${value} 笔` },
    xAxis: {
      type: 'category',
      data: values.map(item => item.name),
      axisTick: { show: false },
      axisLine: { lineStyle: { color: '$chart-axis-line' } },
      axisLabel: { color: '$chart-axis', fontSize: 11, width: 90, overflow: 'truncate' }
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: '$chart-axis', fontSize: 10 },
      splitLine: { lineStyle: { color: '$chart-grid', type: 'dashed' } }
    },
    series: [{
      type: 'bar',
      cursor: 'pointer',
      barMaxWidth: 42,
      data: values.map((item, index) => ({
        value: item.count,
        [idField]: item[idField],
        name: item.name,
        label: { show: true, position: 'top', color: '$chart-axis', fontSize: 11 },
        itemStyle: { color: item.color || stableResourceColor(item[idField] || item.name, index), borderRadius: [4, 4, 0, 0] }
      }))
    }]
  }
}

export function merchantCountBarOption(rows = [], color) {
  const values = rows.slice(0, 10)
  return {
    grid: { left: 16, right: 18, top: 28, bottom: 30, containLabel: true },
    tooltip: { trigger: 'axis', valueFormatter: value => `${value} 笔` },
    xAxis: {
      type: 'category',
      data: values.map(item => item.name),
      axisTick: { show: false },
      axisLine: { lineStyle: { color: '$chart-axis-line' } },
      axisLabel: { color: '$chart-axis', fontSize: 11, width: 90, overflow: 'truncate' }
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: '$chart-axis', fontSize: 10 },
      splitLine: { lineStyle: { color: '$chart-grid', type: 'dashed' } }
    },
    series: [{
      type: 'bar',
      cursor: 'pointer',
      barMaxWidth: 42,
      data: values.map((item, index) => ({
        value: item.count,
        merchantId: item.merchantId,
        name: item.name,
        label: { show: true, position: 'top', color: '$chart-axis', fontSize: 11 },
        itemStyle: { color: item.color || (String(color).startsWith('$') ? stableResourceColor(item.merchantId || item.name, index) : color), borderRadius: [4, 4, 0, 0] }
      }))
    }]
  }
}

export function netWorthTrendOption(rows = []) {
  const singlePoint = rows.length === 1
  return {
    grid: { left: 18, right: 18, top: 58, bottom: 28, containLabel: true },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'line', lineStyle: { color: '$line', width: 1.5 } },
      valueFormatter: value => `¥${money(value)}`
    },
    xAxis: {
      type: 'category',
      boundaryGap: singlePoint,
      data: rows.map(item => `${Number(item.key.slice(5))}月`),
      axisTick: { show: false },
      axisLine: { show: false },
      axisLabel: { color: '$chart-axis', fontSize: 11, margin: 14 }
    },
    yAxis: {
      type: 'value',
      min: value => value.min < 0 ? Math.floor(value.min * 1.15) : 0,
      axisLabel: {
        color: '$chart-axis',
        fontSize: 10,
        formatter: value => Math.abs(value) >= 10000 ? `${money(value / 10000).replace('.00', '')}w` : money(value).replace('.00', '')
      },
      splitLine: { lineStyle: { color: '$chart-grid', type: 'dashed' } }
    },
    series: [{
      name: '净资产',
      type: 'line',
      smooth: !singlePoint,
      symbol: 'circle',
      symbolSize: 10,
      showSymbol: singlePoint,
      data: rows.map(item => item.value),
      lineStyle: { color: '#7e879f', width: 3 },
      itemStyle: { color: '#7e879f', borderColor: '$card', borderWidth: 4 },
      emphasis: { scale: 1.35 }
    }]
  }
}

export function trendOption(rows = []) {
  return {
    grid: { left: 12, right: 18, top: 42, bottom: 22, containLabel: true },
    tooltip: { trigger: 'axis', valueFormatter: value => `¥${money(value)}` },
    legend: { data: ['收入', '支出', '结余'], right: 0, textStyle: { color: '$chart-axis', fontSize: 10 } },
    xAxis: { type: 'category', boundaryGap: false, data: rows.map(item => item.key.slice(5)), axisLine: { lineStyle: { color: '$chart-axis-line' } }, axisLabel: { color: '$chart-axis', fontSize: 10 } },
    yAxis: { type: 'value', axisLabel: { color: '$chart-axis', fontSize: 10 }, splitLine: { lineStyle: { color: '$chart-grid', type: 'dashed' } } },
    series: [
      { name: '收入', type: 'line', smooth: true, symbol: 'none', data: rows.map(item => item.income), lineStyle: { color: '$income', width: 2 }, itemStyle: { color: '$income' } },
      { name: '支出', type: 'line', smooth: true, symbol: 'none', data: rows.map(item => item.expense), lineStyle: { color: '$expense', width: 2 }, itemStyle: { color: '$expense' } },
      { name: '结余', type: 'line', smooth: true, symbol: 'none', data: rows.map(item => item.net), lineStyle: { color: '$tactile-accent', width: 2, type: 'dashed' }, itemStyle: { color: '$tactile-accent' } }
    ]
  }
}
