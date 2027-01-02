package com.salarytracker.task;

import com.salarytracker.identity.CurrentUserResolver;
import com.salarytracker.platform.ConflictException;
import com.salarytracker.platform.NotFoundException;
import com.salarytracker.task.TaskModels.ActivityPage;
import com.salarytracker.task.TaskModels.BatchCommand;
import com.salarytracker.task.TaskModels.BatchResult;
import com.salarytracker.task.TaskModels.CalendarItem;
import com.salarytracker.task.TaskModels.DeletedResource;
import com.salarytracker.task.TaskModels.ListActivityPage;
import com.salarytracker.task.TaskModels.ListGroup;
import com.salarytracker.task.TaskModels.ListGroupCommand;
import com.salarytracker.task.TaskModels.RescheduleCommand;
import com.salarytracker.task.TaskModels.Settings;
import com.salarytracker.task.TaskModels.SidebarPreferences;
import com.salarytracker.task.TaskModels.SidebarPreferencesCommand;
import com.salarytracker.task.TaskModels.SortCommand;
import com.salarytracker.task.TaskModels.TaskCommand;
import com.salarytracker.task.TaskModels.TaskItem;
import com.salarytracker.task.TaskModels.TaskList;
import com.salarytracker.task.TaskModels.TaskListCommand;
import com.salarytracker.task.TaskModels.TaskPage;
import com.salarytracker.task.TaskModels.TaskTag;
import com.salarytracker.task.TaskModels.TaskTagCommand;
import com.salarytracker.task.TaskModels.TaskTagMergeResult;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class TaskService {
    private static final long SPARSE_SORT_STEP = 1024L;
    private static final long SPARSE_SORT_LIMIT = 1_000_000_000L;

    private final TaskServiceSupport support;
    private final TaskListService listService;
    private final TaskTagService tagService;
    private final TaskQueryService queryService;
    private final TaskSettingsService settingsService;
    private final TaskBatchAndRecurrenceService batchAndRecurrenceService;

    public TaskService(JdbcTemplate jdbcTemplate, CurrentUserResolver currentUser, TaskChangeLog changeLog) {
        this(jdbcTemplate, currentUser, changeLog, null, null);
    }

    public TaskService(JdbcTemplate jdbcTemplate, CurrentUserResolver currentUser, TaskChangeLog changeLog,
                       TaskRecurrenceCalendar recurrenceCalendar) {
        this(jdbcTemplate, currentUser, changeLog, recurrenceCalendar, null);
    }

    @Autowired
    public TaskService(JdbcTemplate jdbcTemplate, CurrentUserResolver currentUser, TaskChangeLog changeLog,
                       TaskRecurrenceCalendar recurrenceCalendar,
                       @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.support = new TaskServiceSupport(jdbcTemplate, currentUser, changeLog, recurrenceCalendar, transactionManager);
        this.listService = new TaskListService(support);
        this.tagService = new TaskTagService(support);
        this.queryService = new TaskQueryService(support);
        this.settingsService = new TaskSettingsService(support);
        this.batchAndRecurrenceService = new TaskBatchAndRecurrenceService(support, queryService, this);
    }

    public List<TaskList> listLists() {
        return listService.listLists();
    }

    public List<TaskList> listDeletedLists() {
        return listService.listDeletedLists();
    }

    public List<ListGroup> listGroups() {
        return listService.listGroups();
    }

    @Transactional
    public ListGroup createListGroup(ListGroupCommand command) {
        return listService.createListGroup(command);
    }

    @Transactional
    public ListGroup updateListGroup(String publicId, ListGroupCommand command, String ifMatch) {
        return listService.updateListGroup(publicId, command, ifMatch);
    }

    @Transactional
    public void deleteListGroup(String publicId, String ifMatch) {
        listService.deleteListGroup(publicId, ifMatch);
    }

    @Transactional
    public TaskList assignListGroup(String listPublicId, String groupPublicId, String ifMatch) {
        return listService.assignListGroup(listPublicId, groupPublicId, ifMatch);
    }

    @Transactional
    public TaskList assignListGroup(String listPublicId, String groupPublicId, Long sortOrder, String ifMatch) {
        return listService.assignListGroup(listPublicId, groupPublicId, sortOrder, ifMatch);
    }

    public TaskPage listTasks(String listId, String status, int page, int size) {
        return queryService.listTasks(listId, status, page, size);
    }

    public TaskPage listTasks(String listId, String status, String view, String tagId, int page, int size) {
        return queryService.listTasks(listId, status, view, tagId, page, size);
    }

    public TaskPage listTasks(String listId, String status, String view, String tagId, String priority,
                              Instant dueFrom, Instant dueTo, int page, int size) {
        return queryService.listTasks(listId, status, view, tagId, priority, dueFrom, dueTo, page, size);
    }

    public TaskPage listTasks(String listId, String status, String view, String tagId, String priority,
                              Instant dueFrom, Instant dueTo, String keyword, int page, int size) {
        return queryService.listTasks(listId, status, view, tagId, priority, dueFrom, dueTo, keyword, page, size);
    }

    public List<TaskItem> todayTasks(int limit) {
        return queryService.todayTasks(limit);
    }

    public List<TaskItem> overdueTasks(int limit) {
        return queryService.overdueTasks(limit);
    }

    public List<CalendarItem> calendarItems(Instant from, Instant to) {
        return queryService.calendarItems(from, to);
    }

    List<TaskItem> getBatch(List<String> publicIds) {
        return queryService.getBatch(publicIds);
    }

    @Transactional
    public TaskItem reschedule(String publicId, RescheduleCommand command, String ifMatch) {
        if (command == null) throw new IllegalArgumentException("改期内容不能为空");
        TaskItem current = get(publicId);
        TaskCommand update = new TaskCommand(current.listId(), current.title(), current.description(), current.priority(),
                command.startAt(), command.dueAt(), command.allDay() == null ? current.allDay() : command.allDay(),
                current.timezone(), command.durationMinutes(), current.parentId(), current.tagIds(),
                current.checklist().stream().map(item -> new TaskModels.ChecklistCommand(item.publicId(), item.title(),
                        item.completed(), item.sortOrder(), item.remindAt())).toList(), current.rrule(), current.recurrenceAnchor(),
                current.sortOrder(), current.itemKind());
        return update(publicId, update, ifMatch);
    }

    @Transactional
    public TaskList createList(TaskListCommand command, String idempotencyKey) {
        return listService.createList(command, idempotencyKey);
    }

    @Transactional
    TaskList createListForSync(TaskListCommand command, String publicId, String opId) {
        return listService.createListForSync(command, publicId, opId);
    }

    @Transactional
    public TaskList updateList(String publicId, TaskListCommand command, String ifMatch) {
        return listService.updateList(publicId, command, ifMatch);
    }

    @Transactional
    TaskList updateListForSync(String publicId, TaskListCommand command, long revision, String opId) {
        return listService.updateListForSync(publicId, command, revision, opId);
    }

    @Transactional
    public DeletedResource deleteList(String publicId, String ifMatch) {
        return listService.deleteList(publicId, ifMatch);
    }

    @Transactional
    DeletedResource deleteListForSync(String publicId, long revision, String opId) {
        return listService.deleteListForSync(publicId, revision, opId);
    }

    @Transactional
    public TaskList restoreList(String publicId, String ifMatch) {
        return listService.restoreList(publicId, ifMatch);
    }

    public List<TaskTag> listTags() {
        return tagService.listTags();
    }

    @Transactional
    public TaskTag createTag(TaskTagCommand command) {
        return tagService.createTag(command);
    }

    @Transactional
    TaskTag createTagForSync(TaskTagCommand command, String publicId, String opId) {
        return tagService.createTagForSync(command, publicId, opId);
    }

    @Transactional
    public TaskTag updateTag(String publicId, TaskTagCommand command, String ifMatch) {
        return tagService.updateTag(publicId, command, ifMatch);
    }

    @Transactional
    TaskTag updateTagForSync(String publicId, TaskTagCommand command, long revision, String opId) {
        return tagService.updateTagForSync(publicId, command, revision, opId);
    }

    @Transactional
    public DeletedResource deleteTag(String publicId, String ifMatch) {
        return tagService.deleteTag(publicId, ifMatch);
    }

    @Transactional
    public TaskTagMergeResult mergeTag(String sourcePublicId, String targetPublicId,
                                       String sourceIfMatch, long targetRevision) {
        return tagService.mergeTag(sourcePublicId, targetPublicId, sourceIfMatch, targetRevision);
    }

    @Transactional
    DeletedResource deleteTagForSync(String publicId, long revision, String opId) {
        return tagService.deleteTagForSync(publicId, revision, opId);
    }

    @Transactional
    public TaskItem restore(String publicId, String ifMatch) {
        long userId = support.currentUser.id();
        TaskItem before = support.taskForUser(userId, publicId, true);
        long expected = support.requiredRevision(ifMatch);
        if (!before.deleted()) throw new ConflictException("任务未在垃圾桶中", before.revision());
        if (before.revision() != expected) throw new ConflictException("任务版本已变化", before.revision());
        List<String> deletedTree = support.jdbcTemplate.query("SELECT public_id FROM task WHERE user_id=? AND deleted=TRUE " +
                "AND deleted_root_public_id=?", (result, rowNum) -> result.getString(1), userId, publicId);
        int updated = support.jdbcTemplate.update("UPDATE task SET deleted=FALSE,deleted_at=NULL,deleted_root_public_id=NULL,revision=revision+1 WHERE public_id=? AND user_id=? AND revision=?",
                publicId, userId, expected);
        if (updated == 0) throw new ConflictException("任务版本已变化", before.revision());
        for (String child : deletedTree) {
            if (child.equals(publicId)) continue;
            support.jdbcTemplate.update("UPDATE task SET deleted=FALSE,deleted_at=NULL,deleted_root_public_id=NULL,revision=revision+1 WHERE public_id=? AND user_id=? AND deleted=TRUE",
                    child, userId);
            support.changeLog.append(userId, UUID.randomUUID().toString(), child, "UPSERT", TaskServiceSupport.syncEntity(support.taskForUser(userId, child), false));
        }
        TaskItem restored = support.taskForUser(userId, publicId);
        support.changeLog.append(userId, UUID.randomUUID().toString(), publicId, "UPSERT", TaskServiceSupport.syncEntity(restored, false));
        appendActivity(userId, publicId, "RESTORED", "恢复了任务", null);
        return restored;
    }

    @Transactional
    public DeletedResource purge(String publicId, String confirmation) {
        long userId = support.currentUser.id();
        TaskItem task = support.taskForUser(userId, publicId, true);
        if (!(("DELETE:" + publicId).equals(confirmation))) {
            throw new IllegalArgumentException("永久清除需要输入 DELETE:任务ID");
        }
        Long taskId = support.jdbcTemplate.queryForObject("SELECT id FROM task WHERE public_id=? AND user_id=? AND deleted=TRUE",
                Long.class, publicId, userId);
        support.jdbcTemplate.update("DELETE FROM task_tag_link WHERE task_id=?", taskId);
        support.jdbcTemplate.update("DELETE FROM task_checklist_item WHERE task_id=?", taskId);
        List<String> children = support.jdbcTemplate.query("SELECT public_id FROM task WHERE parent_id=? AND deleted=FALSE",
                (result, rowNum) -> result.getString(1), taskId);
        support.jdbcTemplate.update("UPDATE task SET parent_id=NULL,revision=revision+1 WHERE parent_id=?", taskId);
        for (String child : children) support.changeLog.append(userId, UUID.randomUUID().toString(), child,
                "UPSERT", TaskServiceSupport.syncEntity(support.taskForUser(userId, child), false));
        support.jdbcTemplate.update("DELETE FROM task WHERE id=?", taskId);
        support.changeLog.append(userId, UUID.randomUUID().toString(), publicId, "PURGE", TaskServiceSupport.syncEntity(task, true));
        return new DeletedResource(publicId, task.revision(), true);
    }

    public TaskItem get(String publicId) {
        return queryService.get(publicId);
    }

    public TaskItem getDeleted(String publicId) {
        return queryService.getDeleted(publicId);
    }

    public ActivityPage activity(String publicId, int page, int size) {
        return queryService.activity(publicId, page, size);
    }

    public ListActivityPage listActivity(String listPublicId, int page, int size) {
        return queryService.listActivity(listPublicId, page, size);
    }

    @Transactional
    public TaskItem create(TaskCommand command, String idempotencyKey) {
        return create(command, "OPEN", idempotencyKey, UUID.randomUUID().toString());
    }

    @Transactional
    TaskItem createForSync(TaskCommand command, String status, String opId, String publicId) {
        return create(command, status, opId, support.validUuid(publicId, "entityId"));
    }

    private TaskItem create(TaskCommand command, String status, String opKey, String publicId) {
        long userId = support.currentUser.id();
        opKey = support.requiredText(opKey, "opId", 120);
        List<String> replay = support.jdbcTemplate.query("SELECT public_id FROM task WHERE user_id = ? AND client_op_key = ?",
                (result, rowNum) -> result.getString(1), userId, opKey);
        if (!replay.isEmpty()) return support.taskForUser(userId, replay.get(0));
        support.ensureDefaults(userId);
        long listDatabaseId = support.resolveListId(userId, command == null ? null : command.listId());
        Long parentDatabaseId = resolveParentId(userId, command == null ? null : command.parentId(), null);
        if (parentDatabaseId != null) {
            long parentListId = support.jdbcTemplate.queryForObject("SELECT list_id FROM task WHERE id=?", Long.class, parentDatabaseId);
            if (command.listId() == null || command.listId().isBlank()) listDatabaseId = parentListId;
            else if (parentListId != listDatabaseId) throw new IllegalArgumentException("子任务与父任务必须位于同一清单");
        }
        ValidatedTask values = validate(command, null);
        String normalizedStatus = support.enumValue(status, "OPEN", List.of("OPEN", "COMPLETED", "ABANDONED"), "status");
        String rrule = TaskRecurrence.validate(command == null ? null : command.rrule());
        String anchor = rrule == null ? null : support.enumValue(command.recurrenceAnchor(), "DUE_DATE",
                List.of("DUE_DATE", "COMPLETION_DATE"), "recurrenceAnchor");
        if (rrule != null && values.dueAt() == null) throw new IllegalArgumentException("重复任务必须设置到期时间");
        String seriesId = rrule == null ? null : UUID.randomUUID().toString();
        String itemKind = support.enumValue(command == null ? null : command.itemKind(), "TASK", List.of("TASK", "NOTE"), "itemKind");
        try {
            long sortOrder = command.sortOrder() == null ? support.jdbcTemplate.queryForObject(
                    "SELECT COALESCE(MAX(sort_order),-1)+1 FROM task WHERE user_id=? AND list_id=? AND deleted=FALSE", Long.class, userId, listDatabaseId)
                    : Math.max(0L, command.sortOrder());
            support.jdbcTemplate.update("INSERT INTO task (public_id, user_id, list_id, parent_id, title, description, status, priority, " +
                            "start_at, due_at, all_day, timezone, duration_minutes,sort_order,series_id,series_sequence,planned_due_at,rrule,recurrence_anchor,source, completed_at, abandoned_at, created_by, client_op_key, item_kind) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'WEB', ?, ?, ?, ?, ?)",
                    publicId, userId, listDatabaseId, parentDatabaseId, values.title(), values.description(), normalizedStatus, values.priority(),
                    support.timestamp(values.startAt()), support.timestamp(values.dueAt()), values.allDay(), values.timezone(),
                    values.durationMinutes(), sortOrder, seriesId, seriesId == null ? null : 1, support.timestamp(values.dueAt()), rrule, anchor,
                    "COMPLETED".equals(normalizedStatus) ? Timestamp.from(Instant.now()) : null,
                    "ABANDONED".equals(normalizedStatus) ? Timestamp.from(Instant.now()) : null,
                    userId, opKey, itemKind);
        } catch (DuplicateKeyException exception) {
            List<String> concurrent = support.jdbcTemplate.query(
                    "SELECT public_id FROM task WHERE user_id = ? AND client_op_key = ?",
                    (result, rowNum) -> result.getString(1), userId, opKey);
            if (!concurrent.isEmpty()) return support.taskForUser(userId, concurrent.get(0));
            throw exception;
        }
        replaceTagsAndChecklist(userId, publicId, command.tagIds(), command.checklist());
        TaskItem created = support.taskForUser(userId, publicId);
        support.changeLog.append(userId, opKey, publicId, "UPSERT", TaskServiceSupport.syncEntity(created, false));
        appendActivity(userId, publicId, "CREATED", "创建了任务", null);
        return created;
    }

    @Transactional
    public TaskItem update(String publicId, TaskCommand command, String ifMatch) {
        return update(publicId, command, null, ifMatch, UUID.randomUUID().toString());
    }

    @Transactional
    TaskItem updateForSync(String publicId, TaskCommand command, String status, long revision, String opId) {
        return update(publicId, command, status, String.valueOf(revision), opId);
    }

    private TaskItem update(String publicId, TaskCommand command, String status, String ifMatch, String opId) {
        long userId = support.currentUser.id();
        TaskItem before = support.taskForUser(userId, publicId);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("任务版本已变化", before.revision());
        long listDatabaseId = support.resolveListId(userId, command == null || command.listId() == null ? before.listId() : command.listId());
        String parentId = command == null || command.parentId() == null ? before.parentId() : command.parentId();
        Long parentDatabaseId = resolveParentId(userId, parentId, publicId);
        if (parentDatabaseId != null && support.jdbcTemplate.queryForObject("SELECT list_id FROM task WHERE id=?", Long.class,
                parentDatabaseId) != listDatabaseId) {
            if (command.listId() != null && !before.listId().equals(command.listId())) parentDatabaseId = null;
            else throw new IllegalArgumentException("子任务与父任务必须位于同一清单");
        }
        ValidatedTask values = validate(command, before);
        String normalizedStatus = status == null ? before.status()
                : support.enumValue(status, before.status(), List.of("OPEN", "COMPLETED", "ABANDONED"), "status");
        if ("COMPLETED".equals(before.status()) && "OPEN".equals(normalizedStatus)) {
            ensureRecurringTaskCanReopen(userId, before);
        }
        String rrule = command.rrule() == null ? before.rrule() : TaskRecurrence.validate(command.rrule());
        String anchor = rrule == null ? null : support.enumValue(command.recurrenceAnchor(),
                before.recurrenceAnchor() == null ? "DUE_DATE" : before.recurrenceAnchor(),
                List.of("DUE_DATE", "COMPLETION_DATE"), "recurrenceAnchor");
        if (rrule != null && values.dueAt() == null) throw new IllegalArgumentException("重复任务必须设置到期时间");
        String itemKind = command.itemKind() == null ? (before.itemKind() == null ? "TASK" : before.itemKind())
                : support.enumValue(command.itemKind(), "TASK", List.of("TASK", "NOTE"), "itemKind");
        String seriesId = rrule == null ? null : before.seriesId() == null ? UUID.randomUUID().toString() : before.seriesId();
        Integer sequence = rrule == null ? null : before.seriesSequence() == null ? 1 : before.seriesSequence();
        int updated = support.jdbcTemplate.update("UPDATE task SET list_id = ?, parent_id = ?, title = ?, description = ?, status = ?, priority = ?, " +
                        "start_at = ?, due_at = ?, all_day = ?, timezone = ?, duration_minutes = ?,sort_order=?,rrule=?,recurrence_anchor=?,series_id=?,series_sequence=?,planned_due_at=?, completed_at = ?, abandoned_at = ?, item_kind = ?, revision = revision + 1 " +
                        "WHERE public_id = ? AND user_id = ? AND deleted = FALSE AND revision = ?",
                listDatabaseId, parentDatabaseId, values.title(), values.description(), normalizedStatus, values.priority(), support.timestamp(values.startAt()),
                support.timestamp(values.dueAt()), values.allDay(), values.timezone(), values.durationMinutes(),
                command.sortOrder() == null ? before.sortOrder() : Math.max(0, command.sortOrder()), rrule, anchor, seriesId, sequence,
                rrule == null ? null : support.timestamp(values.dueAt()),
                "COMPLETED".equals(normalizedStatus) ? support.timestamp(before.completedAt() == null
                        ? Instant.now() : Instant.parse(before.completedAt())) : null,
                "ABANDONED".equals(normalizedStatus) ? support.timestamp(before.abandonedAt() == null
                        ? Instant.now() : Instant.parse(before.abandonedAt())) : null,
                itemKind,
                support.validUuid(publicId, "publicId"), userId, expected);
        support.ensureUpdated(updated, userId, publicId);
        replaceTagsAndChecklist(userId, publicId, command.tagIds(), command.checklist());
        // 下一实例可能早已预生成且是空的，检查项改完要同步过去（下一实例已有内容则不动）
        if (command.checklist() != null) {
            batchAndRecurrenceService.propagateChecklistToNextInstance(userId, publicId, seriesId, sequence);
        }
        if (!"COMPLETED".equals(before.status()) && "COMPLETED".equals(normalizedStatus)) {
            TaskItem latestForRecurrence = support.taskForUser(userId, publicId);
            batchAndRecurrenceService.generateNextInstance(userId, latestForRecurrence, Instant.now());
            support.jdbcTemplate.update("UPDATE task_reminder r JOIN task t ON t.id=r.task_id SET r.cancelled_at=CURRENT_TIMESTAMP(3),r.revision=r.revision+1 " +
                    "WHERE t.public_id=? AND t.user_id=? AND r.cancelled_at IS NULL AND (r.sent_at IS NULL OR r.daily_until_done=TRUE)", publicId, userId);
        }
        if (!before.listId().equals(command.listId()) && command.listId() != null) {
            List<String> children = support.jdbcTemplate.query("WITH RECURSIVE tree AS (" +
                    "SELECT id,public_id FROM task WHERE public_id=? AND user_id=? UNION ALL " +
                    "SELECT t.id,t.public_id FROM task t JOIN tree p ON t.parent_id=p.id WHERE t.user_id=?) " +
                    "SELECT public_id FROM tree WHERE public_id<>?", (result, rowNum) -> result.getString(1),
                    publicId, userId, userId, publicId);
            for (String child : children) {
                support.jdbcTemplate.update("UPDATE task SET list_id=?,revision=revision+1 WHERE public_id=? AND user_id=?",
                        listDatabaseId, child, userId);
                List<Boolean> deleted = support.jdbcTemplate.query("SELECT deleted FROM task WHERE public_id=? AND user_id=?",
                        (result, rowNum) -> result.getBoolean(1), child, userId);
                boolean isDeleted = deleted.get(0);
                support.changeLog.append(userId, UUID.randomUUID().toString(), child, isDeleted ? "DELETE" : "UPSERT",
                        TaskServiceSupport.syncEntity(support.taskForUser(userId, child, isDeleted), isDeleted));
            }
        }
        TaskItem changed = support.taskForUser(userId, publicId);
        support.changeLog.append(userId, opId, publicId, "UPSERT", TaskServiceSupport.syncEntity(changed, false));
        if (!before.status().equals(changed.status())) {
            String event = switch (changed.status()) {
                case "COMPLETED" -> "COMPLETED";
                case "ABANDONED" -> "ABANDONED";
                default -> "REOPENED";
            };
            String summary = switch (changed.status()) {
                case "COMPLETED" -> "完成了任务";
                case "ABANDONED" -> "放弃了任务";
                default -> "重新打开了任务";
            };
            appendActivity(userId, publicId, event, summary, null);
        } else {
            appendActivity(userId, publicId, "UPDATED", updateSummary(before, changed), updateDetail(before, changed));
        }
        return changed;
    }

    @Transactional
    public TaskItem complete(String publicId, String ifMatch) {
        return changeStatus(publicId, ifMatch, "COMPLETED", UUID.randomUUID().toString());
    }

    @Transactional
    public TaskItem complete(String publicId, String ifMatch, Instant completedAt) {
        if (completedAt == null) return complete(publicId, ifMatch);
        return changeStatus(publicId, ifMatch, "COMPLETED", UUID.randomUUID().toString(), completedAt);
    }

    @Transactional
    public TaskItem reopen(String publicId, String ifMatch) {
        TaskItem current = support.taskForUser(support.currentUser.id(), publicId);
        if ("COMPLETED".equals(current.status())) ensureRecurringTaskCanReopen(support.currentUser.id(), current);
        return changeStatus(publicId, ifMatch, "OPEN", UUID.randomUUID().toString());
    }

    @Transactional
    public TaskItem abandon(String publicId, String ifMatch) {
        return changeStatus(publicId, ifMatch, "ABANDONED", UUID.randomUUID().toString());
    }

    @Transactional
    public TaskItem restoreAbandoned(String publicId, String ifMatch) {
        TaskItem current = support.taskForUser(support.currentUser.id(), publicId);
        if (!"ABANDONED".equals(current.status())) {
            throw new ConflictException("任务当前并非已放弃状态", current.revision());
        }
        return changeStatus(publicId, ifMatch, "OPEN", UUID.randomUUID().toString());
    }

    @Transactional
    public BatchResult batch(BatchCommand command) {
        return batchAndRecurrenceService.batch(command);
    }

    @Transactional
    public TaskItem sort(String publicId, SortCommand command, String ifMatch) {
        long userId = support.currentUser.id();
        TaskItem before = support.taskForUser(userId, publicId);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("任务版本已变化", before.revision());
        List<SortSlot> siblings = support.jdbcTemplate.query(
                "SELECT public_id, sort_order FROM task WHERE user_id=? AND list_id=(SELECT list_id FROM task WHERE public_id=? AND user_id=?) " +
                        "AND deleted=FALSE AND status=? AND public_id<>? ORDER BY sort_order,created_at,id",
                (row, number) -> new SortSlot(row.getString(1), row.getLong(2)),
                userId, publicId, userId, before.status(), publicId);
        long requestedSort = command == null || command.sortOrder() == null ? before.sortOrder() : Math.max(0L, command.sortOrder());
        int targetIndex = (int) Math.min(requestedSort, (long) siblings.size());
        Long prev = targetIndex > 0 ? siblings.get(targetIndex - 1).sortOrder() : null;
        Long next = targetIndex < siblings.size() ? siblings.get(targetIndex).sortOrder() : null;
        Long candidate = computeSparseSortOrder(prev, next);
        if (candidate != null) {
            int changed = support.jdbcTemplate.update(
                    "UPDATE task SET sort_order=?,revision=revision+1 WHERE public_id=? AND user_id=? AND deleted=FALSE AND revision=?",
                    candidate, publicId, userId, expected);
            if (changed != 1) throw new ConflictException("任务排序失败", expected);
            TaskItem updated = support.taskForUser(userId, publicId);
            support.changeLog.append(userId, UUID.randomUUID().toString(), publicId, "UPSERT", TaskServiceSupport.syncEntity(updated, false));
            return updated;
        }
        // 空隙耗尽或历史稠密 0/1/2 数据：按 1024 稀疏步长重平衡一次，后续拖拽均为 O(1)
        List<String> ordered = new ArrayList<>(siblings.size() + 1);
        for (SortSlot slot : siblings) ordered.add(slot.publicId());
        ordered.add(targetIndex, publicId);
        for (int index = 0; index < ordered.size(); index++) {
            String id = ordered.get(index);
            long sparseOrder = (index + 1L) * SPARSE_SORT_STEP;
            int changed = support.jdbcTemplate.update("UPDATE task SET sort_order=?,revision=revision+1 WHERE public_id=? AND user_id=? AND deleted=FALSE",
                    sparseOrder, id, userId);
            if (changed != 1) throw new ConflictException("任务排序失败", expected);
            TaskItem changedItem = support.taskForUser(userId, id);
            support.changeLog.append(userId, UUID.randomUUID().toString(), id, "UPSERT", TaskServiceSupport.syncEntity(changedItem, false));
        }
        return support.taskForUser(userId, publicId);
    }

    private static Long computeSparseSortOrder(Long prev, Long next) {
        long candidate;
        if (prev == null && next == null) {
            candidate = SPARSE_SORT_STEP;
        } else if (prev == null) {
            if (next > 1) candidate = next / 2;
            else return null;
        } else if (next == null) {
            candidate = prev + SPARSE_SORT_STEP;
        } else {
            if (next - prev <= 1) return null;
            candidate = prev + (next - prev) / 2;
        }
        if (candidate <= 0 || candidate > SPARSE_SORT_LIMIT) return null;
        return candidate;
    }

    private void ensureRecurringTaskCanReopen(long userId, TaskItem current) {
        if (current.rrule() != null && current.seriesId() != null && current.seriesSequence() != null) {
            Integer successors = support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task WHERE user_id=? AND series_id=? " +
                            "AND series_sequence>? AND status='OPEN' AND deleted=FALSE",
                    Integer.class, userId, current.seriesId(), current.seriesSequence());
            if (successors != null && successors > 0) {
                throw new ConflictException("周期任务的下一实例已生成，无法重开当前实例", current.revision());
            }
        }
    }

    @Transactional
    public DeletedResource delete(String publicId, String ifMatch) {
        return deleteInternal(publicId, ifMatch, UUID.randomUUID().toString());
    }

    @Transactional
    DeletedResource deleteForSync(String publicId, long revision, String opId) {
        return deleteInternal(publicId, String.valueOf(revision), opId);
    }

    DeletedResource deleteInternal(String publicId, String ifMatch, String opId) {
        long userId = support.currentUser.id();
        TaskItem before = support.taskForUser(userId, publicId);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("任务版本已变化", before.revision());
        List<String> descendants = support.jdbcTemplate.query("WITH RECURSIVE tree AS (" +
                "SELECT id,public_id FROM task WHERE public_id=? AND user_id=? UNION ALL " +
                "SELECT t.id,t.public_id FROM task t JOIN tree p ON t.parent_id=p.id WHERE t.user_id=?) " +
                "SELECT t.public_id FROM tree JOIN task t ON t.id=tree.id WHERE t.deleted=FALSE AND t.public_id<>?",
                (result, rowNum) -> result.getString(1), publicId, userId, userId, publicId);
        int updated = support.jdbcTemplate.update("UPDATE task SET deleted = TRUE, deleted_at = CURRENT_TIMESTAMP, deleted_root_public_id=?, " +
                        "revision = revision + 1 WHERE public_id = ? AND user_id = ? AND deleted = FALSE AND revision = ?",
                publicId, support.validUuid(publicId, "publicId"), userId, expected);
        support.ensureUpdated(updated, userId, publicId);
        for (String child : descendants) {
            support.jdbcTemplate.update("UPDATE task SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,deleted_root_public_id=?,revision=revision+1 " +
                    "WHERE public_id=? AND user_id=? AND deleted=FALSE", publicId, child, userId);
            support.changeLog.append(userId, UUID.randomUUID().toString(), child, "DELETE", TaskServiceSupport.syncEntity(support.taskForUser(userId, child, true), true));
        }
        support.jdbcTemplate.update("UPDATE task_reminder r JOIN task t ON t.id=r.task_id SET r.cancelled_at=CURRENT_TIMESTAMP(3),r.revision=r.revision+1 " +
                "WHERE t.user_id=? AND t.deleted=TRUE AND r.cancelled_at IS NULL AND r.sent_at IS NULL", userId);
        DeletedResource deleted = new DeletedResource(publicId, expected + 1, true);
        support.changeLog.append(userId, opId, publicId, "DELETE", TaskServiceSupport.syncEntity(support.taskForUser(userId, publicId, true), true));
        appendActivity(userId, publicId, "DELETED", "删除了任务", null);
        return deleted;
    }

    public Settings settings() {
        return settingsService.settings();
    }

    @Transactional
    public Settings updateSettings(TaskModels.SettingsCommand command, String ifMatch) {
        return settingsService.updateSettings(command, ifMatch);
    }

    public SidebarPreferences sidebarPreferences() {
        return settingsService.sidebarPreferences();
    }

    @Transactional
    public SidebarPreferences updateSidebarPreferences(SidebarPreferencesCommand command, String ifMatch) {
        return settingsService.updateSidebarPreferences(command, ifMatch);
    }

    TaskItem changeStatus(String publicId, String ifMatch, String status, String opId) {
        return changeStatus(publicId, ifMatch, status, opId, null);
    }

    private TaskItem changeStatus(String publicId, String ifMatch, String status, String opId, Instant completedAtOverride) {
        long userId = support.currentUser.id();
        TaskItem before = support.taskForUser(userId, publicId);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("任务版本已变化", before.revision());
        Instant completedAt = completedAtOverride != null ? completedAtOverride
                : (before.completedAt() == null ? Instant.now() : Instant.parse(before.completedAt()));
        int updated = support.jdbcTemplate.update("UPDATE task SET status = ?, completed_at = ?, abandoned_at = ?, " +
                        "revision = revision + 1 WHERE public_id = ? AND user_id = ? AND deleted = FALSE AND revision = ?",
                status,
                "COMPLETED".equals(status) ? support.timestamp(completedAt) : null,
                "ABANDONED".equals(status) ? support.timestamp(before.abandonedAt() == null ? Instant.now() : Instant.parse(before.abandonedAt())) : null,
                support.validUuid(publicId, "publicId"), userId, expected);
        support.ensureUpdated(updated, userId, publicId);
        if ("COMPLETED".equals(status)) {
            batchAndRecurrenceService.generateNextInstance(userId, before, completedAt);
        }
        if ("COMPLETED".equals(status) || "ABANDONED".equals(status)) {
            support.jdbcTemplate.update("UPDATE task_reminder r JOIN task t ON t.id=r.task_id SET r.cancelled_at=CURRENT_TIMESTAMP(3),r.revision=r.revision+1 " +
                    "WHERE t.public_id=? AND t.user_id=? AND r.cancelled_at IS NULL AND r.sent_at IS NULL", publicId, userId);
        }
        TaskItem changed = support.taskForUser(userId, publicId);
        support.changeLog.append(userId, opId, publicId, "UPSERT", TaskServiceSupport.syncEntity(changed, false));
        String event = switch (status) {
            case "COMPLETED" -> "COMPLETED";
            case "ABANDONED" -> "ABANDONED";
            default -> "REOPENED";
        };
        String summary = switch (status) {
            case "COMPLETED" -> "完成了任务";
            case "ABANDONED" -> "放弃了任务";
            default -> "重新打开了任务";
        };
        appendActivity(userId, publicId, event, summary, null);
        return changed;
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 10000)
    @SchedulerLock(name = "taskRecurrenceScan", lockAtMostFor = "PT25S", lockAtLeastFor = "PT1S")
    public void scanDueRecurrences() {
        batchAndRecurrenceService.scanDueRecurrences();
    }

    @Scheduled(cron = "0 20 3 * * *")
    @SchedulerLock(name = "taskActivityRetention", lockAtMostFor = "PT5M", lockAtLeastFor = "PT1S")
    @Transactional
    public void purgeExpiredActivity() {
        batchAndRecurrenceService.purgeExpiredActivity();
    }

    TaskItem currentForSync(String publicId) {
        return support.taskForUser(support.currentUser.id(), publicId);
    }

    TaskModels.SyncEntity deletedEntityForSync(String publicId) {
        return TaskServiceSupport.syncEntity(support.taskForUser(support.currentUser.id(), publicId, true), true);
    }

    boolean existsForAnotherUser(String publicId) {
        return support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task WHERE public_id = ? AND user_id <> ?",
                Long.class, support.validUuid(publicId, "entityId"), support.currentUser.id()) > 0;
    }

    static TaskModels.SyncEntity syncEntity(TaskItem item, boolean deleted) {
        return TaskServiceSupport.syncEntity(item, deleted);
    }

    static TaskModels.SyncEntity syncEntity(TaskList item, boolean deleted) {
        return TaskServiceSupport.syncEntity(item, deleted);
    }

    static TaskModels.SyncEntity syncEntity(TaskTag item, boolean deleted) {
        return TaskServiceSupport.syncEntity(item, deleted);
    }

    TaskList currentListForSync(String publicId) {
        return support.listForUser(support.currentUser.id(), publicId, false);
    }

    TaskTag currentTagForSync(String publicId) {
        return support.tagForUser(support.currentUser.id(), publicId);
    }

    boolean listExistsForAnotherUser(String publicId) {
        return support.existsForAnother("task_list", publicId);
    }

    boolean tagExistsForAnotherUser(String publicId) {
        return support.existsForAnother("task_tag", publicId);
    }

    void appendActivity(long userId, String taskPublicId, String eventType, String summary, String detailJson) {
        support.appendActivity(userId, taskPublicId, eventType, summary, detailJson);
    }

    private Long resolveParentId(long userId, String publicId, String currentPublicId) {
        if (publicId == null || publicId.isBlank()) return null;
        String parentPublicId = support.validUuid(publicId, "parentId");
        if (parentPublicId.equals(currentPublicId)) throw new IllegalArgumentException("任务不能作为自己的子任务");
        List<ParentRef> rows = support.jdbcTemplate.query("SELECT t.id,t.parent_id,p.parent_id grandparent_id FROM task t " +
                        "LEFT JOIN task p ON p.id=t.parent_id WHERE t.public_id=? AND t.user_id=? AND t.deleted=FALSE",
                (result, rowNum) -> new ParentRef(result.getLong("id"), (Long) result.getObject("parent_id"),
                        (Long) result.getObject("grandparent_id")), parentPublicId, userId);
        if (rows.isEmpty()) throw new NotFoundException("父任务不存在");
        if (rows.get(0).grandparentId() != null) throw new IllegalArgumentException("子任务最多支持两层");
        if (currentPublicId != null) {
            long descendants = support.jdbcTemplate.queryForObject("WITH RECURSIVE descendants AS (" +
                    "SELECT id,public_id,0 depth FROM task WHERE public_id=? AND user_id=? UNION ALL " +
                    "SELECT t.id,t.public_id,d.depth+1 FROM task t JOIN descendants d ON t.parent_id=d.id) " +
                    "SELECT COUNT(*) FROM descendants WHERE public_id=?", Long.class, currentPublicId, userId, parentPublicId);
            if (descendants > 0) throw new IllegalArgumentException("任务父子关系不能形成循环");
            int subtreeDepth = support.jdbcTemplate.queryForObject("WITH RECURSIVE descendants AS (" +
                    "SELECT id,0 depth FROM task WHERE public_id=? AND user_id=? UNION ALL " +
                    "SELECT t.id,d.depth+1 FROM task t JOIN descendants d ON t.parent_id=d.id) " +
                    "SELECT COALESCE(MAX(depth),0) FROM descendants", Integer.class, currentPublicId, userId);
            if (subtreeDepth + (rows.get(0).parentId() == null ? 1 : 2) > 2) {
                throw new IllegalArgumentException("移动后子任务超过两层");
            }
        }
        return rows.get(0).id();
    }

    void replaceTagsAndChecklist(long userId, String taskPublicId, List<String> tagIds,
                                 List<TaskModels.ChecklistCommand> checklist) {
        Long taskId = support.jdbcTemplate.queryForObject("SELECT id FROM task WHERE public_id=? AND user_id=?", Long.class,
                taskPublicId, userId);
        if (tagIds != null) {
            if (tagIds.size() > 20) throw new IllegalArgumentException("单个任务最多添加 20 个标签");
            support.jdbcTemplate.update("DELETE FROM task_tag_link WHERE task_id=?", taskId);
            for (String tagPublicId : tagIds.stream().distinct().toList()) {
                List<Long> rows = support.jdbcTemplate.query("SELECT id FROM task_tag WHERE public_id=? AND user_id=? AND deleted=FALSE",
                        (result, rowNum) -> result.getLong(1), support.validUuid(tagPublicId, "tagId"), userId);
                if (rows.isEmpty()) throw new NotFoundException("任务标签不存在");
                support.jdbcTemplate.update("INSERT INTO task_tag_link(task_id,tag_id) VALUES(?,?)", taskId, rows.get(0));
            }
        }
        if (checklist != null) {
            support.jdbcTemplate.update("UPDATE task_checklist_item SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,revision=revision+1 " +
                    "WHERE task_id=? AND deleted=FALSE", taskId);
            int position = 0;
            for (TaskModels.ChecklistCommand item : checklist) {
                String title = support.requiredText(item.title(), "checklist.title", 500);
                String itemId = item.publicId() == null || item.publicId().isBlank()
                        ? UUID.randomUUID().toString() : support.validUuid(item.publicId(), "checklist.publicId");
                long foreignItem = support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task_checklist_item " +
                        "WHERE public_id=? AND (user_id<>? OR task_id<>?)", Long.class, itemId, userId, taskId);
                if (foreignItem > 0) throw new IllegalArgumentException("检查项不属于当前任务");
                int order = item.sortOrder() == null ? position++ : item.sortOrder();
                Timestamp remindAt = reminderTimestamp(item.remindAt());
                support.jdbcTemplate.update("INSERT INTO task_checklist_item(public_id,user_id,task_id,title,completed,sort_order,remind_at) " +
                                "VALUES(?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE title=VALUES(title),completed=VALUES(completed)," +
                                "sort_order=VALUES(sort_order),remind_at=VALUES(remind_at)," +
                                "fired_at=IF(VALUES(remind_at) <=> remind_at, fired_at, NULL)," +
                                "deleted=FALSE,deleted_at=NULL,revision=revision+1",
                        itemId, userId, taskId, title, Boolean.TRUE.equals(item.completed()), order, remindAt);
            }
        }
    }

    private Timestamp reminderTimestamp(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Timestamp.from(Instant.parse(value));
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("检查项提醒时间格式不正确");
        }
    }

    private String updateSummary(TaskItem before, TaskItem changed) {
        List<String> fields = new ArrayList<>();
        if (!before.title().equals(changed.title())) fields.add("标题");
        if (!before.description().equals(changed.description())) fields.add("描述");
        if (!before.listId().equals(changed.listId())) fields.add("清单");
        if (!before.priority().equals(changed.priority())) fields.add("优先级");
        if (!Objects.equals(before.startAt(), changed.startAt()) || !Objects.equals(before.dueAt(), changed.dueAt())) fields.add("日期");
        if (!Objects.equals(before.parentId(), changed.parentId())) fields.add("父任务");
        if (!before.tagIds().equals(changed.tagIds())) fields.add("标签");
        if (!before.checklist().equals(changed.checklist())) fields.add("检查项");
        if (!Objects.equals(before.rrule(), changed.rrule())) fields.add("重复规则");
        return fields.isEmpty() ? "更新了任务" : "更新了" + String.join("、", fields);
    }

    private String updateDetail(TaskItem before, TaskItem changed) {
        Map<String, Object> changes = new LinkedHashMap<>();
        addChange(changes, "title", before.title(), changed.title());
        addChange(changes, "description", before.description(), changed.description());
        addChange(changes, "listId", before.listId(), changed.listId());
        addChange(changes, "priority", before.priority(), changed.priority());
        addChange(changes, "startAt", before.startAt(), changed.startAt());
        addChange(changes, "dueAt", before.dueAt(), changed.dueAt());
        addChange(changes, "parentId", before.parentId(), changed.parentId());
        addChange(changes, "tagIds", before.tagIds(), changed.tagIds());
        addChange(changes, "checklist", before.checklist(), changed.checklist());
        addChange(changes, "rrule", before.rrule(), changed.rrule());
        return changes.isEmpty() ? null : support.changeLog.json(Map.of("changes", changes));
    }

    private void addChange(Map<String, Object> changes, String field, Object before, Object after) {
        if (!Objects.equals(before, after)) changes.put(field, Map.of("before", before == null ? "" : before,
                "after", after == null ? "" : after));
    }

    private ValidatedTask validate(TaskCommand command, TaskItem before) {
        if (command == null) throw new IllegalArgumentException("任务内容不能为空");
        String title = command.title() == null && before != null ? before.title()
                : support.requiredText(command.title(), "title", 500);
        String description = command.description() == null && before != null ? before.description()
                : support.optionalText(command.description(), 20000);
        if (description == null) description = "";
        String priority = command.priority() == null && before != null ? before.priority()
                : support.enumValue(command.priority(), "NONE", List.of("NONE", "LOW", "MEDIUM", "HIGH"), "priority");
        Instant startAt = support.parseInstant(command.startAt() == null && before != null ? before.startAt() : command.startAt(), "startAt");
        Instant dueAt = support.parseInstant(command.dueAt() == null && before != null ? before.dueAt() : command.dueAt(), "dueAt");
        if (startAt != null && dueAt != null && dueAt.isBefore(startAt)) {
            throw new IllegalArgumentException("dueAt 不能早于 startAt");
        }
        boolean allDay = command.allDay() == null ? before != null && before.allDay() : command.allDay();
        String timezone = command.timezone() == null && before != null ? before.timezone()
                : support.optionalText(command.timezone(), 64);
        if (timezone == null || timezone.isBlank()) timezone = "Asia/Shanghai";
        try {
            ZoneId.of(timezone);
        } catch (Exception exception) {
            throw new IllegalArgumentException("timezone 无效");
        }
        Integer duration = command.durationMinutes() == null && before != null
                ? before.durationMinutes() : command.durationMinutes();
        if (duration != null && (duration < 0 || duration > 525600)) {
            throw new IllegalArgumentException("durationMinutes 超出范围");
        }
        return new ValidatedTask(title, description, priority, startAt, dueAt, allDay, timezone, duration);
    }

    private record SortSlot(String publicId, long sortOrder) {
    }

    private record ValidatedTask(String title, String description, String priority, Instant startAt, Instant dueAt,
                                 boolean allDay, String timezone, Integer durationMinutes) {
    }

    private record ParentRef(long id, Long parentId, Long grandparentId) {
    }
}
