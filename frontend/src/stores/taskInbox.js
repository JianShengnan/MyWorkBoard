import { defineStore } from 'pinia'
import { apiClearTaskInbox, apiGetTaskInboxUnread, apiListTaskInbox, apiReadTaskInbox, apiStreamTaskInbox } from '../../packages/api-client/src/index.js'

let pollingTimer
let streamController
let reconnectTimer

export const useTaskInboxStore = defineStore('taskInbox', {
  state: () => ({ messages: [], unread: 0, overdue: 0, total: 0, loading: false, connected: false, error: '' }),
  actions: {
    async refreshUnreadOnly() {
      try {
        const count = await apiGetTaskInboxUnread()
        this.unread = count?.unread || 0
        this.overdue = count?.overdue || 0
        this.error = ''
      } catch {
        // 顶栏未读角标失败不阻断首屏
      }
    },
    async refresh(unreadOnly = false) {
      this.loading = true
      try {
        const [page, count] = await Promise.all([apiListTaskInbox({ unread: unreadOnly, page: 0, size: 100 }), apiGetTaskInboxUnread()])
        this.messages = page?.items || []
        this.total = page?.total || 0
        this.unread = count?.unread || 0
        this.overdue = count?.overdue || 0
        this.error = ''
      } catch (error) { this.error = error?.response?.data?.detail || error?.message || '提醒加载失败' }
      finally { this.loading = false }
    },
    connect() {
      if (typeof window === 'undefined' || streamController) return
      const controller = new AbortController()
      streamController = controller
      const scheduleReconnect = () => {
        if (controller.signal.aborted || streamController !== controller) return
        this.connected = false
        streamController = undefined
        if (!pollingTimer) pollingTimer = window.setInterval(() => this.refresh(), 30_000)
        clearTimeout(reconnectTimer)
        reconnectTimer = window.setTimeout(() => this.connect(), 30_000)
      }
      apiStreamTaskInbox(message => {
        const key = message?.publicId || message?.id
        if (key && this.messages.some(item => (item?.publicId || item?.id) === key)) return
        this.messages.unshift(message)
        if (this.messages.length > 200) this.messages.length = 200
        this.unread += 1
      }, () => {
        this.connected = true
        clearInterval(pollingTimer)
        pollingTimer = undefined
      }, controller.signal)
        .catch(() => {})
        .finally(scheduleReconnect)
    },
    disconnect() {
      streamController?.abort()
      streamController = undefined
      clearInterval(pollingTimer)
      clearTimeout(reconnectTimer)
      pollingTimer = undefined
      reconnectTimer = undefined
      this.reset()
    },
    reset() {
      this.messages = []
      this.unread = 0
      this.overdue = 0
      this.total = 0
      this.loading = false
      this.connected = false
      this.error = ''
    },
    async markRead(ids) { const count = await apiReadTaskInbox({ ids, all: false }); await this.refresh(); return count },
    async markAllRead() { await apiReadTaskInbox({ ids: [], all: true }); await this.refresh() },
    async clearRead() { await apiClearTaskInbox(); await this.refresh() }
  }
})
