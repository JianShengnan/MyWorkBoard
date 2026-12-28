<template>
  <div class="transaction-editor-grid">
    <label>流水类型<TactileSelect v-model="model.kind" :options="kinds" :disabled="lockKind" aria-label="流水类型" @change="handleKindChange" /></label>
    <label>金额<input v-model="model.amount" class="ui-input" type="number" min="0.01" step="0.01" required></label>
    <label>日期<TactileDatePicker v-model="model.occurredOn" aria-label="交易日期" /></label>
    <label>{{ model.kind === 'TRANSFER' ? '转出账户' : '账户' }}<TactileSelect v-model="model.accountId" :options="accountOptions" placeholder="选择账户" aria-label="账户" @change="handleAccountChange" /></label>
    <label v-if="model.kind === 'TRANSFER'">转入账户<TactileSelect v-model="model.targetAccountId" :options="transferTargetOptions" placeholder="选择账户" aria-label="转入账户" /></label>
    <LedgerCategoryCombobox v-if="requiresCategory" v-model="model.categoryId" :kind="model.kind" :categories="categories" :usage-transactions="usageTransactions" />
    <label>商家 / 对方<TactileSelect v-model="model.payee" :options="merchantSelectOptions" placeholder="未指定" aria-label="商家或对方" /></label>
    <label>成员<TactileSelect v-model="model.member" :options="memberSelectOptions" placeholder="未指定" aria-label="成员" /></label>
    <label>项目<TactileSelect v-model="model.project" :options="projectSelectOptions" placeholder="未指定" aria-label="项目" /></label>
    <label class="transaction-editor-note">备注<textarea v-model="model.note" class="ui-textarea" maxlength="500" rows="3"></textarea></label>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import TactileSelect from '../ui/TactileSelect.vue'
import TactileDatePicker from '../ui/TactileDatePicker.vue'
import LedgerCategoryCombobox from './LedgerCategoryCombobox.vue'
import { rankLedgerOptions } from './ledgerPreferences'

const props = defineProps({
  model: { type: Object, required: true },
  accounts: { type: Array, default: () => [] },
  categories: { type: Array, default: () => [] },
  kinds: { type: Array, default: () => [] },
  merchantOptions: { type: Array, default: () => [] },
  memberOptions: { type: Array, default: () => [] },
  projectOptions: { type: Array, default: () => [] },
  usageTransactions: { type: Array, default: () => [] },
  lockKind: Boolean
})

const requiresCategory = computed(() => ['INCOME', 'EXPENSE'].includes(props.model.kind))
// 调用方传入的已经是「最近 200 条」，这里不再重复排序整本账本
const recentTransactions = computed(() => props.usageTransactions || [])
const preferredAccounts = computed(() => rankLedgerOptions(props.accounts, recentTransactions.value,
  item => [item.accountId, item.targetAccountId]))
const transferTargets = computed(() => preferredAccounts.value.filter(item => String(item.id) !== String(props.model.accountId)))
const accountOptions = computed(() => preferredAccounts.value.map(account => ({ value: String(account.id), label: account.name })))
const transferTargetOptions = computed(() => transferTargets.value.map(account => ({ value: String(account.id), label: account.name })))
const merchantSelectOptions = computed(() => [{ value: '', label: '未指定' }, ...props.merchantOptions.map(value => ({ value, label: value }))])
const memberSelectOptions = computed(() => [{ value: '', label: '未指定' }, ...props.memberOptions.map(value => ({ value, label: value }))])
const projectSelectOptions = computed(() => [{ value: '', label: '未指定' }, ...props.projectOptions.map(value => ({ value, label: value }))])
function handleKindChange() {
  props.model.categoryId = ''
  if (props.model.kind !== 'TRANSFER') props.model.targetAccountId = ''
}
function handleAccountChange() {
  if (props.model.targetAccountId === props.model.accountId) props.model.targetAccountId = ''
}
</script>

<style scoped>
.transaction-editor-grid { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:12px }
.transaction-editor-grid label { display:flex; min-width:0; flex-direction:column; gap:5px; color:var(--ink2); font-size:12px }
.transaction-editor-grid input,.transaction-editor-grid select,.transaction-editor-grid textarea { width:100%; min-width:0; max-width:100%; box-sizing:border-box }
.transaction-editor-note { grid-column:1/-1 }
@media(max-width:560px){.transaction-editor-grid{grid-template-columns:1fr;gap:9px}.transaction-editor-note{grid-column:auto}}
</style>
