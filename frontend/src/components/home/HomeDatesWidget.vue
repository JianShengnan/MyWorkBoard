<template>
  <HomeWidgetFrame variant="tear" tone="cat-1" title="重要日子" :count="heroBadge" :editing="editing">
    <template #actions>
      <router-link class="hd-more" to="/tasks/countdowns">管理 →</router-link>
    </template>

    <div class="hd-body">
      <!-- 置顶主项：自动展示最近到期的一项 -->
      <router-link v-if="hero" class="hd-hero" :to="hero.to">
        <div class="hd-hero-copy">
          <span class="hd-tag">{{ hero.kindLabel }}</span>
          <b class="hd-hero-title">{{ hero.title }}</b>
          <small class="hd-hero-sub">{{ hero.sub }}</small>
        </div>
        <div class="hd-hero-days num">
          <b class="editorial-serif">{{ Math.abs(hero.days) }}</b>
          <small>{{ hero.days === 0 ? '今天' : hero.days > 0 ? '天后' : '天前' }}</small>
        </div>
      </router-link>

      <!-- 其余两类紧凑内凹条，均可点击直达 -->
      <div class="hd-list">
        <router-link v-for="row in secondaryRows" :key="row.key" class="hd-row" :to="row.to">
          <div class="hd-row-main">
            <b>{{ row.label }}</b>
            <small>{{ row.sub }}</small>
          </div>
          <span class="hd-row-right num" :class="row.tone">{{ row.right }}</span>
        </router-link>
      </div>
    </div>

    <template #footer>
      <span>节假日 · 发薪日 · 纪念日</span>
      <router-link class="hd-more" to="/calendar">完整日历 →</router-link>
    </template>
  </HomeWidgetFrame>
</template>

<script setup>
import { computed } from 'vue'
import HomeWidgetFrame from './HomeWidgetFrame.vue'
import { useAppStore } from '../../stores/app.js'
import { useTasksStore } from '../../stores/tasks.js'
import { useWorktimeStore } from '../../stores/worktime.js'
import { findBuiltinCountdown, holidaySummary, nearestCountdowns, paydaySummary } from './homeDashboard.js'
import { monthKeyOf } from './homeMetrics.js'

defineProps({ editing: Boolean })

const appStore = useAppStore()
const tasksStore = useTasksStore()
const worktimeStore = useWorktimeStore()

const today = new Date()

const holidayItem = computed(() => {
  const cd = findBuiltinCountdown(tasksStore.countdowns, 'holiday')
  const main = holidaySummary(cd, appStore.holidays || {}, { today, upcoming: 1 }).main
  if (!main) return null
  const name = (main.title || '').replace(/^距离/, '') || '节假日'
  return {
    key: 'holiday',
    kindLabel: '下一个节假日',
    title: name,
    label: `节假日 · ${name}`,
    days: main.days,
    sub: `${main.target.slice(5).replace('-', '/')} ${main.weekday}`,
    right: main.days === 0 ? '今天' : `${main.days} 天后`,
    tone: 'is-accent',
    to: '/calendar'
  }
})

const paydayItem = computed(() => {
  const cd = findBuiltinCountdown(tasksStore.countdowns, 'payday')
  const sum = paydaySummary(cd, { today })
  if (!sum) return null
  const month = monthKeyOf(today)
  const entry = worktimeStore.settings?.salaries?.[month]
  const salary = entry
    ? Number(worktimeStore.settings?.basis === 'pre' ? entry.pre : entry.post) || 0
    : Number(worktimeStore.settings?.basis === 'pre' ? worktimeStore.settings?.salaryPre : worktimeStore.settings?.salaryPost) || 0
  return {
    key: 'payday',
    kindLabel: '发薪日',
    title: '发薪日',
    label: '发薪日',
    days: Math.max(0, sum.days),
    sub: salary > 0
      ? `${sum.target.slice(5).replace('-', '/')} ${sum.weekday} · ¥${salary.toLocaleString('zh-CN', { maximumFractionDigits: 0 })}`
      : `${sum.target.slice(5).replace('-', '/')} ${sum.weekday}`,
    right: sum.days === 0 ? '今天发薪' : `${Math.max(0, sum.days)} 天后`,
    tone: 'is-up',
    to: '/worktime/settings'
  }
})

