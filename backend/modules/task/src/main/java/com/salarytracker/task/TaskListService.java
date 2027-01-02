package com.salarytracker.task;

import com.salarytracker.platform.ConflictException;
import com.salarytracker.task.TaskModels.DeletedResource;
import com.salarytracker.task.TaskModels.ListGroup;
import com.salarytracker.task.TaskModels.ListGroupCommand;
import com.salarytracker.task.TaskModels.TaskList;
import com.salarytracker.task.TaskModels.TaskListCommand;

import java.util.List;
import java.util.UUID;

final class TaskListService {
    private final TaskServiceSupport support;

    TaskListService(TaskServiceSupport support) {
        this.support = support;
    }

    List<TaskList> listLists() {
        long userId = support.currentUser.id();
        support.ensureDefaults(userId);
        String key = userId + ":lists";
        @SuppressWarnings("unchecked")
        List<TaskList> cached = (List<TaskList>) support.dictionaryCache.getIfPresent(key);
        if (cached != null) return cached;
        List<TaskList> rows = support.jdbcTemplate.query("SELECT l.public_id,(SELECT g.public_id FROM task_list_group g WHERE g.id=l.group_id) group_public_id," +
                        "l.name,l.color,l.icon,l.system_key,l.sort_order,l.archived,l.is_pinned,l.view_type,l.object_type,l.show_in_smart_lists,l.revision FROM task_list l " +
                        "WHERE l.user_id = ? AND l.deleted = FALSE ORDER BY l.sort_order, l.id",
                (result, rowNum) -> new TaskList(result.getString("public_id"), result.getString("group_public_id"), result.getString("name"),
                        result.getString("color"), result.getString("icon"), result.getString("system_key"),
                        result.getLong("sort_order"), result.getBoolean("archived"), result.getBoolean("is_pinned"),
                        result.getString("view_type"), result.getString("object_type"), result.getBoolean("show_in_smart_lists"), result.getLong("revision")),
                userId);
        rows = List.copyOf(rows);
        support.dictionaryCache.put(key, rows);
        return rows;
    }

    List<TaskList> listDeletedLists() {
        return support.jdbcTemplate.query("SELECT l.public_id,(SELECT g.public_id FROM task_list_group g WHERE g.id=l.group_id) group_public_id," +
                        "l.name,l.color,l.icon,l.system_key,l.sort_order,l.archived,l.is_pinned,l.view_type,l.object_type,l.show_in_smart_lists,l.revision FROM task_list l " +
                        "WHERE l.user_id = ? AND l.deleted = TRUE ORDER BY l.deleted_at DESC, l.id DESC",
                (result, rowNum) -> support.taskList(result), support.currentUser.id());
    }

    List<ListGroup> listGroups() {
        long userId = support.currentUser.id();
        String key = userId + ":groups";
        @SuppressWarnings("unchecked")
        List<ListGroup> cached = (List<ListGroup>) support.dictionaryCache.getIfPresent(key);
        if (cached != null) return cached;
        List<ListGroup> rows = List.copyOf(support.jdbcTemplate.query("SELECT public_id,name,color,icon,sort_order,is_pinned,revision FROM task_list_group WHERE user_id=? ORDER BY is_pinned DESC,sort_order,id",
                (result, rowNum) -> support.listGroup(result), userId));
        support.dictionaryCache.put(key, rows);
        return rows;
    }

    ListGroup createListGroup(ListGroupCommand command) {
        long userId = support.currentUser.id();
        String name = support.requiredText(command == null ? null : command.name(), "name", 100);
        ensureUniqueListGroupName(userId, name, null);
        String publicId = UUID.randomUUID().toString();
        int order = command.sortOrder() == null ? support.nextOrder("task_list_group", userId) : command.sortOrder();
        support.jdbcTemplate.update("INSERT INTO task_list_group(public_id,user_id,name,color,icon,sort_order,is_pinned) VALUES(?,?,?,?,?,?,?)",
                publicId, userId, name, support.optionalText(command.color(), 16), support.optionalText(command.icon(), 24), order,
                Boolean.TRUE.equals(command.pinned()));
        support.invalidateDictionaries(userId);
        return support.listGroupForUser(userId, publicId);
    }

