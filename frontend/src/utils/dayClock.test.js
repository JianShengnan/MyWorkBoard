import test from "node:test";
import assert from "node:assert/strict";
import { localDayKey, msUntilNextDay, startOfLocalDay } from "./dayClock.js";

test("localDayKey 按本地日历补零，不涉及时区换算", () => {
  assert.equal(localDayKey(new Date(2026, 0, 5, 23, 59)), "2026-01-05");
  assert.equal(localDayKey(new Date(2026, 11, 31, 0, 0)), "2026-12-31");
});

test("startOfLocalDay 归零且不修改入参", () => {
  const source = new Date(2026, 5, 18, 21, 30, 15, 500);
  const start = startOfLocalDay(source);
  assert.equal(start.getHours(), 0);
  assert.equal(start.getMinutes(), 0);
  assert.equal(start.getSeconds(), 0);
  assert.equal(start.getMilliseconds(), 0);
  assert.equal(start.getDate(), 18);
  assert.equal(source.getHours(), 21);
});

test("msUntilNextDay 落在 (0, 24h] 且跨天结果为整天的长度", () => {
  const justBeforeMidnight = new Date(2026, 5, 18, 23, 59, 0);
  const wait = msUntilNextDay(justBeforeMidnight);
  assert.ok(wait >= 1000 && wait <= 61 * 1000);

  const atMidnight = new Date(2026, 5, 18, 0, 0, 0);
  const day = msUntilNextDay(atMidnight);
  assert.ok(day >= 24 * 60 * 60 * 1000 && day <= 24 * 60 * 60 * 1000 + 1000);
});
