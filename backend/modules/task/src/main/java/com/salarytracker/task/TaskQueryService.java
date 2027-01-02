package com.salarytracker.task;

import com.fasterxml.jackson.core.type.TypeReference;
import com.salarytracker.task.TaskModels.Activity;
import com.salarytracker.task.TaskModels.ActivityPage;
import com.salarytracker.task.TaskModels.CalendarItem;
import com.salarytracker.task.TaskModels.ListActivity;
import com.salarytracker.task.TaskModels.ListActivityPage;
import com.salarytracker.task.TaskModels.TaskItem;
import com.salarytracker.task.TaskModels.TaskPage;
import com.salarytracker.task.TaskServiceSupport.TaskEnrichment;
import org.springframework.jdbc.core.RowCallbackHandler;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class TaskQueryService {
    private final TaskServiceSupport support;

    TaskQueryService(TaskServiceSupport support) {
        this.support = support;
    }

    TaskPage listTasks(String listId, String status, int page, int size) {
        return listTasks(listId, status, null, null, page, size);
    }

    TaskPage listTasks(String listId, String status, String view, String tagId, int page, int size) {
        return listTasks(listId, status, view, tagId, null, null, null, page, size);
    }

    TaskPage listTasks(String listId, String status, String view, String tagId, String priority,
                       Instant dueFrom, Instant dueTo, int page, int size) {
        return listTasks(listId, status, view, tagId, priority, dueFrom, dueTo, null, page, size);
    }

    TaskPage listTasks(String listId, String status, String view, String tagId, String priority,
                       Instant dueFrom, Instant dueTo, String keyword, int page, int size) {
        long userId = support.currentUser.id();
        support.ensureDefaults(userId);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 200);
        String normalizedStatus = support.optionalStatus(status);
        boolean trash = "TRASH".equalsIgnoreCase(view);
        StringBuilder where = new StringBuilder(" FROM task t JOIN task_list l ON l.id = t.list_id " +
                "WHERE t.user_id = ? AND t.deleted = " + (trash ? "TRUE" : "FALSE") + " AND l.deleted = FALSE");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        if (listId != null && !listId.isBlank()) {
            where.append(" AND l.public_id = ?");
            args.add(support.validUuid(listId, "listId"));
        }
        if (normalizedStatus != null) {
            where.append(" AND t.status = ?");
            args.add(normalizedStatus);
        }
        String normalizedView = view == null ? "" : view.trim().toUpperCase(Locale.ROOT);
        switch (normalizedView) {
            case "TODAY" -> {
                // 视图语义：今天及以前未完成（逾期留在今天里，与既有接口契约一致）
                // + 跨日任务覆盖今天的每一天。跨日任务只按 due_at 判断会漏掉中间的日子——
                // 11/20–11/30 的任务在 11/25 既不「今天到期」也不逾期，用户却确实今天在做。
                // 日界按用户时区计算，避免 DB 时区与用户时区不一致时把明天算进今天。
                ZoneId zone = support.userZone(userId);
                Instant tomorrow = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
                where.append(" AND l.archived=FALSE AND t.status='OPEN' AND (t.due_at < ?" +
                        " OR (t.start_at IS NOT NULL AND t.due_at IS NOT NULL AND t.start_at < ?))");
                args.add(Timestamp.from(tomorrow));
                args.add(Timestamp.from(tomorrow));
            }
            case "TOMORROW" -> {
                ZoneId zone = support.userZone(userId);
                Instant tomorrow = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
                Instant dayAfter = LocalDate.now(zone).plusDays(2).atStartOfDay(zone).toInstant();
                // 与明天这一天有交集：到期日不早于明天，且开始日早于后天
                where.append(" AND l.archived=FALSE AND t.status='OPEN' AND t.due_at >= ?" +
                        " AND COALESCE(LEAST(t.start_at, t.due_at), t.due_at) < ?");
                args.add(Timestamp.from(tomorrow));
                args.add(Timestamp.from(dayAfter));
            }
            case "NEXT7" -> {
                ZoneId zone = support.userZone(userId);
                LocalDate today = LocalDate.now(zone);
                // 7 天窗口内任意一天有交集即算；跨日任务不必等结束那天才出现
                where.append(" AND l.archived=FALSE AND t.status='OPEN' AND t.due_at >= ?" +
                        " AND COALESCE(LEAST(t.start_at, t.due_at), t.due_at) < ?");
                args.add(Timestamp.from(today.atStartOfDay(zone).toInstant()));
                args.add(Timestamp.from(today.plusDays(8).atStartOfDay(zone).toInstant()));
            }
            case "INBOX" -> where.append(" AND l.system_key='INBOX'");
            case "ALL", "TRASH", "" -> { }
            case "COMPLETED" -> where.append(" AND t.status='COMPLETED'");
            case "ABANDONED" -> where.append(" AND t.status='ABANDONED'");
            default -> throw new IllegalArgumentException("view 无效");
        }
        if (tagId != null && !tagId.isBlank()) {
            where.append(" AND EXISTS (SELECT 1 FROM task_tag_link ttl JOIN task_tag tag ON tag.id=ttl.tag_id " +
                    "WHERE ttl.task_id=t.id AND tag.public_id=? AND tag.user_id=? AND tag.deleted=FALSE)");
            args.add(support.validUuid(tagId, "tagId"));
            args.add(userId);
        }
        if (priority != null && !priority.isBlank()) {
            where.append(" AND t.priority = ?");
            args.add(support.enumValue(priority, null, List.of("NONE", "LOW", "MEDIUM", "HIGH"), "priority"));
        }
        if (dueFrom != null || dueTo != null) {
            if (dueFrom == null || dueTo == null || !dueTo.isAfter(dueFrom)) {
                throw new IllegalArgumentException("到期日期范围无效");
            }
            if (dueTo.isAfter(dueFrom.plusSeconds(370L * 24 * 60 * 60))) {
                throw new IllegalArgumentException("到期日期范围不能超过 370 天");
            }
            // 日期范围按状态分流：
            // - 未完成（OPEN）：按「有交集」算，跨日任务在窗口内露过面就返回；
            // - 已完成（COMPLETED）：只按完成当天（completed_at，缺省兜底 due_at）单点落入窗口，避免跨日已完成任务在后续日期反复出现；
            // - 已放弃（ABANDONED）：同理只按放弃当天（abandoned_at，缺省兜底 due_at）单点落入窗口。
            where.append(" AND ((t.status = 'OPEN' AND t.due_at >= ? AND COALESCE(LEAST(t.start_at, t.due_at), t.due_at) < ?)")
                    .append(" OR (t.status = 'COMPLETED' AND COALESCE(t.completed_at, t.due_at) >= ? AND COALESCE(t.completed_at, t.due_at) < ?)")
                    .append(" OR (t.status = 'ABANDONED' AND COALESCE(t.abandoned_at, t.due_at) >= ? AND COALESCE(t.abandoned_at, t.due_at) < ?))");
            Timestamp fromTs = Timestamp.from(dueFrom);
            Timestamp toTs = Timestamp.from(dueTo);
            args.add(fromTs);
            args.add(toTs);
            args.add(fromTs);
            args.add(toTs);
            args.add(fromTs);
            args.add(toTs);
        }
        if (keyword != null && !keyword.isBlank()) {
            String query = keyword.trim();
            if (query.length() > 200) throw new IllegalArgumentException("搜索词长度应为 1-200");
            where.append(" AND (MATCH(t.title,t.description) AGAINST (? IN NATURAL LANGUAGE MODE)")
                    .append(" OR t.title LIKE ? OR t.description LIKE ?)");
            String like = "%" + query.replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(query);
            args.add(like);
            args.add(like);
        }
        long total = support.jdbcTemplate.queryForObject("SELECT COUNT(*)" + where, Long.class, args.toArray());
        List<TaskItem> items = enrichedPage(where, " ORDER BY t.status = 'COMPLETED', t.sort_order, t.created_at, t.id",
                args, safeSize, safePage * safeSize, userId);
        return new TaskPage(items, safePage, safeSize, total);
    }

    /**
     * 分页查询任务，并批量补齐标签、清单项与子任务统计。
     *
     * <p>改造前每返回一行都要额外跑 4 条 SQL（标签、清单项、子任务完成数、子任务总数），
     * 200 条一页就是 800 次往返，实测把单页拖到 200ms 以上。这里先只取本页主键，
     * 再用 3 条 IN 查询一次性补齐，最后才查完整行——总数从 1+4N 降到 5。
     * 两次查询共用同一个 where/orderBy 且处在同一事务内，顺序与内容一致。
     */
    private List<TaskItem> enrichedPage(CharSequence where, String orderBy, List<Object> args, int size, int offset, long userId) {
        List<Object> idArgs = new ArrayList<>(args);
        idArgs.add(size);
        idArgs.add(offset);
        List<Long> ids = support.jdbcTemplate.query("SELECT t.id" + where + orderBy + " LIMIT ? OFFSET ?",
                (result, rowNum) -> result.getLong(1), idArgs.toArray());
        if (ids.isEmpty()) return List.of();
        TaskEnrichment enrichment = support.loadEnrichment(ids, userId);
        // 第二步改成按主键点查：原来把 where + orderBy 再跑一遍，等于对全量行再做一次 filesort，
        // 而这 50 行在上一步已经有序。取回后按 ids 顺序重排即可，语义完全一致。
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Object> pageArgs = new ArrayList<>(ids);
        pageArgs.add(userId);
        Map<Long, TaskItem> byId = new HashMap<>(ids.size() * 2);
        RowCallbackHandler collect = rs ->
                byId.put(rs.getLong("task_id"), support.task(rs, enrichment));
        support.jdbcTemplate.query("SELECT " + TaskServiceSupport.TASK_COLUMNS + TaskServiceSupport.TASK_FROM +
                "WHERE t.id IN (" + placeholders + ") AND t.user_id = ?", collect, pageArgs.toArray());
        List<TaskItem> items = new ArrayList<>(ids.size());
        for (Long id : ids) {
            TaskItem item = byId.get(id);
            if (item != null) items.add(item);
        }
        return items;
    }

    /**
     * 今天有安排且未完成的任务：今天到期，或跨日任务的时间段覆盖今天（中间的日子也算）。
     * 只含今天、不含逾期；日界按用户时区计算；无到期日的任务不算今天。
     */
    List<TaskItem> todayTasks(int limit) {
        long userId = support.currentUser.id();
        support.ensureDefaults(userId);
        int safeLimit = Math.min(Math.max(limit, 1), 500);
        ZoneId zone = support.userZone(userId);
        LocalDate today = LocalDate.now(zone);
        return openTasksOverlapping(userId, today.atStartOfDay(zone).toInstant(),
                today.plusDays(1).atStartOfDay(zone).toInstant(), safeLimit);
    }

    /**
     * 逾期未完成任务：到期日早于用户时区的今天。当天到期（无论时刻是否已过）不算逾期，
     * 与页面 {@code isTaskOverdue()} 的口径一致。已归档清单与无到期日的任务不参与。
     */
    List<TaskItem> overdueTasks(int limit) {
        long userId = support.currentUser.id();
        support.ensureDefaults(userId);
        int safeLimit = Math.min(Math.max(limit, 1), 500);
        ZoneId zone = support.userZone(userId);
        Instant todayStart = LocalDate.now(zone).atStartOfDay(zone).toInstant();
        return enrichedPage(" FROM task t JOIN task_list l ON l.id = t.list_id" +
                        " WHERE t.user_id = ? AND t.deleted = FALSE AND l.deleted = FALSE AND l.archived = FALSE" +
                        " AND t.status = 'OPEN' AND t.due_at IS NOT NULL AND t.due_at < ?",
                " ORDER BY t.due_at, t.priority DESC, t.id",
                List.of(userId, Timestamp.from(todayStart)), safeLimit, 0, userId);
    }

    /** 与 [from, to) 有交集的任务：跨日任务在区间内的任意一天都会命中，而不是只在结束那天。 */
    private List<TaskItem> openTasksOverlapping(long userId, Instant from, Instant to, int limit) {
        return enrichedPage(" FROM task t JOIN task_list l ON l.id = t.list_id" +
                        " WHERE t.user_id = ? AND t.deleted = FALSE AND l.deleted = FALSE AND l.archived = FALSE" +
                        " AND t.status = 'OPEN' AND t.due_at >= ? AND COALESCE(LEAST(t.start_at, t.due_at), t.due_at) < ?",
                " ORDER BY t.due_at, t.priority DESC, t.id",
                List.of(userId, Timestamp.from(from), Timestamp.from(to)), limit, 0, userId);
    }

    List<CalendarItem> calendarItems(Instant from, Instant to) {
        if (from == null || to == null || !to.isAfter(from)) throw new IllegalArgumentException("日历时间范围无效");
        if (to.isAfter(from.plusSeconds(370L * 24 * 60 * 60))) throw new IllegalArgumentException("日历查询范围不能超过 370 天");
        return support.jdbcTemplate.query("SELECT t.public_id,t.title,t.status,t.priority,t.start_at,t.due_at,t.all_day,t.timezone,t.duration_minutes,t.revision " +
                        "FROM task t JOIN task_list l ON l.id=t.list_id WHERE t.user_id=? AND t.deleted=FALSE AND l.deleted=FALSE AND COALESCE(t.item_kind,'TASK')<>'NOTE' AND t.status IN ('OPEN','COMPLETED') AND (" +
                        "(t.status='OPEN' AND ((t.start_at IS NOT NULL AND t.start_at<? AND COALESCE(t.due_at,DATE_ADD(t.start_at,INTERVAL COALESCE(t.duration_minutes,0) MINUTE))>=?) " +
                        "OR (t.start_at IS NULL AND t.due_at>=? AND t.due_at<?))) " +
                        "OR (t.status='COMPLETED' AND COALESCE(t.completed_at,t.due_at,t.start_at)>=? AND COALESCE(t.completed_at,t.due_at,t.start_at)<?)" +
                        ") ORDER BY COALESCE(t.start_at,t.due_at),t.id",
                (result, rowNum) -> new CalendarItem(result.getString("public_id"), result.getString("title"),
                        result.getString("status"), result.getString("priority"), support.instant(result.getTimestamp("start_at")),
                        support.instant(result.getTimestamp("due_at")), result.getBoolean("all_day"), result.getString("timezone"),
                        (Integer) result.getObject("duration_minutes"), result.getLong("revision")),
                support.currentUser.id(), Timestamp.from(to), Timestamp.from(from), Timestamp.from(from), Timestamp.from(to),
                Timestamp.from(from), Timestamp.from(to));
    }

    /** 批量按 publicId 顺序水合任务及其标签/检查项/子任务/附件计数，避免重复全列查询与 N+1。 */
    List<TaskItem> getBatch(List<String> publicIds) {
        if (publicIds == null || publicIds.isEmpty()) return List.of();
        long userId = support.currentUser.id();
        Map<String, TaskItem> byPublicId = new LinkedHashMap<>();
        int chunkSize = 500;
        for (int offset = 0; offset < publicIds.size(); offset += chunkSize) {
            List<String> chunk = publicIds.subList(offset, Math.min(offset + chunkSize, publicIds.size()));
            String placeholders = String.join(",", Collections.nCopies(chunk.size(), "?"));
            List<Object> args = new ArrayList<>(chunk.size() + 1);
            args.add(userId);
            args.addAll(chunk);
            List<Long> dbIds = support.jdbcTemplate.query(
                    "SELECT id FROM task WHERE user_id=? AND public_id IN (" + placeholders + ")",
                    (result, rowNum) -> result.getLong(1), args.toArray());
            if (dbIds.isEmpty()) continue;
            TaskEnrichment enrichment = support.loadEnrichment(dbIds, userId);
            String idPlaceholders = String.join(",", Collections.nCopies(dbIds.size(), "?"));
            List<Object> pageArgs = new ArrayList<>(dbIds.size() + 1);
            pageArgs.add(userId);
            pageArgs.addAll(dbIds);
            support.jdbcTemplate.query("SELECT " + TaskServiceSupport.TASK_COLUMNS + TaskServiceSupport.TASK_FROM +
                    "WHERE t.user_id=? AND t.id IN (" + idPlaceholders + ")",
                    (result, rowNum) -> {
                        TaskItem item = support.task(result, enrichment);
                        byPublicId.put(item.publicId(), item);
                        return item;
                    }, pageArgs.toArray());
        }
        List<TaskItem> ordered = new ArrayList<>(publicIds.size());
        for (String id : publicIds) {
            TaskItem item = byPublicId.get(id);
            if (item != null) ordered.add(item);
        }
        return ordered;
    }

    TaskItem get(String publicId) {
        return support.taskForUser(support.currentUser.id(), publicId);
    }

    /** 回收站里的任务：get() 只查未删除的，恢复前的预览必须走这个。 */
    TaskItem getDeleted(String publicId) {
        return support.taskForUser(support.currentUser.id(), publicId, true);
    }

    ActivityPage activity(String publicId, int page, int size) {
        long userId = support.currentUser.id();
        support.taskForUserIncludingDeleted(userId, publicId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);
        long total = support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task_activity a JOIN task t ON t.id=a.task_id " +
                "WHERE t.public_id=? AND a.user_id=? AND a.created_at>=TIMESTAMPADD(MONTH,-12,CURRENT_TIMESTAMP(3))",
                Long.class, support.validUuid(publicId, "publicId"), userId);
        List<Activity> items = support.jdbcTemplate.query("SELECT a.public_id,a.event_type,a.summary,a.detail_json,a.created_at " +
                        "FROM task_activity a JOIN task t ON t.id=a.task_id WHERE t.public_id=? AND a.user_id=? " +
                        "AND a.created_at>=TIMESTAMPADD(MONTH,-12,CURRENT_TIMESTAMP(3)) " +
                        "ORDER BY a.created_at DESC,a.id DESC LIMIT ? OFFSET ?",
                (result, rowNum) -> new Activity(result.getString("public_id"), result.getString("event_type"),
                        result.getString("summary"), result.getString("detail_json"),
                        result.getTimestamp("created_at").toInstant().toString()),
                support.validUuid(publicId, "publicId"), userId, safeSize, safePage * safeSize);
        return new ActivityPage(items, safePage, safeSize, total);
    }

    ListActivityPage listActivity(String listPublicId, int page, int size) {
        long userId = support.currentUser.id();
        String safeListPublicId = support.validUuid(listPublicId, "publicId");
        support.listForUser(userId, safeListPublicId, false);
        Long listId = support.jdbcTemplate.queryForObject("SELECT id FROM task_list WHERE public_id=? AND user_id=? AND deleted=FALSE",
                Long.class, safeListPublicId, userId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);
        String listMatch = "(t.list_id=? OR JSON_UNQUOTE(JSON_EXTRACT(a.detail_json,'$.changes.listId.before'))=? " +
                "OR JSON_UNQUOTE(JSON_EXTRACT(a.detail_json,'$.changes.listId.after'))=?)";
        long total = support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task_activity a JOIN task t ON t.id=a.task_id " +
                        "WHERE a.user_id=? AND a.created_at>=TIMESTAMPADD(MONTH,-12,CURRENT_TIMESTAMP(3)) AND " + listMatch,
                Long.class, userId, listId, safeListPublicId, safeListPublicId);
        List<ListActivity> items = support.jdbcTemplate.query("SELECT a.public_id,a.event_type,a.summary,a.detail_json,a.created_at, " +
                        "t.public_id task_public_id,t.title task_title,t.priority, " +
                        "(SELECT JSON_ARRAYAGG(tag.public_id) FROM task_tag_link link JOIN task_tag tag ON tag.id=link.tag_id " +
                        "WHERE link.task_id=t.id AND tag.deleted=FALSE) tag_ids, " +
                        "COALESCE(NULLIF(u.nickname,''),u.username) actor_name " +
                        "FROM task_activity a JOIN task t ON t.id=a.task_id JOIN app_user u ON u.id=a.user_id " +
                        "WHERE a.user_id=? AND a.created_at>=TIMESTAMPADD(MONTH,-12,CURRENT_TIMESTAMP(3)) AND " + listMatch +
                        " ORDER BY a.created_at DESC,a.id DESC LIMIT ? OFFSET ?",
                (result, rowNum) -> {
                    String summary = result.getString("summary");
                    String detailJson = result.getString("detail_json");
                    String movement = listActivityMovement(detailJson, safeListPublicId);
                    if ("OUT".equals(movement)) summary = "移出了任务";
                    else if ("IN".equals(movement)) summary = "移入了任务";
                    List<String> tagIds = List.of();
                    String rawTagIds = result.getString("tag_ids");
                    if (rawTagIds != null) {
                        try { tagIds = TaskServiceSupport.JSON.readValue(rawTagIds, new TypeReference<>() { }); }
                        catch (Exception ignored) { tagIds = List.of(); }
                    }
                    return new ListActivity(result.getString("public_id"), result.getString("event_type"), summary,
                            result.getString("task_public_id"), result.getString("task_title"), result.getString("priority"),
                            tagIds, result.getString("actor_name"), result.getTimestamp("created_at").toInstant().toString());
                }, userId, listId, safeListPublicId, safeListPublicId, safeSize, safePage * safeSize);
        return new ListActivityPage(items, safePage, safeSize, total);
    }

    private String listActivityMovement(String detailJson, String listPublicId) {
        if (detailJson == null || detailJson.isBlank()) return "";
        try {
            var listChange = TaskServiceSupport.JSON.readTree(detailJson).path("changes").path("listId");
            String before = listChange.path("before").asText("");
            String after = listChange.path("after").asText("");
            if (listPublicId.equals(before) && !listPublicId.equals(after)) return "OUT";
            if (listPublicId.equals(after) && !listPublicId.equals(before)) return "IN";
        } catch (Exception ignored) {
            return "";
        }
        return "";
    }
}
