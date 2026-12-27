import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

const app = await readFile(new URL('../App.vue', import.meta.url), 'utf8')
const theme = await readFile(new URL('../styles/theme.css', import.meta.url), 'utf8')

test('App.vue topbar action buttons preserve aria-label and wrap labels for zero-shift horizontal reveal', () => {
  assert.match(app, /<header ref="topbarRef" class="workspace-topbar"/)
  assert.match(app, /class="top-label-wrap"[\s\S]*class="top-label"/)
  for (const label of ['任务提醒', '审批中心', '报表', '通知面板', '工具箱', '设置']) {
    assert.ok(app.includes(`aria-label="${label}"`), `missing aria-label ${label}`)
  }
})

test('theme.css styles desktop topbar buttons as 3D keycaps with horizontal hover & focus-visible reveal and reduced-motion guard', () => {
  assert.match(theme, /\.workspace-top-actions \.top-text-button:not\(\.focus-mini\)[\s\S]*--btn-lip/)
  assert.match(theme, /\.top-label-wrap[\s\S]*grid-template-columns:\s*0fr/)
  assert.match(theme, /:hover \.top-label-wrap[\s\S]*:focus-visible \.top-label-wrap[\s\S]*grid-template-columns:\s*1fr/)
  assert.match(theme, /@media \(prefers-reduced-motion:reduce\)[\s\S]*\.top-label-wrap/)
})
