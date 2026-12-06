// 账本同步冲突的对照模型：把「一条 opId 冲突」翻译成人能判断的三栏差异。
//
// 冲突记录来自同步引擎（IndexedDB），结构是
//   { id, bookId, createdAt, operation: { opId, entityType, entityId, operation, payload, base, baseRevision },
//     result: { status, serverEntity, serverRevision, conflictFields, message } }
// 其中 base 是「这次改动之前、最后一次与服务端对齐的状态」，有了它就能做三方比较：
//   本地独有改动 = local ≠ base 且 server = base
//   服务端独有改动 = server ≠ base 且 local = base
//   真正的冲突 = 两边都离开了 base，且互相不相等
// 只比较「本地 / 服务端」两栏是不够的：用户看不出自己到底改了什么、对方又改了什么。

/** 实体类型的中文名；未知类型不抛错，按「资源」兜底，避免新版实体让页面白屏 */
export const ENTITY_LABELS = {
  transaction: '流水',
  account: '账户',
  category: '分类',
  budget: '预算',
  member: '成员',
  merchant: '商家',
  project: '项目',
  book: '账本'
}

// 每类实体真正需要人看、也真正参与判断的字段。
// 用白名单而不是黑名单：载荷里还带着 accountName / categoryColor 这类冗余展示字段，
// 它们会随着主字段一起变，列出来只会制造噪音。
const ENTITY_FIELDS = {
  transaction: [
    ['occurredOn', '日期', 'date'],
    ['amount', '金额', 'money'],
    ['kind', '类型', 'txKind'],
    ['accountId', '账户', 'account'],
    ['targetAccountId', '转入账户', 'account'],
    ['categoryId', '分类', 'category'],
    ['payee', '商家', 'text'],
    ['member', '成员', 'text'],
    ['project', '项目', 'text'],
    ['note', '备注', 'text'],
    ['currency', '币种', 'text'],
    ['deleted', '删除标记', 'bool']
  ],
  account: [
    ['name', '名称', 'text'],
    ['accountType', '账户类型', 'accountType'],
    ['openingBalance', '期初余额', 'money'],
    ['balance', '余额', 'money'],
    ['currency', '币种', 'text'],
    ['note', '备注', 'text'],
    ['hidden', '隐藏', 'bool'],
    ['archived', '归档', 'bool']
  ],
  category: [
    ['name', '名称', 'text'],
    ['kind', '收支类型', 'categoryKind'],
    ['parentId', '上级分类', 'category'],
    ['note', '备注', 'text'],
    ['hidden', '隐藏', 'bool']
  ],
  budget: [
    ['monthKey', '月份', 'month'],
    ['scope', '预算范围', 'text'],
    ['categoryId', '分类', 'category'],
    ['budget', '预算金额', 'money']
  ],
  member: [
    ['username', '成员账号', 'text'],
    ['name', '显示名', 'text'],
    ['roleId', '角色', 'role']
  ],
  merchant: [
    ['name', '名称', 'text'],
    ['note', '备注', 'text']
  ],
  project: [
    ['name', '名称', 'text'],
    ['note', '备注', 'text']
  ],
  book: [
    ['name', '账本名称', 'text'],
    ['currency', '币种', 'text'],
    ['note', '备注', 'text']
  ]
}

const KIND_LABELS = { EXPENSE: '支出', INCOME: '收入', TRANSFER: '转账' }
const ACCOUNT_TYPE_LABELS = { cash: '现金', bank: '银行卡', card: '信用卡', wallet: '电子钱包' }

/** 空值统一：null / undefined / '' 视为「未设置」，三处比较都按同一个口径 */
function isBlank(value) {
  return value === null || value === undefined || value === ''
}

/**
 * 字段值等价判断。
 * 金额在载荷里可能是数字 200 也可能被写成字符串 "200.0"，直接把两者判成不同，
 * 会让「本地改了什么」凭空多出一行，用户点合并反而制造一次无意义的写入。
 */
function sameValue(field, left, right) {
  if (isBlank(left) && isBlank(right)) return true
  if (isBlank(left) || isBlank(right)) return false
  const kind = FIELD_KIND.get(field)
  if (kind === 'money' || kind === 'number') {
    const a = Number(left)
    const b = Number(right)
    if (Number.isFinite(a) && Number.isFinite(b)) return a === b
  }
  return String(left) === String(right)
}

const FIELD_KIND = new Map()
for (const fields of Object.values(ENTITY_FIELDS)) {
  for (const [key, , kind] of fields) if (!FIELD_KIND.has(key)) FIELD_KIND.set(key, kind)
}

export function entityTypeLabel(type) {
  return ENTITY_LABELS[type] || '资源'
}

