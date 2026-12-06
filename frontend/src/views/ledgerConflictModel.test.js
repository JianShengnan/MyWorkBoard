import test from 'node:test'
import assert from 'node:assert/strict'
import {
  buildConflictRows,
  conflictAdvice,
  conflictHeadline,
  conflictStats,
  defaultChoices,
  formatFieldValue,
  isDeleteOperation,
  mergedPayload,
  serverEntityMissing,
  sortConflicts,
  visibleConflictRows
} from './ledgerConflictModel.js'

const context = {
  accounts: [{ id: 'acc-1', name: '中行' }, { id: 'acc-2', name: '微信' }],
  categories: [
    { id: 'cat-1', name: '餐饮', parentId: null },
    { id: 'cat-2', name: '外卖', parentId: 'cat-1' }
  ],
  roles: [{ id: 'role-1', name: '只读' }]
}

/** 造一条流水冲突：base 是上次对齐状态，local 是本地改动，server 是对方改动 */
function transactionConflict({ base, local, server, conflictFields = ['amount'], operation = 'UPSERT' } = {}) {
  return {
    id: 'op-1',
    bookId: 'book-1',
    createdAt: '2026-12-06T10:00:00.000Z',
    operation: {
      opId: 'op-1',
      entityType: 'transaction',
      entityId: 'tx-1',
      operation,
      base,
      payload: local,
      baseRevision: 3
    },
    result: {
      status: 'CONFLICT',
      serverRevision: 5,
      serverEntity: server,
      conflictFields,
      message: '流水版本已变化'
    }
  }
}

test('同一字段两边都改时标为冲突，只有一边改的字段不标', () => {
  const conflict = transactionConflict({
    base: { occurredOn: '2026-11-12', amount: 200, note: '露营车' },
    local: { occurredOn: '2026-11-12', amount: 220, note: '露营车' },
    server: { occurredOn: '2026-11-12', amount: 260, note: '露营车（含运费）' }
  })
  const rows = buildConflictRows(conflict, context)
  const amount = rows.find(row => row.field === 'amount')
  const note = rows.find(row => row.field === 'note')
  assert.equal(amount.conflicting, true, '两边都把金额改成不同值，应判冲突')
  assert.equal(amount.localChanged, true)
  assert.equal(amount.serverChanged, true)
  assert.equal(note.conflicting, false)
  assert.equal(note.serverChanged, true)
  assert.equal(note.localChanged, false)
})

test('金额写成 200 与字符串 "200.0" 视为同一值，不制造假差异', () => {
  const conflict = transactionConflict({
    base: { amount: 200 },
    local: { amount: '200.00' },
    server: { amount: 200 }
  })
  const rows = buildConflictRows(conflict, context)
  const amount = rows.find(row => row.field === 'amount')
  assert.equal(amount.localChanged, false)
  assert.equal(amount.settled, true)
  assert.deepEqual(visibleConflictRows(rows), [], '没有任何实际差异时不应出现在待处理行里')
})

test('两端最终值相同则不要求用户裁决', () => {
  const conflict = transactionConflict({
    base: { note: '旧备注' },
    local: { note: '新备注' },
    server: { note: '新备注' }
  })
  const rows = buildConflictRows(conflict, context)
  assert.equal(rows.find(row => row.field === 'note').settled, true)
})

test('缺 base 时退化为两栏比较，本地与服务端不同即算本地改动', () => {
  const conflict = transactionConflict({
    base: null,
    local: { payee: '汉堡王', amount: 30 },
    server: { payee: '肯德基', amount: 30 }
  })
  const rows = buildConflictRows(conflict, context)
  assert.equal(rows.find(row => row.field === 'payee').localChanged, true)
  assert.equal(rows.find(row => row.field === 'amount').settled, true)
})

test('本地载荷没携带的字段按继承处理，不当作本地改动', () => {
  const conflict = transactionConflict({
    base: { amount: 100, currency: 'CNY', deleted: 0 },
    local: { amount: 150 },
    server: { amount: 200, currency: 'CNY', deleted: 0 }
  })
  const rows = buildConflictRows(conflict, context)
  const currency = rows.find(row => row.field === 'currency')
  assert.equal(currency.localOwn, false, '载荷里没有 currency 字段')
  assert.equal(currency.localChanged, false, '缺字段不等于改成了空值')
  assert.equal(currency.settled, true, '继承来的值两端一致，不该让用户裁决')
  assert.equal(currency.local, 'CNY', '展示时继承服务端的值')
  assert.deepEqual(visibleConflictRows(rows).map(row => row.field), ['amount'])
})

test('继承字段不会被写进合并载荷', () => {
  const conflict = transactionConflict({
    base: { amount: 100, currency: 'CNY' },
    local: { amount: 150 },
    server: { amount: 200, currency: 'CNY' }
  })
  const rows = buildConflictRows(conflict, context)
  const payload = mergedPayload(rows, { amount: 'local', currency: 'local' })
  assert.deepEqual(payload, { amount: 150 }, '即使被点名选本地，没有本地值也不应写入')
})

