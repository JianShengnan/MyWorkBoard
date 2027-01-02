package com.salarytracker.task;

import com.salarytracker.platform.ConflictException;
import com.salarytracker.platform.NotFoundException;
import com.salarytracker.task.TaskModels.DeletedResource;
import com.salarytracker.task.TaskModels.TaskTag;
import com.salarytracker.task.TaskModels.TaskTagCommand;
import com.salarytracker.task.TaskModels.TaskTagMergeResult;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

final class TaskTagService {
    private final TaskServiceSupport support;

    TaskTagService(TaskServiceSupport support) {
        this.support = support;
    }

    List<TaskTag> listTags() {
        long userId = support.currentUser.id();
        String key = userId + ":tags";
        @SuppressWarnings("unchecked")
        List<TaskTag> cached = (List<TaskTag>) support.dictionaryCache.getIfPresent(key);
        if (cached != null) return cached;
        List<TaskTag> rows = List.copyOf(support.jdbcTemplate.query("SELECT t.public_id,p.public_id parent_public_id,t.name,t.color,t.icon,t.sort_order,t.revision " +
                "FROM task_tag t LEFT JOIN task_tag p ON p.id=t.parent_id WHERE t.user_id=? AND t.deleted=FALSE " +
                "ORDER BY t.sort_order,t.id", (result, rowNum) -> support.tag(result), userId));
        support.dictionaryCache.put(key, rows);
        return rows;
    }

    TaskTag createTag(TaskTagCommand command) {
        return createTag(command, UUID.randomUUID().toString(), UUID.randomUUID().toString());
    }

    TaskTag createTagForSync(TaskTagCommand command, String publicId, String opId) {
        return createTag(command, support.validUuid(publicId, "entityId"), support.requiredText(opId, "opId", 120));
    }

    private TaskTag createTag(TaskTagCommand command, String publicId, String opId) {
        long userId = support.currentUser.id();
        String name = support.requiredText(command == null ? null : command.name(), "name", 30);
        ensureUniqueTagName(userId, name, null);
        Long parentId = resolveTagParent(userId, command.parentId(), null);
        support.jdbcTemplate.update("INSERT INTO task_tag(public_id,user_id,parent_id,name,normalized_name,color,sort_order,icon) VALUES(?,?,?,?,?,?,?,?)",
                publicId, userId, parentId, name, name.toLowerCase(Locale.ROOT), support.optionalText(command.color(), 24),
                command.sortOrder() == null ? support.nextOrder("task_tag", userId) : command.sortOrder(), support.optionalText(command.icon(), 40));
        TaskTag created = support.tagForUser(userId, publicId);
        support.changeLog.append(userId, opId, "task-tag", publicId, "UPSERT", TaskServiceSupport.syncEntity(created, false));
        support.invalidateDictionaries(userId);
        return created;
    }

    TaskTag updateTag(String publicId, TaskTagCommand command, String ifMatch) {
        return updateTag(publicId, command, ifMatch, UUID.randomUUID().toString());
    }

    TaskTag updateTagForSync(String publicId, TaskTagCommand command, long revision, String opId) {
        return updateTag(publicId, command, String.valueOf(revision), opId);
    }

    private TaskTag updateTag(String publicId, TaskTagCommand command, String ifMatch, String opId) {
        long userId = support.currentUser.id();
        TaskTag before = support.tagForUser(userId, publicId);
        long expected = support.requiredRevision(ifMatch);
        if (before.revision() != expected) throw new ConflictException("标签版本已变化", before.revision());
        String name = command.name() == null ? before.name() : support.requiredText(command.name(), "name", 30);
        ensureUniqueTagName(userId, name, publicId);
        Long parentId = command.parentId() == null ? resolveTagParent(userId, before.parentId(), publicId)
                : resolveTagParent(userId, command.parentId(), publicId);
        int updated = support.jdbcTemplate.update("UPDATE task_tag SET parent_id=?,name=?,normalized_name=?,color=?,sort_order=?,icon=?,revision=revision+1 " +
                        "WHERE public_id=? AND user_id=? AND deleted=FALSE AND revision=?", parentId, name,
                name.toLowerCase(Locale.ROOT), command.color() == null ? before.color() : support.optionalText(command.color(), 24),
                command.sortOrder() == null ? before.sortOrder() : command.sortOrder(),
                command.icon() == null ? before.icon() : support.optionalText(command.icon(), 40), publicId, userId, expected);
        if (updated == 0) throw new ConflictException("标签版本已变化", support.tagForUser(userId, publicId).revision());
        TaskTag changed = support.tagForUser(userId, publicId);
        support.changeLog.append(userId, opId, "task-tag", publicId, "UPSERT", TaskServiceSupport.syncEntity(changed, false));
        support.invalidateDictionaries(userId);
        return changed;
    }

