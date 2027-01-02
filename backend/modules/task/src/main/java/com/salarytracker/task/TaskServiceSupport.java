package com.salarytracker.task;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.salarytracker.identity.CurrentUserResolver;
import com.salarytracker.platform.ConflictException;
import com.salarytracker.platform.NotFoundException;
import com.salarytracker.task.TaskModels.ListGroup;
import com.salarytracker.task.TaskModels.TaskItem;
import com.salarytracker.task.TaskModels.TaskList;
import com.salarytracker.task.TaskModels.TaskTag;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class TaskServiceSupport {
    static final ObjectMapper JSON = new ObjectMapper();
    static final String TASK_COLUMNS = "t.id task_id, t.public_id,t.user_id, l.public_id list_public_id, t.title, t.description, " +
            "t.status, t.priority, t.start_at, t.due_at, t.all_day, t.timezone, t.duration_minutes, " +
            "t.source, t.completed_at, t.abandoned_at, t.revision, t.deleted, t.deleted_at, " +
            "t.sort_order,t.focus_minutes,t.created_at,t.updated_at, " +
            "parent_task.public_id parent_public_id, " +
            "t.rrule,t.recurrence_anchor,t.series_id,t.series_sequence,t.planned_due_at,t.item_kind";
    static final String TASK_FROM = " FROM task t JOIN task_list l ON l.id = t.list_id LEFT JOIN task parent_task ON parent_task.id = t.parent_id ";
    private static final long ZONE_CACHE_TTL_MS = 60_000L;

    final JdbcTemplate jdbcTemplate;
    final CurrentUserResolver currentUser;
    final TaskChangeLog changeLog;
    final TaskRecurrenceCalendar recurrenceCalendar;
    final TransactionTemplate transactionTemplate;
    /** 已确认初始化过收集箱与任务设置的用户，避免每个读请求都跑 INSERT IGNORE。 */
    private final Set<Long> initializedUsers = ConcurrentHashMap.newKeySet();
    /** 已确认初始化过侧栏偏好的用户，避免每次 GET sidebar-preferences 都执行 INSERT IGNORE。 */
    final Set<Long> initializedSidebarUsers = ConcurrentHashMap.newKeySet();
    private final Map<Long, CachedZone> zoneCache = new ConcurrentHashMap<>();
    /**
     * 清单/标签/分组是纯字典表，读多写少，前端每个同步周期都会拉一次。
     * 放在进程内而不是引入 Redis：单实例部署下没有跨进程共享需求，
     * 写操作在本类内统一失效，集群化之前不需要外部缓存。
     */
    final Cache<String, Object> dictionaryCache = Caffeine.newBuilder()
            .maximumSize(512)
            .expireAfterWrite(Duration.ofMinutes(2))
            .build();

    TaskServiceSupport(JdbcTemplate jdbcTemplate, CurrentUserResolver currentUser, TaskChangeLog changeLog,
                       TaskRecurrenceCalendar recurrenceCalendar, PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.currentUser = currentUser;
        this.changeLog = changeLog;
        this.recurrenceCalendar = recurrenceCalendar;
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
    }

    /** 清单/标签/分组任一写操作后调用，只失效当前用户，别的账号的缓存不受影响。 */
    void invalidateDictionaries(long userId) {
        String prefix = userId + ":";
        dictionaryCache.asMap().keySet().removeIf(key -> key.startsWith(prefix));
    }

    void invalidateZoneCache(long userId) {
        zoneCache.remove(userId);
    }

    /**
     * 保证用户有收集箱清单与任务设置。原先每个读接口进来都要跑 2 条 INSERT IGNORE + 2 条 SELECT，
     * 而这两张表一旦建好就不会消失，所以只在该用户首次进入时执行一次。
     * 多实例或重启后各进程各跑一次，INSERT IGNORE 本身幂等。
     */
    void ensureDefaults(long userId) {
        if (initializedUsers.contains(userId)) {
            List<Long> existing = jdbcTemplate.query(
                    "SELECT id FROM task_list WHERE user_id = ? AND system_key = 'INBOX'",
                    (rs, rowNum) -> rs.getLong(1), userId);
            if (!existing.isEmpty()) return;
            initializedUsers.remove(userId);
        }
        jdbcTemplate.update("INSERT IGNORE INTO task_list (public_id, user_id, name, system_key, sort_order) " +
                "VALUES (?, ?, '收集箱', 'INBOX', 0)", UUID.randomUUID().toString(), userId);
        Long inboxId = jdbcTemplate.queryForObject(
                "SELECT id FROM task_list WHERE user_id = ? AND system_key = 'INBOX' FOR SHARE", Long.class, userId);
        String timezone = jdbcTemplate.queryForObject("SELECT timezone FROM app_user WHERE id = ?", String.class, userId);
        jdbcTemplate.update("INSERT IGNORE INTO task_setting (user_id, default_list_id, default_view, week_start, timezone) " +
                "VALUES (?, ?, 'INBOX', 1, ?)", userId, inboxId, timezone == null ? "Asia/Shanghai" : timezone);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            initializedUsers.add(userId);
                        }
                    });
        } else {
            initializedUsers.add(userId);
        }
    }

    long resolveListId(long userId, String publicId) {
        String requested = publicId;
        if (requested == null || requested.isBlank()) {
            List<Long> rows = jdbcTemplate.query(
                    "SELECT default_list_id FROM task_setting WHERE user_id = ?",
                    (result, rowNum) -> result.getLong(1), userId);
            if (!rows.isEmpty()) return rows.get(0);
            return jdbcTemplate.queryForObject(
                    "SELECT default_list_id FROM task_setting WHERE user_id = ? FOR SHARE",
                    Long.class, userId);
        }
        List<Long> rows = jdbcTemplate.query("SELECT id FROM task_list WHERE public_id = ? AND user_id = ? AND deleted = FALSE",
                (result, rowNum) -> result.getLong(1), validUuid(requested, "listId"), userId);
        if (rows.isEmpty()) throw new NotFoundException("任务清单不存在");
        return rows.get(0);
    }

    /**
     * 用户时区几乎不变，但每个视图查询都要用一次（TODAY/TOMORROW/NEXT7 都调它），
     * 缓存 60 秒足够便宜，也让库里直接改过时区的情况最多滞后一分钟生效。
     */
    ZoneId userZone(long userId) {
        long now = System.currentTimeMillis();
        CachedZone cached = zoneCache.get(userId);
        if (cached != null && cached.expiresAt() > now) return cached.zone();
        List<String> settingZones = jdbcTemplate.query("SELECT timezone FROM task_setting WHERE user_id=?",
                (row, n) -> row.getString(1), userId);
        String timezone = !settingZones.isEmpty() && settingZones.get(0) != null && !settingZones.get(0).isBlank()
                ? settingZones.get(0)
                : jdbcTemplate.queryForObject("SELECT timezone FROM app_user WHERE id=?", String.class, userId);
        ZoneId zone;
        try {
            zone = ZoneId.of(timezone == null || timezone.isBlank() ? "Asia/Shanghai" : timezone);
        } catch (Exception ignored) {
            zone = ZoneId.of("Asia/Shanghai");
        }
        if (zoneCache.size() > 4096) zoneCache.clear();
        zoneCache.put(userId, new CachedZone(zone, now + ZONE_CACHE_TTL_MS));
        return zone;
    }

    boolean existsForAnother(String table, String publicId) {
        if (!List.of("task_list", "task_tag").contains(table)) return false;
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE public_id=? AND user_id<>?",
                Long.class, validUuid(publicId, "entityId"), currentUser.id()) > 0;
    }

    void appendActivity(long userId, String taskPublicId, String eventType, String summary, String detailJson) {
        jdbcTemplate.update("INSERT INTO task_activity(public_id,user_id,task_id,event_type,summary,detail_json) " +
                        "SELECT ?,user_id,id,?,?,? FROM task WHERE public_id=? AND user_id=?",
                UUID.randomUUID().toString(), eventType, summary, detailJson, taskPublicId, userId);
    }

    int nextOrder(String table, long userId) {
        if (!List.of("task_list", "task_list_group", "task_tag").contains(table)) {
            throw new IllegalArgumentException("排序资源无效");
        }
        return jdbcTemplate.queryForObject("SELECT COALESCE(MAX(sort_order),-1)+1 FROM " + table + " WHERE user_id=?",
                Integer.class, userId);
    }

    long nextListOrder(long userId) {
        return jdbcTemplate.queryForObject("SELECT COALESCE(MAX(sort_order),0)+1024 FROM task_list WHERE user_id=?",
                Long.class, userId);
    }

    TaskEnrichment loadEnrichment(List<Long> taskIds, long userId) {
        if (taskIds.isEmpty()) return new TaskEnrichment(Map.of(), Map.of(), Map.of(), Map.of());
        String placeholders = String.join(",", Collections.nCopies(taskIds.size(), "?"));
        Object[] keys = taskIds.toArray();
        Map<Long, List<String>> tags = new HashMap<>();
        for (TagLinkRow row : jdbcTemplate.query("SELECT l.task_id, tg.public_id FROM task_tag_link l " +
                        "JOIN task_tag tg ON tg.id = l.tag_id WHERE l.task_id IN (" + placeholders + ") " +
                        "ORDER BY tg.sort_order, tg.id",
                (result, rowNum) -> new TagLinkRow(result.getLong(1), result.getString(2)), keys)) {
            tags.computeIfAbsent(row.taskId(), key -> new ArrayList<>()).add(row.publicId());
        }
        Map<Long, List<TaskModels.ChecklistItem>> checklist = new HashMap<>();
        for (ChecklistRow row : jdbcTemplate.query("SELECT task_id,public_id,title,completed,sort_order,revision,remind_at " +
                        "FROM task_checklist_item WHERE task_id IN (" + placeholders + ") AND deleted=FALSE " +
                        "ORDER BY sort_order,id",
                (result, rowNum) -> new ChecklistRow(result.getLong("task_id"), new TaskModels.ChecklistItem(
                        result.getString("public_id"), result.getString("title"), result.getBoolean("completed"),
                        result.getInt("sort_order"), result.getLong("revision"),
                        result.getTimestamp("remind_at") == null ? null : instant(result.getTimestamp("remind_at")))),
                keys)) {
            checklist.computeIfAbsent(row.taskId(), key -> new ArrayList<>()).add(row.item());
        }
        Map<Long, int[]> subtasks = new HashMap<>();
        List<Object> subtaskArgs = new ArrayList<>(taskIds);
        subtaskArgs.add(userId);
        jdbcTemplate.query("SELECT parent_id, COUNT(*) total, SUM(status = 'COMPLETED') done FROM task " +
                        "WHERE parent_id IN (" + placeholders + ") AND user_id = ? AND deleted = FALSE GROUP BY parent_id",
                (result, rowNum) -> subtasks.put(result.getLong("parent_id"),
                        new int[]{result.getInt("done"), result.getInt("total")}), subtaskArgs.toArray());
        Map<Long, Integer> attachments = new HashMap<>();
        jdbcTemplate.query("SELECT task_id, COUNT(*) cnt FROM task_attachment " +
                        "WHERE task_id IN (" + placeholders + ") AND deleted = FALSE GROUP BY task_id",
                (result, rowNum) -> attachments.put(result.getLong("task_id"), result.getInt("cnt")), keys);
        return new TaskEnrichment(tags, checklist, subtasks, attachments);
    }

    TaskItem taskForUser(long userId, String publicId) {
        return taskForUser(userId, publicId, false);
    }

    TaskItem taskForUser(long userId, String publicId, boolean deleted) {
        String id = validUuid(publicId, "publicId");
        String sql = "SELECT " + TASK_COLUMNS + TASK_FROM +
                "WHERE t.public_id = ? AND t.user_id = ? AND t.deleted = ? AND l.deleted = FALSE";
        List<TaskItem> rows = jdbcTemplate.query(sql, (result, rowNum) -> task(result), id, userId, deleted);
        if (rows.isEmpty()) {
            rows = jdbcTemplate.query(sql + " FOR SHARE", (result, rowNum) -> task(result), id, userId, deleted);
        }
        if (rows.isEmpty()) throw new NotFoundException("任务不存在");
        return rows.get(0);
    }

    TaskItem taskForUserIncludingDeleted(long userId, String publicId) {
        List<TaskItem> rows = jdbcTemplate.query("SELECT " + TASK_COLUMNS + TASK_FROM +
                        "WHERE t.public_id=? AND t.user_id=?",
                (result, rowNum) -> task(result), validUuid(publicId, "publicId"), userId);
        if (rows.isEmpty()) throw new NotFoundException("任务不存在");
        return rows.get(0);
    }

    /** 单条路径（详情、导出、定时扫描）：没有可复用的批量上下文，仍按需查附属数据。 */
    TaskItem task(ResultSet result) throws SQLException {
        return task(result, null);
    }

    /**
     * @param enrichment 列表页批量预取的结果；传 null 表示单条路径，逐项查库
     */
    TaskItem task(ResultSet result, TaskEnrichment enrichment) throws SQLException {
        String publicId = result.getString("public_id");
        long userId = result.getLong("user_id");
        long taskId = result.getLong("task_id");
        List<String> tags;
        List<TaskModels.ChecklistItem> checklist;
        int completedSubtasks;
        int totalSubtasks;
        int attachmentCount;
        if (enrichment == null) {
            tags = jdbcTemplate.query("SELECT t.public_id FROM task_tag t JOIN task_tag_link l ON l.tag_id=t.id " +
                            "WHERE l.task_id=? ORDER BY t.sort_order, t.id",
                    (row, rowNum) -> row.getString(1), taskId);
            checklist = jdbcTemplate.query("SELECT public_id,title,completed,sort_order,revision,remind_at " +
                            "FROM task_checklist_item WHERE task_id=? " +
                            "AND deleted=FALSE ORDER BY sort_order,id", (row, rowNum) -> new TaskModels.ChecklistItem(
                            row.getString("public_id"), row.getString("title"), row.getBoolean("completed"),
                            row.getInt("sort_order"), row.getLong("revision"),
                            row.getTimestamp("remind_at") == null ? null : instant(row.getTimestamp("remind_at"))), taskId);
            int[] subtaskCounts = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*), COALESCE(SUM(status='COMPLETED'),0) FROM task " +
                            "WHERE parent_id=? AND user_id=? AND deleted=FALSE",
                    (row, rowNum) -> new int[]{row.getInt(2), row.getInt(1)}, taskId, userId);
            completedSubtasks = subtaskCounts[0];
            totalSubtasks = subtaskCounts[1];
            Integer att = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM task_attachment WHERE task_id=? AND deleted=FALSE",
                    Integer.class, taskId);
            attachmentCount = att == null ? 0 : att;
        } else {
            tags = enrichment.tags().getOrDefault(taskId, List.of());
            checklist = enrichment.checklist().getOrDefault(taskId, List.of());
            int[] counts = enrichment.subtasks().getOrDefault(taskId, TaskEnrichment.NO_SUBTASKS);
            completedSubtasks = counts[0];
            totalSubtasks = counts[1];
            attachmentCount = enrichment.attachments().getOrDefault(taskId, 0);
        }
        return new TaskItem(publicId, result.getString("list_public_id"),
                result.getString("title"), result.getString("description"), result.getString("status"),
                result.getString("priority"), instant(result.getTimestamp("start_at")),
                instant(result.getTimestamp("due_at")), result.getBoolean("all_day"), result.getString("timezone"),
                (Integer) result.getObject("duration_minutes"), result.getString("source"),
                instant(result.getTimestamp("completed_at")), result.getLong("revision"),
                result.getString("parent_public_id"), tags, checklist, completedSubtasks, totalSubtasks,
                result.getBoolean("deleted"), instant(result.getTimestamp("deleted_at")), result.getString("rrule"),
                result.getString("recurrence_anchor"), result.getString("series_id"),
                (Integer) result.getObject("series_sequence"), instant(result.getTimestamp("planned_due_at")),
                result.getLong("sort_order"), result.getInt("focus_minutes"), instant(result.getTimestamp("created_at")),
                attachmentCount, instant(result.getTimestamp("abandoned_at")), result.getString("item_kind"),
                instant(result.getTimestamp("updated_at")));
    }

    TaskList listForUser(long userId, String publicId, boolean deleted) {
        List<TaskList> rows = jdbcTemplate.query("SELECT l.public_id,(SELECT g.public_id FROM task_list_group g WHERE g.id=l.group_id) group_public_id," +
                        "l.name,l.color,l.icon,l.system_key,l.sort_order,l.archived,l.is_pinned,l.view_type,l.object_type,l.show_in_smart_lists,l.revision " +
                        "FROM task_list l WHERE l.public_id=? AND l.user_id=? AND l.deleted=?",
                (result, rowNum) -> taskList(result),
                validUuid(publicId, "publicId"), userId, deleted);
        if (rows.isEmpty()) throw new NotFoundException("任务清单不存在");
        return rows.get(0);
    }

    TaskList taskList(ResultSet result) throws SQLException {
        return new TaskList(result.getString("public_id"), result.getString("group_public_id"), result.getString("name"), result.getString("color"),
                result.getString("icon"), result.getString("system_key"), result.getLong("sort_order"),
                result.getBoolean("archived"), result.getBoolean("is_pinned"), result.getString("view_type"),
                result.getString("object_type"), result.getBoolean("show_in_smart_lists"), result.getLong("revision"));
    }

    ListGroup listGroupForUser(long userId, String publicId) {
        List<ListGroup> rows = jdbcTemplate.query("SELECT public_id,name,color,icon,sort_order,is_pinned,revision FROM task_list_group " +
                        "WHERE public_id=? AND user_id=?", (result, rowNum) -> listGroup(result),
                validUuid(publicId, "publicId"), userId);
        if (rows.isEmpty()) throw new NotFoundException("清单分组不存在");
        return rows.get(0);
    }

    ListGroup listGroup(ResultSet result) throws SQLException {
        return new ListGroup(result.getString("public_id"), result.getString("name"), result.getString("color"),
                result.getString("icon"), result.getInt("sort_order"), result.getBoolean("is_pinned"),
                result.getLong("revision"));
    }

    TaskTag tagForUser(long userId, String publicId) {
        List<TaskTag> rows = jdbcTemplate.query("SELECT t.public_id,p.public_id parent_public_id,t.name,t.color,t.icon,t.sort_order,t.revision " +
                        "FROM task_tag t LEFT JOIN task_tag p ON p.id=t.parent_id WHERE t.public_id=? AND t.user_id=? AND t.deleted=FALSE",
                (result, rowNum) -> tag(result), validUuid(publicId, "publicId"), userId);
        if (rows.isEmpty()) throw new NotFoundException("任务标签不存在");
        return rows.get(0);
    }

    TaskTag tag(ResultSet result) throws SQLException {
        return new TaskTag(result.getString("public_id"), result.getString("parent_public_id"), result.getString("name"),
                result.getString("color"), result.getString("icon"), result.getInt("sort_order"), result.getLong("revision"));
    }

    void ensureUpdated(int updated, long userId, String publicId) {
        if (updated > 0) return;
        TaskItem current = taskForUser(userId, publicId);
        throw new ConflictException("任务版本已变化", current.revision());
    }

    static TaskModels.SyncEntity syncEntity(TaskItem item, boolean deleted) {
        return new TaskModels.SyncEntity(item.publicId(), item.listId(), item.title(), item.description(), item.status(),
                item.priority(), item.startAt(), item.dueAt(), item.allDay(), item.timezone(), item.durationMinutes(),
                item.source(), item.completedAt(), item.revision(), deleted, item.parentId(), item.tagIds(),
                item.checklist(), item.deletedAt(), null, null, null, null, (long) item.sortOrder(), null, item.rrule(),
                item.recurrenceAnchor(), item.seriesId(), item.seriesSequence(), item.plannedDueAt(), item.focusMinutes(),
                Map.of("abandonedAt", item.abandonedAt() == null ? "" : item.abandonedAt(),
                        "itemKind", item.itemKind() == null ? "TASK" : item.itemKind()));
    }

    static TaskModels.SyncEntity syncEntity(TaskList item, boolean deleted) {
        return new TaskModels.SyncEntity(item.publicId(), null, null, null, null, null, null, null, false,
                null, null, null, null, item.revision() + (deleted ? 1 : 0), deleted, null, List.of(), List.of(), null,
                item.name(), item.color(), item.icon(), item.systemKey(), item.sortOrder(), item.archived(), null, null,
                null, null, null, null, Map.of("pinned", item.pinned(), "viewType", item.viewType(), "objectType", item.objectType(), "showInSmartLists", item.showInSmartLists()));
    }

    static TaskModels.SyncEntity syncEntity(TaskTag item, boolean deleted) {
        return new TaskModels.SyncEntity(item.publicId(), null, null, null, null, null, null, null, false,
                null, null, null, null, item.revision() + (deleted ? 1 : 0), deleted, item.parentId(), List.of(), List.of(), null,
                item.name(), item.color(), item.icon(), null, (long) item.sortOrder(), null, null, null, null, null, null, null, null);
    }

    long requiredRevision(String raw) {
        String value = requiredText(raw, "If-Match", 40).replace("W/", "").replace("\"", "");
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("If-Match 必须是 revision");
        }
    }

    String validUuid(String value, String field) {
        try {
            return UUID.fromString(value).toString();
        } catch (Exception exception) {
            throw new IllegalArgumentException(field + " 必须是 UUID");
        }
    }

    String optionalStatus(String value) {
        if (value == null || value.isBlank()) return null;
        return enumValue(value, null, List.of("OPEN", "COMPLETED", "ABANDONED"), "status");
    }

    String enumValue(String value, String fallback, List<String> allowed, String field) {
        String normalized = value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) throw new IllegalArgumentException(field + " 无效");
        return normalized;
    }

    String requiredText(String value, String field, int max) {
        String result = optionalText(value, max);
        if (result == null || result.isBlank()) throw new IllegalArgumentException(field + " 必填");
        return result;
    }

    String optionalText(String value, int max) {
        if (value == null) return null;
        String result = value.trim();
        if (result.length() > max) throw new IllegalArgumentException("内容长度不能超过 " + max);
        return result;
    }

    Instant parseInstant(String value, String field) {
        if (value == null || value.isBlank()) return null;
        try {
            return Instant.parse(value);
        } catch (Exception exception) {
            throw new IllegalArgumentException(field + " 必须是 UTC ISO-8601 时间");
        }
    }

    Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    String instant(Timestamp value) {
        return value == null ? null : value.toInstant().toString();
    }

    String json(Object value) {
        try { return JSON.writeValueAsString(value); } catch (Exception exception) { throw new IllegalStateException("侧栏偏好序列化失败", exception); }
    }

    List<String> jsonList(String value) {
        try { return JSON.readValue(value, new TypeReference<>() { }); } catch (Exception exception) { throw new IllegalStateException("侧栏偏好数据损坏", exception); }
    }

    Map<String, Boolean> jsonMap(String value) {
        try { return JSON.readValue(value, new TypeReference<>() { }); } catch (Exception exception) { throw new IllegalStateException("侧栏偏好数据损坏", exception); }
    }

    /**
     * 列表页一次要补齐的四类附属数据（标签、检查项、子任务进度、附件计数）。按任务主键归集，
     * 彻底消除 TASK_COLUMNS 内的逐行关联子查询。
     */
    record TaskEnrichment(Map<Long, List<String>> tags,
                          Map<Long, List<TaskModels.ChecklistItem>> checklist,
                          Map<Long, int[]> subtasks,
                          Map<Long, Integer> attachments) {
        /** 下标 0 是已完成子任务数，1 是子任务总数。 */
        static final int[] NO_SUBTASKS = new int[]{0, 0};
    }

    private record TagLinkRow(long taskId, String publicId) {
    }

    private record ChecklistRow(long taskId, TaskModels.ChecklistItem item) {
    }

    private record CachedZone(ZoneId zone, long expiresAt) {
    }
}
