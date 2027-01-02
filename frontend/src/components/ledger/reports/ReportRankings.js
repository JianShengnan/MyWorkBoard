import { defineComponent, h, ref, TransitionGroup } from 'vue'
import { ArrowDown } from '../../../icons.js'
import Card from '../../ui/Card.vue'
import Empty from '../../ui/Empty.vue'
import LedgerResourceIcon from '../LedgerResourceIcon.vue'
import { categoryDisplayName, money } from './ledgerReportMetrics.js'

export const ReportCard = defineComponent({
  name: 'ReportCard',
  props: { title: String, subtitle: String },
  setup(props, { slots, attrs }) {
    return () => h(Card, { ...attrs, class: ['report-card', attrs.class] }, {
      header: () => h('div', { class: 'report-card-heading' }, [h('h2', props.title), h('span', props.subtitle)]),
      default: () => slots.default?.()
    })
  }
})

function valueLabelTone(item, positive) {
  if (item.displayAmount != null) return positive ? 'income' : 'expense'
  if (item.income && !item.expense) return 'income'
  if (item.expense && !item.income) return 'expense'
  return positive ? 'income' : 'expense'
}

function rankingDetails(item, width, color, amount, tone = '') {
  return h('div', { class: 'ranking-details' }, [
    h('div', { class: 'ranking-heading' }, [
      h('b', { class: 'ranking-name', title: item.name }, item.name),
      h('span', { class: 'ranking-values' }, [
        h('small', { class: 'ranking-share' }, `${item.share.toFixed(2)}%`),
        h('i', { class: 'ranking-divider', 'aria-hidden': 'true' }),
        h('strong', { class: ['ranking-amount', tone] }, amount)
      ])
    ]),
    h('div', { class: 'ranking-track' }, [
      h('span', { style: { width: `${width}%`, background: color } })
    ])
  ])
}

export const CategoryRanking = defineComponent({
  name: 'CategoryRanking',
  props: {
    rows: { type: Array, default: () => [] },
    kind: { type: String, default: 'EXPENSE' },
    level: { type: String, default: 'primary' },
    limit: { type: Number, default: 8 },
    clickable: Boolean
  },
  emits: ['select'],
  setup(props, { emit }) {
    return () => {
      if (!props.rows.length) return h(Empty, { description: '当前范围没有分类数据' })
      const topAmount = Math.max(...props.rows.map(item => Number(item.amount || 0)), 1)
      return h('div', { class: 'category-ranking' }, [
        ...props.rows.slice(0, props.limit).map((item, index) => h(props.clickable ? 'button' : 'div', {
          class: ['category-ranking-row', { clickable: props.clickable }],
          key: `${props.kind}-${props.level}-${item.categoryId || item.name}`,
          type: props.clickable ? 'button' : undefined,
          disabled: props.clickable && !item.categoryId,
          onClick: props.clickable && item.categoryId ? () => emit('select', item) : undefined
        }, [
          h('span', { class: 'category-rank' }, String(index + 1)),
          h(LedgerResourceIcon, {
            icon: item.icon,
            type: 'category',
            color: item.color,
            title: item.name
          }),
          rankingDetails(
            item, Math.max(3, item.amount / topAmount * 100),
            item.color || (props.kind === 'INCOME' ? 'var(--tactile-income, #2e7755)' : 'var(--tactile-accent, #b85d3b)'),
            money(item.amount)
          )
        ]))
      ])
    }
  }
})

