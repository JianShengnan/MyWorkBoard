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
public class FocusCountdownToolsConfiguration {
    @Bean public DomainTool focusStartPrepareTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema=ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema,"taskId","关联任务公开 ID（可选）",null);
        ToolSchemas.stringProperty(schema,"habitId","关联习惯公开 ID（可选；与 taskId 同时给时以习惯为准）",null);
        ToolSchemas.integerProperty(schema,"plannedMinutes","计划时长（分钟），0 表示正计时；补记时必须大于 0",25,0,180);
        ToolSchemas.stringProperty(schema,"startedAt","补记时的开始时刻 ISO-8601；与 endedAt 一起给表示按真实起止时间补记","date-time");
        ToolSchemas.stringProperty(schema,"endedAt","补记时的结束时刻 ISO-8601","date-time");
        ToolSchemas.stringProperty(schema,"requestedDate","仅补记某天时给日期 yyyy-MM-dd","date");
        ToolSchemas.stringProperty(schema,"note","这轮专注要做的事（可选）",null);
        ToolDefinition definition=definition("focus.start.prepare",
                "开始一轮专注（或补记一段专注）并生成确认预览，不写入数据。同一时间只能有一个进行中的专注。",ToolRisk.R2,schema);
        return prepare(definition,actions,currentUser,mapper,input->{
            var running=efficiency.currentFocus();
            if(running!=null) throw new IllegalArgumentException("已有进行中的专注（"+focusTargetLabel(running)+"），请先结束再开始新的专注");
            // 自由专注也允许：两个都不传表示不关联对象，服务端支持
            String habitId=text(input,"habitId");
            String taskId=text(input,"taskId");
            if(habitId!=null){ findHabit(efficiency,habitId); taskId=null; }
            ObjectNode normalized=mapper.createObjectNode();
            if(taskId!=null) normalized.put("taskId",taskId);
            if(habitId!=null) normalized.put("habitId",habitId);
            copy(input,normalized,"startedAt","endedAt","requestedDate","note");
            copyRaw(input,normalized,"plannedMinutes");
            normalizeTimes(normalized, null, "startedAt", "endedAt");
            return normalized;
        }, normalized -> {
            ObjectNode p=preview(mapper);
            row(p,"target",focusTargetLabel(normalized));
            row(p,"plannedMinutes",minutesLabel(normalized.path("plannedMinutes")));
            String startedAt=text(normalized,"startedAt"),endedAt=text(normalized,"endedAt");
            if(startedAt!=null&&endedAt!=null){
                row(p,"period",readableTime(startedAt,null)+" → "+readableTime(endedAt,null));
            } else if(text(normalized,"requestedDate")!=null){
                row(p,"date",text(normalized,"requestedDate")+"（补记）");
            } else {
                row(p,"mode","正计时".equals(minutesLabel(normalized.path("plannedMinutes")))?"立即开始":"立即开始计时");
            }
            row(p,"note",text(normalized,"note"));
            String summary=startedAt!=null&&endedAt!=null?"补记专注："+focusTargetLabel(normalized)
                    :"开始专注："+focusTargetLabel(normalized);
            return new Presentation(summary,mapper.createObjectNode().set("preview",p));
        });
    }

    @Bean public DomainTool focusStartCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                 CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("focus.start.commit","focus.start.prepare",ToolRisk.R2,actions,currentUser,mapper,
                (snapshot,actionId)->efficiency.startFocus(new TaskEfficiencyModels.FocusStartCommand(
                        text(snapshot,"taskId"),text(snapshot,"habitId"),
                        snapshot.path("plannedMinutes").isInt()?snapshot.path("plannedMinutes").asInt():null,
                        null,text(snapshot,"requestedDate"),text(snapshot,"startedAt"),text(snapshot,"endedAt"),
                        text(snapshot,"note")),"agent-focus-start-"+actionId));
    }

    @Bean public DomainTool focusFinishPrepareTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                   CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema=ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema,"sessionId","要结束的专注记录公开 ID；不填则结束当前进行中的专注",null);
        ToolSchemas.enumProperty(schema,"status","COMPLETED 正常完成（默认）/ ABORTED 中断，不计入完成","COMPLETED","ABORTED");
        ToolDefinition definition=definition("focus.finish.prepare",
                "结束当前进行中的专注并生成确认预览，不写入数据。没有进行中的专注时会直接报错。",ToolRisk.R2,schema);
        return prepare(definition,actions,currentUser,mapper,input->{
            var running=efficiency.currentFocus();
            if(running==null) throw new IllegalArgumentException("当前没有进行中的专注");
            String sessionId=text(input,"sessionId");
            if(sessionId!=null&&!sessionId.equals(running.publicId())) throw new IllegalArgumentException("该专注记录已经结束，或不是进行中的那一条");
            ObjectNode normalized=mapper.createObjectNode().put("sessionId",running.publicId())
                    .put("revision",running.revision()).put("status",text(input,"status")==null?"COMPLETED":text(input,"status"));
            normalized.put("target",focusTargetLabel(running));
            normalized.put("startedAt",running.startedAt());
            normalized.put("elapsedMinutes",elapsedMinutes(running.startedAt()));
            if(running.plannedMinutes()>0) normalized.put("plannedMinutes",running.plannedMinutes());
            return normalized;
        }, normalized -> {
            ObjectNode p=preview(mapper);
            row(p,"target",text(normalized,"target"));
            row(p,"startedAt",readableTime(text(normalized,"startedAt"),null));
            row(p,"elapsed",normalized.path("elapsedMinutes").asInt()+" 分钟");
            row(p,"plannedMinutes",minutesLabel(normalized.path("plannedMinutes")));
            row(p,"status","ABORTED".equals(text(normalized,"status"))?"中断":"完成");
            return new Presentation(("ABORTED".equals(text(normalized,"status"))?"中断专注：":"结束专注：")+text(normalized,"target"),
                    mapper.createObjectNode().set("preview",p));
        });
    }

    @Bean public DomainTool focusFinishCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("focus.finish.commit","focus.finish.prepare",ToolRisk.R2,actions,currentUser,mapper,
                (snapshot,actionId)->efficiency.finishFocus(ToolInputs.requiredText(snapshot,"sessionId"),
                        new TaskEfficiencyModels.FocusFinishCommand(text(snapshot,"status")),
                        String.valueOf(snapshot.path("revision").asLong())));
    }

    /** 专注关联对象展示：优先习惯，其次任务。 */
    private static String focusTargetLabel(TaskEfficiencyModels.FocusSession session) {
        if (session.habitTitle() != null) return "习惯 " + session.habitTitle();
        if (session.taskTitle() != null) return "任务 " + session.taskTitle();
        return "自由专注";
    }

    private static String focusTargetLabel(JsonNode normalized) {
        String habitId = text(normalized, "habitId");
        if (habitId != null) return "关联习惯";
        String taskId = text(normalized, "taskId");
        return taskId == null ? "自由专注" : "关联任务";
    }

    private static int elapsedMinutes(String startedAt) {
        try {
            long seconds = Duration.between(Instant.parse(startedAt), Instant.now()).getSeconds();
            return (int) Math.max(0, seconds / 60);
        } catch (RuntimeException ignored) { return 0; }
    }


    // ---------- 倒数日 ----------

    @Bean public DomainTool countdownCreatePrepareTool(TaskEfficiencyService efficiency, TaskService tasks,
                                                       PendingActionService actions, CurrentUserResolver currentUser,
                                                       ObjectMapper mapper) {
        ObjectNode schema = countdownSchema(mapper);
        ToolSchemas.required(schema, "title", "targetDate");
        ToolDefinition definition = definition("countdown.create.prepare",
                "新建一个倒数日/纪念日并生成确认预览，不写入数据。groupId 不给时用第一个分组；"
                        + "repeatRule 支持 NONE/DAILY/WEEKLY/MONTHLY/YEARLY 或 CUSTOM:N（每隔 N 天）。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            String title = ToolInputs.requiredText(input, "title").trim();
            if (title.isEmpty()) throw new IllegalArgumentException("标题不能为空");
            if (title.length() > 160) throw new IllegalArgumentException("标题不能超过 160 字");
            LocalDate target = LocalDate.parse(ToolInputs.requiredText(input, "targetDate"));
            var group = resolveCountdownGroup(efficiency, text(input, "groupId"));
            String repeatRule = countdownRepeatRule(text(input, "repeatRule"));
            boolean precise = Boolean.TRUE.equals(input.path("preciseSeconds").asBoolean(false));
            String preciseTime = countdownClock(text(input, "preciseTime"));
            if (!preciseTime.isEmpty()) precise = true;
            String unit = countdownUnit(text(input, "unit"));
            ObjectNode normalized = mapper.createObjectNode().put("title", title).put("targetDate", target.toString())
                    .put("groupId", group.publicId()).put("groupName", group.name())
                    .put("repeatRule", repeatRule).put("repeatLabel", countdownRepeatLabel(repeatRule))
                    .put("unit", unit).put("preciseSeconds", precise).put("preciseTime", preciseTime)
                    .put("pinned", input.path("pinned").asBoolean(false))
                    .put("interval", countdownInterval(target, ZoneId.of(tasks.settings().timezone())));
            if (input.hasNonNull("note")) normalized.put("note", input.path("note").asText());
            return normalized;
        }, normalized -> {
            Card card = card(mapper)
                    .text("title", "标题", text(normalized, "title"))
                    .text("targetDate", "目标日期", text(normalized, "targetDate") + "（" + text(normalized, "interval") + "）")
                    .text("groupName", "分组", text(normalized, "groupName"))
                    .text("repeatLabel", "重复", text(normalized, "repeatLabel"))
                    .text("preciseTime", "提醒时刻", text(normalized, "preciseTime"))
                    .text("note", "备注", text(normalized, "note"));
            return new Presentation("新建倒数日：" + text(normalized, "title"), card.content());
        });
    }

    @Bean public DomainTool countdownCreateCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                      CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("countdown.create.commit", "countdown.create.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> efficiency.createCountdown(new TaskEfficiencyModels.CountdownCommand(
                        text(snapshot, "title"), text(snapshot, "targetDate"), null, text(snapshot, "groupId"),
                        null, snapshot.path("pinned").asBoolean(false), null, text(snapshot, "note"),
                        null, null, null, null, null, text(snapshot, "unit"),
                        snapshot.path("preciseSeconds").asBoolean(false), text(snapshot, "preciseTime"),
                        null, text(snapshot, "repeatRule"), null, null, null, null, null)));
    }

    @Bean public DomainTool countdownUpdatePrepareTool(TaskEfficiencyService efficiency, TaskService tasks,
                                                       PendingActionService actions, CurrentUserResolver currentUser,
                                                       ObjectMapper mapper) {
        ObjectNode schema = countdownSchema(mapper);
        ToolSchemas.stringProperty(schema, "countdownId", "倒数日公开 ID；先用 countdown.list 取得", null);
        ToolSchemas.required(schema, "countdownId");
        ToolDefinition definition = definition("countdown.update.prepare",
                "修改倒数日的标题、目标日期、分组、重复规则、提醒时刻或备注并生成确认预览，不写入数据。"
                        + "只传要改的字段；系统内置项（如发薪日）不能改，会被直接拒绝。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var item = findCountdown(efficiency, ToolInputs.requiredText(input, "countdownId"));
            if (item.builtinKey() != null && !item.builtinKey().isBlank())
                throw new IllegalArgumentException("「" + item.title() + "」是系统内置倒数日，不能修改");
            var changed = new java.util.ArrayList<String>();
            ObjectNode normalized = mapper.createObjectNode().put("countdownId", item.publicId())
                    .put("revision", item.revision()).put("beforeTitle", item.title())
                    .put("beforeTargetDate", item.targetDate()).put("beforeGroupId", item.groupId())
                    .put("beforeRepeatRule", item.repeatRule()).put("beforePreciseTime", item.preciseTime())
                    .put("beforeNote", item.note() == null ? "" : item.note());
            if (input.hasNonNull("title")) {
                String title = input.path("title").asText("").trim();
                if (title.isEmpty()) throw new IllegalArgumentException("标题不能为空");
                if (title.length() > 160) throw new IllegalArgumentException("标题不能超过 160 字");
                normalized.put("title", title);
                if (!title.equals(item.title())) changed.add("title");
            }
            if (input.hasNonNull("targetDate")) {
                String targetDate = LocalDate.parse(input.path("targetDate").asText()).toString();
                normalized.put("targetDate", targetDate);
                if (!targetDate.equals(item.targetDate())) changed.add("targetDate");
            }
            if (input.hasNonNull("groupId")) {
                var group = resolveCountdownGroup(efficiency, input.path("groupId").asText());
                normalized.put("groupId", group.publicId()).put("groupName", group.name());
                if (!group.publicId().equals(item.groupId())) changed.add("groupId");
            }
            if (input.hasNonNull("repeatRule")) {
                String repeatRule = countdownRepeatRule(input.path("repeatRule").asText());
                normalized.put("repeatRule", repeatRule).put("repeatLabel", countdownRepeatLabel(repeatRule));
                if (!repeatRule.equals(item.repeatRule())) changed.add("repeatRule");
            }
            if (input.hasNonNull("preciseTime")) {
                String preciseTime = countdownClock(input.path("preciseTime").asText(""));
                normalized.put("preciseTime", preciseTime).put("preciseSeconds", !preciseTime.isEmpty());
                if (!preciseTime.equals(item.preciseTime())) changed.add("preciseTime");
            }
            if (input.hasNonNull("unit")) {
                String unit = countdownUnit(input.path("unit").asText());
                normalized.put("unit", unit);
                if (!unit.equals(item.unit())) changed.add("unit");
            }
            if (input.hasNonNull("note")) {
                String note = input.path("note").asText("");
                normalized.put("note", note);
                if (!note.equals(item.note() == null ? "" : item.note())) changed.add("note");
            }
            if (input.hasNonNull("pinned")) {
                boolean pinned = input.path("pinned").asBoolean(false);
                normalized.put("pinned", pinned);
                if (pinned != item.pinned()) changed.add("pinned");
            }
            if (changed.isEmpty()) throw new IllegalArgumentException("没有要修改的字段");
            normalized.put("changedFields", String.join(",", changed));
            String effectiveDate = normalized.has("targetDate") ? text(normalized, "targetDate") : item.targetDate();
            normalized.put("interval", countdownInterval(LocalDate.parse(effectiveDate),
                    ZoneId.of(tasks.settings().timezone())));
            return normalized;
        }, normalized -> {
            ObjectNode content = mapper.createObjectNode();
            var changed = java.util.Arrays.asList(text(normalized, "changedFields").split(","));
            if (changed.contains("title"))
                diffRow(content, mapper, "标题", text(normalized, "beforeTitle"), text(normalized, "title"));
            if (changed.contains("targetDate"))
                diffRow(content, mapper, "目标日期", text(normalized, "beforeTargetDate"),
                        text(normalized, "targetDate") + "（" + text(normalized, "interval") + "）");
            if (changed.contains("groupId"))
                diffRow(content, mapper, "分组", countdownGroupName(efficiency, text(normalized, "beforeGroupId")),
                        text(normalized, "groupName"));
            if (changed.contains("repeatRule"))
                diffRow(content, mapper, "重复", countdownRepeatLabel(text(normalized, "beforeRepeatRule")),
                        text(normalized, "repeatLabel"));
            if (changed.contains("preciseTime"))
                diffRow(content, mapper, "提醒时刻", text(normalized, "beforePreciseTime"), text(normalized, "preciseTime"));
            if (changed.contains("note"))
                diffRow(content, mapper, "备注", text(normalized, "beforeNote"), text(normalized, "note"));
            if (changed.contains("pinned"))
                diffRow(content, mapper, "置顶", "否", normalized.path("pinned").asBoolean(false) ? "是" : "否");
            content.set("preview", mapper.createObjectNode().put("title", text(normalized, "beforeTitle")));
            return new Presentation("修改倒数日：" + text(normalized, "beforeTitle"), content);
        });
    }

    @Bean public DomainTool countdownUpdateCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                      CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("countdown.update.commit", "countdown.update.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> efficiency.updateCountdown(ToolInputs.requiredText(snapshot, "countdownId"),
                        new TaskEfficiencyModels.CountdownCommand(text(snapshot, "title"), text(snapshot, "targetDate"),
                                null, text(snapshot, "groupId"), null,
                                snapshot.has("pinned") ? snapshot.path("pinned").asBoolean(false) : null,
                                null, raw(snapshot, "note"), null, null, null, null, null,
                                text(snapshot, "unit"),
                                snapshot.has("preciseTime") ? snapshot.path("preciseSeconds").asBoolean(false) : null,
                                raw(snapshot, "preciseTime"), null, text(snapshot, "repeatRule"),
                                null, null, null, null, null),
                        String.valueOf(snapshot.path("revision").asLong())));
    }

    @Bean public DomainTool countdownDeletePrepareTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                       CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema, "countdownId", "要删除的倒数日公开 ID；先用 countdown.list 取得", null);
        ToolSchemas.required(schema, "countdownId");
        ToolDefinition definition = definition("countdown.delete.prepare",
                "删除一个倒数日并生成确认预览，不修改数据。内置倒数日被删除后系统不再补建，删了就没有了。",
                ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var item = findCountdown(efficiency, ToolInputs.requiredText(input, "countdownId"));
            return mapper.createObjectNode().put("countdownId", item.publicId()).put("revision", item.revision())
                    .put("title", item.title()).put("targetDate", item.targetDate())
                    .put("groupName", countdownGroupName(efficiency, item.groupId()))
                    .put("builtin", item.builtinKey() != null && !item.builtinKey().isBlank());
        }, normalized -> {
            Card card = card(mapper)
                    .text("title", "标题", text(normalized, "title"))
                    .text("targetDate", "目标日期", text(normalized, "targetDate"))
                    .text("groupName", "分组", text(normalized, "groupName"))
                    .text("hint", "影响", normalized.path("builtin").asBoolean(false)
                            ? "这是系统内置项，删除后不会再自动补建" : "删除后无法恢复");
            return new Presentation("删除倒数日：" + text(normalized, "title"), card.content());
        });
    }

    @Bean public DomainTool countdownDeleteCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                      CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("countdown.delete.commit", "countdown.delete.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> {
                    efficiency.deleteCountdown(ToolInputs.requiredText(snapshot, "countdownId"),
                            String.valueOf(snapshot.path("revision").asLong()));
                    return mapper.createObjectNode().put("countdownId", snapshot.path("countdownId").asText())
                            .put("deleted", true);
                });
    }

    // ---------- 专注记录 ----------

    @Bean public DomainTool focusUpdatePrepareTool(TaskEfficiencyService efficiency, TaskService tasks,
                                                   PendingActionService actions, CurrentUserResolver currentUser,
                                                   ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema, "sessionId", "专注记录公开 ID；先用 focus.sessions.list 取得", null);
        ToolSchemas.stringProperty(schema, "taskId", "改成关联这个任务；与 habitId 只能二选一", null);
        ToolSchemas.stringProperty(schema, "habitId", "改成关联这个习惯；与 taskId 只能二选一", null);
        ToolSchemas.booleanProperty(schema, "unlink", "设为 true 表示解除关联，变成自由专注");
        ToolSchemas.stringProperty(schema, "startedAt", "新的开始时刻 ISO-8601；与 endedAt 必须同时给，时长会按差值重算", "date-time");
        ToolSchemas.stringProperty(schema, "endedAt", "新的结束时刻 ISO-8601；与 startedAt 必须同时给", "date-time");
        ToolSchemas.stringProperty(schema, "note", "这轮专注做了什么（想法）", null);
        ToolSchemas.required(schema, "sessionId");
        ToolDefinition definition = definition("focus.update.prepare",
                "修改一条专注记录的关联对象、起止时间或想法并生成确认预览，不写入数据。"
                        + "改起止时间会把状态改成已完成并重算时长；改关联任务不会回溯已计入旧任务的专注时长。",
                ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            String sessionId = ToolInputs.requiredText(input, "sessionId");
            var session = efficiency.getFocus(sessionId);
            String taskId = text(input, "taskId");
            String habitId = text(input, "habitId");
            boolean unlink = input.path("unlink").asBoolean(false);
            if (unlink && (taskId != null || habitId != null))
                throw new IllegalArgumentException("解除关联时不要再给 taskId / habitId");
            if (taskId != null && habitId != null)
                throw new IllegalArgumentException("任务和习惯只能关联一个");
            String startedAt = text(input, "startedAt");
            String endedAt = text(input, "endedAt");
            if ((startedAt == null) != (endedAt == null))
                throw new IllegalArgumentException("修改时长必须同时提供 startedAt 与 endedAt");
            ObjectNode normalized = mapper.createObjectNode().put("sessionId", session.publicId())
                    .put("revision", session.revision())
                    .put("beforeTarget", focusTargetLabel(session))
                    .put("beforeStartedAt", session.startedAt())
                    .put("beforeNote", session.note() == null ? "" : session.note());
            if (unlink) {
                normalized.put("taskId", "").put("habitId", "");
            } else if (habitId != null) {
                var habit = findHabit(efficiency, habitId);
                normalized.put("habitId", habit.publicId()).put("afterTarget", "习惯 " + habit.name());
            } else if (taskId != null) {
                var task = tasks.get(taskId);
                normalized.put("taskId", task.publicId()).put("afterTarget", "任务 " + task.title());
            }
            if (startedAt != null) {
                normalized.put("startedAt", utc(startedAt, tasks.settings().timezone()));
                normalized.put("endedAt", utc(endedAt, tasks.settings().timezone()));
            }
            if (input.hasNonNull("note")) normalized.put("note", input.path("note").asText());
            return normalized;
        }, normalized -> {
            ObjectNode content = mapper.createObjectNode();
            if (normalized.has("taskId") || normalized.has("habitId"))
                diffRow(content, mapper, "关联对象", text(normalized, "beforeTarget"),
                        text(normalized, "afterTarget") == null ? "自由专注" : text(normalized, "afterTarget"));
            if (normalized.has("startedAt"))
                diffRow(content, mapper, "起止时间",
                        readableTime(text(normalized, "beforeStartedAt"), null),
                        readableTime(text(normalized, "startedAt"), null) + " → " + readableTime(text(normalized, "endedAt"), null));
            if (normalized.has("note"))
                diffRow(content, mapper, "想法", text(normalized, "beforeNote"), text(normalized, "note"));
            content.set("preview", mapper.createObjectNode().put("target", text(normalized, "beforeTarget")));
            return new Presentation("修改专注记录：" + text(normalized, "beforeTarget"), content);
        });
    }

    @Bean public DomainTool focusUpdateCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("focus.update.commit", "focus.update.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> efficiency.updateFocus(ToolInputs.requiredText(snapshot, "sessionId"),
                        new TaskEfficiencyModels.FocusSessionUpdateCommand(raw(snapshot, "taskId"),
                                raw(snapshot, "habitId"), raw(snapshot, "note"),
                                text(snapshot, "startedAt"), text(snapshot, "endedAt")),
                        String.valueOf(snapshot.path("revision").asLong())));
    }

    @Bean public DomainTool focusDeletePrepareTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                   CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema, "sessionId", "要删除的专注记录公开 ID；先用 focus.sessions.list 取得", null);
        ToolSchemas.required(schema, "sessionId");
        ToolDefinition definition = definition("focus.delete.prepare",
                "删除一条专注记录并生成确认预览，不修改数据。进行中的专注要先结束才能删除。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var session = efficiency.getFocus(ToolInputs.requiredText(input, "sessionId"));
            if ("RUNNING".equals(session.status()))
                throw new IllegalArgumentException("这轮专注还在进行中，请先用 focus.finish 结束再删除");
            return mapper.createObjectNode().put("sessionId", session.publicId()).put("revision", session.revision())
                    .put("target", focusTargetLabel(session)).put("startedAt", session.startedAt())
                    .put("actualMinutes", session.actualMinutes()).put("status", session.status());
        }, normalized -> {
            Card card = card(mapper)
                    .text("target", "关联对象", text(normalized, "target"))
                    .text("startedAt", "开始时间", readableTime(text(normalized, "startedAt"), null))
                    .text("actualMinutes", "时长", normalized.path("actualMinutes").asInt() + " 分钟")
                    .text("hint", "影响", "删除后这段专注时长会从统计里消失");
            return new Presentation("删除专注记录：" + text(normalized, "target"), card.content());
        });
    }

    @Bean public DomainTool focusDeleteCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("focus.delete.commit", "focus.delete.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> {
                    efficiency.deleteFocus(ToolInputs.requiredText(snapshot, "sessionId"),
                            String.valueOf(snapshot.path("revision").asLong()));
                    return mapper.createObjectNode().put("sessionId", snapshot.path("sessionId").asText())
                            .put("deleted", true);
                });
    }

}
