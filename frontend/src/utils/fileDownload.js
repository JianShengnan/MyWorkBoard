import { Capacitor } from '@capacitor/core'

function blobToBase64(blob) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onloadend = () => {
      const result = String(reader.result || '')
      const idx = result.indexOf(',')
      resolve(idx >= 0 ? result.slice(idx + 1) : result)
    }
    reader.onerror = () => reject(reader.error || new Error('Failed to read blob'))
    reader.readAsDataURL(blob)
  })
}

function safeFileName(name, fallback = 'export.bin') {
  const cleaned = String(name || '').replace(/[\\/:*?"<>|]/g, '-').trim()
  return cleaned || fallback
}

/**
 * 统一文件下载工具：
 * - Web / PWA：继续使用 ObjectURL + <a download>；
 * - Android / iOS Capacitor 原生壳：WebView 不支持 blob: URL 直接下载，
 *   改为通过 Filesystem 写入缓存并拉起系统 Share/保存面板。
 */
export async function downloadBlob(blob, filename) {
  const safeName = safeFileName(filename)
  if (typeof window !== 'undefined' && Capacitor.isNativePlatform()) {
    try {
      const [{ Filesystem, Directory }, { Share }] = await Promise.all([
        import('@capacitor/filesystem'),
        import('@capacitor/share')
      ])
      const base64Data = await blobToBase64(blob)
      const path = `exports/${Date.now()}-${safeName}`
      const saved = await Filesystem.writeFile({
        path,
        data: base64Data,
        directory: Directory.Cache,
        recursive: true
      })
      await Share.share({
        title: safeName,
        url: saved.uri,
        dialogTitle: `保存或分享 ${safeName}`
      })
      return true
    } catch (error) {
      // 用户主动取消分享面板不视为报错
      if (String(error?.message || '').toLowerCase().includes('cancel')) return false
      console.warn('[fileDownload] native share failed, falling back to anchor download:', error)
    }
  }

  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = safeName
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  return true
}

/**
 * 统一外部链接打开：严格校验协议白名单，避免 javascript:/data: XSS 及 noopener 返回 null 引发的同页劫持。
 */
export function isSafeHttpUrl(url, baseOrigin = typeof window !== 'undefined' ? window.location.origin : 'https://localhost') {
  if (!url) return false
  const target = String(url).trim()
  if (!target || target.startsWith('//')) return false
  try {
    const parsed = new URL(target, baseOrigin)
    return parsed.protocol === 'https:' || parsed.protocol === 'http:'
  } catch {
    return false
  }
}

export function openExternalUrl(url) {
  if (!url || typeof window === 'undefined') return false
  const target = String(url).trim()
  if (!isSafeHttpUrl(target, window.location.origin)) return false
  const parsed = new URL(target, window.location.origin)
  if (parsed.origin === window.location.origin && !target.startsWith('http://') && !target.startsWith('https://')) {
    window.location.assign(parsed.href)
    return true
  }
  const anchor = document.createElement('a')
  anchor.href = parsed.href
  anchor.target = '_blank'
  anchor.rel = 'noopener noreferrer'
  anchor.style.display = 'none'
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  return true
}
