import { defineStore } from 'pinia'
import { apiLogout, apiRefresh, clearAccessToken, getHolidays } from '../../packages/api-client/src/index.js'
import { accountScopeFor } from '../utils/accountScope.js'
import { syncNativeStatusBar } from '../utils/nativeStatusBar.js'
import { nextSunTransition, resolveLocation, sunTimes, themeForSun } from '../utils/sunTimes.js'
import { useLedgerStore } from './ledger.js'
import { useWorktimeStore } from './worktime.js'
import { useTasksStore } from './tasks.js'
import { useQuitSmokingStore } from './quitSmoking.js'

const LS_THEME = 'st_theme'
const LS_ACCENT = 'st_accent'
const LS_OFFLINE_USER = 'st_offline_user_v1'
// 日出日落开关：缺省视为开启（新用户和老用户都直接进入自动模式，设置页可关掉）
const LS_SUN_AUTO = 'st_sun_auto'
const LS_SUN_CITY = 'st_sun_city'
const LS_SUN_GEO = 'st_sun_geo'
// 给 index.html 的首屏脚本用：记下今天的日出日落，避免夜里打开时先闪一帧亮色
const LS_SUN_CACHE = 'st_sun_cache'
const SUN_RECHECK_MS = 5 * 60 * 1000
let appSessionEpoch = 0
let sunThemeTimer = null
let sunListenersBound = false

function deviceTimeZone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || ''
  } catch {
    return ''
  }
}

function readSunPrefs() {
  const auto = localStorage.getItem(LS_SUN_AUTO) !== '0'
  const city = localStorage.getItem(LS_SUN_CITY) || ''
  let geo = null
  try {
    geo = JSON.parse(localStorage.getItem(LS_SUN_GEO) || 'null')
  } catch {
    geo = null
  }
  return { auto, city, geo }
}

function cacheSunForBoot(sun) {
  try {
    // 极昼极夜没有日出日落，不写缓存（首屏脚本会退回上次的明暗）
    if (!(sun?.sunrise > 0) || !(sun?.sunset > 0)) return
    localStorage.setItem(LS_SUN_CACHE, JSON.stringify({
      day: new Date(sun.sunrise).toDateString(),
      sunrise: sun.sunrise,
      sunset: sun.sunset
    }))
  } catch {
    // 隐私模式下写不进去不影响主流程
  }
}

function cacheOfflineUser(user) {
  if (typeof localStorage === 'undefined') return
  const scope = accountScopeFor(user)
  if (!scope) return
  localStorage.setItem(LS_OFFLINE_USER, JSON.stringify({
    id: user.id,
    username: user.username,
    nickname: user.nickname || '',
    authorities: Array.isArray(user.authorities) ? user.authorities : []
  }))
}

function readOfflineUser() {
  if (typeof localStorage === 'undefined') return null
  try {
    const user = JSON.parse(localStorage.getItem(LS_OFFLINE_USER) || 'null')
    return accountScopeFor(user) ? user : null
  } catch {
    localStorage.removeItem(LS_OFFLINE_USER)
    return null
  }
}

function clearOfflineUser() {
  if (typeof localStorage !== 'undefined') localStorage.removeItem(LS_OFFLINE_USER)
}

export const ACCENTS = {
  sun: { light: '#1d1d21', dark: '#ffd85a', soft: '#fff7dc', darkSoft: '#3a3422' },
  ocean: { light: '#137d80', dark: '#79e2dd', soft: '#e9f8f6', darkSoft: '#173b3c' },
  forest: { light: '#2f7653', dark: '#9bd39e', soft: '#eef6d9', darkSoft: '#22392c' },
  berry: { light: '#a94771', dark: '#f09abd', soft: '#fff1cf', darkSoft: '#442735' },
  night: { light: '#e8edf5', dark: '#e8edf5', soft: '#252c37', darkSoft: '#252c37' }
}

const LEGACY_ACCENTS = { green: 'forest', blue: 'ocean', plum: 'berry', rust: 'sun' }