    ListGroup updateListGroup(String publicId, ListGroupCommand command, String ifMatch) {
        long userId = support.currentUser.id();
        ListGroup before = support.listGroupForUser(userId, publicId);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("清单分组版本已变化", before.revision());
        String name = command == null || command.name() == null ? before.name() : support.requiredText(command.name(), "name", 100);
        ensureUniqueListGroupName(userId, name, publicId);
        int changed = support.jdbcTemplate.update("UPDATE task_list_group SET name=?,color=?,icon=?,sort_order=?,is_pinned=?,revision=revision+1 " +
                        "WHERE public_id=? AND user_id=? AND revision=?", name,
                command == null || command.color() == null ? before.color() : support.optionalText(command.color(), 16),
                command == null || command.icon() == null ? before.icon() : support.optionalText(command.icon(), 24),
                command == null || command.sortOrder() == null ? before.sortOrder() : command.sortOrder(),
                command == null || command.pinned() == null ? before.pinned() : command.pinned(),
                support.validUuid(publicId, "publicId"), userId, expected);
        if (changed == 0) throw new ConflictException("清单分组版本已变化", before.revision());
        support.invalidateDictionaries(userId);
        return support.listGroupForUser(userId, publicId);
    }

    void deleteListGroup(String publicId, String ifMatch) {
        long userId = support.currentUser.id();
        ListGroup before = support.listGroupForUser(userId, publicId);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("清单分组版本已变化", before.revision());
        Long id = support.jdbcTemplate.queryForObject("SELECT id FROM task_list_group WHERE public_id=? AND user_id=?", Long.class,
                support.validUuid(publicId, "publicId"), userId);
        List<String> affectedLists = support.jdbcTemplate.query("SELECT public_id FROM task_list WHERE user_id=? AND group_id=? AND deleted=FALSE",
                (row, n) -> row.getString(1), userId, id);
        support.jdbcTemplate.update("UPDATE task_list SET group_id=NULL,revision=revision+1 WHERE user_id=? AND group_id=?", userId, id);
        int deleted = support.jdbcTemplate.update("DELETE FROM task_list_group WHERE id=? AND user_id=? AND revision=?", id, userId, expected);
        if (deleted == 0) throw new ConflictException("清单分组版本已变化", before.revision());
        for (String affectedListId : affectedLists) {
            TaskList updatedList = support.listForUser(userId, affectedListId, false);
            support.changeLog.append(userId, UUID.randomUUID().toString(), "task-list", affectedListId, "UPSERT", TaskServiceSupport.syncEntity(updatedList, false));
        }
        support.invalidateDictionaries(userId);
    }

    TaskList assignListGroup(String listPublicId, String groupPublicId, String ifMatch) {
        return assignListGroup(listPublicId, groupPublicId, null, ifMatch);
    }

    TaskList assignListGroup(String listPublicId, String groupPublicId, Long sortOrder, String ifMatch) {
        long userId = support.currentUser.id();
        TaskList before = support.listForUser(userId, listPublicId, false);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("清单版本已变化", before.revision());
        if (before.systemKey() != null && groupPublicId != null && !groupPublicId.isBlank()) {
            throw new ConflictException("系统收集箱不能加入分组", before.revision());
        }
        Long groupId = null;
        if (groupPublicId != null && !groupPublicId.isBlank()) {
            ListGroup group = support.listGroupForUser(userId, groupPublicId);
            groupId = support.jdbcTemplate.queryForObject("SELECT id FROM task_list_group WHERE public_id=? AND user_id=?", Long.class,
                    group.publicId(), userId);
        }
        int changed = support.jdbcTemplate.update("UPDATE task_list SET group_id=?,sort_order=?,revision=revision+1 WHERE public_id=? AND user_id=? AND revision=?",
                groupId, sortOrder == null ? before.sortOrder() : sortOrder,
                support.validUuid(listPublicId, "publicId"), userId, expected);
        if (changed == 0) throw new ConflictException("清单版本已变化", before.revision());
        TaskList assigned = support.listForUser(userId, listPublicId, false);
        support.changeLog.append(userId, UUID.randomUUID().toString(), "task-list", listPublicId, "UPSERT", TaskServiceSupport.syncEntity(assigned, false));
        support.invalidateDictionaries(userId);
        return assigned;
    }

