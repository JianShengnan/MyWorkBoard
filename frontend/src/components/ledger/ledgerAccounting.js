const LIABILITY_TYPES = new Set(['card', 'credit', 'credit_card', 'loan'])

function localTodayIso() {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

export function isLiabilityAccount(account) {
  return LIABILITY_TYPES.has(String(account?.accountType || '').toLowerCase())
}

// Borrowed cash remains in assets; the corresponding liability is deducted
// separately in net assets. Outstanding lent principal is a receivable.
export function totalLedgerAssets(accounts, transactions, asOf) {
  const assets = (accounts || []).filter(account => !isLiabilityAccount(account))
  const assetIds = new Set(assets.map(account => String(account.id)))
  const balances = assets.reduce((sum, account) => sum + Math.max(0, Number(account.balance || 0)), 0)
  const principal = { lent: 0, collected: 0 }
  for (const transaction of transactions || []) {
    if (transaction.deleted || !assetIds.has(String(transaction.accountId))) continue
    if (asOf && String(transaction.occurredOn || '') > asOf) continue
    const amount = Number(transaction.amount || 0)
    if (transaction.kind === 'LEND_OUT') principal.lent += amount
    if (transaction.kind === 'COLLECT_DEBT') principal.collected += amount
  }
  return balances + Math.max(0, principal.lent - principal.collected)
}

/**
 * 截至指定日期的未偿还借入本金（BORROW_IN - REPAY_DEBT）。
 * 与 totalLedgerAssets 中的应收款（LEND_OUT - COLLECT_DEBT）严格对称。
 */
export function outstandingBorrowedPrincipal(transactions, asOf) {
  let borrowed = 0
  let repaid = 0
  for (const transaction of transactions || []) {
    if (transaction.deleted) continue
    if (asOf && String(transaction.occurredOn || '') > asOf) continue
    const amount = Number(transaction.amount || 0)
    if (transaction.kind === 'BORROW_IN') borrowed += amount
    if (transaction.kind === 'REPAY_DEBT') repaid += amount
  }
  return Math.max(0, borrowed - repaid)
}

/**
 * 汇总账本负债明细行：
 * 1. 信用/借贷类账户（card/credit/credit_card/loan）的负余额欠款（若存在正余额不计入负债）；
 * 2. 其他类型账户（如导入为 other 的透支/欠款账户）出现的负余额欠款；
 * 3. 未偿还的借入应付款（BORROW_IN - REPAY_DEBT > 0）。
 */
export function liabilityEntries(accounts, transactions, asOf) {
  const rows = []
  for (const account of accounts || []) {
    const balance = Number(account.balance || 0)
    const isLiab = isLiabilityAccount(account)
    if (balance < 0) {
      rows.push({
        ...account,
        liability: true,
        amount: Math.abs(balance)
      })
    } else if (isLiab && balance > 0) {
      // 溢缴款不属于负债
      continue
    }
  }
  const payable = outstandingBorrowedPrincipal(transactions, asOf)
  if (payable > 0) {
    rows.push({
      id: '__payable__',
      name: '借入应付款',
      icon: 'bank-card',
      accountType: 'loan',
      balance: -payable,
      liability: true,
      syntheticPayable: true,
      amount: payable
    })
  }
  return rows
}

export function totalLedgerLiabilities(accounts, transactions, asOf) {
  return liabilityEntries(accounts, transactions, asOf)
    .reduce((sum, item) => sum + Number(item.amount || 0), 0)
}

export function accountBalancesAt(accounts, transactions, date, { today } = {}) {
  const cutoff = String(date || '')
  const liveDate = today || localTodayIso()
  const useLiveBalances = cutoff >= liveDate
  const transferOutGroups = new Set(transactions
    .filter(transaction => String(transaction.storedKind || '') === 'TRANSFER_OUT' && transaction.transferGroupId)
    .map(transaction => String(transaction.transferGroupId)))
  return accounts.map(account => {
    let balance = useLiveBalances && account.balance != null
      ? Number(account.balance || 0)
      : Number(account.openingBalance || 0)
    if (!useLiveBalances) {
      for (const transaction of transactions) {
        if (transaction.deleted || String(transaction.occurredOn || '') > cutoff) continue
        const storedKind = String(transaction.storedKind || '')
        if (storedKind === 'TRANSFER_IN' && transferOutGroups.has(String(transaction.transferGroupId))) continue
        const amount = Number(transaction.amount || 0)
        const accountMatches = String(transaction.accountId || '') === String(account.id)
        const targetMatches = String(transaction.targetAccountId || '') === String(account.id)
        if (accountMatches) {
          if (storedKind === 'TRANSFER_IN') balance += amount
          else if (storedKind === 'TRANSFER_OUT' || transaction.kind === 'TRANSFER') balance -= amount
          else if (['INCOME', 'BORROW_IN', 'COLLECT_DEBT'].includes(transaction.kind)) balance += amount
          else if (['EXPENSE', 'LEND_OUT', 'REPAY_DEBT'].includes(transaction.kind)) balance -= amount
        }
        if (targetMatches && transaction.kind === 'TRANSFER') balance += amount
      }
    }
    return { ...account, balance, liability: isLiabilityAccount(account) }
  })
}

function endOfMonthIso(year, monthIndex) {
  const ym = `${year}-${String(monthIndex + 1).padStart(2, '0')}`
  const lastDay = new Date(Number(year), monthIndex + 1, 0).getDate()
  return `${ym}-${String(lastDay).padStart(2, '0')}`
}

/**
 * 年度 12 个月净资产趋势（单遍扫描 O(T + 12*A)）：
 * 与逐月调用 accountBalancesAt + totalLedgerAssets - totalLedgerLiabilities 严格等价，
 * 避免 12 × 账户数 × 全历史流水的嵌套遍历。
 */
export function monthlyNetAssetTrend(accounts = [], transactions = [], year, { today } = {}) {
  const yearStr = String(year || '')
  const liveDate = today || localTodayIso()
  const accountList = accounts || []
  const count = accountList.length
  const indexById = new Map()
  const isLiab = new Array(count)
  const assetMask = new Array(count)
  const opening = new Float64Array(count)
  const liveBal = new Float64Array(count)
  const hasLiveBal = new Array(count)
  for (let i = 0; i < count; i += 1) {
    const acc = accountList[i]
    indexById.set(String(acc.id), i)
    const liab = isLiabilityAccount(acc)
    isLiab[i] = liab
    assetMask[i] = !liab
    opening[i] = Number(acc.openingBalance || 0)
    hasLiveBal[i] = acc.balance != null
    liveBal[i] = Number(acc.balance || 0)
  }

  const cutoffs = Array.from({ length: 12 }, (_, m) => endOfMonthIso(yearStr, m))
  const transferOutGroups = new Set()
  for (const tx of transactions || []) {
    if (String(tx.storedKind || '') === 'TRANSFER_OUT' && tx.transferGroupId) {
      transferOutGroups.add(String(tx.transferGroupId))
    }
  }

  // bucket 0 = 早于本年（< YYYY-01-01），bucket 1..12 = 本年 1..12 月
  const accDeltas = Array.from({ length: 13 }, () => new Float64Array(count))
  const lentDelta = new Float64Array(13)
  const collectedDelta = new Float64Array(13)
  const borrowedDelta = new Float64Array(13)
  const repaidDelta = new Float64Array(13)

  const yearStart = `${yearStr}-01-01`
  const yearEnd = cutoffs[11]
  for (const tx of transactions || []) {
    if (tx.deleted) continue
    const occurredOn = String(tx.occurredOn || '')
    if (occurredOn > yearEnd) continue
    const bucket = occurredOn < yearStart ? 0 : Number(occurredOn.slice(5, 7))
    if (bucket < 0 || bucket > 12 || Number.isNaN(bucket)) continue

    const amount = Number(tx.amount || 0)
    const kind = tx.kind
    const storedKind = String(tx.storedKind || '')
    const accIdx = indexById.get(String(tx.accountId || ''))

    // 应收款（仅资产类账户上的 LEND_OUT - COLLECT_DEBT）与借入应付款
    if (accIdx !== undefined && assetMask[accIdx]) {
      if (kind === 'LEND_OUT') lentDelta[bucket] += amount
      else if (kind === 'COLLECT_DEBT') collectedDelta[bucket] += amount
    }
    if (kind === 'BORROW_IN') borrowedDelta[bucket] += amount
    else if (kind === 'REPAY_DEBT') repaidDelta[bucket] += amount

    // 账户余额变动（过滤配对 TRANSFER_IN）
    if (storedKind === 'TRANSFER_IN' && transferOutGroups.has(String(tx.transferGroupId))) continue
    if (accIdx !== undefined) {
      if (storedKind === 'TRANSFER_IN') accDeltas[bucket][accIdx] += amount
      else if (storedKind === 'TRANSFER_OUT' || kind === 'TRANSFER') accDeltas[bucket][accIdx] -= amount
      else if (kind === 'INCOME' || kind === 'BORROW_IN' || kind === 'COLLECT_DEBT') accDeltas[bucket][accIdx] += amount
      else if (kind === 'EXPENSE' || kind === 'LEND_OUT' || kind === 'REPAY_DEBT') accDeltas[bucket][accIdx] -= amount
    }
    if (kind === 'TRANSFER') {
      const targetIdx = indexById.get(String(tx.targetAccountId || ''))
      if (targetIdx !== undefined) accDeltas[bucket][targetIdx] += amount
    }
  }

  const running = Float64Array.from(opening)
  for (let i = 0; i < count; i += 1) running[i] += accDeltas[0][i]
  let runningLent = lentDelta[0]
  let runningCollected = collectedDelta[0]
  let runningBorrowed = borrowedDelta[0]
  let runningRepaid = repaidDelta[0]

  const result = []
  for (let m = 0; m < 12; m += 1) {
    const bucket = m + 1
    const cutoff = cutoffs[m]
    const useLive = cutoff >= liveDate
    for (let i = 0; i < count; i += 1) running[i] += accDeltas[bucket][i]
    runningLent += lentDelta[bucket]
    runningCollected += collectedDelta[bucket]
    runningBorrowed += borrowedDelta[bucket]
    runningRepaid += repaidDelta[bucket]

    let assets = 0
    let liabilities = 0
    for (let i = 0; i < count; i += 1) {
      const bal = useLive && hasLiveBal[i] ? liveBal[i] : running[i]
      if (!isLiab[i] && bal > 0) assets += bal
      if (bal < 0) liabilities += -bal
    }
    assets += Math.max(0, runningLent - runningCollected)
    liabilities += Math.max(0, runningBorrowed - runningRepaid)
    result.push({ key: `${yearStr}-${String(m + 1).padStart(2, '0')}`, value: assets - liabilities })
  }
  return result
}
