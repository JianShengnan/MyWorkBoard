package com.salarytracker.task;

import com.salarytracker.platform.ConflictException;
import com.salarytracker.task.TaskModels.Settings;
import com.salarytracker.task.TaskModels.SidebarPreferences;
import com.salarytracker.task.TaskModels.SidebarPreferencesCommand;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class TaskSettingsService {
    private final TaskServiceSupport support;

    TaskSettingsService(TaskServiceSupport support) {
        this.support = support;
    }

    Settings settings() {
        long userId = support.currentUser.id();
        support.ensureDefaults(userId);
        return support.jdbcTemplate.queryForObject("SELECT l.public_id, s.*,TIME_FORMAT(s.daily_summary_time,'%H:%i') summary_time," +
                        "TIME_FORMAT(s.quiet_start,'%H:%i') quiet_start_text,TIME_FORMAT(s.quiet_end,'%H:%i') quiet_end_text " +
                        "FROM task_setting s JOIN task_list l ON l.id = s.default_list_id WHERE s.user_id = ?",
                (result, rowNum) -> new Settings(result.getString("public_id"), result.getString("default_view"),
                        (Integer) result.getObject("default_reminder_minutes"), result.getString("default_due_date"),
                        result.getString("default_due_time"), result.getInt("week_start"),
                        result.getBoolean("show_lunar"), result.getBoolean("overlay_worktime"),
                        result.getBoolean("overlay_ledger"), result.getBoolean("overlay_holiday"),
                        result.getBoolean("overlay_habit"), result.getBoolean("notification_reminders"),
                        result.getBoolean("notification_overdue"), result.getString("summary_time"),
                        result.getString("quiet_start_text"), result.getString("quiet_end_text"),
                        result.getBoolean("feed_include_description"),
                        result.getBoolean("feed_include_ledger"), result.getString("timezone"),
                        result.getLong("revision")), userId);
    }

    Settings updateSettings(TaskModels.SettingsCommand command, String ifMatch) {
        if (command == null) throw new IllegalArgumentException("任务设置不能为空");
        Settings before = settings();
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("任务设置版本已变化", before.revision());
        long listId = support.resolveListId(support.currentUser.id(), command.defaultListId() == null ? before.defaultListId() : command.defaultListId());
        String view = support.enumValue(command.defaultView(), before.defaultView(), List.of("INBOX", "TODAY", "CALENDAR", "BOARD"), "defaultView");
        Integer reminder = command.defaultReminderMinutes() == null ? before.defaultReminderMinutes() : command.defaultReminderMinutes();
        if (reminder != null && (reminder < 0 || reminder > 10080)) throw new IllegalArgumentException("默认提醒必须在 0-10080 分钟");
        String defaultDueDate = command.defaultDueDate() == null ? before.defaultDueDate()
                : support.enumValue(command.defaultDueDate(), before.defaultDueDate(), List.of("TODAY", "NONE"), "defaultDueDate");
        String defaultDueTime = command.defaultDueTime() == null ? before.defaultDueTime()
                : support.requiredText(command.defaultDueTime(), "defaultDueTime", 16);
        if (!"NEXT_HOUR".equals(defaultDueTime) && !defaultDueTime.matches("(?:[01]\\d|2[0-3]):[0-5]\\d")) {
            throw new IllegalArgumentException("默认任务时间必须为 NEXT_HOUR 或 HH:mm");
        }
        int weekStart = command.weekStart() == null ? before.weekStart() : command.weekStart();
        if (weekStart != 0 && weekStart != 1) throw new IllegalArgumentException("一周起始日只能是周日或周一");
        String timezone = command.timezone() == null ? before.timezone() : support.requiredText(command.timezone(), "timezone", 64);
        try { ZoneId.of(timezone); } catch (Exception exception) { throw new IllegalArgumentException("timezone 无效"); }
        String summary = time(command.dailySummaryTime(), before.dailySummaryTime(), "每日摘要时间");
        String quietStart = time(command.quietStart(), before.quietStart(), "免打扰开始时间");
        String quietEnd = time(command.quietEnd(), before.quietEnd(), "免打扰结束时间");
        int changed = support.jdbcTemplate.update("UPDATE task_setting SET default_list_id=?,default_view=?,default_reminder_minutes=?,default_due_date=?,default_due_time=?,week_start=?," +
                        "show_lunar=?,overlay_worktime=?,overlay_ledger=?,overlay_holiday=?,overlay_habit=?,notification_reminders=?," +
                        "notification_overdue=?,daily_summary_time=?,quiet_start=?,quiet_end=?,feed_include_description=?,feed_include_ledger=?,timezone=?,revision=revision+1 " +
                "WHERE user_id=? AND revision=?", listId, view, reminder, defaultDueDate, defaultDueTime, weekStart,
                value(command.showLunar(), before.showLunar()), value(command.overlayWorktime(), before.overlayWorktime()),
                value(command.overlayLedger(), before.overlayLedger()), value(command.overlayHoliday(), before.overlayHoliday()),
                value(command.overlayHabit(), before.overlayHabit()), value(command.notificationReminders(), before.notificationReminders()),
                value(command.notificationOverdue(), before.notificationOverdue()), summary, quietStart, quietEnd,
                value(command.feedIncludeDescription(), before.feedIncludeDescription()),
                value(command.feedIncludeLedger(), before.feedIncludeLedger()),
                timezone, support.currentUser.id(), expected);
        if (changed != 1) throw new ConflictException("任务设置版本已变化", before.revision());
        support.invalidateZoneCache(support.currentUser.id());
        return settings();
    }

    SidebarPreferences sidebarPreferences() {
        long userId = support.currentUser.id();
        if (!support.initializedSidebarUsers.contains(userId)) {
            support.jdbcTemplate.update("INSERT IGNORE INTO task_sidebar_preference(user_id,hidden_system_views_json,pinned_system_views_json," +
                            "conditional_system_views_json,hidden_list_ids_json,pinned_list_ids_json,hidden_tag_ids_json,pinned_tag_ids_json,hidden_filter_ids_json," +
                            "pinned_filter_ids_json,collapsed_sections_json) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                    userId, "[]", "[]", "[]", "[]", "[]", "[]", "[]", "[]", "[]", "{}");
            support.initializedSidebarUsers.add(userId);
        }
        return support.jdbcTemplate.queryForObject("SELECT * FROM task_sidebar_preference WHERE user_id=?", (row, n) ->
                new SidebarPreferences(support.jsonList(row.getString("hidden_system_views_json")),
                        support.jsonList(row.getString("pinned_system_views_json")), support.jsonList(row.getString("conditional_system_views_json")),
                        support.jsonList(row.getString("hidden_list_ids_json")),
                        support.jsonList(row.getString("pinned_list_ids_json")), support.jsonList(row.getString("hidden_tag_ids_json")),
                        support.jsonList(row.getString("pinned_tag_ids_json")), support.jsonList(row.getString("hidden_filter_ids_json")),
                        support.jsonList(row.getString("pinned_filter_ids_json")), support.jsonMap(row.getString("collapsed_sections_json")),
                        row.getLong("revision")), userId);
    }

    SidebarPreferences updateSidebarPreferences(SidebarPreferencesCommand command, String ifMatch) {
        if (command == null) throw new IllegalArgumentException("侧栏偏好不能为空");
        SidebarPreferences before = sidebarPreferences();
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("侧栏偏好已被其他操作更新", before.revision());
        List<String> hiddenViews = preferenceIds(command.hiddenSystemViews(), 20);
        List<String> pinnedViews = preferenceIds(command.pinnedSystemViews(), 20);
        List<String> conditionalViews = preferenceIds(command.conditionalSystemViews(), 20);
        validateSystemViews(hiddenViews); validateSystemViews(pinnedViews);
        validateConditionalSystemViews(conditionalViews);
        List<String> hiddenLists = ownedPreferenceIds(command.hiddenListIds(), "task_list");
        List<String> pinnedLists = ownedPreferenceIds(command.pinnedListIds(), "task_list");
        List<String> hiddenTags = ownedPreferenceIds(command.hiddenTagIds(), "task_tag");
        List<String> pinnedTags = ownedPreferenceIds(command.pinnedTagIds(), "task_tag");
        List<String> hiddenFilters = ownedPreferenceIds(command.hiddenFilterIds(), "task_filter");
        List<String> pinnedFilters = ownedPreferenceIds(command.pinnedFilterIds(), "task_filter");
        Map<String, Boolean> collapsed = command.collapsedSections() == null ? Map.of() : command.collapsedSections();
        if (collapsed.size() > 20 || collapsed.keySet().stream().anyMatch(key -> !key.matches("[A-Za-z0-9_-]{1,40}")))
            throw new IllegalArgumentException("侧栏分区折叠状态无效");
        int changed = support.jdbcTemplate.update("UPDATE task_sidebar_preference SET hidden_system_views_json=?,pinned_system_views_json=?," +
                        "conditional_system_views_json=?,hidden_list_ids_json=?,pinned_list_ids_json=?,hidden_tag_ids_json=?,pinned_tag_ids_json=?," +
                        "hidden_filter_ids_json=?,pinned_filter_ids_json=?,collapsed_sections_json=?,revision=revision+1 " +
                        "WHERE user_id=? AND revision=?",
                support.json(hiddenViews), support.json(pinnedViews), support.json(conditionalViews),
                support.json(hiddenLists), support.json(pinnedLists), support.json(hiddenTags), support.json(pinnedTags),
                support.json(hiddenFilters), support.json(pinnedFilters), support.json(collapsed), support.currentUser.id(), expected);
        if (changed != 1) throw new ConflictException("侧栏偏好已被其他操作更新", before.revision());
        return sidebarPreferences();
    }

    private List<String> preferenceIds(List<String> values, int limit) {
        List<String> normalized = values == null ? List.of() : values.stream().filter(Objects::nonNull).map(String::trim)
                .filter(value -> !value.isBlank()).distinct().toList();
        if (normalized.size() > limit) throw new IllegalArgumentException("侧栏偏好项目过多");
        return normalized;
    }

    private List<String> ownedPreferenceIds(List<String> values, String table) {
        if (!List.of("task_list", "task_tag", "task_filter").contains(table)) throw new IllegalArgumentException("侧栏资源无效");
        List<String> ids = preferenceIds(values, 500);
        for (String id : ids) {
            long count = support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE public_id=? AND user_id=?", Long.class, id, support.currentUser.id());
            if (count == 0) throw new IllegalArgumentException("侧栏偏好包含不存在或不属于当前账号的对象");
        }
        return ids;
    }

    private void validateSystemViews(List<String> values) {
        if (!List.of("INBOX", "TODAY", "TOMORROW", "NEXT7", "ALL", "COMPLETED", "ABANDONED", "TRASH", "CALENDAR",
                        "all", "today", "tomorrow", "next7", "assigned", "inbox", "summary", "this-week", "next-week",
                        "no-date", "no-tag", "completed", "abandoned", "trash", "archived")
                .containsAll(values)) throw new IllegalArgumentException("系统视图无效");
    }

    private void validateConditionalSystemViews(List<String> values) {
        if (!List.of("all", "today", "tomorrow", "next7", "assigned", "inbox", "this-week", "next-week",
                        "no-date", "no-tag", "completed", "abandoned", "trash", "archived")
                .containsAll(values)) throw new IllegalArgumentException("按内容显示的系统视图无效");
    }

    private boolean value(Boolean requested, boolean fallback) {
        return requested == null ? fallback : requested;
    }

    private String time(String requested, String fallback, String label) {
        String value = requested == null ? fallback : requested.trim();
        if (value == null || value.isBlank()) return null;
        try { return LocalTime.parse(value).toString(); }
        catch (Exception exception) { throw new IllegalArgumentException(label + "格式应为 HH:mm"); }
    }
}
