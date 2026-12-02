// 日出日落计算 + 「昼/夜」判定，用于深浅色自动切换。
//
// 不调用任何外部接口：用 NOAA/SunCalc 那套简化太阳位置公式，只依赖本地时间与经纬度，
// 离线、纯 HTTP 环境都能跑（生产是 http://，浏览器定位 API 会被判定为非安全上下文而拒绝）。
//
// 坐标系约定：纬度北正南负，经度东正西负；返回的 Date 是绝对时刻，与设备时区无关。

const RAD = Math.PI / 180;
const DAY_MS = 86400000;
const J1970 = 2440588;
const J2000 = 2451545;
const OBLIQUITY = RAD * 23.4397; // 黄赤交角
const SUNRISE_ALTITUDE = -0.833 * RAD; // 日出日落取日面上缘 + 大气折射
const J0 = 0.0009;

const toJulian = date => date.valueOf() / DAY_MS - 0.5 + J1970;
const fromJulian = julian => new Date((julian + 0.5 - J1970) * DAY_MS);
const toDays = date => toJulian(date) - J2000;

const solarMeanAnomaly = d => RAD * (357.5291 + 0.98560028 * d);

function eclipticLongitude(meanAnomaly) {
  const center = RAD * (1.9148 * Math.sin(meanAnomaly) + 0.02 * Math.sin(2 * meanAnomaly) + 0.0003 * Math.sin(3 * meanAnomaly));
  return meanAnomaly + center + RAD * 102.9372 + Math.PI;
}

const declination = (longitude, latitude = 0) =>
  Math.asin(Math.sin(latitude) * Math.cos(OBLIQUITY) + Math.cos(latitude) * Math.sin(OBLIQUITY) * Math.sin(longitude));

const julianCycle = (d, lw) => Math.round(d - J0 - lw / (2 * Math.PI));
const approxTransit = (hourAngle, lw, cycle) => J0 + (hourAngle + lw) / (2 * Math.PI) + cycle;
const solarTransitJ = (ds, meanAnomaly, longitude) =>
  J2000 + ds + 0.0053 * Math.sin(meanAnomaly) - 0.0069 * Math.sin(2 * longitude);

/** 太阳中心到达给定高度角时的时角；极昼极夜返回 null */
function hourAngle(altitude, latitude, dec) {
  const cosH = (Math.sin(altitude) - Math.sin(latitude) * Math.sin(dec)) / (Math.cos(latitude) * Math.cos(dec));
  if (!Number.isFinite(cosH) || cosH > 1 || cosH < -1) return null;
  return Math.acos(cosH);
}

/**
 * 某一天的日出与日落时刻。
 * @returns {{sunrise: Date|null, sunset: Date|null, polar: 'day'|'night'|null}}
 */
export function sunTimes(date = new Date(), latitude = 0, longitude = 0) {
  const at = new Date(date);
  const lat = Number(latitude) || 0;
  const lng = Number(longitude) || 0;
  const lw = RAD * -lng;
  const phi = RAD * lat;
  const days = toDays(at);
  const cycle = julianCycle(days, lw);
  const ds = approxTransit(0, lw, cycle);
  const meanAnomaly = solarMeanAnomaly(ds);
  const longitudeOfSun = eclipticLongitude(meanAnomaly);
  const dec = declination(longitudeOfSun, 0);
  const noon = solarTransitJ(ds, meanAnomaly, longitudeOfSun);
  const h = hourAngle(SUNRISE_ALTITUDE, phi, dec);
  if (h == null) {
    // 太阳一整天都没越过地平线（极昼）或没升上来（极夜）
    const aboveHorizon = Math.sin(phi) * Math.sin(dec) > 0;
    return { sunrise: null, sunset: null, polar: aboveHorizon ? "day" : "night" };
  }
  const setJ = solarTransitJ(approxTransit(h, lw, cycle), meanAnomaly, longitudeOfSun);
  const riseJ = noon - (setJ - noon);
  return { sunrise: fromJulian(riseJ), sunset: fromJulian(setJ), polar: null };
}

/** 给定时刻是否处于「白天」（日出之后、日落之前） */
export function isDaylight(now, latitude, longitude) {
  const at = new Date(now);
  const { sunrise, sunset, polar } = sunTimes(at, latitude, longitude);
  if (polar) return polar === "day";
  if (!sunrise || !sunset) return true;
  return at >= sunrise && at < sunset;
}

/** 当前时刻应对应的明暗主题 */
export function themeForSun(now, latitude, longitude) {
  return isDaylight(now, latitude, longitude) ? "light" : "dark";
}

/** 下一次昼/夜翻转的时刻（今天或明天的日出/日落），用于精确定时 */
export function nextSunTransition(now, latitude, longitude) {
  const at = new Date(now);
  const today = sunTimes(at, latitude, longitude);
  const tomorrow = sunTimes(new Date(at.getTime() + DAY_MS), latitude, longitude);
  const candidates = [today.sunrise, today.sunset, tomorrow.sunrise, tomorrow.sunset]
    .filter(item => item instanceof Date && !Number.isNaN(item.getTime()))
    .filter(item => item.getTime() > at.getTime() + 1000)
    .sort((a, b) => a - b);
  return candidates[0] || null;
}

