// 已完成 / 已放弃清单的日期分组：一条任务只属于它完成（或放弃）的那一天。
// 不做分组的后果是「所有日期」变成一条越滚越长的平铺列表，同一个任务看不出归属哪一天。

const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];

function toDate(value) {
  if (!value) return null;
  const date = value instanceof Date ? new Date(value) : new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

function pad(value) {
  return String(value).padStart(2, "0");
}

/** 完成（或放弃）发生在哪一天，返回 yyyy-MM-dd；没有时间戳返回 null */
export function completionDayKey(task, field = "completedAt") {
  const date = toDate(task?.[field]);
  if (!date) return null;
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function dayLabelFromKey(key, today) {
  if (key === "unknown") return "完成时间未知";
  const [year, month, day] = key.split("-").map(Number);
  const date = new Date(year, month - 1, day);
  const todayStart = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  const diffDays = Math.round((todayStart.getTime() - date.getTime()) / 86400000);
  if (diffDays === 0) return "今天";
  if (diffDays === 1) return "昨天";
  const weekday = WEEKDAYS[date.getDay()];
  // 跨年补上年份，否则「12月20日」会被误读成今年
  if (year !== today.getFullYear()) return `${year}年${month}月${day}日 ${weekday}`;
  return `${month}月${day}日 ${weekday}`;
}

/**
 * 按完成日把任务切成若干组，组序沿用入参顺序（调用方已按完成时间倒序排过）。
 * 没有完成时间的任务单独收进最后一组，保证不会因为数据缺字段而消失。
 */
export function groupTasksByCompletionDay(tasks, { field = "completedAt", today = new Date() } = {}) {
  const groups = new Map();
  const order = [];
  for (const task of tasks || []) {
    const key = completionDayKey(task, field) || "unknown";
    if (!groups.has(key)) {
      groups.set(key, []);
      order.push(key);
    }
    groups.get(key).push(task);
  }
  const sorted = order.filter(key => key !== "unknown");
  if (order.includes("unknown")) sorted.push("unknown");
  return sorted.map(key => ({
    key,
    label: dayLabelFromKey(key, today),
    tasks: groups.get(key)
  }));
}
