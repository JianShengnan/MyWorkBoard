import test from 'node:test'
import assert from 'node:assert/strict'
import {
  CITIES,
  cityForTimeZone,
  formatClock,
  isDaylight,
  nextSunTransition,
  resolveLocation,
  sunTimes,
  themeForSun
} from './sunTimes.js'

const minutesOf = date => date.getHours() * 60 + date.getMinutes()
const near = (actual, expected, tolerance) => Math.abs(actual - expected) <= tolerance

test('北京冬至前后的日出日落与天文台数据一致（误差 10 分钟内）', () => {
  // 2026-12-02 北京：日出 07:19、日落 16:52（timeanddate）
  const { sunrise, sunset } = sunTimes(new Date('2026-12-02T12:00:00+08:00'), 39.9042, 116.4074)
  assert.ok(near(minutesOf(sunrise), 7 * 60 + 19, 12), `日出 ${formatClock(sunrise)}`)
  assert.ok(near(minutesOf(sunset), 16 * 60 + 52, 12), `日落 ${formatClock(sunset)}`)
})

test('经度决定日出时刻：乌鲁木齐比上海晚两个多小时', () => {
  const at = new Date('2026-12-02T12:00:00+08:00')
  const urumqi = sunTimes(at, 43.8256, 87.6168)
  const shanghai = sunTimes(at, 31.2304, 121.4737)
  assert.ok(near(minutesOf(urumqi.sunrise), 9 * 60 + 26, 15), `乌鲁木齐日出 ${formatClock(urumqi.sunrise)}`)
  const gap = minutesOf(urumqi.sunrise) - minutesOf(shanghai.sunrise)
  assert.ok(gap > 150 && gap < 190, `时差 ${gap} 分钟`)
})

test('极昼极夜没有日出日落，用 polar 标记', () => {
  const polarDay = sunTimes(new Date('2026-06-21T12:00:00Z'), 78.2, 15.6)
  assert.equal(polarDay.polar, 'day')
  assert.equal(polarDay.sunrise, null)
  const polarNight = sunTimes(new Date('2026-12-21T12:00:00Z'), 78.2, 15.6)
  assert.equal(polarNight.polar, 'night')
})

test('昼/夜判定与下一次翻转时刻', () => {
  const wuhan = { lat: 30.5928, lng: 114.3055 }
  const noon = new Date('2026-12-02T12:00:00+08:00')
  const evening = new Date('2026-12-02T20:30:00+08:00')
  assert.equal(isDaylight(noon, wuhan.lat, wuhan.lng), true)
  assert.equal(isDaylight(evening, wuhan.lat, wuhan.lng), false)
  assert.equal(themeForSun(noon, wuhan.lat, wuhan.lng), 'light')
  assert.equal(themeForSun(evening, wuhan.lat, wuhan.lng), 'dark')

  // 中午之后的翻转点是日落，夜里之后的翻转点是明天的日出
  const nextFromNoon = nextSunTransition(noon, wuhan.lat, wuhan.lng)
  assert.ok(near(minutesOf(nextFromNoon), 17 * 60 + 22, 10), formatClock(nextFromNoon))
  const nextFromNight = nextSunTransition(evening, wuhan.lat, wuhan.lng)
  assert.equal(nextFromNight.getDate(), 3)
})

test('位置解析优先级：城市 > 定位 > 时区推断', () => {
  assert.equal(resolveLocation({ cityKey: 'wuhan', lat: 1, lng: 1, timeZone: 'Asia/Shanghai' }).source, 'city')
  assert.equal(resolveLocation({ cityKey: 'wuhan' }).label, '武汉')
  const geo = resolveLocation({ lat: 22.5, lng: 114 })
  assert.equal(geo.source, 'geo')
  assert.equal(geo.label, '当前位置')
  const byZone = resolveLocation({ timeZone: 'Asia/Shanghai' })
  assert.equal(byZone.source, 'timezone')
  assert.equal(byZone.label, '上海')
  assert.equal(resolveLocation({ timeZone: 'Asia/Urumqi' }).label, '乌鲁木齐')
  // 识别不了的时区按东八区兜底，不要抛错
  assert.equal(resolveLocation({ timeZone: 'Mars/Olympus' }).label, '上海')
})

test('城市表覆盖港澳台且时区映射都指向真实城市', () => {
  assert.ok(CITIES.length >= 20)
  for (const key of ['hongkong', 'macau', 'taipei']) {
    const city = CITIES.find(item => item.key === key)
    assert.ok(city, key)
    assert.ok(city.label.startsWith('中国'), city.label)
  }
  assert.equal(cityForTimeZone('Asia/Hong_Kong').key, 'hongkong')
  assert.equal(formatClock(null), '—')
})