/**
 * 常用城市（含港澳台）坐标。经度差 1° 约等于 4 分钟日出差异，
 * 所以「按时区猜」在新疆、西藏一带会差出一个多小时，用户能选城市就选城市。
 */
export const CITIES = [
  { key: "beijing", label: "北京", lat: 39.9042, lng: 116.4074 },
  { key: "shanghai", label: "上海", lat: 31.2304, lng: 121.4737 },
  { key: "guangzhou", label: "广州", lat: 23.1291, lng: 113.2644 },
  { key: "shenzhen", label: "深圳", lat: 22.5431, lng: 114.0579 },
  { key: "wuhan", label: "武汉", lat: 30.5928, lng: 114.3055 },
  { key: "chengdu", label: "成都", lat: 30.5728, lng: 104.0668 },
  { key: "chongqing", label: "重庆", lat: 29.5630, lng: 106.5516 },
  { key: "xian", label: "西安", lat: 34.3416, lng: 108.9398 },
  { key: "hangzhou", label: "杭州", lat: 30.2741, lng: 120.1551 },
  { key: "nanjing", label: "南京", lat: 32.0603, lng: 118.7969 },
  { key: "tianjin", label: "天津", lat: 39.0842, lng: 117.2009 },
  { key: "zhengzhou", label: "郑州", lat: 34.7466, lng: 113.6254 },
  { key: "changsha", label: "长沙", lat: 28.2282, lng: 112.9388 },
  { key: "shenyang", label: "沈阳", lat: 41.8057, lng: 123.4315 },
  { key: "harbin", label: "哈尔滨", lat: 45.8038, lng: 126.5349 },
  { key: "kunming", label: "昆明", lat: 24.8801, lng: 102.8329 },
  { key: "guiyang", label: "贵阳", lat: 26.6470, lng: 106.6302 },
  { key: "fuzhou", label: "福州", lat: 26.0745, lng: 119.2965 },
  { key: "lanzhou", label: "兰州", lat: 36.0611, lng: 103.8343 },
  { key: "urumqi", label: "乌鲁木齐", lat: 43.8256, lng: 87.6168 },
  { key: "lhasa", label: "拉萨", lat: 29.6520, lng: 91.1721 },
  { key: "haikou", label: "海口", lat: 20.0442, lng: 110.1999 },
  { key: "hongkong", label: "中国香港", lat: 22.3193, lng: 114.1694 },
  { key: "macau", label: "中国澳门", lat: 22.1987, lng: 113.5439 },
  { key: "taipei", label: "中国台湾·台北", lat: 25.0330, lng: 121.5654 }
];

/** 时区 → 代表城市，用户没选城市时的兜底（只影响日出日落误差，不影响功能） */
const TIME_ZONE_CITIES = {
  "asia/shanghai": "shanghai",
  "asia/chongqing": "chongqing",
  "asia/harbin": "harbin",
  "asia/urumqi": "urumqi",
  "asia/hong_kong": "hongkong",
  "asia/macau": "macau",
  "asia/taipei": "taipei",
  "asia/tokyo": "beijing",
  "asia/seoul": "beijing",
  "asia/singapore": "guangzhou",
  "asia/kuala_lumpur": "guangzhou",
  "asia/bangkok": "kunming",
  "asia/dubai": "urumqi",
  "europe/london": "shanghai",
  "europe/paris": "shanghai",
  "europe/berlin": "shanghai",
  "america/new_york": "shanghai",
  "america/los_angeles": "shanghai",
  "australia/sydney": "guangzhou"
};

export function cityByKey(key) {
  return CITIES.find(item => item.key === key) || null;
}

/** 设备时区 → 代表城市（无法识别时按东八区上海估算） */
export function cityForTimeZone(timeZone) {
  const key = String(timeZone || "").toLowerCase();
  return cityByKey(TIME_ZONE_CITIES[key] || "shanghai") || CITIES[1];
}

/**
 * 统一解析「用哪里的坐标算日出日落」。
 * 优先级：用户选的城市 > 浏览器定位缓存 > 设备时区推断。
 */
export function resolveLocation({ cityKey, lat, lng, timeZone } = {}) {
  const city = cityByKey(cityKey);
  if (city) return { lat: city.lat, lng: city.lng, label: city.label, source: "city", cityKey: city.key };
  if (Number.isFinite(Number(lat)) && Number.isFinite(Number(lng)) && (Number(lat) !== 0 || Number(lng) !== 0)) {
    return { lat: Number(lat), lng: Number(lng), label: "当前位置", source: "geo", cityKey: "" };
  }
  const fallback = cityForTimeZone(timeZone);
  return { lat: fallback.lat, lng: fallback.lng, label: fallback.label, source: "timezone", cityKey: fallback.key };
}

/** HH:mm 显示 */
export function formatClock(value) {
  if (!(value instanceof Date) || Number.isNaN(value.getTime())) return "—";
  return `${String(value.getHours()).padStart(2, "0")}:${String(value.getMinutes()).padStart(2, "0")}`;
}
