import test from 'node:test'
import assert from 'node:assert/strict'
import {
  accountBalancesAt,
  liabilityEntries,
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