    DeletedResource deleteTag(String publicId, String ifMatch) {
        return deleteTag(publicId, ifMatch, UUID.randomUUID().toString());
    }

    TaskTagMergeResult mergeTag(String sourcePublicId, String targetPublicId,
                                String sourceIfMatch, long targetRevision) {
        long userId = support.currentUser.id();
        if (sourcePublicId != null && sourcePublicId.equals(targetPublicId))
            throw new IllegalArgumentException("不能将标签合并到自身");
        List<Long> lockedTagIds = support.jdbcTemplate.query("SELECT id FROM task_tag WHERE public_id IN (?,?) AND user_id=? " +
                        "AND deleted=FALSE ORDER BY id FOR UPDATE", (result, rowNum) -> result.getLong(1),
                support.validUuid(sourcePublicId, "sourceTagId"), support.validUuid(targetPublicId, "targetTagId"), userId);
        if (lockedTagIds.size() != 2) throw new NotFoundException("源标签或目标标签不存在");
        TaskTag source = support.tagForUser(userId, sourcePublicId);
        TaskTag target = support.tagForUser(userId, targetPublicId);
        long expectedSourceRevision = support.requiredRevision(sourceIfMatch);
        if (source.revision() != expectedSourceRevision) throw new ConflictException("源标签版本已变化", source.revision());
        if (target.revision() != targetRevision) throw new ConflictException("目标标签版本已变化", target.revision());

        long sourceId = support.jdbcTemplate.queryForObject("SELECT id FROM task_tag WHERE public_id=? AND user_id=?", Long.class,
                source.publicId(), userId);
        long targetId = support.jdbcTemplate.queryForObject("SELECT id FROM task_tag WHERE public_id=? AND user_id=?", Long.class,
                target.publicId(), userId);
        List<String> childIds = support.jdbcTemplate.query("SELECT public_id FROM task_tag WHERE parent_id=? AND deleted=FALSE ORDER BY id",
                (result, rowNum) -> result.getString(1), sourceId);
        if (!childIds.isEmpty() && target.parentId() != null)
            throw new IllegalArgumentException("含有子标签的标签只能合并到一级标签");

        List<String> affectedTasks = support.jdbcTemplate.query("SELECT DISTINCT t.public_id FROM task t " +
                        "JOIN task_tag_link link ON link.task_id=t.id WHERE link.tag_id=? AND t.user_id=? ORDER BY t.public_id",
                (result, rowNum) -> result.getString(1), sourceId, userId);
        for (String taskPublicId : affectedTasks) {
            support.jdbcTemplate.update("INSERT IGNORE INTO task_tag_link(task_id,tag_id) " +
                            "SELECT task.id,? FROM task WHERE task.public_id=? AND task.user_id=?", targetId, taskPublicId, userId);
            support.jdbcTemplate.update("DELETE link FROM task_tag_link link JOIN task ON task.id=link.task_id " +
                            "WHERE task.public_id=? AND task.user_id=? AND link.tag_id=?", taskPublicId, userId, sourceId);
            support.jdbcTemplate.update("UPDATE task SET revision=revision+1 WHERE public_id=? AND user_id=?", taskPublicId, userId);
            boolean deleted = support.jdbcTemplate.queryForObject("SELECT deleted FROM task WHERE public_id=? AND user_id=?",
                    Boolean.class, taskPublicId, userId);
            support.changeLog.append(userId, UUID.randomUUID().toString(), taskPublicId, deleted ? "DELETE" : "UPSERT",
                    TaskServiceSupport.syncEntity(support.taskForUserIncludingDeleted(userId, taskPublicId), deleted));
        }
        for (String childId : childIds) {
            int changed = support.jdbcTemplate.update("UPDATE task_tag SET parent_id=?,revision=revision+1 " +
                    "WHERE public_id=? AND user_id=? AND deleted=FALSE", targetId, childId, userId);
            if (changed != 1) throw new ConflictException("子标签已被其他操作修改", 0);
            support.changeLog.append(userId, UUID.randomUUID().toString(), "task-tag", childId,
                    "UPSERT", TaskServiceSupport.syncEntity(support.tagForUser(userId, childId), false));
        }
        int deleted = support.jdbcTemplate.update("UPDATE task_tag SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,revision=revision+1 " +
                "WHERE public_id=? AND user_id=? AND deleted=FALSE AND revision=?",
                source.publicId(), userId, expectedSourceRevision);
        if (deleted != 1) throw new ConflictException("源标签版本已变化", support.tagForUser(userId, source.publicId()).revision());
        support.changeLog.append(userId, UUID.randomUUID().toString(), "task-tag", source.publicId(),
                "DELETE", TaskServiceSupport.syncEntity(source, true));
        support.invalidateDictionaries(userId);
        return new TaskTagMergeResult(source.publicId(), target.publicId(), affectedTasks.size(),
                childIds.size(), expectedSourceRevision + 1, target.revision());
    }

