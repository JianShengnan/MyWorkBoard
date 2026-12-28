// 工时趋势图（柱状）共用的配置生成器。
//
// 为什么不用折线：折线只表达「走势」，8 小时和 12 小时在一条平滑曲线上几乎贴着走，
// 加上纵轴自动取整到 15/20 小时，两根线只差几个像素，看不出差距。
// 这里改成「零基线柱状 + 加班段堆叠 + 标准工时参考线」：
//   - 柱高从 0 起算，8h 与 12h 的高度比就是 2:3，一眼能比；
//   - 超出标准工时的部分用 --warn 单独叠一段，加班多少直接可见；
//   - 纵轴刻度按 4 小时的整数倍切，8h / 12h 正好压在刻度线上。
// 颜色用 $token 字符串，由 LedgerReportChart 统一解析成 CSS 变量当前值（跟随明暗主题）。

const AXIS_STEPS = [1, 2, 3, 4, 5, 6, 8, 10, 12, 16, 20, 25, 30, 40, 50, 60, 80, 100, 150, 200, 250, 300, 400, 500, 800, 1000];

/** 纵轴上界与刻度间隔：保证 3~4 段刻度，且尽量贴近数据峰值（不留大片空白） */
export function hoursAxis(peak) {
  const top = Number(peak);
  if (!Number.isFinite(top) || top <= 0) return { max: 8, interval: 2 };
  const step = AXIS_STEPS.find(item => top / item <= 3.5) || 1000;
  return { max: Math.max(step, Math.ceil((top * 1.02) / step) * step), interval: step };
}

const round2 = value => Math.round(value * 100) / 100;

/** 把每天/每月工时拆成「标准内」与「加班」两段，堆叠后总高仍是实际工时 */
export function hourSegments(rows = [], standardHours = 0) {
  const std = Math.max(0, Number(standardHours) || 0);
  return rows.map(row => {
    const total = row?.total;
    if (total == null || !Number.isFinite(Number(total))) return { base: null, over: null };
    const value = Math.max(0, Number(total));
    if (!std) return { base: round2(value), over: 0 };
    return { base: round2(Math.min(value, std)), over: round2(Math.max(0, value - std)) };
  });
}

export function formatHours(value) {
  const num = Number(value);
  if (!Number.isFinite(num)) return "";
  return Number.isInteger(num) ? String(num) : String(round2(num));
}

/**
 * 生成柱状趋势图配置。
 * @param {object} params
 * @param {Array<{label: string, total: number|null, overtime?: number|null}>} params.rows
 * @param {number} params.standardHours 标准日工时（按月聚合时传 0，表示不画参考线）
 * @param {boolean} params.compact 首页小卡片用紧凑排版
 * @param {number} params.labelLimit 数值标签最多出现多少个柱子时才显示
 * @param {number} [params.labelInterval] 横轴标签间隔，不传按数量自动
 */
export function buildWorktimeBarOption({
  rows = [],
  standardHours = 0,
  compact = false,
  labelLimit = compact ? 6 : 14,
  labelInterval
} = {}) {
  const segments = hourSegments(rows, standardHours);
  const totals = rows.map(row => (row?.total == null ? null : round2(Math.max(0, Number(row.total)))));
  const peak = Math.max(0, ...totals.filter(value => Number.isFinite(value)));
  const axis = hoursAxis(peak);
  const std = Math.max(0, Number(standardHours) || 0);
  const showLabels = rows.length > 0 && rows.length <= labelLimit;
  const interval = labelInterval ?? (rows.length > 10 ? "auto" : 0);
  const dim = compact ? 9 : 11;

  const baseData = segments.map(segment => ({
    value: segment.base,
    itemStyle: segment.over ? { borderRadius: 0 } : { borderRadius: [4, 4, 0, 0] }
  }));

  return {
    grid: compact
      ? { left: 2, right: 8, top: 14, bottom: 0, containLabel: true }
      : { left: 6, right: 14, top: 26, bottom: 2, containLabel: true },
    tooltip: {
      trigger: "axis",
      axisPointer: { type: "shadow", shadowStyle: { color: "$line", opacity: 0.28 } },
      backgroundColor: "$card",
      borderColor: "$line2",
      textStyle: { color: "$ink", fontSize: compact ? 11 : 12 },
      formatter: params => {
        const index = params?.[0]?.dataIndex ?? 0;
        const row = rows[index] || {};
        const total = row.total == null ? "无记录" : `${formatHours(row.total)} 小时`;
        const overtime = row.overtime == null ? "" : `<br/>加班 ${formatHours(row.overtime)} 小时`;
        return `${row.label ?? ""}<br/>工时 ${total}${overtime}`;
      }
    },
    xAxis: {
      type: "category",
      data: rows.map(row => row?.label ?? ""),
      axisLine: { lineStyle: { color: "$chart-axis-line" } },
      axisTick: { show: false },
      axisLabel: { color: "$chart-axis", fontSize: compact ? 9 : 10, interval, hideOverlap: true }
    },
    yAxis: {
      type: "value",
      min: 0,
      max: axis.max,
      interval: axis.interval,
      axisLabel: { color: "$chart-axis", fontSize: dim, formatter: value => `${value}h` },
      splitLine: { lineStyle: { color: "$chart-grid", type: "dashed" } }
    },
    series: [
      {
        name: "工时",
        type: "bar",
        stack: "hours",
        barMaxWidth: compact ? 20 : 34,
        data: baseData,
        itemStyle: { color: "$tactile-accent", borderRadius: [4, 4, 0, 0] },
        emphasis: { itemStyle: { color: "$tactile-accent" } },
        markLine: std > 0
          ? {
            silent: true,
            symbol: "none",
            lineStyle: { color: "$muted", type: "dashed", width: 1 },
            // 不写字：窄卡片里这行字会压到最后一根柱子上，标准工时的含义交给图例说明
            label: { show: false },
            data: [{ yAxis: std }]
          }
          : undefined
      },
      {
        name: "加班",
        type: "bar",
        stack: "hours",
        barMaxWidth: compact ? 20 : 34,
        data: segments.map(segment => ({ value: segment.over, itemStyle: { borderRadius: [4, 4, 0, 0] } })),
        itemStyle: { color: "$warn" },
        // 数值标签挂在最上面这段：加班为 0 时这段高度是 0，标签正好落在柱子顶端
        label: {
          show: showLabels,
          position: "top",
          distance: 3,
          color: "$ink2",
          fontSize: compact ? 9 : 10,
          fontWeight: 600,
          formatter: params => (totals[params.dataIndex] == null ? "" : formatHours(totals[params.dataIndex]))
        }
      }
    ]
  };
}
