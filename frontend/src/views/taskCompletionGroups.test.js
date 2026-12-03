import test from 'node:test'
import assert from 'node:assert/strict'
import { completionDayKey, groupTasksByCompletionDay } from './taskCompletionGroups.js'

const day = (month, date, hour = 0) => new Date(2026, month - 1, date, hour)
const today = day(11, 4, 12)

test('按完成日分组，组序沿用入参顺序（已完成时间倒序）', () => {
  const tasks = [
    { publicId: 'a', completedAt: day(11, 4, 10).toISOString() },
    { publicId: 'b', completedAt: day(11, 4, 9).toISOString() },
    { publicId: 'c', completedAt: day(11, 3, 20).toISOString() },
    { publicId: 'd', completedAt: day(10, 31, 8).toISOString() }
  ]
  const groups = groupTasksByCompletionDay(tasks, { today })
  assert.deepEqual(groups.map(group => group.key), ['2026-11-04', '2026-11-03', '2026-10-31'])
  assert.deepEqual(groups.map(group => group.label), ['今天', '昨天', '10月31日 周六'])
  assert.deepEqual(groups[0].tasks.map(task => task.publicId), ['a', 'b'])
})

test('同一个任务只落进一个日期组，跨年补年份', () => {
  const tasks = [{ publicId: 'x', completedAt: day(12, 30, 9).toISOString() }]
  const groups = groupTasksByCompletionDay(tasks, { today: new Date(2027, 0, 2, 10) })
  assert.equal(groups.length, 1)
  assert.equal(groups[0].label, '2026年12月30日 周三')
})

test('缺少完成时间的任务收进最后一组，不会消失', () => {
  const tasks = [
    { publicId: 'a', completedAt: day(11, 4, 10).toISOString() },
    { publicId: 'legacy', completedAt: null },
    { publicId: 'bad', completedAt: 'not-a-date' }
  ]
  const groups = groupTasksByCompletionDay(tasks, { today })
  assert.deepEqual(groups.map(group => group.key), ['2026-11-04', 'unknown'])
  assert.equal(groups[1].label, '完成时间未知')
  assert.deepEqual(groups[1].tasks.map(task => task.publicId), ['legacy', 'bad'])
})

test('已放弃清单按放弃时刻分组', () => {
  const tasks = [
    { publicId: 'a', abandonedAt: day(11, 4, 10).toISOString() },
    { publicId: 'b', abandonedAt: day(11, 2, 10).toISOString() }
  ]
  const groups = groupTasksByCompletionDay(tasks, { field: 'abandonedAt', today })
  assert.deepEqual(groups.map(group => group.key), ['2026-11-04', '2026-11-02'])
  assert.equal(completionDayKey(tasks[1], 'abandonedAt'), '2026-11-02')
  assert.equal(completionDayKey(tasks[1], 'completedAt'), null)
})

test('空列表返回空分组，不产生空组头', () => {
  assert.deepEqual(groupTasksByCompletionDay([], { today }), [])
  assert.deepEqual(groupTasksByCompletionDay(undefined, { today }), [])
})
