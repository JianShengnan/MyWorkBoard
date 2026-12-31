import { Capacitor } from '@capacitor/core'

/**
 * 在 Capacitor 原生壳内同步 Android / iOS 系统状态栏背景与文字明暗；
 * Web / PWA 与 Node 单测环境直接静默跳过。
 */
export async function syncNativeStatusBar(darkMode) {
  if (typeof window === 'undefined' || !Capacitor.isNativePlatform()) return
  try {
    const { StatusBar, Style } = await import('@capacitor/status-bar')
    await StatusBar.setOverlaysWebView({ overlay: false }).catch(() => {})
    await StatusBar.setBackgroundColor({ color: darkMode ? '#14171c' : '#f7f5f1' }).catch(() => {})
    // Style.Dark = 浅色文字（适配深色背景）；Style.Light = 深色文字（适配浅色背景）
    await StatusBar.setStyle({ style: darkMode ? Style.Dark : Style.Light }).catch(() => {})
  } catch {
    // 非原生环境或插件未就绪时忽略
  }
}
