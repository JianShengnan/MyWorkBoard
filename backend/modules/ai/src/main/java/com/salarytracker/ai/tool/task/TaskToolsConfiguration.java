package com.salarytracker.ai.tool.task;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.salarytracker.ai.action.ActionStatus;
import com.salarytracker.ai.action.PendingAction;
import com.salarytracker.ai.action.PendingActionService;
import com.salarytracker.ai.tool.DomainTool;
import com.salarytracker.ai.tool.ToolDefinition;
import com.salarytracker.ai.tool.ToolInputs;
import com.salarytracker.ai.tool.ToolResult;
import com.salarytracker.ai.tool.ToolRisk;
import com.salarytracker.ai.tool.ToolSchemas;
import com.salarytracker.identity.CurrentUserResolver;
import com.salarytracker.task.TaskCommentService;
import com.salarytracker.task.TaskEfficiencyModels;
import com.salarytracker.task.TaskEfficiencyService;
import com.salarytracker.task.TaskEnhancementService;
import com.salarytracker.task.TaskModels;
import com.salarytracker.task.TaskService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import static com.salarytracker.ai.tool.task.TaskToolSupport.*;

@Configuration
public class TaskToolsConfiguration {
    @Bean public DomainTool taskCreatePrepareTool(TaskService tasks, PendingActionService actions,
                                            CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = taskSchema(mapper); ToolSchemas.required(schema, "title");
        ToolDefinition definition = definition("task.create.prepare", "校验单条任务并生成确认预览，不写入任务数据。", ToolRisk.R2, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            String title = ToolInputs.requiredText(input, "title");
            ObjectNode normalized = mapper.createObjectNode().put("title", title);
            copy(input, normalized, "listId", "description", "priority", "startAt", "dueAt", "timezone", "rrule", "recurrenceAnchor");
            copyRaw(input, normalized, "tagIds", "checklist", "parentId", "durationMinutes", "reminder");
            normalized.put("allDay", input.path("allDay").asBoolean(false));
            String zone = text(normalized, "timezone");
            if (zone == null) {
                var settings = tasks.settings();
                zone = settings == null || settings.timezone() == null ? "Asia/Shanghai" : settings.timezone();
            }
            normalizeTimes(normalized, zone, "startAt", "dueAt");
            validateReminder(normalized.path("reminder"), text(normalized, "dueAt"));
            return normalized;
        }, normalized -> {
            String title = normalized.path("title").asText("");
            String zone = text(normalized, "timezone");
            String listName = listName(tasks, text(normalized, "listId"));
            String due = readableTime(text(normalized, "dueAt"), zone);
            ObjectNode p = preview(mapper);
            row(p, "title", title);
            row(p, "listName", listName == null ? "收件箱" : listName);
            row(p, "startAt", readableTime(text(normalized, "startAt"), zone));
            row(p, "dueAt", due);
            if (normalized.path("allDay").asBoolean(false)) row(p, "allDay", "是");
            row(p, "priority", priorityLabel(text(normalized, "priority")));
            row(p, "description", text(normalized, "description"));
            row(p, "parentTitle", parentTitle(tasks, text(normalized, "parentId")));
            row(p, "durationMinutes", minutesLabel(normalized.path("durationMinutes")));
            row(p, "tagCount", countLabel(normalized.path("tagIds"), "个标签"));
            row(p, "checklistCount", countLabel(normalized.path("checklist"), "个检查项"));
            row(p, "reminder", reminderLabel(normalized.path("reminder")));
            String detail = java.util.stream.Stream.of(listName == null ? "收件箱" : listName, due)
                    .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining(" · "));
            return new Presentation("新建任务：" + title + (detail.isBlank() ? "" : "（" + detail + "）"),
                    mapper.createObjectNode().set("preview", p));
        });
    }

    @Bean public DomainTool taskCreateCommitTool(TaskService tasks, PendingActionService actions,
                                           CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.create.commit", "task.create.prepare", ToolRisk.R2, actions, currentUser, mapper,
                (snapshot, actionId) -> {
                    TaskModels.TaskItem created = tasks.create(command(snapshot), "agent-task-create-" + actionId);
                    applyReminder(tasks, created, snapshot.path("reminder"));
                    return created;
                });
    }

    /**
     * 提醒参数必须在 prepare 阶段校验完：commit 时事务已被标记回滚，
     * 抛出来的错误会被 UnexpectedRollbackException 盖掉，用户只看到 500。
     */
    private static void validateReminder(JsonNode reminder, String dueAt) {
        if (reminder == null || !reminder.isObject()) return;
        String kind = text(reminder, "kind");
        if (!"RELATIVE".equals(kind) && !"ABSOLUTE".equals(kind)) {
            throw new IllegalArgumentException("提醒 kind 只能是 RELATIVE 或 ABSOLUTE");
        }
        if ("RELATIVE".equals(kind)) {
            if (dueAt == null || dueAt.isBlank()) {
                throw new IllegalArgumentException("相对提醒要求任务有到期时间；没有到期时间时改用 ABSOLUTE，或先设置到期时间");
            }
            Integer offset = reminder.path("offsetMinutes").isInt() ? reminder.path("offsetMinutes").asInt() : null;
            if (offset == null || offset < 0 || offset > 10080) {
                throw new IllegalArgumentException("相对提醒需要 0-10080 分钟的提前量");
            }
        } else {
            String at = text(reminder, "remindAt");
            if (at == null || at.isBlank()) throw new IllegalArgumentException("绝对提醒需要 remindAt 时间");
            try { Instant.parse(at); } catch (RuntimeException ignored) {
                try { java.time.OffsetDateTime.parse(at); } catch (RuntimeException again) {
                    throw new IllegalArgumentException("remindAt 需要 ISO-8601 时间，例如 2026-11-12T07:00:00Z");
                }
            }
        }
    }

    /** 提醒没有单独的公开接口，复用批量操作的 REMINDER 动作新增一条站内提醒。 */
    private static void applyReminder(TaskService tasks, TaskModels.TaskItem task, JsonNode reminder) {
        if (reminder == null || !reminder.isObject()) return;
        String kind = text(reminder, "kind");
        if (kind == null) throw new IllegalArgumentException("提醒需要指定 kind：RELATIVE 或 ABSOLUTE");
        Integer offset = reminder.path("offsetMinutes").isInt() ? reminder.path("offsetMinutes").asInt() : null;
        tasks.batch(new TaskModels.BatchCommand(
                List.of(new TaskModels.BatchTarget(task.publicId(), task.revision())), "REMINDER", null, null,
                null, null, new TaskModels.ReminderCommand(kind, offset, utc(text(reminder, "remindAt"), null), "IN_APP",
                reminder.path("dailyUntilDone").asBoolean(false))));
    }

    @Bean public DomainTool taskCompletePrepareTool(TaskService tasks, PendingActionService actions,
                                              CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = idSchema(mapper); ToolDefinition definition = definition("task.complete.prepare",
                "校验单条任务完成操作并生成确认预览，不修改任务。", ToolRisk.R2, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var task = tasks.get(ToolInputs.requiredText(input,"taskId"));
            return taskSnapshot(mapper, task);
        }, normalized -> {
            String title = normalized.path("title").asText("");
            String listName = listName(tasks, text(normalized, "listId"));
            ObjectNode p = preview(mapper);
            row(p, "title", title);
            row(p, "listName", listName);
            row(p, "dueAt", readableTime(text(normalized, "dueAt"), text(normalized, "timezone")));
            return new Presentation("完成任务：" + title + (listName == null ? "" : "（" + listName + "）"),
                    mapper.createObjectNode().set("preview", p));
        });
    }

    @Bean public DomainTool taskCompleteCommitTool(TaskService tasks, PendingActionService actions,
                                             CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.complete.commit", "task.complete.prepare", ToolRisk.R2, actions, currentUser, mapper,
                (snapshot, actionId) -> tasks.complete(ToolInputs.requiredText(snapshot,"taskId"),
                        snapshot.path("revision").asText()));
    }

    @Bean public DomainTool taskReschedulePrepareTool(TaskService tasks, PendingActionService actions,
                                                CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = idSchema(mapper);
        ToolSchemas.stringProperty(schema,"startAt","新的开始时间 ISO-8601", "date-time");
        ToolSchemas.stringProperty(schema,"dueAt","新的到期时间 ISO-8601", "date-time");
        ToolSchemas.booleanProperty(schema,"allDay","是否全天");
        ToolDefinition definition = definition("task.reschedule.prepare", "校验单条任务改期并生成确认预览，不修改任务。", ToolRisk.R2, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var task = tasks.get(ToolInputs.requiredText(input,"taskId"));
            ObjectNode normalized = mapper.createObjectNode().put("taskId",task.publicId()).put("revision",task.revision())
                    .put("title",task.title()); copy(input, normalized, "startAt", "dueAt");
            normalized.put("allDay", input.has("allDay") ? input.path("allDay").asBoolean() : task.allDay());
            normalized.put("timezone", task.timezone());
            normalizeTimes(normalized, task.timezone(), "startAt", "dueAt");
            if (task.dueAt() != null) normalized.put("beforeDueAt", task.dueAt());
            if (task.startAt() != null) normalized.put("beforeStartAt", task.startAt());
            normalized.put("beforeAllDay", task.allDay());
            return normalized;
        }, normalized -> {
            String title = normalized.path("title").asText("");
            String zone = text(normalized, "timezone");
            String beforeDue = readableTime(text(normalized, "beforeDueAt"), zone);
            String afterDue = readableTime(text(normalized, "dueAt"), zone);
            String beforeStart = readableTime(text(normalized, "beforeStartAt"), zone);
            String afterStart = readableTime(text(normalized, "startAt"), zone);
            ObjectNode p = preview(mapper);
            row(p, "title", title);
            row(p, "listName", listName(tasks, text(normalized, "listId")));
            row(p, "startAt", afterStart);
            row(p, "dueAt", afterDue);
            if (normalized.path("allDay").asBoolean(false)) row(p, "allDay", "是");
            ObjectNode content = mapper.createObjectNode().set("preview", p);
            var diff = mapper.createArrayNode();
            if (!java.util.Objects.equals(beforeDue, afterDue)) {
                diff.add(mapper.createObjectNode().put("label", "到期时间")
                        .put("before", beforeDue == null ? "未设置" : beforeDue).put("after", afterDue == null ? "未设置" : afterDue));
            }
            if (!java.util.Objects.equals(beforeStart, afterStart)) {
                diff.add(mapper.createObjectNode().put("label", "开始时间")
                        .put("before", beforeStart == null ? "未设置" : beforeStart).put("after", afterStart == null ? "未设置" : afterStart));
            }
            if (diff.size() > 0) content.set("diff", diff);
            return new Presentation("任务改期：" + title, content);
        });
    }

    @Bean public DomainTool taskRescheduleCommitTool(TaskService tasks, PendingActionService actions,
                                               CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.reschedule.commit", "task.reschedule.prepare", ToolRisk.R2, actions, currentUser, mapper,
                (snapshot, actionId) -> tasks.reschedule(ToolInputs.requiredText(snapshot,"taskId"),
                        new TaskModels.RescheduleCommand(text(snapshot,"startAt"), text(snapshot,"dueAt"),
                                snapshot.path("allDay").asBoolean(), null), snapshot.path("revision").asText()));
    }

    @Bean public DomainTool taskUpdatePrepareTool(TaskService tasks, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema=idSchema(mapper);ToolSchemas.stringProperty(schema,"title","新标题",null);
        ToolSchemas.stringProperty(schema,"description","新描述",null);ToolSchemas.enumProperty(schema,"priority","新优先级","NONE","LOW","MEDIUM","HIGH");
        ToolSchemas.integerProperty(schema,"durationMinutes","新的预计时长（分钟）",30,0,1440);
        ToolSchemas.stringProperty(schema,"parentId","新的父任务公开 ID；传空串表示改为顶层任务",null);
        ToolSchemas.arrayProperty(schema,"tagIds","新的标签 ID 列表；提供时整体替换原标签",mapper.createObjectNode().put("type","string"),0,20);
        ToolSchemas.arrayProperty(schema,"checklist","新的检查项列表；提供时会整体替换原检查项，未提供的检查项会丢失",checklistSchema(mapper),0,50);
        ToolSchemas.objectProperty(schema,"reminder","新增一条站内提醒；只做新增，不覆盖已有提醒",reminderSchema(mapper));
        ToolDefinition definition=definition("task.update.prepare","校验单条任务字段修改并生成确认预览，不修改任务。",ToolRisk.R3,schema);
        return prepare(definition,actions,currentUser,mapper,input->{var task=tasks.get(ToolInputs.requiredText(input,"taskId"));
            String title=text(input,"title") == null ? task.title() : text(input,"title");String description=text(input,"description") == null ? task.description() : text(input,"description");
            String priority=text(input,"priority") == null ? task.priority() : text(input,"priority");
            // 三元两边一边 int 一边 Integer 会统一成 int，task.durationMinutes() 为 null 时直接拆箱 NPE
            Integer duration=input.path("durationMinutes").isInt() ? Integer.valueOf(input.path("durationMinutes").asInt()) : task.durationMinutes();
            String parentId=input.hasNonNull("parentId") ? text(input,"parentId") : task.parentId();
            List<String> tagIds=input.path("tagIds").isArray() ? stringList(input,"tagIds") : task.tagIds();
            List<TaskModels.ChecklistCommand> items=input.path("checklist").isArray() ? checklist(input)
                    : task.checklist().stream().map(item->new TaskModels.ChecklistCommand(item.publicId(),item.title(),item.completed(),item.sortOrder())).toList();
            TaskModels.TaskCommand command=new TaskModels.TaskCommand(task.listId(),title,description,priority,task.startAt(),task.dueAt(),task.allDay(),task.timezone(),duration,parentId,tagIds,items,
                    task.rrule(),task.recurrenceAnchor());
            ObjectNode normalized=mapper.createObjectNode().put("taskId",task.publicId()).put("revision",task.revision()).put("title",task.title());
            normalized.put("beforeTitle",task.title()); normalized.put("beforeDescription",task.description()); normalized.put("beforePriority",task.priority());
            normalized.put("beforeDurationMinutes",task.durationMinutes());
            normalized.put("beforeChecklistCount",task.checklist().size());
            normalized.put("beforeTagCount",task.tagIds().size());
            copyRaw(input, normalized, "reminder");
            validateReminder(normalized.path("reminder"), command.dueAt());
            return normalized.set("command",mapper.valueToTree(command));}, normalized -> {
            var command = normalized.path("command");
            String title = command.path("title").asText("");
            String description = command.path("description").isNull() ? null : command.path("description").asText(null);
            String priority = command.path("priority").isNull() ? null : command.path("priority").asText(null);
            String beforeTitle = text(normalized, "beforeTitle");
            String beforeDescription = text(normalized, "beforeDescription");
            String beforePriority = text(normalized, "beforePriority");
            ObjectNode p = preview(mapper);
            row(p, "title", title);
            row(p, "listName", listName(tasks, command.path("listId").asText(null)));
            row(p, "dueAt", readableTime(command.path("dueAt").isNull() ? null : command.path("dueAt").asText(null),
                    command.path("timezone").isNull() ? null : command.path("timezone").asText(null)));
            row(p, "priority", priorityLabel(priority));
            row(p, "description", description);
            row(p, "durationMinutes", minutesLabel(command.path("durationMinutes")));
            row(p, "tagCount", countLabel(command.path("tagIds"), "个标签"));
            row(p, "checklistCount", countLabel(command.path("checklist"), "个检查项"));
            row(p, "reminder", reminderLabel(normalized.path("reminder")));
            ObjectNode content = mapper.createObjectNode().set("preview", p);
            var diff = mapper.createArrayNode();
            if (!java.util.Objects.equals(beforeTitle, title)) diff.add(diffRow(mapper, "标题", beforeTitle, title));
            // 空描述有时是 null 有时是空串，直接比较会产出「未填写 → 未填写」这种噪音 diff
            if (!java.util.Objects.equals(blank(beforeDescription), blank(description))) {
                diff.add(diffRow(mapper, "描述", beforeDescription, description));
            }
            if (!java.util.Objects.equals(priorityLabel(beforePriority), priorityLabel(priority))) {
                diff.add(diffRow(mapper, "优先级", priorityLabel(beforePriority), priorityLabel(priority)));
            }
            int beforeChecklist = normalized.path("beforeChecklistCount").asInt(0);
            int afterChecklist = command.path("checklist").size();
            if (beforeChecklist != afterChecklist) {
                diff.add(diffRow(mapper, "检查项", beforeChecklist + " 项", afterChecklist + " 项"));
            }
            int beforeTags = normalized.path("beforeTagCount").asInt(0);
            int afterTags = command.path("tagIds").size();
            if (beforeTags != afterTags) diff.add(diffRow(mapper, "标签", beforeTags + " 个", afterTags + " 个"));
            String beforeDuration = minutesLabel(normalized.path("beforeDurationMinutes"));
            String afterDuration = minutesLabel(command.path("durationMinutes"));
            if (!java.util.Objects.equals(beforeDuration, afterDuration)) {
                diff.add(diffRow(mapper, "预计时长", beforeDuration, afterDuration));
            }
            if (diff.size() > 0) content.set("diff", diff);
            return new Presentation("修改任务：" + title, content);
        });
    }

    @Bean public DomainTool taskUpdateCommitTool(TaskService tasks, PendingActionService actions,
                                                 CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.update.commit","task.update.prepare",ToolRisk.R3,actions,currentUser,mapper,(snapshot,actionId)->{
            TaskModels.TaskItem updated = tasks.update(ToolInputs.requiredText(snapshot,"taskId"),
                    mapper.convertValue(snapshot.path("command"),TaskModels.TaskCommand.class),snapshot.path("revision").asText());
            applyReminder(tasks, updated, snapshot.path("reminder"));
            return updated;
        });
    }

    @Bean public DomainTool taskDeletePrepareTool(TaskService tasks, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema=idSchema(mapper);ToolDefinition definition=definition("task.delete.prepare","校验单条任务删除并生成确认预览，不修改任务。",ToolRisk.R3,schema);
        return prepare(definition,actions,currentUser,mapper,input->{
            var task=tasks.get(ToolInputs.requiredText(input,"taskId"));
            ObjectNode normalized=taskSnapshot(mapper,task);
            normalized.put("subtaskCount", task.totalSubtasks());
            return normalized;}, normalized -> {
            String title = normalized.path("title").asText("");
            String listName = listName(tasks, text(normalized, "listId"));
            ObjectNode p = preview(mapper);
            row(p, "title", title);
            row(p, "listName", listName);
            row(p, "dueAt", readableTime(text(normalized, "dueAt"), text(normalized, "timezone")));
            int subtasks = normalized.path("subtaskCount").asInt(0);
            if (subtasks > 0) row(p, "subtasks", subtasks + " 个子任务");
            return new Presentation("删除任务：" + title + (listName == null ? "" : "（" + listName + "）"),
                    mapper.createObjectNode().set("preview", p));
        });
    }

    @Bean public DomainTool taskDeleteCommitTool(TaskService tasks, PendingActionService actions,
                                                 CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.delete.commit","task.delete.prepare",ToolRisk.R3,actions,currentUser,mapper,(snapshot,actionId)->
                tasks.delete(ToolInputs.requiredText(snapshot,"taskId"),snapshot.path("revision").asText()));
    }

    @Bean public DomainTool taskReopenPrepareTool(TaskService tasks, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema=idSchema(mapper);
        ToolDefinition definition=definition("task.reopen.prepare",
                "把已完成或已放弃的任务改回未完成并生成确认预览，不修改任务。",ToolRisk.R2,schema);
        return prepare(definition,actions,currentUser,mapper,input->{
            var task=tasks.get(ToolInputs.requiredText(input,"taskId"));
            if("OPEN".equals(task.status())) throw new IllegalArgumentException("任务当前是未完成状态，不需要重开");
            ObjectNode normalized=taskSnapshot(mapper,task).put("status",task.status());
            if(task.completedAt()!=null) normalized.put("completedAt",task.completedAt());
            return normalized;
        }, normalized -> {
            String title=normalized.path("title").asText("");
            String listName=listName(tasks,text(normalized,"listId"));
            String zone=text(normalized,"timezone");
            String status=text(normalized,"status");
            ObjectNode p=preview(mapper);
            row(p,"title",title);
            row(p,"listName",listName);
            row(p,"status",statusLabel(status));
            row(p,"completedAt",readableTime(text(normalized,"completedAt"),zone));
            ObjectNode content=mapper.createObjectNode().set("preview",p);
            content.set("diff",mapper.createArrayNode().add(diffRow(mapper,"状态",statusLabel(status),"未完成")));
            return new Presentation("重开任务："+title+(listName==null?"":"（"+listName+"）"),content);
        });
    }

    @Bean public DomainTool taskReopenCommitTool(TaskService tasks, PendingActionService actions,
                                                 CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.reopen.commit","task.reopen.prepare",ToolRisk.R2,actions,currentUser,mapper,(snapshot,actionId)->
                tasks.reopen(ToolInputs.requiredText(snapshot,"taskId"),snapshot.path("revision").asText()));
    }

    @Bean public DomainTool taskAbandonPrepareTool(TaskService tasks, PendingActionService actions,
                                                   CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema=idSchema(mapper);
        ToolSchemas.stringProperty(schema,"reason","放弃原因（可选，仅用于预览展示）",null);
        ToolDefinition definition=definition("task.abandon.prepare",
                "把任务标记为已放弃（不做但不算逾期）并生成确认预览，不修改任务。放弃后可再用 task.reopen 恢复。",ToolRisk.R2,schema);
        return prepare(definition,actions,currentUser,mapper,input->{
            var task=tasks.get(ToolInputs.requiredText(input,"taskId"));
            if("ABANDONED".equals(task.status())) throw new IllegalArgumentException("任务已经是已放弃状态");
            ObjectNode normalized=taskSnapshot(mapper,task).put("status",task.status());
            copy(input,normalized,"reason");
            return normalized;
        }, normalized -> {
            String title=normalized.path("title").asText("");
            String listName=listName(tasks,text(normalized,"listId"));
            ObjectNode p=preview(mapper);
            row(p,"title",title);
            row(p,"listName",listName);
            row(p,"dueAt",readableTime(text(normalized,"dueAt"),text(normalized,"timezone")));
            row(p,"reason",text(normalized,"reason"));
            return new Presentation("放弃任务："+title+(listName==null?"":"（"+listName+"）"),
                    mapper.createObjectNode().set("preview",p));
        });
    }

    @Bean public DomainTool taskAbandonCommitTool(TaskService tasks, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.abandon.commit","task.abandon.prepare",ToolRisk.R2,actions,currentUser,mapper,(snapshot,actionId)->
                tasks.abandon(ToolInputs.requiredText(snapshot,"taskId"),snapshot.path("revision").asText()));
    }

    @Bean public DomainTool taskBatchCompletePrepareTool(TaskService tasks, PendingActionService actions,
                                                         CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema=ToolSchemas.object(mapper);
        ToolSchemas.arrayProperty(schema,"taskIds","要标记完成的任务公开 ID 列表，最多 100 个",mapper.createObjectNode().put("type","string"),1,100);
        ToolSchemas.required(schema,"taskIds");
        ToolDefinition definition=definition("task.batch.complete.prepare",
                "批量把多个任务标记完成并生成确认预览，不修改任务。已完成的会被跳过，不会重复完成。",ToolRisk.R2,schema);
        return prepare(definition,actions,currentUser,mapper,input->{
            var ids=new java.util.LinkedHashSet<String>(stringList(input,"taskIds"));
            if(ids.isEmpty()) throw new IllegalArgumentException("taskIds 不能为空");
            if(ids.size()>100) throw new IllegalArgumentException("一次最多完成 100 个任务");
            var items=mapper.createArrayNode();
            var titles=new java.util.ArrayList<String>();
            for(String id:ids){
                var task=tasks.get(id);
                // 已完成的任务再走一次 changeStatus 会让重复任务多生成一个下一实例，必须跳过
                if("COMPLETED".equals(task.status())) continue;
                items.add(mapper.createObjectNode().put("taskId",task.publicId()).put("revision",task.revision())
                        .put("title",task.title()).put("listId",task.listId()==null?"":task.listId()));
                titles.add(task.title());
            }
            if(items.isEmpty()) throw new IllegalArgumentException("这些任务都已完成，无需重复完成");
            ObjectNode normalized=mapper.createObjectNode().put("count",items.size());
            normalized.set("items",items);
            normalized.set("titles",mapper.valueToTree(titles));
            return normalized;
        }, normalized -> {
            var items=normalized.path("items");
            var titles=new java.util.ArrayList<String>();
            for(JsonNode item:items) titles.add(item.path("title").asText(""));
            String shown=String.join("、",titles.subList(0,Math.min(5,titles.size())))
                    +(titles.size()>5?" 等 "+titles.size()+" 个":"");
            ObjectNode p=preview(mapper);
            row(p,"count",items.size()+" 个任务");
            row(p,"tasks",shown);
            return new Presentation("批量完成 "+items.size()+" 个任务",
                    mapper.createObjectNode().set("preview",p));
        });
    }

    @Bean public DomainTool taskBatchCompleteCommitTool(TaskService tasks, PendingActionService actions,
                                                        CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.batch.complete.commit","task.batch.complete.prepare",ToolRisk.R2,actions,currentUser,mapper,
                (snapshot,actionId)->{
                    var targets=new java.util.ArrayList<TaskModels.BatchTarget>();
                    for(JsonNode item:snapshot.path("items")){
                        targets.add(new TaskModels.BatchTarget(item.path("taskId").asText(),item.path("revision").asLong()));
                    }
                    return tasks.batch(new TaskModels.BatchCommand(targets,"COMPLETE",null,null,null,null,null));
                });
    }

    private static String statusLabel(String status) {
        return switch (status == null ? "" : status) {
            case "COMPLETED" -> "已完成"; case "ABANDONED" -> "已放弃"; case "OPEN" -> "未完成"; default -> null;
        };
    }


    // ================= P3 管理类：回收站 / 批量改动 / 评论 / 习惯 / 倒数日 / 专注记录 / 任务设置 =================

    @Bean public DomainTool taskRestorePrepareTool(TaskService tasks, PendingActionService actions,
                                                   CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = idSchema(mapper);
        ToolDefinition definition = definition("task.restore.prepare",
                "把回收站里的任务恢复到原清单（子任务一并恢复）并生成确认预览，不修改数据。"
                        + "只对已删除的任务有效；未删除的任务会直接报错，不要用这个工具做别的事。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var task = tasks.getDeleted(ToolInputs.requiredText(input, "taskId"));
            return taskSnapshot(mapper, task).put("status", task.status())
                    .put("deletedAt", task.deletedAt() == null ? "" : task.deletedAt());
        }, normalized -> {
            String title = normalized.path("title").asText("");
            Card card = card(mapper)
                    .text("title", "标题", title)
                    .text("listName", "恢复到清单", listName(tasks, text(normalized, "listId")))
                    .time("dueAt", "到期时间", text(normalized, "dueAt"))
                    .text("deletedAt", "删除时间", readableTime(text(normalized, "deletedAt"), null))
                    .text("hint", "说明", "子任务会一起恢复");
            return new Presentation("恢复任务：" + title, card.content());
        });
    }

    @Bean public DomainTool taskRestoreCommitTool(TaskService tasks, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.restore.commit", "task.restore.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> tasks.restore(ToolInputs.requiredText(snapshot, "taskId"),
                        String.valueOf(snapshot.path("revision").asLong())));
    }

    @Bean public DomainTool taskBatchMovePrepareTool(TaskService tasks, PendingActionService actions,
                                                     CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.arrayProperty(schema, "taskIds", "要修改的任务公开 ID 列表，最多 100 个",
                mapper.createObjectNode().put("type", "string"), 1, 100);
        ToolSchemas.enumProperty(schema, "action",
                "改动类型：MOVE 换清单；RESCHEDULE 改到期时间；PRIORITY 改优先级；TAGS 追加标签（只增不减）",
                "MOVE", "RESCHEDULE", "PRIORITY", "TAGS");
        ToolSchemas.stringProperty(schema, "listId", "action=MOVE 时的目标清单公开 ID；先用 task.lists.list 取得", null);
        ToolSchemas.stringProperty(schema, "dueAt", "action=RESCHEDULE 时的新到期时间 ISO-8601", "date-time");
        ToolSchemas.enumProperty(schema, "priority", "action=PRIORITY 时的新优先级", "NONE", "LOW", "MEDIUM", "HIGH");
        ToolSchemas.arrayProperty(schema, "tagIds", "action=TAGS 时要追加的标签公开 ID；先用 task.tags.list 取得",
                mapper.createObjectNode().put("type", "string"), 1, 20);
        ToolSchemas.required(schema, "taskIds", "action");
        ToolDefinition definition = definition("task.batch.move.prepare",
                "批量改多个任务的清单、到期时间、优先级或追加标签并生成确认预览，不修改数据。一次最多 100 个；"
                        + "TAGS 只追加标签，不会移除已有标签；只改一个任务时也可以用这个工具。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            String action = text(input, "action");
            var ids = new java.util.LinkedHashSet<>(stringList(input, "taskIds"));
            if (ids.isEmpty()) throw new IllegalArgumentException("taskIds 不能为空");
            if (ids.size() > 100) throw new IllegalArgumentException("一次最多修改 100 个任务");
            String listId = text(input, "listId");
            String dueAt = text(input, "dueAt");
            String priority = text(input, "priority");
            List<String> tagIds = stringList(input, "tagIds");
            String targetLabel;
            switch (action == null ? "" : action) {
                case "MOVE" -> {
                    if (listId == null) throw new IllegalArgumentException("换清单必须提供 listId");
                    String name = listName(tasks, listId);
                    if (name == null) throw new IllegalArgumentException("清单不存在：" + listId);
                    targetLabel = name;
                }
                case "RESCHEDULE" -> {
                    if (dueAt == null) throw new IllegalArgumentException("改期必须提供 dueAt");
                    dueAt = utc(dueAt, tasks.settings().timezone());
                    targetLabel = readableTime(dueAt, null);
                }
                case "PRIORITY" -> {
                    if (priority == null) throw new IllegalArgumentException("改优先级必须提供 priority");
                    targetLabel = priorityLabel(priority);
                }
                case "TAGS" -> {
                    if (tagIds.isEmpty()) throw new IllegalArgumentException("追加标签必须提供 tagIds");
                    var known = tasks.listTags();
                    var names = new java.util.ArrayList<String>();
                    for (String tagId : tagIds) {
                        String name = known.stream().filter(tag -> tagId.equals(tag.publicId()))
                                .map(TaskModels.TaskTag::name).findFirst().orElse(null);
                        if (name == null) throw new IllegalArgumentException("标签不存在：" + tagId);
                        names.add(name);
                    }
                    targetLabel = String.join("、", names);
                }
                default -> throw new IllegalArgumentException("action 只能是 MOVE / RESCHEDULE / PRIORITY / TAGS");
            }
            var items = mapper.createArrayNode();
            var titles = new java.util.ArrayList<String>();
            for (String id : ids) {
                var task = tasks.get(id);
                items.add(mapper.createObjectNode().put("taskId", task.publicId()).put("revision", task.revision())
                        .put("title", task.title()));
                titles.add(task.title());
            }
            ObjectNode normalized = mapper.createObjectNode().put("action", action)
                    .put("count", items.size()).put("targetLabel", targetLabel)
                    .put("titles", joined(titles));
            normalized.set("items", items);
            if (listId != null) normalized.put("listId", listId);
            if (dueAt != null) normalized.put("dueAt", dueAt);
            if (priority != null) normalized.put("priority", priority);
            if (!tagIds.isEmpty()) normalized.set("tagIds", mapper.valueToTree(tagIds));
            return normalized;
        }, normalized -> {
            String action = text(normalized, "action");
            Card card = card(mapper)
                    .text("action", "改动", batchActionLabel(action))
                    .text("count", "数量", normalized.path("count").asInt() + " 个任务")
                    .text("target", "改到", text(normalized, "targetLabel"))
                    .text("tasks", "任务", text(normalized, "titles"));
            return new Presentation(batchActionLabel(action) + " " + normalized.path("count").asInt() + " 个任务",
                    card.content());
        });
    }

    @Bean public DomainTool taskBatchMoveCommitTool(TaskService tasks, PendingActionService actions,
                                                    CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.batch.move.commit", "task.batch.move.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> {
                    var targets = new java.util.ArrayList<TaskModels.BatchTarget>();
                    for (JsonNode item : snapshot.path("items")) {
                        targets.add(new TaskModels.BatchTarget(item.path("taskId").asText(),
                                item.path("revision").asLong()));
                    }
                    var tagIds = new java.util.ArrayList<String>();
                    snapshot.path("tagIds").forEach(node -> {
                        if (node.isTextual() && !node.asText().isBlank()) tagIds.add(node.asText());
                    });
                    return tasks.batch(new TaskModels.BatchCommand(targets, text(snapshot, "action"),
                            text(snapshot, "listId"), text(snapshot, "dueAt"),
                            tagIds.isEmpty() ? null : tagIds, text(snapshot, "priority"), null));
                });
    }

    private static String batchActionLabel(String action) {
        return switch (action == null ? "" : action) {
            case "MOVE" -> "移动到清单";
            case "RESCHEDULE" -> "批量改期";
            case "PRIORITY" -> "批量改优先级";
            case "TAGS" -> "批量加标签";
            default -> action;
        };
    }

    @Bean public DomainTool taskCommentCreatePrepareTool(TaskService tasks, TaskCommentService comments,
                                                         PendingActionService actions, CurrentUserResolver currentUser,
                                                         ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema, "taskId", "任务公开 ID", null);
        ToolSchemas.stringProperty(schema, "bodyMarkdown", "评论内容，支持 Markdown，最长 20000 字", null);
        ToolSchemas.required(schema, "taskId", "bodyMarkdown");
        ToolDefinition definition = definition("task.comment.create.prepare",
                "给任务写一条评论并生成确认预览，不写入数据。只支持新增评论，修改或删除评论不开放。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var task = tasks.get(ToolInputs.requiredText(input, "taskId"));
            String body = ToolInputs.requiredText(input, "bodyMarkdown").trim();
            if (body.isEmpty()) throw new IllegalArgumentException("评论内容不能为空");
            if (body.length() > 20000) throw new IllegalArgumentException("评论内容不能超过 20000 字");
            return mapper.createObjectNode().put("taskId", task.publicId()).put("taskTitle", task.title())
                    .put("bodyMarkdown", body);
        }, normalized -> {
            String body = text(normalized, "bodyMarkdown");
            Card card = card(mapper)
                    .text("task", "任务", text(normalized, "taskTitle"))
                    .text("body", "内容", body)
                    .text("length", "字数", body == null ? null : body.length() + " 字");
            return new Presentation("给「" + text(normalized, "taskTitle") + "」写评论", card.content());
        });
    }

    @Bean public DomainTool taskCommentCreateCommitTool(TaskCommentService comments, PendingActionService actions,
                                                        CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.comment.create.commit", "task.comment.create.prepare", ToolRisk.R3, actions, currentUser,
                mapper, (snapshot, actionId) -> comments.create(ToolInputs.requiredText(snapshot, "taskId"),
                        new TaskModels.CommentCommand(text(snapshot, "bodyMarkdown")), "agent-comment-" + actionId));
    }


    // ---------- 任务设置 ----------

    @Bean public DomainTool taskSettingsUpdatePrepareTool(TaskService tasks, PendingActionService actions,
                                                          CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema, "defaultListId", "默认清单公开 ID；先用 task.lists.list 取得", null);
        ToolSchemas.enumProperty(schema, "defaultView", "打开任务页时默认视图", "INBOX", "TODAY", "CALENDAR", "BOARD");
        ToolSchemas.integerProperty(schema, "defaultReminderMinutes", "默认提前提醒分钟数，0-10080", 0, 0, 10080);
        ToolSchemas.enumProperty(schema, "defaultDueDate", "新建任务的默认到期日", "TODAY", "NONE");
        ToolSchemas.stringProperty(schema, "defaultDueTime", "默认到期时刻：NEXT_HOUR 或本地 HH:mm", null);
        ToolSchemas.integerProperty(schema, "weekStart", "一周起始日：0 周日 / 1 周一", 1, 0, 1);
        ToolDefinition definition = definition("task.settings.update.prepare",
                "修改任务域默认设置（默认清单、默认视图、默认提醒、默认到期时间、周起始日）并生成确认预览，不写入数据。"
                        + "只传要改的字段；通知时段、日历叠加等界面偏好不在这里改。要先知道当前值请用 task.settings.get。",
                ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var before = tasks.settings();
            var changed = new java.util.ArrayList<String>();
            ObjectNode normalized = mapper.createObjectNode().put("revision", before.revision());
            if (input.hasNonNull("defaultListId")) {
                String listId = input.path("defaultListId").asText();
                String name = listName(tasks, listId);
                if (name == null) throw new IllegalArgumentException("清单不存在：" + listId);
                normalized.put("defaultListId", listId);
                if (!listId.equals(before.defaultListId())) changed.add("defaultListId");
            }
            if (input.hasNonNull("defaultView")) {
                String view = input.path("defaultView").asText();
                normalized.put("defaultView", view);
                if (!view.equals(before.defaultView())) changed.add("defaultView");
            }
            if (input.path("defaultReminderMinutes").isInt()) {
                int minutes = input.path("defaultReminderMinutes").asInt();
                if (minutes < 0 || minutes > 10080) throw new IllegalArgumentException("默认提醒必须在 0-10080 分钟");
                normalized.put("defaultReminderMinutes", minutes);
                if (before.defaultReminderMinutes() == null || minutes != before.defaultReminderMinutes())
                    changed.add("defaultReminderMinutes");
            }
            if (input.hasNonNull("defaultDueDate")) {
                String dueDate = input.path("defaultDueDate").asText();
                normalized.put("defaultDueDate", dueDate);
                if (!dueDate.equals(before.defaultDueDate())) changed.add("defaultDueDate");
            }
            if (input.hasNonNull("defaultDueTime")) {
                String dueTime = input.path("defaultDueTime").asText().trim();
                if (!"NEXT_HOUR".equals(dueTime) && !dueTime.matches("([01]\\d|2[0-3]):[0-5]\\d"))
                    throw new IllegalArgumentException("默认到期时刻必须是 NEXT_HOUR 或 HH:mm");
                normalized.put("defaultDueTime", dueTime);
                if (!dueTime.equals(before.defaultDueTime())) changed.add("defaultDueTime");
            }
            if (input.path("weekStart").isInt()) {
                int weekStart = input.path("weekStart").asInt();
                if (weekStart != 0 && weekStart != 1) throw new IllegalArgumentException("一周起始日只能是 0 或 1");
                normalized.put("weekStart", weekStart);
                if (weekStart != before.weekStart()) changed.add("weekStart");
            }
            if (changed.isEmpty()) throw new IllegalArgumentException("没有要修改的字段");
            normalized.put("changedFields", String.join(",", changed));
            normalized.put("beforeDefaultListName", listName(tasks, before.defaultListId()));
            normalized.put("beforeDefaultView", before.defaultView());
            normalized.put("beforeDefaultReminderMinutes", before.defaultReminderMinutes() == null
                    ? "不提醒" : before.defaultReminderMinutes() + " 分钟");
            normalized.put("beforeDefaultDueDate", "NONE".equals(before.defaultDueDate()) ? "不设到期日" : "今天");
            normalized.put("beforeDefaultDueTime", before.defaultDueTime());
            normalized.put("beforeWeekStart", before.weekStart() == 0 ? "周日" : "周一");
            normalized.put("afterDefaultListName", normalized.has("defaultListId")
                    ? listName(tasks, text(normalized, "defaultListId")) : null);
            normalized.put("afterDefaultDueDate", "NONE".equals(text(normalized, "defaultDueDate")) ? "不设到期日" : "今天");
            normalized.put("afterWeekStart", normalized.has("weekStart")
                    ? (normalized.path("weekStart").asInt() == 0 ? "周日" : "周一") : null);
            normalized.put("afterDefaultReminderMinutes", normalized.path("defaultReminderMinutes").isInt()
                    ? normalized.path("defaultReminderMinutes").asInt() + " 分钟" : null);
            return normalized;
        }, normalized -> {
            ObjectNode content = mapper.createObjectNode();
            var changed = java.util.Arrays.asList(text(normalized, "changedFields").split(","));
            if (changed.contains("defaultListId"))
                diffRow(content, mapper, "默认清单", text(normalized, "beforeDefaultListName"),
                        text(normalized, "afterDefaultListName"));
            if (changed.contains("defaultView"))
                diffRow(content, mapper, "默认视图", text(normalized, "beforeDefaultView"), text(normalized, "defaultView"));
            if (changed.contains("defaultReminderMinutes"))
                diffRow(content, mapper, "默认提醒", text(normalized, "beforeDefaultReminderMinutes"),
                        text(normalized, "afterDefaultReminderMinutes"));
            if (changed.contains("defaultDueDate"))
                diffRow(content, mapper, "默认到期日", text(normalized, "beforeDefaultDueDate"),
                        text(normalized, "afterDefaultDueDate"));
            if (changed.contains("defaultDueTime"))
                diffRow(content, mapper, "默认到期时刻", text(normalized, "beforeDefaultDueTime"),
                        text(normalized, "defaultDueTime"));
            if (changed.contains("weekStart"))
                diffRow(content, mapper, "一周起始", text(normalized, "beforeWeekStart"),
                        text(normalized, "afterWeekStart"));
            content.set("preview", mapper.createObjectNode().put("changed", changed.size() + " 项设置"));
            return new Presentation("修改任务设置（" + changed.size() + " 项）", content);
        });
    }

    @Bean public DomainTool taskSettingsUpdateCommitTool(TaskService tasks, PendingActionService actions,
                                                         CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("task.settings.update.commit", "task.settings.update.prepare", ToolRisk.R3, actions,
                currentUser, mapper, (snapshot, actionId) -> tasks.updateSettings(new TaskModels.SettingsCommand(
                        text(snapshot, "defaultListId"), text(snapshot, "defaultView"),
                        snapshot.path("defaultReminderMinutes").isInt() ? snapshot.path("defaultReminderMinutes").asInt() : null,
                        text(snapshot, "defaultDueDate"), text(snapshot, "defaultDueTime"),
                        snapshot.path("weekStart").isInt() ? snapshot.path("weekStart").asInt() : null,
                        null, null, null, null, null, null, null, null, null, null, null, null),
                        String.valueOf(snapshot.path("revision").asLong())));
    }

}
