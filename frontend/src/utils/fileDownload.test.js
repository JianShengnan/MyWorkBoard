import test from 'node:test'
import assert from 'node:assert/strict'
import { isSafeHttpUrl } from './fileDownload.js'

test('isSafeHttpUrl allows http, https, and same-origin relative paths', () => {
  assert.equal(isSafeHttpUrl('https://example.com/path?a=1', 'https://app.local'), true)
  assert.equal(isSafeHttpUrl('http://example.com', 'https://app.local'), true)
  assert.equal(isSafeHttpUrl('/tasks/today', 'https://app.local'), true)
})

test('isSafeHttpUrl rejects dangerous schemes and protocol-relative URLs', () => {
  assert.equal(isSafeHttpUrl('javascript:alert(1)', 'https://app.local'), false)
  assert.equal(isSafeHttpUrl('JAVASCRIPT:alert(1)', 'https://app.local'), false)
  assert.equal(isSafeHttpUrl('data:text/html,<script>alert(1)</script>', 'https://app.local'), false)
  assert.equal(isSafeHttpUrl('vbscript:msgbox(1)', 'https://app.local'), false)
  assert.equal(isSafeHttpUrl('//evil.example/path', 'https://app.local'), false)
  assert.equal(isSafeHttpUrl('', 'https://app.local'), false)
})
