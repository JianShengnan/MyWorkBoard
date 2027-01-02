package com.salarytracker.task;

import com.salarytracker.platform.ConflictException;
import com.salarytracker.platform.NotFoundException;
import com.salarytracker.task.TaskModels.BatchCommand;
import com.salarytracker.task.TaskModels.BatchResult;
import com.salarytracker.task.TaskModels.BatchTarget;
import com.salarytracker.task.TaskModels.TaskItem;
import com.salarytracker.task.TaskServiceSupport.TaskEnrichment;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class TaskBatchAndRecurrenceService {
    private final TaskServiceSupport support;
    private final TaskQueryService queryService;
    private final TaskService taskService;

    TaskBatchAndRecurrenceService(TaskServiceSupport support, TaskQueryService queryService, TaskService taskService) {
        this.support = support;
        this.queryService = queryService;
        this.taskService = taskService;
    }

    BatchResult batch(BatchCommand command) {
        if (command == null || command.targets() == null || command.targets().isEmpty()) throw new IllegalArgumentException("批量操作至少选择一项");
        if (command.targets().size() > 200) throw new IllegalArgumentException("批量操作最多支持 200 项");
        String action = support.enumValue(command.action(), null, List.of("COMPLETE", "DELETE", "MOVE", "PRIORITY", "RESCHEDULE", "TAGS", "REMINDER"), "action");
        long userId = support.currentUser.id();
        List<String> targetPublicIds = command.targets().stream()
                .map(target -> support.validUuid(target.publicId(), "publicId"))
                .distinct().toList();
        Map<String, TaskItem> preloaded = new HashMap<>(targetPublicIds.size() * 2);
        for (TaskItem item : queryService.getBatch(targetPublicIds)) {
            if (!item.deleted()) preloaded.put(item.publicId(), item);
        }
        for (BatchTarget target : command.targets()) {
            TaskItem current = preloaded.get(support.validUuid(target.publicId(), "publicId"));
            if (current == null) throw new NotFoundException("任务不存在");
            if (current.revision() != target.revision()) throw new ConflictException("任务版本已变化", current.revision());
        }
        List<TaskItem> changed = new ArrayList<>();
        for (BatchTarget target : command.targets()) {
            TaskItem before = preloaded.get(support.validUuid(target.publicId(), "publicId"));
            if (before == null) throw new NotFoundException("任务不存在");
            if (before.revision() != target.revision()) throw new ConflictException("任务版本已变化", before.revision());
            if ("COMPLETE".equals(action)) taskService.changeStatus(target.publicId(), String.valueOf(target.revision()), "COMPLETED", UUID.randomUUID().toString());
            else if ("DELETE".equals(action)) taskService.deleteInternal(target.publicId(), String.valueOf(target.revision()), UUID.randomUUID().toString());
            else if ("REMINDER".equals(action)) {
                if (command.reminder() == null) throw new IllegalArgumentException("提醒内容不能为空");
                String kind = support.enumValue(command.reminder().kind(), null, List.of("RELATIVE", "ABSOLUTE"), "reminder.kind");
                Integer offset = command.reminder().offsetMinutes();
                Instant remindAt;
                if ("RELATIVE".equals(kind)) {
                    if (offset == null || offset < 0 || offset > 10080 || before.dueAt() == null) throw new IllegalArgumentException("相对提醒需要有效截止时间和 0-10080 分钟偏移");
                    remindAt = Instant.parse(before.dueAt()).minusSeconds(offset * 60L);
                } else {
                    if (command.reminder().remindAt() == null || command.reminder().remindAt().isBlank()) throw new IllegalArgumentException("绝对提醒时间不能为空");
                    remindAt = Instant.parse(command.reminder().remindAt());
                }
                support.jdbcTemplate.update("INSERT INTO task_reminder(public_id,user_id,task_id,kind,offset_minutes,remind_at,channel,daily_until_done) " +
                                "SELECT UUID(),user_id,id,?,?,?,?,? FROM task WHERE public_id=? AND user_id=? AND deleted=FALSE",
                        kind, offset, Timestamp.from(remindAt), "IN_APP", Boolean.TRUE.equals(command.reminder().dailyUntilDone()), target.publicId(), userId);
            } else {
                String listId = "MOVE".equals(action) ? command.listId() : before.listId();
                if ("MOVE".equals(action) && (listId == null || listId.isBlank())) throw new IllegalArgumentException("移动操作必须指定清单");
                Long listDbId = support.resolveListId(userId, listId);
                String priority = "PRIORITY".equals(action) ? support.enumValue(command.priority(), null, List.of("NONE", "LOW", "MEDIUM", "HIGH"), "priority") : before.priority();
                String dueAt = "RESCHEDULE".equals(action) ? command.dueAt() : before.dueAt();
                Timestamp dueTimestamp;
                try {
                    dueTimestamp = dueAt == null || dueAt.isBlank() ? null : Timestamp.from(Instant.parse(dueAt));
                } catch (RuntimeException exception) {
                    throw new IllegalArgumentException("dueAt 时间格式无效，应为 ISO-8601 UTC 时间");
                }
                int updated = support.jdbcTemplate.update("UPDATE task SET list_id=?,priority=?,due_at=?,revision=revision+1 WHERE public_id=? AND user_id=? AND deleted=FALSE AND revision=?",
                        listDbId, priority, dueTimestamp, target.publicId(), userId, target.revision());
                support.ensureUpdated(updated, userId, target.publicId());
                if ("MOVE".equals(action) && !before.listId().equals(listId)) {
                    List<String> children = support.jdbcTemplate.query("WITH RECURSIVE tree AS (" +
                                    "SELECT id,public_id FROM task WHERE public_id=? AND user_id=? UNION ALL " +
                                    "SELECT t.id,t.public_id FROM task t JOIN tree p ON t.parent_id=p.id WHERE t.user_id=?) " +
                                    "SELECT public_id FROM tree WHERE public_id<>?",
                            (result, rowNum) -> result.getString(1), target.publicId(), userId, userId, target.publicId());
                    for (String child : children) {
                        support.jdbcTemplate.update("UPDATE task SET list_id=?,revision=revision+1 WHERE public_id=? AND user_id=?",
                                listDbId, child, userId);
                    }
                }
                if ("TAGS".equals(action)) {
                    List<String> tags = new ArrayList<>(before.tagIds());
                    if (command.tagIds() != null) command.tagIds().stream().filter(tag -> !tags.contains(tag)).forEach(tags::add);
                    taskService.replaceTagsAndChecklist(userId, target.publicId(), tags, null);
                }
                TaskItem item = support.taskForUser(userId, target.publicId());
                support.changeLog.append(userId, UUID.randomUUID().toString(), target.publicId(), "UPSERT", TaskServiceSupport.syncEntity(item, false));
            }
            changed.add(support.taskForUser(userId, target.publicId(), "DELETE".equals(action)));
        }
        return new BatchResult(changed.size(), changed);
    }

    void generateNextInstance(long userId, TaskItem current, Instant completedAt) {
        if (current.rrule() == null || current.seriesId() == null || current.plannedDueAt() == null) return;
        Instant next = TaskRecurrence.next(current.rrule(), Instant.parse(current.plannedDueAt()), completedAt,
                current.recurrenceAnchor(), current.timezone(), (current.seriesSequence() == null ? 1 : current.seriesSequence()) + 1,
                support.recurrenceCalendar);
        if (next == null) return;
        int sequence = current.seriesSequence() + 1;
        String nextId = UUID.randomUUID().toString();
        String opKey = "recurrence:" + current.seriesId() + ":" + next;
        try {
            int inserted = support.jdbcTemplate.update("INSERT INTO task(public_id,user_id,list_id,parent_id,title,description,status,priority," +
                            "start_at,due_at,all_day,timezone,duration_minutes,series_id,series_sequence,planned_due_at,rrule," +
                            "recurrence_anchor,source,created_by,client_op_key,item_kind) SELECT ?,user_id,list_id,parent_id,title,description,'OPEN',priority," +
                            "CASE WHEN start_at IS NULL THEN NULL ELSE TIMESTAMPADD(MICROSECOND,TIMESTAMPDIFF(MICROSECOND,due_at,?),start_at) END," +
                            "?,all_day,timezone,duration_minutes,series_id,?,?,rrule,recurrence_anchor,'RECURRENCE',created_by,?, " +
                            "item_kind FROM task WHERE public_id=? AND user_id=?", nextId, Timestamp.from(next), Timestamp.from(next),
                    sequence, Timestamp.from(next), opKey, current.publicId(), userId);
            if (inserted == 0) return;
        } catch (DuplicateKeyException duplicate) {
            // 下一实例已经在（多见于到期当天凌晨预生成的那一条），插入被唯一键挡回。
            // 此时仍要把源实例的检查项补过去，否则「下一周期没有检查项」。
            propagateChecklistToNextInstance(userId, current.publicId(), current.seriesId(), current.seriesSequence());
            return;
        }
        Long sourceId = support.jdbcTemplate.queryForObject("SELECT id FROM task WHERE public_id=?", Long.class, current.publicId());
        Long targetId = support.jdbcTemplate.queryForObject("SELECT id FROM task WHERE public_id=?", Long.class, nextId);
        support.jdbcTemplate.update("INSERT INTO task_tag_link(task_id,tag_id) SELECT ?,tag_id FROM task_tag_link WHERE task_id=?", targetId, sourceId);
        int copiedChecklist = support.jdbcTemplate.update("INSERT INTO task_checklist_item(public_id,user_id,task_id,title,completed,sort_order) " +
                "SELECT UUID(),user_id,?,title,FALSE,sort_order FROM task_checklist_item WHERE task_id=? AND deleted=FALSE", targetId, sourceId);
        // 兜底：完成请求里若带了空的 checklist，会先把源任务的检查项软删掉，导致上面复制到 0 条。
        // 这时用更新前的快照补上，保证新实例一定拿到检查事项。
        if (copiedChecklist == 0 && current.checklist() != null && !current.checklist().isEmpty()) {
            for (TaskModels.ChecklistItem item : current.checklist()) {
                support.jdbcTemplate.update("INSERT INTO task_checklist_item(public_id,user_id,task_id,title,completed,sort_order) " +
                        "VALUES(UUID(),?,?,?,FALSE,?)", userId, targetId, item.title(), item.sortOrder());
            }
        }
        // 描述同理：客户端若在这次更新里把 description 写成空串，新实例会跟着变空，用快照补回
        String snapshotDescription = current.description();
        if (snapshotDescription != null && !snapshotDescription.isBlank()) {
            support.jdbcTemplate.update("UPDATE task SET description=? WHERE public_id=? AND (description IS NULL OR description='')",
                    snapshotDescription, nextId);
        }
        support.jdbcTemplate.update("INSERT INTO task_reminder(public_id,user_id,task_id,kind,offset_minutes,remind_at,channel,daily_until_done) " +
                "SELECT UUID(),user_id,?,kind,offset_minutes,CASE WHEN kind='RELATIVE' THEN TIMESTAMPADD(MINUTE,-offset_minutes,?) ELSE remind_at END,channel,daily_until_done " +
                "FROM task_reminder WHERE task_id=? AND cancelled_at IS NULL AND kind='RELATIVE'", targetId, Timestamp.from(next), sourceId);
        TaskItem generated = support.taskForUser(userId, nextId);
        support.changeLog.append(userId, opKey, nextId, "UPSERT", TaskServiceSupport.syncEntity(generated, false));
    }

    /**
     * 把源实例的检查项同步到「下一实例」。
     *
     * <p>重复任务的下一实例并不是等用户完成才生成的：源实例到期当天凌晨，
     * {@code scanDueRecurrences} 就会把下一实例建出来（这样「明天」的视图里能提前看到）。
     * 那时源实例可能只有 1 个检查项，用户当天又加了 6 个；旧实现只在「下一实例一条检查项都没有」时复制，
     * 于是下一实例永远停在 1 个。
     *
     * <p>现在按标题补齐：源里有、目标里没有的补到末尾。目标里用户手工加过或改过的项不删也不挪，
     * 覆盖或重排都可能丢掉用户当天的进度。
     */
    void propagateChecklistToNextInstance(long userId, String sourcePublicId, String seriesId, Integer sequence) {
        if (seriesId == null || sequence == null) return;
        List<Long> next = support.jdbcTemplate.query("SELECT id FROM task WHERE user_id=? AND deleted=FALSE AND status='OPEN' " +
                        "AND series_id=? AND series_sequence>? ORDER BY series_sequence,id LIMIT 1",
                (row, rowNum) -> row.getLong(1), userId, seriesId, sequence);
        if (next.isEmpty()) return;
        long nextId = next.get(0);
        Long sourceId = support.jdbcTemplate.queryForObject("SELECT id FROM task WHERE public_id=? AND user_id=?", Long.class,
                sourcePublicId, userId);
        if (sourceId == null) return;

        List<String> sourceTitles = support.jdbcTemplate.query(
                "SELECT title FROM task_checklist_item WHERE task_id=? AND deleted=FALSE ORDER BY sort_order,id",
                (row, rowNum) -> row.getString(1), sourceId);
        if (sourceTitles.isEmpty()) return;

        Set<String> existingTitles = new HashSet<>(support.jdbcTemplate.query(
                "SELECT title FROM task_checklist_item WHERE task_id=? AND deleted=FALSE",
                (row, rowNum) -> normalizeChecklistTitle(row.getString(1)), nextId));
        Integer maxSort = support.jdbcTemplate.queryForObject(
                "SELECT COALESCE(MAX(sort_order),-1) FROM task_checklist_item WHERE task_id=? AND deleted=FALSE",
                Integer.class, nextId);
        int position = (maxSort == null ? -1 : maxSort) + 1;

        int added = 0;
        for (String title : sourceTitles) {
            String key = normalizeChecklistTitle(title);
            if (key.isEmpty() || !existingTitles.add(key)) continue;
            support.jdbcTemplate.update("INSERT INTO task_checklist_item(public_id,user_id,task_id,title,completed,sort_order) " +
                    "VALUES(UUID(),?,?,?,FALSE,?)", userId, nextId, title, position++);
            added++;
        }
        if (added == 0) return;
        // 下一实例的内容变了，必须推高 revision 并写 oplog，否则各端拉不到这条更新
        support.jdbcTemplate.update("UPDATE task SET revision=revision+1 WHERE id=?", nextId);
        String nextPublicId = support.jdbcTemplate.queryForObject("SELECT public_id FROM task WHERE id=?", String.class, nextId);
        support.changeLog.append(userId, UUID.randomUUID().toString(), nextPublicId, "UPSERT",
                TaskServiceSupport.syncEntity(support.taskForUser(userId, nextPublicId), false));
    }

    private static String normalizeChecklistTitle(String title) {
        return title == null ? "" : title.trim().toLowerCase(Locale.ROOT);
    }

    void scanDueRecurrences() {
        List<long[]> candidates = support.jdbcTemplate.query(
                "SELECT t.id, t.user_id FROM task t JOIN task_list l ON l.id=t.list_id " +
                        "WHERE t.deleted=FALSE AND l.deleted=FALSE AND t.status='OPEN' " +
                        "AND t.recurrence_anchor='DUE_DATE' AND t.planned_due_at<=CURRENT_TIMESTAMP(3) " +
                        "AND NOT EXISTS (SELECT 1 FROM task nxt WHERE nxt.user_id=t.user_id AND nxt.series_id=t.series_id " +
                        "AND nxt.series_sequence>t.series_sequence) " +
                        "ORDER BY t.planned_due_at, t.id LIMIT 200",
                (result, rowNum) -> new long[]{result.getLong(1), result.getLong(2)});
        if (candidates.isEmpty()) return;
        Map<Long, List<Long>> idsByUser = new LinkedHashMap<>();
        for (long[] pair : candidates) {
            idsByUser.computeIfAbsent(pair[1], ignored -> new ArrayList<>()).add(pair[0]);
        }
        List<ScheduledRecurrence> due = new ArrayList<>(candidates.size());
        for (Map.Entry<Long, List<Long>> entry : idsByUser.entrySet()) {
            long uid = entry.getKey();
            List<Long> ids = entry.getValue();
            TaskEnrichment enrichment = support.loadEnrichment(ids, uid);
            String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
            List<Object> args = new ArrayList<>(ids.size() + 1);
            args.add(uid);
            args.addAll(ids);
            support.jdbcTemplate.query("SELECT " + TaskServiceSupport.TASK_COLUMNS + TaskServiceSupport.TASK_FROM +
                            "WHERE t.user_id=? AND t.id IN (" + placeholders + ") ORDER BY t.planned_due_at, t.id",
                    (result, rowNum) -> due.add(new ScheduledRecurrence(uid, support.task(result, enrichment))),
                    args.toArray());
        }
        for (ScheduledRecurrence recurrence : due) {
            try {
                if (support.transactionTemplate != null) {
                    support.transactionTemplate.executeWithoutResult(status ->
                            generateNextInstance(recurrence.userId(), recurrence.task(), Instant.now()));
                } else {
                    generateNextInstance(recurrence.userId(), recurrence.task(), Instant.now());
                }
            } catch (RuntimeException exception) {
                LoggerFactory.getLogger(TaskService.class)
                        .warn("扫描生成重复任务下一实例失败 task={}: {}", recurrence.task().publicId(), exception.getMessage());
            }
        }
    }

    void purgeExpiredActivity() {
        support.jdbcTemplate.update("DELETE FROM task_activity WHERE created_at<TIMESTAMPADD(MONTH,-12,CURRENT_TIMESTAMP(3))");
    }

    private record ScheduledRecurrence(long userId, TaskItem task) {
    }
}
