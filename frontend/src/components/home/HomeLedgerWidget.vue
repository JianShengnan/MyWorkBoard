<template>
  <HomeWidgetFrame title="最近记账" tone="income" :count="bookName" more-label="全部流水" more-to="/ledger/transactions" :editing="editing">
    <template #actions>
      <button class="hw-btn primary" type="button" @click="openCreate"><Plus :size="13" />记一笔</button>
    </template>

    <div class="lg-body" @mouseleave="hoveredDetail = ''" @focusout="onFocusOut">
      <ol v-if="rows.length" class="lg-list">
        <li
          v-for="row in rows"
          :key="row.id"
          class="lg-row"
          role="button"
          tabindex="0"
          :title="`编辑「${row.title}」`"
          @mouseenter="hoveredDetail = row.detail"
          @focusin="hoveredDetail = row.detail"
          @click="openEdit(row)"
          @keydown.enter.prevent="openEdit(row)"
          @keydown.space.prevent="openEdit(row)"
        >
          <span class="lg-ico" :class="`tone-${row.catTone}`" aria-hidden="true">
            <component :is="row.icon" :size="15" />
          </span>
          <span class="lg-title">{{ row.title }}</span>
          <div class="lg-right">
            <span class="lg-amount num" :class="row.tone">{{ row.sign }}¥{{ money(row.amount) }}</span>
            <div class="lg-hover-actions">
              <button class="lg-micro-btn" type="button" tabindex="-1" @click.stop="openEdit(row)">编辑</button>
            </div>
          </div>
        </li>
      </ol>
      <div v-else class="hw-empty">
        <b>还没有流水</b>
        <span>用右上角「记一笔」开始记录</span>
      </div>
    </div>

    <template #well>
      <span class="lg-well-text num">{{ hoveredDetail || defaultWellText }}</span>
    </template>

    <HomeTransactionEditor v-model:open="editorOpen" :transaction="editingTransaction" @saved="editingTransaction = null" />
  </HomeWidgetFrame>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ArrowLeftRight, Car, Home, Plus, ShoppingBag, Sparkles, Utensils, Wallet } from 'lucide-vue-next'
import HomeWidgetFrame from './HomeWidgetFrame.vue'
import HomeTransactionEditor from './HomeTransactionEditor.vue'
import { useLedgerStore } from '../../stores/ledger.js'
import { monthKeyOf, periodSummary } from './homeMetrics.js'

defineProps({ editing: Boolean })

const KIND_LABEL = {
  EXPENSE: '支出', INCOME: '收入', TRANSFER: '转账', BORROW_IN: '借入',
  LEND_OUT: '借出', COLLECT_DEBT: '收债', REPAY_DEBT: '还债'
}
const IN_KINDS = ['INCOME', 'BORROW_IN', 'COLLECT_DEBT']
const OUT_KINDS = ['EXPENSE', 'LEND_OUT', 'REPAY_DEBT']

const ledgerStore = useLedgerStore()
const editorOpen = ref(false)
const editingTransaction = ref(null)
const hoveredDetail = ref('')

const bookName = computed(() => ledgerStore.currentBook?.name || '未选择账本')
const accountNames = computed(() => new Map(ledgerStore.visibleAccounts.map(item => [String(item.id), item.name])))
const categoryNames = computed(() => new Map(ledgerStore.visibleCategories.map(item => [String(item.id), item.name])))
const monthExpense = computed(() => periodSummary(ledgerStore.transactions, `${monthKeyOf(new Date())}-01`, `${monthKeyOf(new Date())}-31`).expense)
const defaultWellText = computed(() => `本月支出 ¥${money(monthExpense.value)} · 悬停条目看账户与分类`)

function resolveCategoryBadge(kind, categoryName, title) {
  if (IN_KINDS.includes(kind)) return { catTone: 'income', icon: Sparkles }
  if (kind === 'TRANSFER') return { catTone: 'cat-3', icon: ArrowLeftRight }
  const text = `${categoryName} ${title}`
  if (/餐|吃|饭|食|菜|咖啡|奶茶|生鲜|超市/.test(text)) return { catTone: 'cat-1', icon: Utensils }
  if (/电|水|燃|房|居|物业|宽带|家/.test(text)) return { catTone: 'cat-2', icon: Home }
  if (/车|地铁|交通|出行|油|高铁|机票|打车/.test(text)) return { catTone: 'cat-3', icon: Car }
  if (/购|衣|礼|鞋|美妆|数码|娱乐/.test(text)) return { catTone: 'cat-4', icon: ShoppingBag }
  return { catTone: 'cat-5', icon: Wallet }
}

const rows = computed(() => ledgerStore.transactions
  .filter(item => item && !item.deleted)
  .slice()
  .sort((left, right) => String(right.occurredOn || '').localeCompare(String(left.occurredOn || ''))
    || String(right.createdAt || '').localeCompare(String(left.createdAt || '')))
  .slice(0, 8)
  .map(item => {
    const dayLabel = String(item.occurredOn || '').slice(5).replace('-', '/')
    const title = item.payee || item.note || KIND_LABEL[item.kind] || '流水'
    const accountName = accountNames.value.get(String(item.accountId)) || '未指定账户'
    const categoryName = categoryNames.value.get(String(item.categoryId)) || ''
    const badge = resolveCategoryBadge(item.kind, categoryName, title)
    return {
      id: item.id || item.publicId,
      transaction: item,
      dayLabel,
      title,
      accountName,
      categoryName,
      catTone: badge.catTone,
      icon: badge.icon,
      detail: `${dayLabel} · ${accountName}${categoryName ? ` · ${categoryName}` : ''}`,
      amount: Number(item.amount) || 0,
      tone: IN_KINDS.includes(item.kind) ? 'is-in' : OUT_KINDS.includes(item.kind) ? 'is-out' : 'is-move',
      sign: IN_KINDS.includes(item.kind) ? '+' : OUT_KINDS.includes(item.kind) ? '−' : ''
    }
  }))

