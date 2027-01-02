package com.salarytracker.platform;

/**
 * 节假日数据刷新或清除缓存后发布的领域事件，用于通知工时等模块失效本地工作日历缓存。
 */
public record HolidaysRefreshedEvent(int year) {
}
