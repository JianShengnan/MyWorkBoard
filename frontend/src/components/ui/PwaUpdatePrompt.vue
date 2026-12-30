<template>
  <transition name="pwa-toast">
    <aside v-if="needRefresh" class="pwa-update-banner" role="status" aria-live="polite">
      <span class="pwa-update-text">发现新版本，更新后即可生效</span>
      <div class="pwa-update-actions">
        <button class="pwa-update-btn primary" type="button" @click="applyUpdate">立即更新</button>
        <button class="pwa-update-btn" type="button" @click="dismiss">稍后</button>
      </div>
    </aside>
  </transition>
</template>

<script setup>
import { onBeforeUnmount } from 'vue'
import { useRegisterSW } from 'virtual:pwa-register/vue'

const UPDATE_CHECK_INTERVAL_MS = 60 * 60 * 1000
let updateTimer = null
let visibilityHandler = null

const { needRefresh, updateServiceWorker } = useRegisterSW({
  onRegisteredSW(_swUrl, registration) {
    if (!registration) return
    const check = () => {
      if (typeof navigator !== 'undefined' && navigator.onLine === false) return
      registration.update().catch(() => {})
    }
    updateTimer = window.setInterval(check, UPDATE_CHECK_INTERVAL_MS)
    visibilityHandler = () => {
      if (!document.hidden) check()
    }
    document.addEventListener('visibilitychange', visibilityHandler)
  }
})

function applyUpdate() {
  updateServiceWorker(true)
}

function dismiss() {
  needRefresh.value = false
}

onBeforeUnmount(() => {
  if (updateTimer) window.clearInterval(updateTimer)
  if (visibilityHandler) document.removeEventListener('visibilitychange', visibilityHandler)
})
</script>

<style scoped>
.pwa-update-banner {
  position: fixed;
  z-index: 95;
  left: 50%;
  bottom: calc(max(var(--app-bottombar-h, 0px), env(safe-area-inset-bottom, 0px)) + 16px);
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 12px;
  max-width: calc(100vw - 24px);
  padding: 10px 14px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--card);
  color: var(--ink);
  box-shadow: 0 12px 32px rgba(20, 23, 28, 0.18);
  font-size: 13px;
}

.pwa-update-text {
  white-space: nowrap;
}

.pwa-update-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.pwa-update-btn {
  padding: 5px 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: transparent;
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.pwa-update-btn.primary {
  border-color: transparent;
  background: var(--accent);
  color: var(--paper);
}

.pwa-toast-enter-active,
.pwa-toast-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.pwa-toast-enter-from,
.pwa-toast-leave-to {
  opacity: 0;
  transform: translate(-50%, 10px);
}
</style>
