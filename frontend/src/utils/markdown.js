import { marked } from 'marked'
import DOMPurify from 'dompurify'

let linkHookInstalled = false
function ensureSafeLinkHook() {
  if (linkHookInstalled || typeof DOMPurify?.addHook !== 'function') return
  linkHookInstalled = true
  DOMPurify.addHook('afterSanitizeAttributes', node => {
    if (node?.tagName === 'A' && node.getAttribute('href')) {
      node.setAttribute('target', '_blank')
      node.setAttribute('rel', 'noopener noreferrer')
    }
    if (node?.tagName === 'INPUT') {
      const type = String(node.getAttribute('type') || '').toLowerCase()
      if (type !== 'checkbox') node.remove()
      else node.setAttribute('disabled', '')
    }
  })
}

/**
 * Markdown → 安全 HTML。
 * breaks: true 让单个换行保留成 <br>；显式收紧标签与属性白名单，禁止 style 与危险表单元素。
 */
export function renderMarkdown(value) {
  try {
    ensureSafeLinkHook()
    return DOMPurify.sanitize(marked.parse(value || '', { async: false, breaks: true }), {
      FORBID_TAGS: ['form', 'textarea', 'select', 'option', 'button', 'iframe', 'object', 'embed', 'style'],
      FORBID_ATTR: ['style', 'formaction']
    })
  } catch {
    return `<p>${String(value || '').replace(/[&<>]/g, char => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' }[char]))}</p>`
  }
}

/**
 * 多行文档的只读渲染：围栏代码块整块渲染，普通行按块渲染并保留空行，与编辑器一致。
 */
export function renderMarkdownDocument(value) {
  const lines = String(value ?? '').split('\n')
  const blocks = []
  let fence = null
  for (const line of lines) {
    if (fence) {
      fence.push(line)
      if (/^```/.test(line.trim())) {
        blocks.push(renderMarkdown(fence.join('\n')))
        fence = null
      }
      continue
    }
    if (/^```/.test(line.trim())) {
      fence = [line]
      continue
    }
    blocks.push(line.trim() ? renderMarkdown(line) : '<p class="md-blank"></p>')
  }
  if (fence) blocks.push(renderMarkdown(fence.join('\n')))
  return blocks.join('')
}
