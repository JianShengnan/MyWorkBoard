import test from 'node:test'
import assert from 'node:assert/strict'
import { isRangeTask, taskAbandonedWithin, taskCompletedWithin, taskHitsDay, taskMatchesTimeWindow, taskOverdueBy, taskOverlapsKeys, taskRange, taskStartMoment } from './taskDates.js'

const day = (month, date, hour = 0) => new Date(2026, month - 1, date, hour)

test('时间段任务在区间内的每一天都算命中，首尾两天也包含', () => {
  const task = {
    startAt: day(11, 2, 9).toISOString(),
    dueAt: day(11, 6, 18).toISOString(),
  }
  for (const date of [2, 3, 4, 5, 6]) {
    assert.equal(taskHitsDay(task, day(11, date), day(11, date + 1)), true, `11/${date} 应命中`)
  }
  assert.equal(taskHitsDay(task, day(11, 1), day(11, 2)), false, '开始前一天不算')
  assert.equal(taskHitsDay(task, day(11, 7), day(11, 8)), false, '结束之后不算')
})

test('时间段任务的最后一天按整天算，结束时间在该天 0 点也算', () => {
  const task = {
    startAt: day(11, 2, 0).toISOString(),
    dueAt: day(11, 4, 0).toISOString(),
  }
  assert.equal(taskHitsDay(task, day(11, 4), day(11, 5)), true)
})

test('单日期任务口径不变：只认到期那天', () => {
  const task = { dueAt: day(11, 4, 20).toISOString() }
  assert.equal(taskHitsDay(task, day(11, 4), day(11, 5)), true)
  assert.equal(taskHitsDay(task, day(11, 3), day(11, 4)), false)
  assert.equal(taskHitsDay(task, day(11, 5), day(11, 6)), false)
})

test('同一天内的起止时间只算这一天，不会溢出到前后天', () => {
  const task = {
    startAt: day(11, 4, 9).toISOString(),
    dueAt: day(11, 4, 11).toISOString(),
  }
  // 同一天的时间窗仍是一个区间，但只落在当天
  assert.equal(isRangeTask(task), true)
  assert.equal(taskHitsDay(task, day(11, 4), day(11, 5)), true)
  assert.equal(taskHitsDay(task, day(11, 3), day(11, 4)), false)
  assert.equal(taskHitsDay(task, day(11, 5), day(11, 6)), false)
})

test('没有日期、日期非法或只有开始时间都不算命中', () => {
  assert.equal(taskHitsDay({}, day(11, 4), day(11, 5)), false)
  assert.equal(taskHitsDay({ dueAt: 'not-a-date' }, day(11, 4), day(11, 5)), false)
  assert.equal(taskHitsDay({ startAt: day(11, 4, 9).toISOString() }, day(11, 4), day(11, 5)), false)
})

test('按日期键判断时区间与筛选窗口有交集即可', () => {
  const parseKey = (key) => {
    const [year, month, date] = key.split('-').map(Number)
    return new Date(year, month - 1, date)
  }
  const task = {
    startAt: day(11, 2, 9).toISOString(),
    dueAt: day(11, 6, 18).toISOString(),
  }
  assert.equal(taskOverlapsKeys(task, '2026-11-04', '2026-11-04', parseKey), true)
  assert.equal(taskOverlapsKeys(task, '2026-10-20', '2026-10-31', parseKey), false)
  assert.equal(taskOverlapsKeys(task, '2026-11-01', '2026-11-02', parseKey), true)
  assert.equal(taskOverlapsKeys(task, '2026-11-06', '2026-11-10', parseKey), true)
  assert.equal(taskOverlapsKeys(task, '2026-11-07', '2026-11-10', parseKey), false)
})

test('时间段任务的起点取开始时间，单日期任务仍取到期时间', () => {
  const range = { startAt: day(11, 2, 9).toISOString(), dueAt: day(11, 6, 18).toISOString() }
  assert.equal(taskStartMoment(range).getTime(), day(11, 2, 9).getTime())
  const single = { dueAt: day(11, 4, 20).toISOString() }
  assert.equal(taskStartMoment(single).getTime(), day(11, 4, 20).getTime())
  assert.equal(taskStartMoment({}), null)
})