export const AccountRanking = defineComponent({
  name: 'AccountRanking',
  props: {
    rows: { type: Array, default: () => [] },
    kind: { type: String, default: 'asset' },
    clickable: Boolean
  },
  emits: ['select'],
  setup(props, { emit }) {
    const expanded = ref(false)
    return () => {
      if (!props.rows.length) return h(Empty, { description: props.kind === 'asset' ? '当前没有资产账户' : '当前没有负债账户' })
      const visibleRows = expanded.value ? props.rows : props.rows.slice(0, 5)
      const maxAmount = Math.max(...props.rows.map(item => item.amount), 1)
      return h('div', { class: 'account-ranking' }, [
        h(TransitionGroup, { tag: 'div', name: 'ranking-expand', class: 'account-ranking-list' }, () => visibleRows.map((item, index) => h(props.clickable ? 'button' : 'div', {
          class: ['account-ranking-row', { clickable: props.clickable }],
          key: item.id || item.name,
          type: props.clickable ? 'button' : undefined,
          onClick: props.clickable ? () => emit('select', item) : undefined
        }, [
          h('span', { class: 'account-rank' }, String(index + 1)),
          h(LedgerResourceIcon, {
            icon: item.icon,
            type: 'account',
            color: item.color,
            title: item.name
          }),
          rankingDetails(item, Math.max(2, item.amount / maxAmount * 100), item.color, money(item.amount))
        ]))),
        props.rows.length > 5
          ? h('button', {
              type: 'button',
              class: ['account-ranking-expand', { expanded: expanded.value }],
              onClick: () => { expanded.value = !expanded.value }
            }, [
              expanded.value ? '收起' : '点击展开',
              h(ArrowDown)
            ])
          : null
      ])
    }
  }
})

export const MerchantRanking = defineComponent({
  name: 'MerchantRanking',
  props: {
    rows: { type: Array, default: () => [] },
    kind: { type: String, default: 'expense' },
    clickable: Boolean
  },
  emits: ['select'],
  setup(props, { emit }) {
    const expanded = ref(false)
    return () => {
      if (!props.rows.length) return h(Empty, { description: props.kind === 'income' ? '当前没有商家收入' : '当前没有商家支出' })
      const visibleRows = expanded.value ? props.rows : props.rows.slice(0, 5)
      const maxAmount = Math.max(...props.rows.map(item => item.amount), 1)
      return h('div', { class: 'merchant-ranking' }, [
        h(TransitionGroup, { tag: 'div', name: 'ranking-expand', class: 'merchant-ranking-list' }, () => visibleRows.map((item, index) => h(props.clickable ? 'button' : 'div', {
          class: ['merchant-ranking-row', { clickable: props.clickable }],
          key: item.key,
          type: props.clickable ? 'button' : undefined,
          disabled: props.clickable && !item.merchantId,
          onClick: props.clickable && item.merchantId ? () => emit('select', item) : undefined
        }, [
          h('span', { class: 'merchant-rank' }, String(index + 1)),
          h(LedgerResourceIcon, {
            icon: item.icon,
            type: 'merchant',
            color: item.color,
            title: item.name
          }),
          rankingDetails(item, Math.max(2, item.amount / maxAmount * 100), item.color, money(item.amount))
        ]))),
        props.rows.length > 5
          ? h('button', {
              type: 'button',
              class: ['merchant-ranking-expand', { expanded: expanded.value }],
              onClick: () => { expanded.value = !expanded.value }
            }, [
              expanded.value ? '收起' : '点击展开',
              h(ArrowDown)
            ])
          : null
      ])
    }
  }
})

