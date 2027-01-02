package com.salarytracker.task;

import java.time.ZoneId;

/**
 * ICS 日历订阅扩展事件 SPI：由 app 装配层实现以注入工时/账本等跨模块日历事件，
 * 保持 modules/task 模块边界纯净，不在 task 模块内直查其他域表。
 */
public interface TaskFeedExtraEventsProvider {
    void appendEvents(StringBuilder out, long userId, ZoneId zone);

    default void appendEvents(StringBuilder out, long userId, ZoneId zone, boolean includeLedger) {
        appendEvents(out, userId, zone);
    }
}
