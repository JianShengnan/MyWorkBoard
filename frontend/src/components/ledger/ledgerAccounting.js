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
