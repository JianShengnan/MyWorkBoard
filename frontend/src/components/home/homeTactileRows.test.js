import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

const assets = await readFile(new URL('./HomeAssetsWidget.vue', import.meta.url), 'utf8')
const tasks = await readFile(new URL('./HomeTasksWidget.vue', import.meta.url), 'utf8')
const ledger = await readFile(new URL('./HomeLedgerWidget.vue', import.meta.url), 'utf8')

test('HomeAssetsWidget uses anchor variant with fixed 58px zero-jump flip slot', () => {
  assert.match(assets, /variant="anchor"/)
  assert.match(assets, /\.as-flip-slot\s*\{[\s\S]*height:\s*58px/)
  assert.match(assets, /editorial-serif/)
})

test('HomeTasksWidget locks row height to 44px, drives #well on hover/focus/click, and forbids row vertical expansion', () => {
  assert.match(tasks, /<template #well>/)
  assert.match(tasks, /height:\s*44px/)
  assert.match(tasks, /@mouseenter=/)
  assert.match(tasks, /@focusin=/)
  assert.doesNotMatch(tasks, /grid-template-rows:\s*0fr/)
  assert.match(tasks, /text-overflow:\s*ellipsis/)
})

test('HomeLedgerWidget locks row height to 44px, drives #well on hover/focus, and renders category icon badges', () => {
  assert.match(ledger, /<template #well>/)
  assert.match(ledger, /height:\s*44px/)
  assert.match(ledger, /@mouseenter=/)
  assert.match(ledger, /@focusin=/)
  assert.doesNotMatch(ledger, /grid-template-rows:\s*0fr/)
  assert.match(ledger, /--cat-[1-5]-bg|categoryTone/)
})

test('HomeView uses editorial-serif greeting, 18px grid gap, and tactile keycap header actions while preserving drag layout', async () => {
  const home = await readFile(new URL('../../views/HomeView.vue', import.meta.url), 'utf8')
  assert.match(home, /class="editorial-serif"/)
  assert.match(home, /gap:\s*18px/)
  assert.match(home, /home-keycap/)
  assert.match(home, /toggleEditing/)
  assert.match(home, /onDragStart/)
  assert.match(home, /onDrop/)
})

test('Lifestyle widgets use tear variant on HomeWidgetFrame', async () => {
  for (const file of ['HomePaydayWidget.vue', 'HomeHolidayWidget.vue', 'HomeCountdownWidget.vue', 'HomeQuitSmokingWidget.vue']) {
    const src = await readFile(new URL(`./${file}`, import.meta.url), 'utf8')
    assert.match(src, /variant="tear"/, `${file} should use variant="tear"`)
  }
})