export const ResourceRanking = defineComponent({
  name: 'ResourceRanking',
  props: {
    rows: { type: Array, default: () => [] },
    type: { type: String, default: 'member' },
    valueLabel: { type: String, default: '' },
    clickable: Boolean
  },
  emits: ['select'],
  setup(props, { emit }) {
    const expanded = ref(false)
    return () => {
      if (!props.rows.length) return h(Empty, { description: props.type === 'project' ? '当前没有项目数据' : '当前没有成员数据' })
      const visibleRows = expanded.value ? props.rows : props.rows.slice(0, 5)
      const maxAmount = Math.max(...props.rows.map(item => Math.abs(Number(item.amount || item.displayAmount || 0))), 1)
      return h('div', { class: 'resource-ranking' }, [
        h(TransitionGroup, { tag: 'div', name: 'ranking-expand', class: 'resource-ranking-list' }, () => visibleRows.map((item, index) => {
          const value = Number(item.displayAmount ?? item.amount ?? 0)
          const positive = value >= 0
          const entityId = props.type === 'project' ? item.projectId : item.memberId
          const isUnassigned = !entityId
          const rowTag = props.clickable && !isUnassigned ? 'button' : 'div'
          return h(rowTag, {
            class: ['resource-ranking-row', { clickable: props.clickable && !isUnassigned }],
            key: `${props.type}-${entityId || item.name}`,
            type: rowTag === 'button' ? 'button' : undefined,
            onClick: rowTag === 'button' ? () => emit('select', item) : undefined
          }, [
            h('span', { class: 'resource-rank' }, String(index + 1)),
            h(LedgerResourceIcon, {
              icon: item.icon,
              type: props.type,
              color: item.color,
              title: item.name
            }),
            rankingDetails(
              item, Math.max(3, Math.abs(value) / maxAmount * 100),
              item.color || (positive ? 'var(--income, #c84034)' : 'var(--expense, #2b7d59)'),
              `${positive ? '' : '−'}${money(Math.abs(value))}`,
              valueLabelTone(item, positive)
            )
          ])
        })),
        props.rows.length > 5
          ? h('button', {
              type: 'button',
              class: ['resource-ranking-expand', { expanded: expanded.value }],
              onClick: () => { expanded.value = !expanded.value }
            }, [expanded.value ? '收起' : '点击展开', h(ArrowDown)])
          : null
      ])
    }
  }
})

export const CashflowCompare = defineComponent({
  name: 'CashflowCompare',
  props: {
    rows: { type: Array, default: () => [] },
    type: { type: String, default: 'member' }
  },
  emits: ['select'],
  setup(props, { emit }) {
    return () => {
      if (!props.rows.length) return h(Empty, { description: props.type === 'project' ? '当前没有项目数据' : '当前没有成员数据' })
      const maxValue = Math.max(...props.rows.flatMap(item => [Number(item.income || 0), Number(item.expense || 0)]), 1)
      return h('div', { class: 'cashflow-compare' }, props.rows.slice(0, 12).map((item, index) => {
        const entityId = props.type === 'project' ? item.projectId : item.memberId
        const clickable = Boolean(entityId)
        const rowTag = clickable ? 'button' : 'div'
        const incPct = item.income ? Math.max(3, Number(item.income || 0) / maxValue * 100) : 0
        const expPct = item.expense ? Math.max(3, Number(item.expense || 0) / maxValue * 100) : 0
        return h(rowTag, {
          class: ['cashflow-compare-row', { clickable }],
          key: `${props.type}-${entityId || item.name}`,
          type: rowTag === 'button' ? 'button' : undefined,
          onClick: clickable ? () => emit('select', item) : undefined
        }, [
          h('span', { class: 'cashflow-rank' }, String(index + 1)),
          h(LedgerResourceIcon, { icon: item.icon, type: props.type, color: item.color, title: item.name }),
          h('div', { class: 'cashflow-compare-main' }, [
            h('div', { class: 'cashflow-compare-name' }, [
              h('div', { class: 'cashflow-compare-identity' }, [
                h('b', { title: item.name }, item.name),
                h('small', `${item.count} 笔`)
              ]),
              h('div', { class: 'cashflow-compare-values num' }, [
                h('span', { class: 'income' }, [h('i', { class: 'income-dot' }), `收入 ¥${money(item.income)}`]),
                h('span', { class: 'expense' }, [h('i', { class: 'expense-dot' }), `支出 ¥${money(item.expense)}`])
              ])
            ]),
            h('div', { class: 'cashflow-compare-bars' }, [
              h('div', { class: 'cashflow-track' }, [
                h('span', { class: 'cashflow-bar income-bar', style: { width: `${incPct}%` } })
              ]),
              h('div', { class: 'cashflow-track' }, [
                h('span', { class: 'cashflow-bar expense-bar', style: { width: `${expPct}%` } })
              ])
            ])
          ])
        ])
      }))
    }
  }
})