    TaskList createList(TaskListCommand command, String idempotencyKey) {
        return createList(command, UUID.randomUUID().toString(), support.requiredText(idempotencyKey, "Idempotency-Key", 120));
    }

    TaskList createListForSync(TaskListCommand command, String publicId, String opId) {
        return createList(command, support.validUuid(publicId, "entityId"), support.requiredText(opId, "opId", 120));
    }

    private TaskList createList(TaskListCommand command, String publicId, String opId) {
        long userId = support.currentUser.id();
        support.ensureDefaults(userId);
        List<String> replay = support.jdbcTemplate.query("SELECT entity_id FROM task_sync_oplog WHERE user_id=? AND op_id=? AND entity_type='task-list'",
                (result, rowNum) -> result.getString(1), userId, opId);
        if (!replay.isEmpty()) return support.listForUser(userId, replay.get(0), false);
        String name = support.requiredText(command == null ? null : command.name(), "name", 120);
        long sortOrder = command.sortOrder() == null ? support.nextListOrder(userId) : command.sortOrder();
        String viewType = support.enumValue(command.viewType(), "LIST", List.of("LIST", "KANBAN", "TIMELINE"), "viewType");
        String objectType = support.enumValue(command.objectType(), "TASK", List.of("TASK", "NOTE"), "objectType");
        support.jdbcTemplate.update("INSERT INTO task_list(public_id,user_id,name,color,icon,sort_order,archived,is_pinned,view_type,object_type,show_in_smart_lists) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                publicId, userId, name, support.optionalText(command.color(), 24), support.optionalText(command.icon(), 40), sortOrder,
                Boolean.TRUE.equals(command.archived()), Boolean.TRUE.equals(command.pinned()), viewType, objectType,
                !Boolean.FALSE.equals(command.showInSmartLists()));
        TaskList created = support.listForUser(userId, publicId, false);
        support.changeLog.append(userId, opId, "task-list", publicId, "UPSERT", TaskServiceSupport.syncEntity(created, false));
        support.invalidateDictionaries(userId);
        return created;
    }

    TaskList updateList(String publicId, TaskListCommand command, String ifMatch) {
        return updateList(publicId, command, ifMatch, UUID.randomUUID().toString());
    }

    TaskList updateListForSync(String publicId, TaskListCommand command, long revision, String opId) {
        return updateList(publicId, command, String.valueOf(revision), opId);
    }