test('默认裁决保留本地改过的字段，冲突字段默认取服务端', () => {
  const conflict = transactionConflict({
    base: { amount: 200, note: '旧' },
    local: { amount: 220, note: '本地新备注' },
    server: { amount: 260, note: '旧' }
  })
  const choices = defaultChoices(buildConflictRows(conflict, context))
  assert.equal(choices.amount, 'server', '金额两边都改，默认不擅自覆盖')
  assert.equal(choices.note, 'local', '只有本地改的备注，默认保留')
})

test('合并载荷只带被选为本地一侧的字段', () => {
  const conflict = transactionConflict({
    base: { amount: 200, note: '旧', payee: 'DQ' },
    local: { amount: 220, note: '本地备注', payee: 'DQ' },
    server: { amount: 260, note: '旧', payee: 'DQ' }
  })
  const rows = buildConflictRows(conflict, context)
  const payload = mergedPayload(rows, { amount: 'server', note: 'local' })
  assert.deepEqual(payload, { note: '本地备注' }, '选服务端的字段不应出现在合并载荷里')
})

test('本地把字段清空时用空串表达，避免引擎当成未提供', () => {
  const conflict = transactionConflict({
    base: { note: '旧备注' },
    local: { note: '' },
    server: { note: '旧备注' }
  })
  const rows = buildConflictRows(conflict, context)
  assert.deepEqual(mergedPayload(rows, { note: 'local' }), { note: '' })
})

test('标题拼出日期、金额与商家，便于认出是哪一笔', () => {
  const conflict = transactionConflict({
    base: { occurredOn: '2026-11-12', amount: 200, payee: '露营车' },
    local: { occurredOn: '2026-11-12', amount: 200, payee: '露营车' },
    server: { occurredOn: '2026-11-12', amount: 200, payee: '露营车' }
  })
  assert.equal(conflictHeadline(conflict), '2026/11/12 · ¥200.00 · 露营车')
})

test('服务端已删除时标题退回本地载荷，并标记服务端缺失', () => {
  const conflict = transactionConflict({
    base: { occurredOn: '2026-11-02', amount: 10000, payee: '小胖借钱' },
    local: { occurredOn: '2026-11-02', amount: 10000, payee: '小胖借钱' },
    server: null
  })
  assert.equal(serverEntityMissing(conflict), true)
  assert.equal(conflictHeadline(conflict), '2026/11/02 · ¥10,000.00 · 小胖借钱')
  assert.match(conflictAdvice(conflict), /服务端已没有这条记录/)
})

test('删除类冲突单独给出提示，不提供字段合并', () => {
  const conflict = transactionConflict({ operation: 'DELETE', base: {}, local: {}, server: {} })
  assert.equal(isDeleteOperation(conflict), true)
  assert.match(conflictAdvice(conflict), /删除操作/)
})

test('字段值按类型格式化：分类显示父子路径，角色取名称', () => {
  assert.equal(formatFieldValue('categoryId', 'cat-2', context), '餐饮 / 外卖')
  assert.equal(formatFieldValue('accountId', 'acc-1', context), '中行')
  assert.equal(formatFieldValue('roleId', 'role-1', context), '只读')
  assert.equal(formatFieldValue('amount', '199.5', context), '¥199.50')
  assert.equal(formatFieldValue('occurredOn', '2026-11-09T00:00:00Z', context), '2026/11/09')
  assert.equal(formatFieldValue('kind', 'TRANSFER', context), '转账')
  assert.equal(formatFieldValue('deleted', 1, context), '是')
  assert.equal(formatFieldValue('note', '', context), '未设置')
})

test('未知实体类型不抛错，按资源兜底并保留基础信息', () => {
  const conflict = {
    id: 'op-9',
    createdAt: '2026-12-06T09:00:00.000Z',
    operation: { entityType: 'voucher', entityId: 'v-1', operation: 'UPSERT', payload: {}, base: {} },
    result: { serverEntity: { name: '未知对象' }, conflictFields: [] }
  }
  assert.equal(conflictHeadline(conflict), '未知对象')
  assert.deepEqual(buildConflictRows(conflict, context), [])
  assert.equal(conflictStats([conflict]).byType[0].label, '资源')
})

test('统计与排序：按时间倒序，汇总各类条数', () => {
  const older = transactionConflict({ base: {}, local: {}, server: {} })
  older.createdAt = '2026-12-01T10:00:00.000Z'
  const newer = {
    id: 'op-2',
    createdAt: '2026-12-05T10:00:00.000Z',
    operation: { entityType: 'account', entityId: 'acc-1', operation: 'UPSERT', payload: {}, base: {} },
    result: { serverEntity: { name: '中行' }, conflictFields: [] }
  }
  const sorted = sortConflicts([older, newer])
  assert.deepEqual(sorted.map(item => item.id), ['op-2', 'op-1'])
  const stats = conflictStats([older, newer])
  assert.equal(stats.total, 2)
  assert.deepEqual(stats.byType.map(item => item.label).sort(), ['流水', '账户'])
})