export const AccountOverviewRow = defineComponent({
  name: 'AccountOverviewRow',
  props: { label: String, value: [Number, String], tone: String, icon: String },
  setup(props) {
    return () => h('div', { class: 'account-overview-row' }, [
      h(LedgerResourceIcon, { icon: props.icon, type: 'account', color: props.tone === 'expense' ? '#58bfb8' : '#ef856e' }),
      h('b', props.label),
      h('span', [
        h('small', props.label.replace('账本', '').replace('当期', '')),
        h('strong', { class: props.tone }, `¥${money(props.value)}`)
      ])
    ])
  }
})

export const TransactionSpotlight = defineComponent({
  name: 'TransactionSpotlight',
  props: {
    rows: { type: Array, default: () => [] },
    kind: { type: String, default: 'expense' },
    activeCategories: { type: Array, default: () => [] }
  },
  emits: ['select-entity'],
  setup(props, { emit }) {
    return () => {
      if (!props.rows.length) {
        return h(Empty, { description: props.kind === 'income' ? '本期没有收入流水' : '本期没有支出流水' })
      }
      const maxAmount = Math.max(...props.rows.map(item => Number(item.amount || 0)), 1)
      return h('div', { class: 'transaction-spotlight-list' }, props.rows.map((item, index) => {
        const catName = categoryDisplayName(item, props.activeCategories)
        const barColor = item.categoryColor || item.parentCategoryColor || (props.kind === 'income' ? 'var(--income, #c84034)' : 'var(--expense, #2b7d59)')
        const widthPct = Math.max(4, (Number(item.amount || 0) / maxAmount) * 100)
        return h('div', { class: 'transaction-spotlight-row', key: item.id }, [
          h('span', { class: 'spotlight-rank' }, String(index + 1)),
          h(LedgerResourceIcon, {
            icon: item.categoryIcon || item.parentCategoryIcon,
            type: 'category',
            name: catName,
            title: catName,
            color: item.categoryColor || item.parentCategoryColor
          }),
          h('div', { class: 'transaction-spotlight-main' }, [
            h('div', { class: 'transaction-spotlight-top' }, [
              h('div', { class: 'transaction-spotlight-meta' }, [
                h('button', {
                  type: 'button',
                  class: 'spotlight-cat-btn',
                  onClick: () => emit('select-entity', {
                    type: 'category',
                    item: {
                      categoryId: item.categoryId,
                      primaryCategoryId: item.parentCategoryId,
                      name: catName
                    }
                  })
                }, catName),
                h('span', { class: 'spotlight-sub' }, [
                  h('button', {
                    type: 'button',
                    class: 'spotlight-sub-btn',
                    onClick: () => emit('select-entity', { type: 'account', item: { id: item.accountId, name: item.accountName } })
                  }, item.accountName || '未知账户'),
                  item.merchantId
                    ? h('i', { class: 'spotlight-sep', 'aria-hidden': 'true' })
                    : null,
                  item.merchantId
                    ? h('button', {
                        type: 'button',
                        class: 'spotlight-sub-btn',
                        onClick: () => emit('select-entity', { type: 'merchant', item: { merchantId: item.merchantId, name: item.merchantName || item.payee } })
                      }, item.merchantName || item.payee || '')
                    : null,
                  h('i', { class: 'spotlight-sep', 'aria-hidden': 'true' }),
                  h('small', String(item.occurredOn || '').slice(5).replace('-', '/'))
                ])
              ]),
              h('strong', { class: ['spotlight-amount', 'num', props.kind === 'income' ? 'income' : 'expense'] }, `¥${money(item.amount)}`)
            ]),
            h('div', { class: 'spotlight-track' }, [
              h('span', { style: { width: `${widthPct}%`, background: barColor } })
            ])
          ])
        ])
      }))
    }
  }
})
