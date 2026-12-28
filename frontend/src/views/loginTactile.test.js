import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const srcDir = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const read = rel => readFileSync(resolve(srcDir, rel), 'utf8')

const loginView = read('views/LoginView.vue')
const themeCss = read('styles/theme.css')
const authStart = themeCss.indexOf('/* ---------- 12. 登录页 (Login) ---------- */')
const authEnd = themeCss.indexOf('/* ---------- 13. 对话框 ---------- */', authStart)
const authSection = themeCss.slice(authStart, authEnd)

test('登录页移除冗余英文眉标与 emoji，统一 Lucide 图标与轻拟物品牌标', () => {
  assert.doesNotMatch(loginView, /PERSONAL WORKSPACE|YOUR PRIVATE SPACE/)
  assert.doesNotMatch(loginView, /☀|☾/)
  assert.match(loginView, /from 'lucide-vue-next'/)
  assert.match(loginView, /<Sun\b/)
  assert.match(loginView, /<Moon\b/)
  assert.match(loginView, /class="auth-brand-mark"/)
  assert.match(loginView, /欢迎回来/)
  assert.match(loginView, /autocomplete="username"/)
  assert.match(loginView, /role="alert"/)
  assert.match(loginView, /store\.toggleTheme\(\)/)
})

test('登录页样式使用轻拟物画布、陶瓷卡片、凹槽输入与主题键帽并去除杂纹与硬编码错误底色', () => {
  assert.ok(authStart !== -1 && authEnd > authStart, 'auth CSS section should exist')
  assert.doesNotMatch(authSection, /repeating-linear-gradient/)
  assert.doesNotMatch(authSection, /#fef2f2/i)
  assert.match(authSection, /\.auth-shell\s*\{[\s\S]*?var\(--canvas-grad/)
  assert.match(authSection, /\.auth-theme-toggle\s*\{[\s\S]*?var\(--btn-surface-top[\s\S]*?var\(--btn-lip/)
  assert.match(authSection, /\.auth-card\s*\{[\s\S]*?var\(--surface-top[\s\S]*?var\(--card-radius[\s\S]*?var\(--card-shadow/)
  assert.match(authSection, /\.auth-features\s+span\s*\{[\s\S]*?var\(--tactile-accent-soft\)/)
  assert.match(authSection, /\.auth-form\s+input\s*\{[\s\S]*?var\(--well-bg\)[\s\S]*?var\(--well-shadow\)/)
  assert.match(authSection, /prefers-reduced-motion:\s*reduce/)
})
