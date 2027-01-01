import test from 'node:test'
import assert from 'node:assert/strict'
import {
  accountBalancesAt,
  liabilityEntries,
  monthlyNetAssetTrend,
  outstandingBorrowedPrincipal,
  totalLedgerAssets,
  totalLedgerLiabilities
} from './ledgerAccounting.js'

test('counts credit card negative balances and outstanding BORROW_IN principal as liabilities', () => {
  const accounts = [
    { id: 'bank', name: '银行卡', accountType: 'bank', balance: 254843.20 },
    { id: 'card', name: '招行信用卡', accountType: 'card', balance: -21339.73 }
  ]
  const transactions = [
    { id: 't1', accountId: 'bank', kind: 'BORROW_IN', amount: 130000, occurredOn: '2026-12-01' },
    { id: 't2', accountId: 'bank', kind: 'REPAY_DEBT', amount: 10000, occurredOn: '2026-12-15' }
  ]

  assert.equal(outstandingBorrowedPrincipal(transactions, '2026-12-31'), 120000)
  assert.equal(totalLedgerAssets(accounts, transactions, '2026-12-31'), 254843.20)
  assert.equal(Number(totalLedgerLiabilities(accounts, transactions, '2026-12-31').toFixed(2)), 141339.73)

  const entries = liabilityEntries(accounts, transactions, '2026-12-31')
  assert.equal(entries.length, 2)
  assert.equal(entries[0].id, 'card')
  assert.equal(entries[1].id, '__payable__')
  assert.equal(entries[1].amount, 120000)
})

test('counts negative balance on non-card accounts (e.g. imported other accounts) as liabilities', () => {
  const accounts = [
    { id: 'other-debt', name: '导入信用卡', accountType: 'other', balance: -3600 },
    { id: 'card-overpaid', name: '溢缴卡', accountType: 'card', balance: 200 }
  ]
  const entries = liabilityEntries(accounts, [], '2026-12-31')
  assert.equal(entries.length, 1)
  assert.equal(entries[0].id, 'other-debt')
  assert.equal(entries[0].amount, 3600)
  assert.equal(totalLedgerLiabilities(accounts, [], '2026-12-31'), 3600)
})

test('respects asOf cutoff when computing borrowed liabilities and historical balances', () => {
  const accounts = [
    { id: 'bank', name: '银行卡', accountType: 'bank', openingBalance: 1000, balance: 11000 }
  ]
  const transactions = [
    { id: 't1', accountId: 'bank', kind: 'BORROW_IN', amount: 10000, occurredOn: '2026-12-10' }
  ]
  const before = accountBalancesAt(accounts, transactions, '2026-11-30', { today: '2026-12-28' })
  assert.equal(before[0].balance, 1000)
  assert.equal(totalLedgerLiabilities(before, transactions, '2026-11-30'), 0)

  const after = accountBalancesAt(accounts, transactions, '2026-12-31', { today: '2026-12-28' })
  assert.equal(after[0].balance, 11000)
  assert.equal(totalLedgerLiabilities(after, transactions, '2026-12-31'), 10000)
})

test('monthlyNetAssetTrend single-pass matches 12-month accountBalancesAt calculation exactly', () => {
  const accounts = [
    { id: 'bank', name: '银行卡', accountType: 'bank', openingBalance: 50000, balance: 62000 },
    { id: 'cash', name: '现金', accountType: 'cash', openingBalance: 2000, balance: 3500 },
    { id: 'card', name: '信用卡', accountType: 'card', openingBalance: -1500, balance: -4200 }
  ]
  const transactions = [
    { id: 'p1', accountId: 'bank', kind: 'INCOME', amount: 8000, occurredOn: '2025-11-10' },
    { id: 't1', accountId: 'bank', kind: 'INCOME', amount: 15000, occurredOn: '2026-01-15' },
    { id: 't2', accountId: 'card', kind: 'EXPENSE', amount: 2600, occurredOn: '2026-02-05' },
    { id: 't3', accountId: 'bank', targetAccountId: 'card', kind: 'TRANSFER', storedKind: 'TRANSFER_OUT', transferGroupId: 'g1', amount: 2000, occurredOn: '2026-03-01' },
    { id: 't3m', accountId: 'card', kind: 'TRANSFER', storedKind: 'TRANSFER_IN', transferGroupId: 'g1', amount: 2000, occurredOn: '2026-03-01' },
    { id: 't4', accountId: 'bank', kind: 'LEND_OUT', amount: 5000, occurredOn: '2026-04-20' },
    { id: 't5', accountId: 'bank', kind: 'COLLECT_DEBT', amount: 1500, occurredOn: '2026-06-11' },
    { id: 't6', accountId: 'bank', kind: 'BORROW_IN', amount: 10000, occurredOn: '2026-07-08' },
    { id: 't7', accountId: 'bank', kind: 'REPAY_DEBT', amount: 3000, occurredOn: '2026-09-19' },
    { id: 't8', accountId: 'cash', kind: 'EXPENSE', amount: 450, occurredOn: '2026-10-03', deleted: true }
  ]
  const today = '2026-10-15'
  const fast = monthlyNetAssetTrend(accounts, transactions, '2026', { today })
  const endOfMonth = ym => {
    const [y, m] = ym.split('-').map(Number)
    return `${ym}-${String(new Date(y, m, 0).getDate()).padStart(2, '0')}`
  }
  const baseline = Array.from({ length: 12 }, (_, idx) => {
    const key = `2026-${String(idx + 1).padStart(2, '0')}`
    const cutoff = endOfMonth(key)
    const balances = accountBalancesAt(accounts, transactions, cutoff, { today })
    return {
      key,
      value: totalLedgerAssets(balances, transactions, cutoff) - totalLedgerLiabilities(balances, transactions, cutoff)
    }
  })
  assert.equal(fast.length, 12)
  for (let i = 0; i < 12; i += 1) {
    assert.equal(fast[i].key, baseline[i].key)
    assert.equal(Number(fast[i].value.toFixed(2)), Number(baseline[i].value.toFixed(2)))
  }
})