export const useAppStore = defineStore('app', {
  state: () => ({
    holidays: {},                    // { "YYYY-MM-DD": {name, off} } 法定节假日/调休
    _holYears: {},                   // 已加载年份 -> 数据来源
    _holReq: {},                     // 进行中的年份请求（防重复）
    dbMode: false,                   // 本地服务（数据库）可用
    theme: 'light',
    themeAuto: true,                 // 跟随日出日落自动切换
    sun: { sunrise: 0, sunset: 0, cityKey: '', label: '', source: '' },
    accent: 'sun',
    ready: false,                    // 初始化完成
    authUser: null,
    accountScope: '',
    authRequired: false,
    offlineSession: false
  }),

  actions: {
    /* ---------- 主题 ---------- */
    /**
     * 解析当前应该用哪套配色：
     * - 跟随日出日落（默认）：按所选城市/设备时区取经纬度，白天亮色、夜里暗色；
     * - 手动：用 localStorage 里存的 light / dark。
     * 返回的 sun 同时给设置页显示「日出 07:04 · 日落 17:22」。
     */
    resolveTheme() {
      const { auto, city, geo } = readSunPrefs()
      const at = new Date()
      const location = resolveLocation({ cityKey: city, lat: geo?.lat, lng: geo?.lng, timeZone: deviceTimeZone() })
      const times = sunTimes(at, location.lat, location.lng)
      const manual = localStorage.getItem(LS_THEME) === 'dark' ? 'dark' : localStorage.getItem(LS_THEME) === 'light'
        ? 'light'
        : (window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')
      return {
        auto,
        theme: auto ? themeForSun(at, location.lat, location.lng) : manual,
        sun: {
          sunrise: times.sunrise ? times.sunrise.getTime() : 0,
          sunset: times.sunset ? times.sunset.getTime() : 0,
          label: location.label,
          source: location.source,
          cityKey: location.cityKey,
          polar: times.polar || ''
        },
        location
      }
    },
    applyTheme() {
      const resolved = this.resolveTheme()
      const theme = resolved.theme
      const storedAccent = localStorage.getItem(LS_ACCENT)
      const accent = ACCENTS[storedAccent] ? storedAccent : (LEGACY_ACCENTS[storedAccent] || 'sun')
      this.theme = theme
      this.themeAuto = resolved.auto
      this.sun = resolved.sun
      this.accent = accent
      const root = document.documentElement
      root.classList.toggle('dark', theme === 'dark')
      root.classList.toggle('light', theme !== 'dark')
      if (root.dataset) root.dataset.theme = accent
      else root.setAttribute?.('data-theme', accent)
      const palette = ACCENTS[accent]
      const darkMode = theme === 'dark'
      root.style.setProperty('--accent', darkMode ? palette.dark : palette.light)
      root.style.setProperty('--accent-soft', darkMode ? palette.darkSoft : palette.soft)
      root.style.setProperty('--up', darkMode ? palette.dark : palette.light)
      root.style.setProperty('--secondary', darkMode ? palette.darkSoft : palette.soft)
      const mc = document.querySelector('meta[name="theme-color"]')
      if (mc) mc.content = darkMode ? '#14171c' : '#f7f5f1'
      void syncNativeStatusBar(darkMode)
      localStorage.setItem(LS_THEME, theme)
      localStorage.setItem(LS_ACCENT, accent)
      if (resolved.auto) {
        cacheSunForBoot(resolved.sun)
        this.armSunThemeTimer(resolved.location)
      } else {
        this.clearSunThemeTimer()
      }
    },
    /** 只在「明暗真的变了」时才重刷，避免每 5 分钟白重绘一次图表 */
    checkSunTheme() {
      if (!this.themeAuto) return
      const resolved = this.resolveTheme()
      if (resolved.theme !== this.theme) this.applyTheme()
      else this.armSunThemeTimer(resolved.location)
    },
    armSunThemeTimer(location) {
      if (typeof window === "undefined" || typeof window.setTimeout !== "function") return
      window.clearTimeout(sunThemeTimer)
      const at = new Date()
      const next = nextSunTransition(at, location.lat, location.lng)
      // 定到日出/日落那一刻，但最多隔 5 分钟复核一次：改系统时间、换城市、设备休眠都能兜住
      const until = next ? next.getTime() - at.getTime() + 1000 : SUN_RECHECK_MS
      sunThemeTimer = window.setTimeout(() => this.checkSunTheme(), Math.max(5000, Math.min(until, SUN_RECHECK_MS)))
      if (!sunListenersBound) {
        sunListenersBound = true
        document.addEventListener('visibilitychange', () => { if (!document.hidden) this.checkSunTheme() })
        window.addEventListener('focus', () => this.checkSunTheme())
      }
    },
    clearSunThemeTimer() {
      if (typeof window !== 'undefined' && typeof window.clearTimeout === 'function') window.clearTimeout(sunThemeTimer)
      sunThemeTimer = null
    },
    setThemeAuto(auto) {
      localStorage.setItem(LS_SUN_AUTO, auto ? '1' : '0')
      this.applyTheme()
    },
    setSunCity(cityKey) {
      if (cityKey) localStorage.setItem(LS_SUN_CITY, cityKey)
      else localStorage.removeItem(LS_SUN_CITY)
      // 选了城市就不再依赖定位结果
      localStorage.removeItem(LS_SUN_GEO)
      this.applyTheme()
    },
    /** 浏览器定位只在 https / localhost 可用，失败要能明确告诉用户改选城市 */
    async useDeviceLocation() {
      if (typeof navigator === 'undefined' || !navigator.geolocation) {
        throw new Error('当前环境不支持定位（需要 HTTPS），请直接选择城市')
      }
      const position = await new Promise((resolve, reject) => {
        navigator.geolocation.getCurrentPosition(resolve, reject, { timeout: 8000, maximumAge: 10 * 60 * 1000 })
      })
      localStorage.setItem(LS_SUN_GEO, JSON.stringify({ lat: position.coords.latitude, lng: position.coords.longitude }))
      localStorage.removeItem(LS_SUN_CITY)
      this.applyTheme()
    },
    toggleTheme() {
      // 点击顶栏按钮 = 接管此刻的明暗，并关闭自动（否则点了也马上被日出日落改回去）
      const next = this.theme === 'dark' ? 'light' : 'dark'
      localStorage.setItem(LS_SUN_AUTO, '0')
      this.themeAuto = false
      localStorage.setItem(LS_THEME, next)
      this.applyTheme()
    },
    /** 明确指定明暗（设置页的两段按钮用），点「当前已是的那档」不该反跳 */
    setTheme(next) {
      if (next !== 'light' && next !== 'dark') return
      localStorage.setItem(LS_SUN_AUTO, '0')
      this.themeAuto = false
      localStorage.setItem(LS_THEME, next)
      this.applyTheme()
    },
    setAccent(name) {
      if (!ACCENTS[name]) return
      this.accent = name
      localStorage.setItem(LS_ACCENT, name)
      this.applyTheme()
    },

    async connectDb() {
      if (!this.authUser || !this.accountScope) {
        this.authRequired = true
        this.dbMode = false
        return
      }
      const epoch = appSessionEpoch
      const scope = this.accountScope
      try {
        await useWorktimeStore().ensureLoaded()
        if (epoch !== appSessionEpoch || scope !== this.accountScope) return
        this.dbMode = true
        this.authRequired = false
      } catch (e) {
        if (epoch !== appSessionEpoch || scope !== this.accountScope) return
        this.authRequired = e.response?.status === 401
        this.dbMode = false
      }
    },

    async completeLogin(user) {
      const scope = accountScopeFor(user)
      if (!scope) throw new Error('登录响应缺少用户身份信息')
      if (scope !== this.accountScope) appSessionEpoch += 1
      cacheOfflineUser(user)
      this.authUser = user || null
      this.accountScope = scope
      this.authRequired = false
      this.offlineSession = false
      this.dbMode = true
      useWorktimeStore().reset()
      useQuitSmokingStore().reset()
      await Promise.all([
        useLedgerStore().switchUser(user),
        useTasksStore().switchUser(user)
      ])
    },

    async restoreOfflineSession() {
      const user = readOfflineUser()
      if (!user) return false
      const scope = accountScopeFor(user)
      if (scope !== this.accountScope) appSessionEpoch += 1
      this.authUser = user
      this.accountScope = scope
      this.authRequired = false
      this.offlineSession = true
      this.dbMode = false
      useWorktimeStore().reset()
      useQuitSmokingStore().reset()
      await Promise.all([
        useLedgerStore().switchUser(user),
        useTasksStore().switchUser(user)
      ])
      return true
    },

    async logout() {
      appSessionEpoch += 1
      try {
        await apiLogout()
      } catch (e) {
        // 服务端退出失败也必须清理本地认证态和用户数据。
      } finally {
        clearAccessToken()
        clearOfflineUser()
        await useLedgerStore().clearSession()
        await useTasksStore().clearSession()
        useWorktimeStore().reset()
        useQuitSmokingStore().reset()
        this.authUser = null
        this.accountScope = ''
        this.authRequired = true
        this.offlineSession = false
        this.dbMode = false
      }
    },

    /* ---------- 节假日数据 ---------- */
    async ensureHolidays(year) {
      if (!year || this._holYears[year]) return
      if (!this._holReq[year]) {
        this._holReq[year] = getHolidays(year)
          .then(res => {
            Object.assign(this.holidays, res.days || {})
            this._holYears[year] = res.source || 'ok'
          })
          .catch(() => { /* 加载失败允许下次重试 */ })
          .finally(() => { delete this._holReq[year] })
      }
      return this._holReq[year]
    },

    async init() {
      if (this.ready) return
      this.applyTheme()
      if (!readOfflineUser()) {
        this.authRequired = true
        this.ready = true
        this.ensureHolidays(new Date().getFullYear())
        return
      }
      try {
        const session = await apiRefresh()
        await this.completeLogin(session.user)
      } catch (e) {
        if (typeof navigator !== 'undefined' && navigator.onLine === false && await this.restoreOfflineSession()) {
          this.ensureHolidays(new Date().getFullYear())
          this.ready = true
          return
        }
        clearAccessToken()
        clearOfflineUser()
        await useLedgerStore().clearSession()
        await useTasksStore().clearSession()
        useWorktimeStore().reset()
        useQuitSmokingStore().reset()
        this.authUser = null
        this.accountScope = ''
        this.authRequired = true
        this.offlineSession = false
        this.dbMode = false
      }
      // 节假日数据失败不阻塞主流程
      this.ensureHolidays(new Date().getFullYear())
      this.ready = true
    }
  }
})