const customItem = computed(() => {
  const rows = nearestCountdowns(tasksStore.countdowns, { today, limit: 1 })
  const first = rows[0]
  if (!first) {
    return {
      key: 'countdown',
      kindLabel: '倒数纪念日',
      title: '自建倒数纪念日',
      label: '倒数纪念日',
      days: Number.POSITIVE_INFINITY,
      sub: '暂无自建纪念日',
      right: '+ 新建 →',
      tone: 'is-accent',
      to: '/tasks/countdowns',
      empty: true
    }
  }
  return {
    key: 'countdown',
    kindLabel: '倒数纪念日',
    title: first.title,
    label: first.title,
    days: first.days,
    sub: `${first.target.slice(5).replace('-', '/')} ${first.weekday}`,
    right: first.days === 0 ? '今天' : first.days > 0 ? `${first.days} 天后` : `${Math.abs(first.days)} 天前`,
    tone: 'is-accent',
    to: '/tasks/countdowns'
  }
})

const ordered = computed(() => {
  const items = [holidayItem.value, paydayItem.value, customItem.value].filter(Boolean)
  const valid = items.filter(i => !i.empty && i.days >= 0).sort((a, b) => a.days - b.days)
  const rest = items.filter(i => !valid.includes(i))
  return [...valid, ...rest]
})

const hero = computed(() => ordered.value[0] && !ordered.value[0].empty ? ordered.value[0] : null)
const secondaryRows = computed(() => hero.value ? ordered.value.slice(1) : ordered.value)
const heroBadge = computed(() => hero.value ? (hero.value.days === 0 ? '今天' : `${hero.value.days} 天`) : '')
</script>

<style scoped>
.hd-more { color: var(--accent-ink, var(--tactile-accent)); font-size: 11px; font-weight: 650; text-decoration: none; }
.hd-body { display: flex; height: 100%; min-height: 0; flex-direction: column; justify-content: space-between; gap: 12px; }
.hd-hero {
  display: flex; align-items: flex-end; justify-content: space-between; gap: 12px;
  padding: 6px 4px 2px; border-radius: 12px; color: inherit; text-decoration: none;
  transition: background-color 0.15s ease;
}
.hd-hero:hover { background: color-mix(in srgb, var(--well-bg) 55%, transparent); }
.hd-hero-copy { min-width: 0; display: flex; flex-direction: column; gap: 3px; }
.hd-tag { color: var(--accent-ink, var(--tactile-accent)); font-size: 11px; font-weight: 650; }
.hd-hero-title { color: var(--ink); font-size: 20px; font-weight: 720; letter-spacing: -0.02em; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.hd-hero-sub { color: var(--muted); font-size: 11.5px; font-variant-numeric: tabular-nums; }
.hd-hero-days { flex: 0 0 auto; display: flex; align-items: baseline; gap: 3px; }
.hd-hero-days b { color: var(--ink); font-size: 36px; font-weight: 700; line-height: 1; letter-spacing: -0.04em; }
.hd-hero-days small { color: var(--muted); font-size: 11.5px; }

.hd-list { display: flex; flex-direction: column; gap: 8px; padding-top: 10px; border-top: 1px dashed var(--line); }
.hd-row {
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  padding: 9px 11px; border: 1px solid var(--line); border-radius: 11px;
  background: var(--well-bg); box-shadow: var(--well-shadow);
  color: inherit; text-decoration: none; transition: border-color 0.15s ease;
}
.hd-row:hover { border-color: var(--line2); }
.hd-row-main { min-width: 0; display: flex; flex-direction: column; gap: 1px; }
.hd-row-main b { color: var(--ink); font-size: 12.5px; font-weight: 650; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.hd-row-main small { color: var(--muted); font-size: 11px; font-variant-numeric: tabular-nums; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.hd-row-right { flex: 0 0 auto; font-size: 12px; font-weight: 700; color: var(--ink2); }
.hd-row-right.is-up { color: var(--tactile-income, var(--up)); }
.hd-row-right.is-accent { color: var(--accent-ink, var(--tactile-accent)); }
</style>
