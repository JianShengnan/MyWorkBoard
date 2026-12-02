// 全局「日切时钟」：跨过本地零点后把 dayKey 推开一格，所有依赖「今天」的计算自动失效重算。
//
// 之前的写法是在 setup 里 `const today = new Date()` 存死，页面开着过夜就一直是昨天的口径：
// 今天清单不换、「逾期」不增加、首页问候语和日期停在昨天。这里用一份模块级单例统一提供：
//   - `dayKey`：本地日期键 yyyy-MM-dd，跨天时变化；
//   - `now`：最近一次日切时的时间戳（用于 startOfDay / getHours 这类计算）；
//   - `version`：日切次数，给只想「跟着刷新」而不关心具体日期的计算读一下就够。
//
// 触发方式三路兜底：精确定时到下一个零点、页面重新可见/获得焦点时校验、30 秒轮询兜底
// （设备休眠时 setTimeout 可能整夜不按时触发，系统时间被手动改动也只能靠轮询发现）。
import { readonly, ref } from "vue";

const FALLBACK_INTERVAL_MS = 30 * 1000;
const MIDNIGHT_MARGIN_MS = 1000;

/** 本地日期键（不受时区偏移影响，始终按设备本地日历取） */
export function localDayKey(value = new Date()) {
  const date = new Date(value);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

/** 本地当天 00:00:00.000 */
export function startOfLocalDay(value = new Date()) {
  const date = new Date(value);
  date.setHours(0, 0, 0, 0);
  return date;
}

/** 距离下一个本地零点还有多少毫秒；多给 1 秒余量，避免恰好落在 00:00:00.000 时日期还没翻 */
export function msUntilNextDay(value = new Date()) {
  const current = new Date(value);
  const next = startOfLocalDay(current);
  next.setDate(next.getDate() + 1);
  return Math.max(1000, next.getTime() - current.getTime() + MIDNIGHT_MARGIN_MS);
}

const now = ref(new Date());
const dayKey = ref(localDayKey(now.value));
const version = ref(0);

let midnightTimer = null;
let fallbackTimer = null;
let running = false;

/** 校验是否跨天；返回是否真的发生了变化 */
function syncDay() {
  const current = new Date();
  const key = localDayKey(current);
  if (key === dayKey.value) return false;
  now.value = current;
  dayKey.value = key;
  version.value += 1;
  if (typeof window !== "undefined" && typeof window.CustomEvent === "function") {
    window.dispatchEvent(new CustomEvent("app:day-change", { detail: { dayKey: key } }));
  }
  return true;
}

function armMidnightTimer() {
  if (!running || typeof window === "undefined") return;
  window.clearTimeout(midnightTimer);
  midnightTimer = window.setTimeout(() => {
    syncDay();
    armMidnightTimer();
  }, msUntilNextDay());
}

function handleWake() {
  syncDay();
  armMidnightTimer();
}

export function startDayClock() {
  if (running || typeof window === "undefined") return;
  running = true;
  document.addEventListener("visibilitychange", handleWake);
  window.addEventListener("focus", handleWake);
  window.addEventListener("pageshow", handleWake);
  fallbackTimer = window.setInterval(handleWake, FALLBACK_INTERVAL_MS);
  armMidnightTimer();
  syncDay();
}

export function stopDayClock() {
  if (!running || typeof window === "undefined") return;
  running = false;
  window.clearTimeout(midnightTimer);
  window.clearInterval(fallbackTimer);
  midnightTimer = null;
  fallbackTimer = null;
  document.removeEventListener("visibilitychange", handleWake);
  window.removeEventListener("focus", handleWake);
  window.removeEventListener("pageshow", handleWake);
}

/**
 * 组件里取用日切状态。首次调用会启动全局时钟（同一时刻只有一个定时器）。
 * 返回的都是只读 ref，读 `.value` 即建立依赖。
 */
export function useDayClock() {
  startDayClock();
  return {
    now: readonly(now),
    dayKey: readonly(dayKey),
    version: readonly(version),
    refresh: handleWake,
  };
}
