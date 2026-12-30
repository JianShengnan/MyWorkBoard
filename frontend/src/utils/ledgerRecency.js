/**
 * 「最近流水」排序口径：录入表单的账户/分类/商家排序、默认账户推断都依赖它。
 *
 * 独立成纯模块是为了让 Pinia store 也能用同一份实现（以前只在组件层有，
 * 每个组件都各自对整本流水拷贝+排序一遍）。数组大时那是 8000+ 条的
 * `localeCompare` 排序，一次保存能触发好几次，直接卡住主线程。
 */

/**
 * 判断一条流水是否为转账的内部镜像行（TRANSFER_IN）。
 * 服务端列表接口始终过滤 TRANSFER_IN，客户端投影同样不应将其作为独立流水展示。
 */
export function isTransferMirror(item) {
  return String(item?.storedKind || '') === 'TRANSFER_IN'
}

/**
 * 校验本地缓存是否存在历史同步 bug 留下的转账重复条目（TRANSFER_IN 或同 transferGroupId 多条）。
 */
export function hasPoisonedTransferCache(transactions) {
  const seenGroups = new Set()
  for (const item of transactions || []) {
    if (!item || item.deleted) continue
    if (isTransferMirror(item)) return true
    const groupId = String(item.transferGroupId || '')
    if (groupId) {
      if (seenGroups.has(groupId)) return true
      seenGroups.add(groupId)
    }
  }
  return false
}

/**
 * 清洗流水列表：过滤 TRANSFER_IN 镜像行，并将同 transferGroupId 的重复条目收敛为单条
 * （优先保留 revision 更高、updatedAt 更新的记录）。
 */
export function normalizeLedgerTransactions(transactions) {
  const rows = []
  const groupIndex = new Map()
  for (const item of transactions || []) {
    if (!item || item.deleted || isTransferMirror(item)) continue
    const groupId = String(item.transferGroupId || '')
    if (!groupId) {
      rows.push(item)
      continue
    }
    const existingIndex = groupIndex.get(groupId)
    if (existingIndex === undefined) {
      groupIndex.set(groupId, rows.length)
      rows.push(item)
      continue
    }
    const existing = rows[existingIndex]
    const nextRev = Number(item.revision || 0)
    const prevRev = Number(existing.revision || 0)
    if (nextRev > prevRev || (nextRev === prevRev && String(item.updatedAt || '') > String(existing.updatedAt || ''))) {
      rows[existingIndex] = item
    }
  }
  return rows
}

/**
 * 按发生日期、录入时间倒序取最近 N 条。
 *
 * 比较直接用字符串 `<`/`>` 而不是 `localeCompare`：`occurredOn` 是 `yyyy-MM-dd`
 * 定长格式，字符串序就是日期序，`localeCompare` 在 8000 条上要慢一个量级。
 */
export function recentLedgerTransactions(transactions, limit = 200) {
  const rows = normalizeLedgerTransactions(transactions)
  rows.sort((left, right) => {
    const leftDate = String(left.occurredOn || '')
    const rightDate = String(right.occurredOn || '')
    if (leftDate !== rightDate) return leftDate < rightDate ? 1 : -1
    const leftCreated = String(left.createdAt || '')
    const rightCreated = String(right.createdAt || '')
    if (leftCreated !== rightCreated) return leftCreated < rightCreated ? 1 : -1
    const leftId = String(left.id || '')
    const rightId = String(right.id || '')
    if (leftId === rightId) return 0
    return leftId < rightId ? 1 : -1
  })
  return rows.slice(0, limit)
}