test('逾期判定按日期边界：当天到期不算，前一天及更早才算', () => {
  const today = day(11, 4)
  assert.equal(taskOverdueBy({ dueAt: day(11, 3, 23).toISOString() }, today), true)
  assert.equal(taskOverdueBy({ dueAt: day(11, 4, 0).toISOString() }, today), false, '当天 00:00 到期不算逾期')
  assert.equal(taskOverdueBy({ dueAt: day(11, 4, 23).toISOString() }, today), false)
  assert.equal(taskOverdueBy({ dueAt: day(11, 5, 9).toISOString() }, today), false)
  assert.equal(taskOverdueBy({}, today), false)
  assert.equal(taskOverdueBy({ dueAt: 'not-a-date' }, today), false)
})

test('时间段任务以区间结束判断逾期，跨到今天的不算', () => {
  const today = day(11, 4)
  assert.equal(taskOverdueBy({
    startAt: day(11, 1, 9).toISOString(),
    dueAt: day(11, 3, 18).toISOString(),
  }, today), true)
  assert.equal(taskOverdueBy({
    startAt: day(11, 2, 9).toISOString(),
    dueAt: day(11, 5, 18).toISOString(),
  }, today), false)
})

test('时间型智能清单窗口会把逾期任务一并带出，逾期基准独立于窗口起点', () => {
  const today = day(11, 4)
  const tomorrow = day(11, 5)
  const overdue = { dueAt: day(11, 1, 18).toISOString() }
  const dueToday = { dueAt: day(11, 4, 20).toISOString() }
  const windowTask = { dueAt: day(11, 6, 9).toISOString() }

  // 今天窗口：前一天已过期 + 今天到期
  assert.equal(taskMatchesTimeWindow(overdue, today, tomorrow, today), true)
  assert.equal(taskMatchesTimeWindow(dueToday, today, tomorrow, today), true)
  // 明天窗口：逾期仍带出，但「今天 20:00 到期」不算逾期，不进明天
  assert.equal(taskMatchesTimeWindow(overdue, tomorrow, day(11, 6), today), true)
  assert.equal(taskMatchesTimeWindow(dueToday, tomorrow, day(11, 6), today), false)
  // 最近 7 天窗口命中未来任务
  assert.equal(taskMatchesTimeWindow(windowTask, today, day(11, 11), today), true)
  // 不传逾期基准时退化为纯窗口判断
  assert.equal(taskMatchesTimeWindow(overdue, today, tomorrow), false)
})

test('已完成任务只归属完成那一刻所在的那一天', () => {
  const today = day(11, 4)
  const tomorrow = day(11, 5)
  const doneToday = { status: 'COMPLETED', dueAt: day(10, 20, 18).toISOString(), completedAt: day(11, 4, 10).toISOString() }
  const doneEarlier = { status: 'COMPLETED', dueAt: day(11, 2, 18).toISOString(), completedAt: day(11, 2, 18).toISOString() }

  assert.equal(taskCompletedWithin(doneToday, today, tomorrow), true)
  // 关键回归：10 天前完成、到期日也已过，不能因为「逾期」就留在今天的已完成里
  assert.equal(taskCompletedWithin(doneEarlier, today, tomorrow), false)
  // 到期日在今天但三天前就提前做完 —— 归属完成日，不属于今天
  const doneAhead = { status: 'COMPLETED', dueAt: day(11, 4, 20).toISOString(), completedAt: day(11, 1, 9).toISOString() }
  assert.equal(taskCompletedWithin(doneAhead, today, tomorrow), false)
  assert.equal(taskCompletedWithin({ completedAt: null }, today, tomorrow), false)
  assert.equal(taskCompletedWithin({ completedAt: 'not-a-date' }, today, tomorrow), false)
  // 边界：当天零点计入、次日零点不计入
  assert.equal(taskCompletedWithin({ completedAt: today.toISOString() }, today, tomorrow), true)
  assert.equal(taskCompletedWithin({ completedAt: tomorrow.toISOString() }, today, tomorrow), false)
})

test('已放弃任务按放弃时刻归属日期', () => {
  const today = day(11, 4)
  const tomorrow = day(11, 5)
  assert.equal(taskAbandonedWithin({ abandonedAt: day(11, 4, 15).toISOString() }, today, tomorrow), true)
  assert.equal(taskAbandonedWithin({ abandonedAt: day(11, 3, 15).toISOString() }, today, tomorrow), false)
  assert.equal(taskAbandonedWithin({ abandonedAt: null }, today, tomorrow), false)
})
