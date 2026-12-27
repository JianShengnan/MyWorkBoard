import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { computeCardTilt, NEUTRAL_TILT } from './tactileTilt.js'

const frameSource = await readFile(new URL('./HomeWidgetFrame.vue', import.meta.url), 'utf8')

test('computeCardTilt clamps angles to subtle +/-3deg X and +/-3.5deg Y and computes glare percentage', () => {
  const rect = { left: 100, top: 200, width: 400, height: 200 }
  const center = computeCardTilt(300, 300, rect)
  assert.equal(center.rotateX, 0)
  assert.equal(center.rotateY, 0)
  assert.equal(center.glareX, 50)
  assert.equal(center.glareY, 50)

  const farCorner = computeCardTilt(9999, -9999, rect)
  assert.equal(farCorner.rotateX, 3)
  assert.equal(farCorner.rotateY, 3.5)
  assert.equal(farCorner.glareX, 100)
  assert.equal(farCorner.glareY, 0)
})

test('computeCardTilt returns NEUTRAL_TILT for zero-sized rect or reducedMotion', () => {
  assert.deepEqual(computeCardTilt(50, 50, { left: 0, top: 0, width: 0, height: 100 }), NEUTRAL_TILT)
  assert.deepEqual(computeCardTilt(250, 250, { left: 0, top: 0, width: 300, height: 200 }, { reducedMotion: true }), NEUTRAL_TILT)
})

test('HomeWidgetFrame supports card/anchor/tear variants, bookmark bar, and fixed 36px inset well', () => {
  assert.match(frameSource, /variant:\s*\{[\s\S]*default:\s*'card'/)
  assert.match(frameSource, /tone:\s*\{[\s\S]*default:\s*'accent'/)
  assert.match(frameSource, /name="well"/)
  assert.match(frameSource, /\.hw-well\s*\{[\s\S]*height:\s*36px/)
  assert.match(frameSource, /\.hw-well-inner[\s\S]*text-overflow:\s*ellipsis/)
  assert.match(frameSource, /\.hw-bookmark\s*\{/)
  assert.match(frameSource, /\.hw\.is-tear\s*\{/)
  assert.match(frameSource, /\.hw\.is-anchor\s*\{/)
})
