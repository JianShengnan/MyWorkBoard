import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const srcDir = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const read = rel => readFileSync(resolve(srcDir, rel), 'utf8')

const settingsView = read('views/SettingsView.vue')
const agentEntry = read('components/settings/AgentEntrySettings.vue')
const pushPane = read('components/settings/SettingsPushPane.vue')
const calPane = read('components/settings/SettingsCalendarPane.vue')
const deskView = read('views/DeskNotifyView.vue')
const toolsView = read('views/ToolsView.vue')
const oauthView = read('views/McpOAuthConsentView.vue')
const mcpActionView = read('views/McpActionConfirmationView.vue')
const approvalsView = read('views/AgentApprovalsView.vue')
const themeCss = read('styles/theme.css')

test('设置页、通知面板与工具箱移除英文眉标并统一轻拟物令牌', () => {
  assert.doesNotMatch(settingsView, /MODULE \/ SYSTEM\.CONFIG|\/\/ SETTINGS/)
  assert.match(settingsView, /class="settings-page"/)
  assert.match(agentEntry, /var\(--surface-top/)
  assert.match(pushPane, /--accent:\s*var\(--tactile-accent/)
  assert.match(calPane, /var\(--well-bg\)/)
  assert.doesNotMatch(deskView, /#1D9E75|#BA7517|#E24B4A/)
  assert.match(deskView, /--accent:\s*var\(--tactile-accent/)
  assert.doesNotMatch(toolsView, /TOOLBOX/)
  assert.doesNotMatch(toolsView, /#c2410c/)
  assert.match(toolsView, /--accent:\s*var\(--tactile-accent/)
  assert.match(toolsView, /grid-template-columns:\s*repeat\(4,\s*minmax\(0,\s*1fr\)\)/)
})

test('授权、审批、外部确认与 Agent 对话保留安全边界并切换轻拟物令牌', () => {
  assert.doesNotMatch(oauthView, /#111|#199d55|#f2b84b|#d83b3b|#b42318/)
  assert.match(oauthView, /安全说明/)
  assert.match(oauthView, /var\(--surface-top/)
  assert.doesNotMatch(mcpActionView, /EXTERNAL AGENT \/ MCP/)
  assert.match(mcpActionView, /批准与提交严格分离/)
  assert.match(mcpActionView, /--accent:\s*var\(--tactile-accent/)
  assert.doesNotMatch(approvalsView, /HIGH-RISK ACTIONS/)
  assert.match(approvalsView, /R4 高风险/)
  assert.match(approvalsView, /--accent:\s*var\(--tactile-accent/)
  assert.match(themeCss, /\.settings-page\s*\{[\s\S]*?--accent:\s*var\(--tactile-accent/)
  assert.match(themeCss, /\.ai-chat-home\s*\{[\s\S]*?--accent:\s*var\(--tactile-accent/)
})
