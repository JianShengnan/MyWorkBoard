export const NEUTRAL_TILT = Object.freeze({
  rotateX: 0,
  rotateY: 0,
  glareX: 80,
  glareY: 20,
  transform: ''
})

function clamp01(value) {
  if (!Number.isFinite(value)) return 0.5
  return Math.max(0, Math.min(1, value))
}

/**
 * 计算深色锚点卡的受限 3D 透视倾角与光标反光百分比坐标。
 * 任何零尺寸容器或开启 prefers-reduced-motion 时直接回退中性态。
 */
export function computeCardTilt(clientX, clientY, rect, options = {}) {
  const { maxX = 3, maxY = 3.5, reducedMotion = false } = options
  if (reducedMotion || !rect || !Number.isFinite(rect.width) || !Number.isFinite(rect.height) || rect.width <= 0 || rect.height <= 0) {
    return NEUTRAL_TILT
  }
  const x = clamp01((clientX - rect.left) / rect.width)
  const y = clamp01((clientY - rect.top) / rect.height)
  const rotateX = Number(((0.5 - y) * maxX * 2).toFixed(2))
  const rotateY = Number(((x - 0.5) * maxY * 2).toFixed(2))
  const glareX = Math.round(x * 100)
  const glareY = Math.round(y * 100)
  return {
    rotateX,
    rotateY,
    glareX,
    glareY,
    transform: `rotateX(${rotateX}deg) rotateY(${rotateY}deg) translateY(-2px)`
  }
}