    DeletedResource deleteTagForSync(String publicId, long revision, String opId) {
        return deleteTag(publicId, String.valueOf(revision), opId);
    }

    private DeletedResource deleteTag(String publicId, String ifMatch, String opId) {
        long userId = support.currentUser.id();
        TaskTag tag = support.tagForUser(userId, publicId);
        long expected = support.requiredRevision(ifMatch);
        if (tag.revision() != expected) throw new ConflictException("标签版本已变化", tag.revision());
        Long tagId = support.jdbcTemplate.queryForObject("SELECT id FROM task_tag WHERE public_id=? AND user_id=?", Long.class, publicId, userId);
        List<String> affectedTasks = support.jdbcTemplate.query("SELECT t.public_id FROM task t JOIN task_tag_link link ON link.task_id=t.id " +
                "JOIN task_list l ON l.id=t.list_id WHERE link.tag_id=? AND t.user_id=? AND l.deleted=FALSE",
                (result, rowNum) -> result.getString(1), tagId, userId);
        support.jdbcTemplate.update("DELETE FROM task_tag_link WHERE tag_id=?", tagId);
        for (String taskId : affectedTasks) {
            support.jdbcTemplate.update("UPDATE task SET revision=revision+1 WHERE public_id=? AND user_id=?", taskId, userId);
            boolean isDeleted = support.jdbcTemplate.queryForObject("SELECT deleted FROM task WHERE public_id=? AND user_id=?", Boolean.class, taskId, userId);
            support.changeLog.append(userId, UUID.randomUUID().toString(), taskId, isDeleted ? "DELETE" : "UPSERT",
                    TaskServiceSupport.syncEntity(support.taskForUser(userId, taskId, isDeleted), isDeleted));
        }
        List<String> children = support.jdbcTemplate.query("SELECT public_id FROM task_tag WHERE parent_id=? AND deleted=FALSE",
                (result, rowNum) -> result.getString(1), tagId);
        support.jdbcTemplate.update("UPDATE task_tag SET parent_id=NULL,revision=revision+1 WHERE parent_id=?", tagId);
        for (String child : children) support.changeLog.append(userId, UUID.randomUUID().toString(), "task-tag", child,
                "UPSERT", TaskServiceSupport.syncEntity(support.tagForUser(userId, child), false));
        int updated = support.jdbcTemplate.update("UPDATE task_tag SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,revision=revision+1 WHERE id=? AND revision=?", tagId, expected);
        if (updated == 0) throw new ConflictException("标签版本已变化", support.tagForUser(userId, publicId).revision());
        DeletedResource deleted = new DeletedResource(publicId, expected + 1, true);
        support.changeLog.append(userId, opId, "task-tag", publicId, "DELETE", TaskServiceSupport.syncEntity(tag, true));
        support.invalidateDictionaries(userId);
        return deleted;
    }

    private void ensureUniqueTagName(long userId, String name, String publicId) {
        long count = support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task_tag WHERE user_id=? AND normalized_name=? " +
                "AND deleted=FALSE AND (? IS NULL OR public_id<>?)", Long.class, userId, name.toLowerCase(Locale.ROOT), publicId, publicId);
        if (count > 0) throw new ConflictException("标签名称已存在", 0);
    }

    private Long resolveTagParent(long userId, String publicId, String currentPublicId) {
        if (publicId == null || publicId.isBlank()) return null;
        String parent = support.validUuid(publicId, "parentId");
        if (parent.equals(currentPublicId)) throw new IllegalArgumentException("标签不能作为自己的父标签");
        List<long[]> rows = support.jdbcTemplate.query("SELECT id,parent_id FROM task_tag WHERE public_id=? AND user_id=? AND deleted=FALSE",
                (result, rowNum) -> new long[]{result.getLong("id"), result.getLong("parent_id")}, parent, userId);
        if (rows.isEmpty()) throw new NotFoundException("父标签不存在");
        if (rows.get(0)[1] != 0) throw new IllegalArgumentException("标签最多支持两层");
        if (currentPublicId != null && support.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task_tag child " +
                "JOIN task_tag current ON child.parent_id=current.id WHERE current.public_id=? AND child.deleted=FALSE",
                Long.class, currentPublicId) > 0) throw new IllegalArgumentException("有子标签的标签不能移入其他标签");
        return rows.get(0)[0];
    }
}