function fieldDefinitions(type) {
  return ENTITY_FIELDS[type] || []
}

function pad(value) {
  return String(value).padStart(2, '0')
}

function formatMoney(value) {
  const number = Number(value)
  if (!Number.isFinite(number)) return String(value ?? '')
  return `¥${number.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

function formatDate(value) {
  const text = String(value || '')
  // 后端可能给 2026-11-12 或带时间的 ISO 串，统一取日期部分
  const match = text.match(/^(\d{4})-(\d{2})-(\d{2})/)
  return match ? `${match[1]}/${match[2]}/${match[3]}` : text
}

function nameFrom(list, id) {
  if (isBlank(id)) return ''
  const found = (list || []).find(item => String(item.id) === String(id))
  return found?.name || String(id).slice(0, 8)
}

function categoryPath(categories, id) {
  if (isBlank(id)) return ''
  const found = (categories || []).find(item => String(item.id) === String(id))
  if (!found) return String(id).slice(0, 8)
  const parent = found.parentId ? (categories || []).find(item => String(item.id) === String(found.parentId)) : null
  return parent ? `${parent.name} / ${found.name}` : found.name
}

/**
 * 把原始字段值渲染成用户能读的文字。
 * 只做展示，不参与判断；判断一律用原始值（sameValue），避免格式化把不同值抹成同一个。
 */
export function formatFieldValue(field, value, context = {}) {
  if (isBlank(value)) return '未设置'
  const kind = FIELD_KIND.get(field)
  switch (kind) {
    case 'money': return formatMoney(value)
    case 'date': return formatDate(value)
    case 'month': return String(value).slice(0, 7)
    case 'txKind':
    case 'categoryKind': return KIND_LABELS[value] || String(value)
    case 'accountType': return ACCOUNT_TYPE_LABELS[value] || String(value)
    case 'account': return nameFrom(context.accounts, value)
    case 'category': return categoryPath(context.categories, value)
    case 'role': return nameFrom(context.roles, value)
    case 'bool': return Number(value) === 1 || value === true ? '是' : '否'
    default: return String(value)
  }
}

/** 冲突涉及的实体标题：优先用服务端最新版本，服务端已删则退回本地载荷 */
function entitySnapshot(conflict) {
  const server = conflict?.result?.serverEntity
  const local = conflict?.operation?.payload
  return server || local || {}
}

export function isDeleteOperation(conflict) {
  return String(conflict?.operation?.operation || '').toUpperCase() === 'DELETE'
}

/**
 * 一条冲突的标题行。流水要能一眼认出是哪一笔，所以拼「日期 · 金额 · 商家或备注」；
 * 其它实体就用名称。服务端已删除时会额外标注，否则用户会以为「这里明明还有一笔」。
 */
export function conflictHeadline(conflict) {
  const type = conflict?.operation?.entityType
  const snapshot = entitySnapshot(conflict)
  if (type === 'transaction') {
    const parts = [
      formatDate(snapshot.occurredOn),
      formatMoney(snapshot.amount),
      String(snapshot.payee || snapshot.note || '').trim() || '未命名交易'
    ].filter(part => part && part !== '未设置')
    return parts.join(' · ')
  }
  const name = String(snapshot.name || snapshot.username || snapshot.monthKey || '').trim()
  return name || `${entityTypeLabel(type)} ${String(conflict?.operation?.entityId || '').slice(0, 8)}`
}

/** 服务端记录是否已经不存在（被删除或从未落库），此时「合并」没有意义 */
export function serverEntityMissing(conflict) {
  return !conflict?.result?.serverEntity
}

/**
 * 三栏差异行。
 * 返回的每一行保留原始值（baseValue/localValue/serverValue）供合并使用，
 * 同时给出格式化文本（base/local/server）供渲染。
 */
export function buildConflictRows(conflict, context = {}) {
  const type = conflict?.operation?.entityType
  const base = conflict?.operation?.base || null
  const local = conflict?.operation?.payload || {}
  const server = conflict?.result?.serverEntity || null
  const serverChangedFields = new Set(conflict?.result?.conflictFields || [])
  const rows = []
  for (const [field, label, kind] of fieldDefinitions(type)) {
    const hasBase = Boolean(base) && Object.hasOwn(base, field)
    const baseValue = hasBase ? base[field] : undefined
    // 载荷里没有这个字段 ≠ 改成了空值：引擎推送时是按「本地整份快照」覆盖，
    // 缺字段表示这一侧没提供，展示时应继承另一侧的值，否则会冒出一堆「本地：未设置」的假差异。
    const localOwn = Object.hasOwn(local, field)
    const serverOwn = Boolean(server) && Object.hasOwn(server, field)
    const localRaw = localOwn ? local[field] : undefined
    const serverRaw = serverOwn ? server[field] : undefined
    if (localRaw === undefined && serverRaw === undefined && baseValue === undefined) continue
    const localValue = localOwn ? localRaw : (serverOwn ? serverRaw : baseValue)
    const serverValue = serverOwn ? serverRaw : (localOwn ? localRaw : baseValue)
    const localChanged = localOwn && (hasBase ? !sameValue(field, localRaw, baseValue) : !sameValue(field, localRaw, serverValue))
    const serverChanged = serverOwn && (hasBase ? !sameValue(field, serverRaw, baseValue) : !sameValue(field, serverRaw, localValue))
    const conflicting = localChanged && serverChanged && !sameValue(field, localValue, serverValue)
    // 两边最终值一样：无论谁改的，都不需要用户裁决
    const settled = !conflicting && sameValue(field, localValue, serverValue)
    rows.push({
      field,
      label,
      kind,
      baseRaw: baseValue,
      localRaw,
      serverRaw,
      localOwn,
      serverOwn,
      base: hasBase ? formatFieldValue(field, baseValue, context) : '—',
      local: formatFieldValue(field, localValue, context),
      server: server ? formatFieldValue(field, serverValue, context) : '—',
      localChanged,
      serverChanged,
      conflicting,
      settled,
      // 服务端自己在冲突字段清单里点过名，与三方比较合并取并集，避免基线缺失时漏标
      flagged: serverChangedFields.has(field)
    })
  }
  return rows
}

/** 只留需要用户看的行：有人改过、且两端最终不一致 */
export function visibleConflictRows(rows) {
  return (rows || []).filter(row => !row.settled && (row.localChanged || row.serverChanged || row.flagged))
}

/**
 * 默认裁决：本地改过的字段默认保留本地（尊重用户已经做出的动作），
 * 只有服务端也改了的字段才要求显式选择。这样「直接合并」不会把用户的修改丢掉。
 */
export function defaultChoices(rows) {
  const choices = {}
  for (const row of rows || []) {
    if (row.settled) continue
    if (!row.localOwn) { choices[row.field] = 'server'; continue }
    choices[row.field] = row.conflicting ? 'server' : row.localChanged ? 'local' : 'server'
  }
  return choices
}

/**
 * 按裁决结果生成合并载荷。
 * 只放用户选为「本地」的字段：引擎会把它叠在服务端最新版本上，
 * 没选的字段自然保留服务端值，不需要显式回写。
 */
export function mergedPayload(rows, choices) {
  const payload = {}
  for (const row of rows || []) {
    if (row.settled) continue
    if ((choices?.[row.field] || '') !== 'local') continue
    // 本地压根没提供这个字段，就无法「选本地」：继承来的值写回去只会制造一次无意义写入
    if (!row.localOwn) continue
    if (row.localRaw === undefined) {
      // 本地把字段清空了：用空串而不是 undefined，否则会被引擎当成「未提供」而保留服务端值
      payload[row.field] = ''
      continue
    }
    payload[row.field] = row.localRaw
  }
  return payload
}

/** 一条冲突的处理建议文案，直接在卡片上说明「能不能自动合」 */
export function conflictAdvice(conflict, rows = []) {
  if (serverEntityMissing(conflict)) return '服务端已没有这条记录，只能选择以哪边为准'
  if (isDeleteOperation(conflict)) return '这是一次删除操作，服务端在此期间被改过'
  const conflicting = rows.filter(row => row.conflicting)
  if (!conflicting.length) return '两边改的不是同一批字段，可以直接合并'
  return `${conflicting.map(row => row.label).join('、')} 两边都改过，需要你决定留哪边`
}

/** 列表排序：新的在前，同一时间按实体类型聚拢，方便连续处理同一类 */
export function sortConflicts(list) {
  return [...(list || [])].sort((left, right) => {
    const byTime = String(right?.createdAt || '').localeCompare(String(left?.createdAt || ''))
    if (byTime !== 0) return byTime
    return String(left?.operation?.entityType || '').localeCompare(String(right?.operation?.entityType || ''))
  })
}

/** 顶部汇总：总条数 + 各类条数，用于给用户「还剩多少」的确定感 */
export function conflictStats(list) {
  const counts = new Map()
  for (const conflict of list || []) {
    const type = conflict?.operation?.entityType || 'unknown'
    counts.set(type, (counts.get(type) || 0) + 1)
  }
  return {
    total: (list || []).length,
    byType: [...counts.entries()].map(([type, count]) => ({ type, label: entityTypeLabel(type), count }))
  }
}
