import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

const tailwindCss = await readFile(new URL('./tailwind.css', import.meta.url), 'utf8')
const themeCss = await readFile(new URL('./theme.css', import.meta.url), 'utf8')

test('tailwind.css defines warm-stone terracotta light & dark defaults plus celadon & indigo palettes', () => {
  assert.match(tailwindCss, /--paper:\s*#eae6de/i)
  assert.match(tailwindCss, /--accent:\s*#b85d3b/i)
  assert.match(tailwindCss, /--anchor-bg:\s*#2b2722/i)
  assert.match(tailwindCss, /--well-bg:\s*#efebe2/i)
  assert.match(tailwindCss, /--accent-lip:\s*#7d391f/i)
  assert.match(tailwindCss, /--ease-tactile:\s*cubic-bezier\(0\.22,\s*1,\s*0\.36,\s*1\)/)
  assert.match(tailwindCss, /html\.dark[\s\S]*--paper:\s*#131412/i)
  assert.match(tailwindCss, /html\.dark[\s\S]*--accent:\s*#dc8665/i)
  assert.match(tailwindCss, /html\[data-palette="celadon"\][\s\S]*--accent:\s*#2d6a54/i)
  assert.match(tailwindCss, /html\[data-palette="indigo"\][\s\S]*--accent:\s*#355c9a/i)
  for (let i = 1; i <= 5; i += 1) {
    assert.match(tailwindCss, new RegExp(`--cat-${i}-bg:`))
    assert.match(tailwindCss, new RegExp(`--cat-${i}-fg:`))
  }
})

test('theme.css upgrades buttons to tactile 3D keycaps, inputs to inset wells, and preserves protected tokens', () => {
  assert.match(themeCss, /\.editorial-serif\s*\{/)
  assert.match(themeCss, /\.ui-button\.variant-primary[\s\S]*--accent-lip/)
  assert.match(themeCss, /\.ui-button:active:not\(:disabled\)[\s\S]*translateY\(/)
  assert.match(themeCss, /\.ui-input[\s\S]*var\(--well-bg\)/)
  // Protected assertions required by existing tests
  assert.match(themeCss, /--app-topbar-h:\s*64px/)
  assert.match(themeCss, /--app-bottombar-h:\s*56px/)
  assert.match(themeCss, /--priority-high:\s*#e34d59;/)
  assert.match(themeCss, /workspace-topbar\.task-domain-topbar \{ display:none; \}/)
})