function money(value) {
  return Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function openCreate() {
  editingTransaction.value = null
  editorOpen.value = true
}

function openEdit(row) {
  hoveredDetail.value = row.detail
  editingTransaction.value = row.transaction
  editorOpen.value = true
}

function onFocusOut(event) {
  if (!event.currentTarget?.contains(event.relatedTarget)) hoveredDetail.value = ''
}
</script>

<style scoped>
.lg-body { display: flex; height: 100%; min-height: 0; flex-direction: column; }
.lg-list { display: flex; min-height: 0; flex: 1; flex-direction: column; gap: 4px; overflow-y: auto; margin: 0; padding: 2px 0; list-style: none; scrollbar-width: thin; }

/* 严格锁定 44px 行高，零页面抽动 */
.lg-row {
  position: relative;
  display: flex;
  height: 44px;
  min-height: 44px;
  max-height: 44px;
  align-items: center;
  gap: 10px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: 13px;
  cursor: pointer;
  transition: background 160ms ease, border-color 160ms ease, box-shadow 180ms var(--ease-tactile, ease), transform 160ms var(--ease-tactile, ease);
}
.lg-row:hover, .lg-row:focus-visible {
  border-color: var(--line);
  background: linear-gradient(180deg, var(--btn-surface-top) 0%, var(--btn-surface-bot) 100%);
  transform: translateY(-1px);
  box-shadow: 0 2px 0 color-mix(in srgb, var(--btn-lip) 60%, transparent), 0 6px 14px -4px rgba(0, 0, 0, .08), inset 0 1px 0 rgba(255, 255, 255, .75);
  outline: none;
}
:global(html.dark) .lg-row:hover,
:global(html.dark) .lg-row:focus-visible {
  box-shadow: 0 2px 0 rgba(0, 0, 0, .45), 0 8px 16px -4px rgba(0, 0, 0, .42), inset 0 1px 0 rgba(255, 255, 255, .10);
}

.lg-ico {
  display: grid;
  flex: 0 0 31px;
  width: 31px;
  height: 31px;
  place-items: center;
  border: 1px solid rgba(0, 0, 0, .04);
  border-radius: 10px;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .65), 0 2px 4px rgba(0, 0, 0, .06);
}
.lg-ico.tone-cat-1 { background: var(--cat-1-bg); color: var(--cat-1-fg); }
.lg-ico.tone-cat-2 { background: var(--cat-2-bg); color: var(--cat-2-fg); }
.lg-ico.tone-cat-3 { background: var(--cat-3-bg); color: var(--cat-3-fg); }
.lg-ico.tone-cat-4 { background: var(--cat-4-bg); color: var(--cat-4-fg); }
.lg-ico.tone-cat-5 { background: var(--cat-5-bg); color: var(--cat-5-fg); }
.lg-ico.tone-income { background: var(--income-soft); color: var(--income, #c84034); }

.lg-title {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  color: var(--ink);
  font-size: 13.8px;
  font-weight: 530;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lg-right {
  position: relative;
  display: flex;
  min-width: 92px;
  height: 28px;
  align-items: center;
  justify-content: flex-end;
}
.lg-amount {
  flex-shrink: 0;
  white-space: nowrap;
  font-size: 14px;
  font-weight: 650;
  color: var(--ink);
  transition: opacity 150ms ease, transform 180ms var(--ease-tactile, ease);
}
.lg-amount.is-in { color: var(--income, #c84034); }
.lg-amount.is-out { color: var(--expense, #2b7d59); }
.lg-amount.is-move { color: var(--muted); }

.lg-hover-actions {
  position: absolute;
  top: 0;
  bottom: 0;
  right: 0;
  display: inline-flex;
  align-items: center;
  opacity: 0;
  pointer-events: none;
  transform: translateX(8px);
  transition: opacity 170ms ease, transform 200ms var(--ease-tactile, ease);
}
.lg-row:hover .lg-amount,
.lg-row:focus-visible .lg-amount { opacity: 0; transform: translateX(-6px); }
.lg-row:hover .lg-hover-actions,
.lg-row:focus-visible .lg-hover-actions { opacity: 1; pointer-events: auto; transform: translateX(0); }

.lg-micro-btn {
  padding: 3px 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: linear-gradient(180deg, var(--btn-surface-top) 0%, var(--btn-surface-bot) 100%);
  color: var(--ink);
  font-size: 11.5px;
  font-weight: 600;
  box-shadow: 0 1.5px 0 var(--btn-lip), inset 0 1px 0 rgba(255, 255, 255, .7);
}
.lg-micro-btn:active { transform: translateY(1.5px); box-shadow: none; }
.lg-well-text { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

@media (hover: none), (max-width: 767px) {
  .lg-row:hover .lg-amount,
  .lg-row:focus-visible .lg-amount { opacity: 1; transform: none; }
  .lg-hover-actions { display: none; }
}
@media (prefers-reduced-motion: reduce) {
  .lg-row, .lg-amount, .lg-hover-actions { transition: none !important; transform: none !important; }
}
</style>
