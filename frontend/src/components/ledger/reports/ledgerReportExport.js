import { downloadBlob } from '../../../utils/fileDownload.js'

function exportStyleText() {
  const rules = []
  for (const sheet of Array.from(document.styleSheets)) {
    try {
      for (const rule of Array.from(sheet.cssRules || [])) rules.push(rule.cssText)
    } catch {
      // Cross-origin stylesheets are not readable; the report still exports with local styles.
    }
  }
  const root = getComputedStyle(document.documentElement)
  const variables = []
  for (let index = 0; index < root.length; index += 1) {
    const name = root.item(index)
    if (name?.startsWith('--')) variables.push(`${name}:${root.getPropertyValue(name)};`)
  }
  return `:root{${variables.join('')}}${rules.join('\n')}`
}

function replaceCanvasesWithImages(source, clone) {
  const sourceCanvases = Array.from(source.querySelectorAll('canvas'))
  const cloneCanvases = Array.from(clone.querySelectorAll('canvas'))
  sourceCanvases.forEach((canvas, index) => {
    const image = document.createElement('img')
    image.src = canvas.toDataURL('image/png')
    image.width = canvas.width
    image.height = canvas.height
    image.style.cssText = `display:block;width:${canvas.clientWidth || canvas.width}px;height:${canvas.clientHeight || canvas.height}px;`
    cloneCanvases[index]?.replaceWith(image)
  })
}

function exportClone(source) {
  if (!source) throw new Error('报表内容尚未准备好')
  const clone = source.cloneNode(true)
  clone.querySelector('.report-heading-actions')?.remove()
  clone.querySelectorAll('.date-picker-popover,.report-library-popover').forEach(node => node.remove())
  replaceCanvasesWithImages(source, clone)
  const rect = source.getBoundingClientRect()
  const width = Math.max(1, Math.ceil(source.scrollWidth || rect.width))
  const height = Math.max(1, Math.ceil(source.scrollHeight || rect.height))
  return { clone, width, height, css: exportStyleText() }
}

function legacyColorValue(value) {
  return String(value || '').replace(/color\((?:srgb|display-p3)\s+([^\)]+)\)/gi, (_, channels) => {
    const parts = channels.trim().split(/[\s/]+/).filter(Boolean)
    if (parts.length < 3) return _
    const rgb = parts.slice(0, 3).map(part => {
      const number = Number(part)
      return `${Math.round(Math.max(0, Math.min(1, number)) * 255)}`
    })
    const alpha = parts[3] == null ? 1 : Number(parts[3])
    return alpha >= 0.999 ? `rgb(${rgb.join(',')})` : `rgba(${rgb.join(',')},${Math.max(0, Math.min(1, alpha))})`
  })
}

function exportStyleValue(value) {
  const normalized = legacyColorValue(value)
  return /(?:color\(|oklch\(|oklab\(|lch\(|lab\()/i.test(normalized) ? '' : normalized
}

async function renderFlatExport(clone, width, height, background) {
  const frame = document.createElement('iframe')
  frame.setAttribute('aria-hidden', 'true')
  frame.style.cssText = `position:absolute;left:-100000px;top:0;width:${width}px;height:${height}px;border:0;visibility:hidden;`
  document.body.appendChild(frame)
  try {
    const frameDocument = frame.contentDocument
    if (!frameDocument) throw new Error('无法创建导出画布')
    frameDocument.open()
    frameDocument.write('<!doctype html><html><head><meta charset="utf-8"></head><body></body></html>')
    frameDocument.close()
    frameDocument.documentElement.style.background = background
    frameDocument.body.style.cssText = `margin:0;width:${width}px;min-height:${height}px;background:${background};overflow:visible;`
    const root = frameDocument.importNode(clone, true)
    root.style.width = `${width}px`
    root.style.minHeight = `${height}px`
    frameDocument.body.appendChild(root)
    await new Promise(resolve => frame.contentWindow.requestAnimationFrame(() => frame.contentWindow.requestAnimationFrame(resolve)))
    const { default: html2canvas } = await import('html2canvas')
    return await html2canvas(root, {
      backgroundColor: background,
      scale: Math.min(2, window.devicePixelRatio || 1),
      useCORS: false,
      allowTaint: false,
      logging: false,
      scrollX: 0,
      scrollY: 0,
      windowWidth: width,
      windowHeight: height
    })
  } finally {
    frame.remove()
  }
}

export async function exportReportAsImage(source, filename) {
  await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
  if (!source) throw new Error('报表内容尚未准备好')
  const clone = source.cloneNode(true)
  clone.dataset.reportExport = 'flat'
  const sourceNodes = [source, ...source.querySelectorAll('*')]
  const cloneNodes = [clone, ...clone.querySelectorAll('*')]
  sourceNodes.forEach((node, index) => {
    const target = cloneNodes[index]
    if (!target) return
    const computed = getComputedStyle(node)
    target.style.cssText = Array.from(computed).filter(name => !name.startsWith('--')).map(name => {
      const value = exportStyleValue(computed.getPropertyValue(name))
      return value ? `${name}:${value};` : ''
    }).join('')
  })
  clone.querySelectorAll('.report-heading-actions,.date-picker-popover,.report-library-popover').forEach(node => node.remove())
  replaceCanvasesWithImages(source, clone)
  const rect = source.getBoundingClientRect()
  const width = Math.max(1, Math.ceil(source.scrollWidth || rect.width))
  const height = Math.max(1, Math.ceil(source.scrollHeight || rect.height))
  const background = getComputedStyle(document.documentElement).getPropertyValue('--paper').trim() || '#ffffff'
  const canvas = await renderFlatExport(clone, width, height, background)
  const blob = await new Promise(resolve => canvas.toBlob(resolve, 'image/png'))
  if (!blob) throw new Error('图片生成失败')
  void downloadBlob(blob, filename)
}

export async function exportReportAsPdf(source) {
  await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
  const payload = exportClone(source)
  const printWindow = window.open('', '_blank')
  if (!printWindow) throw new Error('浏览器阻止了打印窗口，请允许弹出窗口后重试')
  const markup = new XMLSerializer().serializeToString(payload.clone)
  printWindow.document.write(`<!doctype html><html><head><meta charset="utf-8"><title>账本报表 ${payload.width}x${payload.height}</title><style>${payload.css}@page{size:A4;margin:12mm}html,body{margin:0;background:#fff}body{padding:0}.ledger-reports{width:100%;max-width:none;overflow:visible}.report-tabbar,.report-heading-actions,.date-picker-anchor{display:none!important}.report-content-heading{margin-bottom:12px}</style></head><body>${markup}</body></html>`)
  printWindow.document.close()
  let printed = false
  const print = () => { if (printed) return; printed = true; printWindow.focus(); printWindow.print() }
  printWindow.addEventListener('load', print, { once: true })
  window.setTimeout(print, 500)
}
