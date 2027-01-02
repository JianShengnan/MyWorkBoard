import { defineStore } from 'pinia'
import {
  getWorktimeSettings,
  apiPutWorktimeSettings,
  apiPutWorktimeLunch,
  apiListWorktimeRecords,
  apiCreateWorktimeRecord,
  apiUpdateWorktimeRecord,
  apiDeleteWorktimeRecord
} from '../../packages/api-client/src/index.js'
import { createClientId } from '../utils/clientId.js'

export const DEFAULT_WORKTIME_SETTINGS = {
  workStart: '09:00',
  workEnd: '18:00',
  lunchMin: 90,
  daysPerMonth: 21.75,
  autoDays: true,
  salaryPre: 0,
  salaryPost: 0,
  basis: 'post',
  salaries: {}
}

function todayKey() {
  const date = new Date()
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}

function indexRecords(records = []) {
  return records.reduce((result, record) => {
    if (record?.date) result[record.date] = { ...record }
    return result
  }, {})
}

async function fetchAllRecords() {
  const limit = 200
  const records = []
  for (let offset = 0; ; offset += limit) {
    const page = await apiListWorktimeRecords({ limit, offset })
    records.push(...page)
    if (page.length < limit) return records
  }
}

let activeFetchPromise = null
let activeFetchEpoch = -1
let worktimeSessionEpoch = 0

export const useWorktimeStore = defineStore('worktime', {
  state: () => {
    const today = todayKey()
    return {
      settings: { ...DEFAULT_WORKTIME_SETTINGS },
      records: {},
      revision: 0,
      loaded: false,
      loading: false,
      punchDate: today,
      recMonth: today.slice(0, 7)
    }
  },
  actions: {
    async ensureLoaded() {
      if (this.loaded) return { settings: this.settings, records: this.records }
      return this.fetch()
    },
    async fetch() {
      if (activeFetchPromise && activeFetchEpoch === worktimeSessionEpoch) return activeFetchPromise
      const epoch = worktimeSessionEpoch
      this.loading = true
      const promise = (async () => {
        try {
          const [settings, records] = await Promise.all([
            getWorktimeSettings(),
            fetchAllRecords()
          ])
          if (epoch !== worktimeSessionEpoch) return { settings: this.settings, records: this.records }
          this.settings = { ...DEFAULT_WORKTIME_SETTINGS, ...(settings || {}) }
          this.records = indexRecords(records)
          this.revision = Number(this.settings.revision || 0)
          this.loaded = true
          return { settings: this.settings, records: this.records }
        } finally {
          if (epoch === worktimeSessionEpoch) {
            this.loading = false
            if (activeFetchPromise === promise) activeFetchPromise = null
          }
        }
      })()
      activeFetchEpoch = epoch
      activeFetchPromise = promise
      return promise
    },
    /**
     * 跨天时把「默认打卡日」推进到新的一天。
     * 只在用户没有手动切到别的日期时才改（punchDate 仍等于昨天），
     * 避免把正在翻看历史记录的人拽回今天。
     */
    rollDefaultDay(previousKey, nextKey) {
      if (previousKey && this.punchDate === previousKey) this.punchDate = nextKey
    },
    async saveSettings(payload) {
      const submitted = { ...this.settings, ...(payload || {}) }
      const result = await apiPutWorktimeSettings(submitted, this.settings.revision)
      this.settings = result || {}
      this.revision = Number(this.settings.revision || 0)
      return result
    },
    async saveLunchSettings(payload) {
      const result = await apiPutWorktimeLunch(payload, this.settings.revision)
      this.settings = { ...DEFAULT_WORKTIME_SETTINGS, ...(result?.settings || this.settings) }
      this.revision = Number(this.settings.revision || 0)
      await this.fetch()
      return result
    },
    async saveRecord(payload) {
      const current = this.records[payload?.date]
      const result = current
        ? await apiUpdateWorktimeRecord(current.id, payload, current.revision)
        : await apiCreateWorktimeRecord(payload, createClientId())
      if (result?.date) this.records[result.date] = { ...result }
      return result
    },
    async deleteRecord(date) {
      const current = this.records[date]
      if (!current?.id) return
      const result = await apiDeleteWorktimeRecord(current.id, current.revision)
      delete this.records[date]
      return result
    },
    async clearResources(defaultSettings = {}) {
      for (const date of Object.keys(this.records)) await this.deleteRecord(date)
      await this.saveSettings({ ...DEFAULT_WORKTIME_SETTINGS, ...defaultSettings })
      return { settings: this.settings, records: this.records }
    },
    async importResources(payload = {}) {
      // 先写入新设置和记录，全部成功后再删除不在导入集中的旧记录，避免中途网络失败导致历史清空。
      const incomingEntries = Object.entries(payload.records || {})
      const incomingDates = new Set(incomingEntries.map(([date]) => date))
      await this.saveSettings({ ...DEFAULT_WORKTIME_SETTINGS, ...(payload.settings || {}) })
      for (const [date, record] of incomingEntries) {
        await this.saveRecord({ ...record, date })
      }
      for (const date of Object.keys(this.records)) {
        if (!incomingDates.has(date)) await this.deleteRecord(date)
      }
      return { settings: this.settings, records: this.records }
    },
    reset() {
      const today = todayKey()
      worktimeSessionEpoch += 1
      activeFetchEpoch = -1
      activeFetchPromise = null
      this.settings = { ...DEFAULT_WORKTIME_SETTINGS }
      this.records = {}
      this.revision = 0
      this.loaded = false
      this.loading = false
      this.punchDate = today
      this.recMonth = today.slice(0, 7)
    }
  }
})