    private TaskList updateList(String publicId, TaskListCommand command, String ifMatch, String opId) {
        long userId = support.currentUser.id();
        TaskList before = support.listForUser(userId, publicId, false);
        if ("INBOX".equals(before.systemKey()) && Boolean.TRUE.equals(command.archived())) {
            throw new ConflictException("收集箱不可归档", before.revision());
        }
        if ("INBOX".equals(before.systemKey()) && command.name() != null && !before.name().equals(command.name().trim())) {
            throw new ConflictException("收集箱不可重命名", before.revision());
        }
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("清单版本已变化", before.revision());
        int updated = support.jdbcTemplate.update("UPDATE task_list SET name=?,color=?,icon=?,sort_order=?,archived=?,is_pinned=?,view_type=?,object_type=?,show_in_smart_lists=?,revision=revision+1 " +
                        "WHERE public_id=? AND user_id=? AND deleted=FALSE AND revision=?",
                command.name() == null ? before.name() : support.requiredText(command.name(), "name", 120),
                command.color() == null ? before.color() : support.optionalText(command.color(), 24),
                command.icon() == null ? before.icon() : support.optionalText(command.icon(), 40),
                command.sortOrder() == null ? before.sortOrder() : command.sortOrder(),
                command.archived() == null ? before.archived() : command.archived(),
                command.pinned() == null ? before.pinned() : command.pinned(),
                support.enumValue(command.viewType(), before.viewType(), List.of("LIST", "KANBAN", "TIMELINE"), "viewType"),
                support.enumValue(command.objectType(), before.objectType(), List.of("TASK", "NOTE"), "objectType"),
                command.showInSmartLists() == null ? before.showInSmartLists() : command.showInSmartLists(),
                support.validUuid(publicId, "publicId"),
                userId, expected);
        if (updated == 0) throw new ConflictException("清单版本已变化", before.revision());
        TaskList changed = support.listForUser(userId, publicId, false);
        support.changeLog.append(userId, opId, "task-list", publicId, "UPSERT", TaskServiceSupport.syncEntity(changed, false));
        support.invalidateDictionaries(userId);
        return changed;
    }

    DeletedResource deleteList(String publicId, String ifMatch) {
        return deleteList(publicId, ifMatch, UUID.randomUUID().toString());
    }

    DeletedResource deleteListForSync(String publicId, long revision, String opId) {
        return deleteList(publicId, String.valueOf(revision), opId);
    }

    private DeletedResource deleteList(String publicId, String ifMatch, String opId) {
        long userId = support.currentUser.id();
        TaskList list = support.listForUser(userId, publicId, false);
        if ("INBOX".equals(list.systemKey())) throw new ConflictException("收集箱不可删除", list.revision());
        long expected = support.requiredRevision(ifMatch);
        if (list.revision() != expected) throw new ConflictException("清单版本已变化", list.revision());
        Long listId = support.jdbcTemplate.queryForObject("SELECT id FROM task_list WHERE public_id=? AND user_id=?", Long.class,
                publicId, userId);
        int changed = support.jdbcTemplate.update("UPDATE task_list SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,revision=revision+1 " +
                "WHERE id=? AND revision=?", listId, expected);
        if (changed == 0) throw new ConflictException("清单版本已变化", support.listForUser(userId, publicId, false).revision());
        DeletedResource deleted = new DeletedResource(publicId, expected + 1, true);
        support.changeLog.append(userId, opId, "task-list", publicId, "DELETE", TaskServiceSupport.syncEntity(list, true));
        support.invalidateDictionaries(userId);
        return deleted;
    }

    TaskList restoreList(String publicId, String ifMatch) {
        long userId = support.currentUser.id();
        TaskList before = support.listForUser(userId, publicId, true);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("清单版本已变化", before.revision());
        int updated = support.jdbcTemplate.update("UPDATE task_list SET deleted=FALSE,deleted_at=NULL,revision=revision+1 " +
                        "WHERE public_id=? AND user_id=? AND deleted=TRUE AND revision=?",
                support.validUuid(publicId, "publicId"), userId, expected);
        if (updated == 0) throw new ConflictException("清单版本已变化", before.revision());
        TaskList restored = support.listForUser(userId, publicId, false);
        support.changeLog.append(userId, UUID.randomUUID().toString(), "task-list", publicId, "UPSERT",
                TaskServiceSupport.syncEntity(restored, false));
        support.invalidateDictionaries(userId);
        return restored;
    }

    private void ensureUniqueListGroupName(long userId, String name, String publicId) {
        long count = support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task_list_group WHERE user_id=? AND name=? " +
                "AND (? IS NULL OR public_id<>?)", Long.class, userId, name, publicId, publicId);
        if (count > 0) throw new ConflictException("清单分组名称已存在", 0);
    }
}
