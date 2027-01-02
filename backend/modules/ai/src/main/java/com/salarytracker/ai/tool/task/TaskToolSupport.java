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
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class TaskToolSupport {
    private TaskToolSupport() {
    }

    /** 只读工具的摘要名词：用于生成「今天的任务 3 条」这类可读结果，而不是把工具说明当结果。 */
    static final Map<String, String> READ_NOUNS = Map.ofEntries(
            Map.entry("task.today", "今天的任务"),
            Map.entry("task.overdue", "逾期任务"),
            Map.entry("task.stats.summary", "任务统计"),
            Map.entry("task.get", "任务"),
            Map.entry("task.search", "匹配任务"),
            Map.entry("task.calendar", "日历任务"),
            Map.entry("task.settings.get", "任务设置"),
            Map.entry("task.filters.list", "智能清单"),
            Map.entry("habit.list", "习惯"),
            Map.entry("habit.stats", "习惯统计"),
            Map.entry("habit.calendar", "习惯日历"),
            Map.entry("habit.checkin.query", "打卡记录"),
            Map.entry("focus.current", "当前专注"),
            Map.entry("focus.sessions.list", "专注记录"),
            Map.entry("focus.stats.query", "专注统计"),
            Map.entry("countdown.list", "倒数日"));

    static DomainTool read(String name, String description, ObjectNode schema, ObjectMapper mapper, Reader reader) {
        ToolDefinition definition = definition(name, description, ToolRisk.R1, schema);
        return new DomainTool() { public ToolDefinition definition(){return definition;} public ToolResult execute(JsonNode input){
            Object value=reader.read(input==null?mapper.createObjectNode():input);
            JsonNode content=mapper.valueToTree(value);
            // 摘要不能用 description：模型与 MCP 客户端会把工具说明当成查询结果，
            // 每次查询都回一整段「查询当前用户今天到期且未完成的任务…」，既浪费上下文，
            // 也容易让模型误判「已经拿到了结果」而不再读明细。
            return ToolResult.completed(summarize(name, content), content); }};
    }

    static String summarize(String name, JsonNode content) {
        String noun = READ_NOUNS.getOrDefault(name, "结果");
        JsonNode list = content != null && content.isObject() ? firstList(content) : content;
        if (list != null && list.isArray()) return list.isEmpty() ? "没有" + noun : noun + " " + list.size() + " 条";
        if (content == null || content.isNull() || content.isMissingNode()) return "没有" + noun;
        return "已返回" + noun;
    }

    static JsonNode firstList(JsonNode content) {
        for (String key : List.of("items", "tasks", "lists", "habits", "groups", "records", "sessions")) {
            JsonNode node = content.get(key);
            if (node != null && node.isArray()) return node;
        }
        return null;
    }

    static DomainTool prepare(ToolDefinition definition, PendingActionService actions, CurrentUserResolver currentUser,
                               ObjectMapper mapper, Normalizer normalizer, Presenter presenter) {
        return new DomainTool() { public ToolDefinition definition(){return definition;} public ToolResult execute(JsonNode input){
            ObjectNode normalized=normalizer.normalize(input==null?mapper.createObjectNode():input);
            Presentation presentation=presenter.present(normalized);
            ObjectNode content=presentation.content();
            content.put("actionType",definition.name().replace(".prepare",""));
            PendingAction action=actions.prepare(currentUser.id(),definition,normalized,
                    normalized.has("revision")?normalized.path("revision").asLong():null,false,Duration.ofMinutes(15));
            return ToolResult.needsConfirmation(presentation.summary(),content,action.id(),action.expiresAt().toString()); }};
    }

    /** 卡片展示用的预览行：键值对直接给前端渲染，避免前端按账本字段猜。 */
    static ObjectNode preview(ObjectMapper mapper) { return mapper.createObjectNode(); }

    static void row(ObjectNode preview, String key, String value) { if (value != null && !value.isBlank()) preview.put(key, value); }

    /** 空串与 null 视为同一件事，diff 比较前先归一，避免「未填写 → 未填写」。 */
    static String blank(String value) { return value == null || value.isBlank() ? null : value; }

    /**
     * 服务端只接受 UTC ISO-8601（TaskService.validate 会拒绝 +08:00 这类带偏移的写法），
     * 而模型习惯按用户时区给时间。prepare 阶段统一转 UTC，避免卡片生成成功、确认时才发现格式不对。
     */
    static String utc(String iso, String zone) {
        if (iso == null || iso.isBlank()) return iso;
        ZoneId target = ZoneId.of(zone == null || zone.isBlank() ? "Asia/Shanghai" : zone);
        try { return Instant.parse(iso).toString(); } catch (RuntimeException ignored) { }
        try { return java.time.OffsetDateTime.parse(iso).toInstant().toString(); } catch (RuntimeException ignored) { }
        try { return java.time.LocalDateTime.parse(iso).atZone(target).toInstant().toString(); } catch (RuntimeException ignored) { }
        try { return LocalDate.parse(iso).atStartOfDay(target).toInstant().toString(); } catch (RuntimeException ignored) { }
        throw new IllegalArgumentException("时间格式无法识别：" + iso + "，请用 ISO-8601，例如 2026-11-12T07:00:00Z");
    }

    static void normalizeTimes(ObjectNode normalized, String zone, String... fields) {
        for (String field : fields) {
            String value = text(normalized, field);
            if (value != null) normalized.put(field, utc(value, zone));
        }
    }

    static String priorityLabel(String priority) {        return switch (priority == null ? "" : priority) {
            case "LOW" -> "低"; case "MEDIUM" -> "中"; case "HIGH" -> "高"; case "NONE" -> "无"; default -> null;
        };
    }

    /** ISO-8601 转用户可读时间；解析失败时原样返回，不吞掉模型给的原始值。 */
    static String readableTime(String iso, String zone) {
        if (iso == null || iso.isBlank()) return null;
        try {
            return java.time.OffsetDateTime.parse(iso)
                    .atZoneSameInstant(ZoneId.of(zone == null || zone.isBlank() ? "Asia/Shanghai" : zone))
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        } catch (RuntimeException ignored) { }
        try {
            return Instant.parse(iso).atZone(ZoneId.of(zone == null || zone.isBlank() ? "Asia/Shanghai" : zone))
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        } catch (RuntimeException ignored) { return iso; }
    }

    static String listName(TaskService tasks, String listId) {
        if (listId == null || listId.isBlank()) return null;
        return tasks.listLists().stream().filter(item -> listId.equals(item.publicId()))
                .map(TaskModels.TaskList::name).findFirst().orElse(null);
    }

    static String parentTitle(TaskService tasks, String parentId) {
        if (parentId == null || parentId.isBlank()) return null;
        try { return "子任务 · " + tasks.get(parentId).title(); } catch (RuntimeException ignored) { return null; }
    }

    static String minutesLabel(JsonNode node) {
        return node != null && node.isInt() ? minutesLabel(node.asInt()) : null;
    }

    static String minutesLabel(Integer minutes) {
        if (minutes == null) return null;
        if (minutes <= 0) return "未设置";
        if (minutes < 60) return minutes + " 分钟";
        int hours = minutes / 60, rest = minutes % 60;
        return rest == 0 ? hours + " 小时" : hours + " 小时 " + rest + " 分钟";
    }

    static String countLabel(JsonNode array, String unit) {
        if (array == null || !array.isArray() || array.isEmpty()) return null;
        return array.size() + " " + unit;
    }

    static String reminderLabel(JsonNode reminder) {
        if (reminder == null || !reminder.isObject()) return null;
        String kind = text(reminder, "kind");
        if ("RELATIVE".equals(kind)) {
            return reminder.path("offsetMinutes").isInt() ? "到期前 " + reminder.path("offsetMinutes").asInt() + " 分钟" : "按到期时间提醒";
        }
        if ("ABSOLUTE".equals(kind)) {
            String at = readableTime(text(reminder, "remindAt"), null);
            return at == null ? "指定时刻提醒" : at + " 提醒";
        }
        return "新增提醒";
    }

    /** prepare 快照里附带的展示信息（commit 只读 taskId/revision，多余字段无副作用）。 */
    static ObjectNode taskSnapshot(ObjectMapper mapper, TaskModels.TaskItem task) {
        ObjectNode snapshot = mapper.createObjectNode().put("taskId", task.publicId()).put("revision", task.revision())
                .put("title", task.title());
        if (task.listId() != null) snapshot.put("listId", task.listId());
        if (task.dueAt() != null) snapshot.put("dueAt", task.dueAt());
        if (task.startAt() != null) snapshot.put("startAt", task.startAt());
        if (task.timezone() != null) snapshot.put("timezone", task.timezone());
        return snapshot;
    }

    static ObjectNode diffRow(ObjectMapper mapper, String label, String before, String after) {
        return mapper.createObjectNode().put("label", label)
                .put("before", before == null || before.isBlank() ? "未填写" : before)
                .put("after", after == null || after.isBlank() ? "未填写" : after);
    }

    /** 把一行差异追加进 content.diff（前端直接渲染 before → after）。 */
    static void diffRow(ObjectNode content, ObjectMapper mapper, String label, String before, String after) {
        content.withArray("diff").add(diffRow(mapper, label, before, after));
    }

    static Card card(ObjectMapper mapper) { return new Card(mapper); }

    /**
     * 卡片行构造器：写入时同时产出 preview（camelCase，供接口与测试断言）和 previewRows（中文标签，
     * 前端 AgentChatView 优先按 previewRows 渲染）。新接入的动作只要用 Card，就不必再改前端分支。
     */
    static final class Card {
        private final ObjectMapper mapper;
        private final ObjectNode preview;
        private final com.fasterxml.jackson.databind.node.ArrayNode rows;

        private Card(ObjectMapper mapper) {
            this.mapper = mapper;
            this.preview = mapper.createObjectNode();
            this.rows = mapper.createArrayNode();
        }

        Card text(String key, String label, String value) {
            if (value == null || value.isBlank()) return this;
            preview.put(key, value);
            rows.add(mapper.createObjectNode().put("label", label).put("value", value));
            return this;
        }

        Card time(String key, String label, String iso) { return text(key, label, readableTime(iso, null)); }

        ObjectNode content() {
            ObjectNode content = mapper.createObjectNode();
            content.set("preview", preview);
            if (!rows.isEmpty()) content.set("previewRows", rows);
            return content;
        }
    }

    static ObjectNode habitSchema(ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema, "name", "习惯名称，最长 120 字", null);
        ToolSchemas.enumProperty(schema, "frequency", "频率：DAILY 每天 / WEEKLY_N 每周 N 次 / MONTHLY_N 每月 N 次 / CUSTOM 指定星期",
                "DAILY", "WEEKLY_N", "MONTHLY_N", "CUSTOM");
        ToolSchemas.integerProperty(schema, "targetCount", "频率对应的目标次数（WEEKLY_N / MONTHLY_N 用），默认 1", 1, 1, 999);
        ToolSchemas.arrayProperty(schema, "customDays", "CUSTOM 频率下的星期，1=周一 … 7=周日",
                mapper.createObjectNode().put("type", "integer"), 1, 7);
        ToolSchemas.stringProperty(schema, "remindAt", "提醒时间 HH:mm；多个用逗号分隔，如 07:00,20:30", null);
        ToolSchemas.stringProperty(schema, "startDate", "开始日期 yyyy-MM-dd，默认今天", "date");
        ToolSchemas.stringProperty(schema, "groupKey", "分组名，最长 16 字；默认 other", null);
        return schema;
    }

    static ObjectNode countdownSchema(ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema, "title", "标题，最长 160 字", null);
        ToolSchemas.stringProperty(schema, "targetDate", "目标日期 yyyy-MM-dd（公历）", "date");
        ToolSchemas.stringProperty(schema, "groupId", "分组公开 ID；先用 countdown.list 或 countdown.groups.list 取得，不传用第一个分组", null);
        ToolSchemas.stringProperty(schema, "repeatRule",
                "重复规则：NONE/DAILY/WEEKLY/MONTHLY/YEARLY，或 CUSTOM:N 表示每隔 N 天（1-365）", null);
        ToolSchemas.booleanProperty(schema, "preciseSeconds", "是否按精确时刻显示");
        ToolSchemas.stringProperty(schema, "preciseTime", "精确时刻 HH:mm；给了就自动按精确时刻显示", null);
        ToolSchemas.enumProperty(schema, "unit", "展示单位", "DAY", "WEEK", "MONTH", "YEAR", "SECOND", "MINUTE", "HOUR");
        ToolSchemas.booleanProperty(schema, "pinned", "是否置顶");
        ToolSchemas.stringProperty(schema, "note", "备注，最长 1000 字", null);
        return schema;
    }

    static List<Integer> customDays(JsonNode input) {
        var days = new java.util.ArrayList<Integer>();
        if (!input.path("customDays").isArray()) return days;
        for (JsonNode node : input.path("customDays")) {
            if (!node.isInt()) continue;
            int day = node.asInt();
            if (day < 1 || day > 7) throw new IllegalArgumentException("星期必须在 1 到 7 之间");
            if (!days.contains(day)) days.add(day);
        }
        return days;
    }

    static List<Integer> intList(JsonNode node, String name) {
        var values = new java.util.ArrayList<Integer>();
        if (!node.path(name).isArray()) return values;
        for (JsonNode item : node.path(name)) if (item.isInt()) values.add(item.asInt());
        return values;
    }

    /** 提醒时间支持多个，用逗号分隔（如 07:00,20:30）；空串表示不提醒。 */
    static String remindTimes(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return "";
        for (String part : value.split(",")) {
            if (!part.trim().matches("([01]\\d|2[0-3]):[0-5]\\d"))
                throw new IllegalArgumentException("提醒时间必须形如 HH:mm，多个用逗号分隔");
        }
        return value;
    }

    static String habitGroupKey(String raw, String fallback) {
        String value = raw == null || raw.isBlank() ? fallback : raw.trim();
        if (!value.matches("[\\p{L}\\p{N}_-]{1,16}"))
            throw new IllegalArgumentException("分组名只能包含文字、数字、下划线和短横线，最长 16 个字符");
        return value;
    }

    static String habitFrequencyLabel(String frequency, int targetCount, List<Integer> days) {
        return switch (frequency == null ? "" : frequency) {
            case "DAILY" -> "每天";
            case "WEEKLY_N" -> "每周 " + targetCount + " 次";
            case "MONTHLY_N" -> "每月 " + targetCount + " 次";
            case "CUSTOM" -> "每周 " + days.stream().map(TaskToolSupport::weekdayLabel)
                    .collect(java.util.stream.Collectors.joining("、"));
            case "INTERVAL" -> "每隔 " + targetCount + " 天";
            default -> frequency;
        };
    }

    static String weekdayLabel(int day) {
        return switch (day) {
            case 1 -> "周一"; case 2 -> "周二"; case 3 -> "周三"; case 4 -> "周四";
            case 5 -> "周五"; case 6 -> "周六"; default -> "周日";
        };
    }

    static TaskEfficiencyModels.Countdown findCountdown(TaskEfficiencyService efficiency, String countdownId) {
        return efficiency.countdowns().stream().filter(item -> countdownId.equals(item.publicId()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("倒数日不存在：" + countdownId));
    }

    /** groupId 为空时落到第一个分组（与服务端「必须有一个分组」的约束一致）。 */
    static TaskEfficiencyModels.CountdownGroup resolveCountdownGroup(TaskEfficiencyService efficiency,
                                                                             String groupId) {
        var groups = efficiency.countdownGroups();
        if (groups.isEmpty()) throw new IllegalArgumentException("还没有倒数日分组，请先在站内创建一个");
        if (groupId == null || groupId.isBlank()) return groups.get(0);
        return groups.stream().filter(group -> groupId.equals(group.publicId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("倒数日分组不存在：" + groupId));
    }

    static String countdownGroupName(TaskEfficiencyService efficiency, String groupId) {
        if (groupId == null || groupId.isBlank()) return null;
        return efficiency.countdownGroups().stream().filter(group -> groupId.equals(group.publicId()))
                .map(TaskEfficiencyModels.CountdownGroup::name).findFirst().orElse(null);
    }

    static String countdownRepeatRule(String raw) {
        String value = raw == null || raw.isBlank() ? "NONE" : raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (value.matches("CUSTOM:\\d{1,3}")) {
            int every = Integer.parseInt(value.substring(7));
            if (every >= 1 && every <= 365) return value;
            throw new IllegalArgumentException("自定义重复间隔必须在 1 到 365 天之间");
        }
        if (!List.of("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY", "CUSTOM").contains(value))
            throw new IllegalArgumentException("repeatRule 不支持：" + raw);
        return value;
    }

    static String countdownRepeatLabel(String repeatRule) {
        if (repeatRule == null) return null;
        if (repeatRule.startsWith("CUSTOM:")) return "每 " + repeatRule.substring(7) + " 天";
        return switch (repeatRule) {
            case "NONE" -> "不重复"; case "DAILY" -> "每天"; case "WEEKLY" -> "每周";
            case "MONTHLY" -> "每月"; case "YEARLY" -> "每年"; default -> repeatRule;
        };
    }

    static String countdownClock(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return "";
        if (!value.matches("([01]\\d|2[0-3]):[0-5]\\d")) throw new IllegalArgumentException("精确时刻必须形如 HH:mm");
        return value;
    }

    static String countdownUnit(String raw) {
        String value = raw == null || raw.isBlank() ? "DAY" : raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (!List.of("DAY", "WEEK", "MONTH", "YEAR", "SECOND", "MINUTE", "HOUR").contains(value))
            throw new IllegalArgumentException("展示单位不支持：" + raw);
        return value;
    }

    static String countdownInterval(LocalDate target, ZoneId zone) {
        long days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(zone), target);
        if (days == 0) return "就是今天";
        return days > 0 ? "还有 " + days + " 天" : "已过 " + (-days) + " 天";
    }

    static TaskEfficiencyModels.Habit findHabit(TaskEfficiencyService efficiency, String habitId) {
        for (var habit : efficiency.habits(false)) if (habitId.equals(habit.publicId())) return habit;
        for (var habit : efficiency.habits(true)) if (habitId.equals(habit.publicId())) return habit;
        throw new IllegalArgumentException("习惯不存在：" + habitId);
    }

    static String joined(List<String> values) {
        if (values.isEmpty()) return null;
        return String.join("、", values.subList(0, Math.min(5, values.size())))
                + (values.size() > 5 ? " 等 " + values.size() + " 个" : "");
    }

    static DomainTool commit(String name, String prepareName, ToolRisk risk, PendingActionService actions,
                              CurrentUserResolver currentUser, ObjectMapper mapper, Committer committer) {
        ObjectNode schema=ToolSchemas.object(mapper);ToolSchemas.stringProperty(schema,"actionId","已批准 action ID",null);ToolSchemas.required(schema,"actionId");
        ToolDefinition definition=definition(name,"提交已批准操作；一个 action 只执行一次。",risk,schema);
        return new DomainTool(){public ToolDefinition definition(){return definition;} @Transactional public ToolResult execute(JsonNode input){
            String actionId=ToolInputs.requiredText(input,"actionId");long user=currentUser.id();PendingAction action=actions.getForUser(actionId,user);
            if(!prepareName.equals(action.toolName()))throw new IllegalArgumentException("action 与当前工具不匹配");
            if(action.status()==ActionStatus.COMPLETED)return ToolResult.completed("任务操作已完成（幂等重放）",mapper.createObjectNode().put("actionId",actionId).put("replayed",true));
            try{actions.beginCommit(actionId,user);JsonNode snapshot=mapper.readTree(action.inputSnapshot());Object result=committer.commit(snapshot,actionId);actions.transition(actionId,user,ActionStatus.COMPLETED);return ToolResult.completed("任务操作已完成",mapper.valueToTree(result));}
            catch(RuntimeException exception){markFailed(actions,actionId,user);return ToolResult.failed(exception.getMessage(),mapper.createObjectNode().put("actionId",actionId),actionId);}
            catch(Exception exception){markFailed(actions,actionId,user);return ToolResult.failed("无法读取 action 参数",mapper.createObjectNode().put("actionId",actionId),actionId);}}};
    }

    /**
     * beginCommit 之前就失败时 action 还停在待确认，直接 transition 会抛「不允许的状态转换」，
     * 把真正的失败原因盖掉。这里让状态流转尽力而为，错误信息必须保留。
     */
    static void markFailed(PendingActionService actions, String actionId, long userId) {
        try { actions.transition(actionId, userId, ActionStatus.FAILED); } catch (RuntimeException ignored) { }
    }

    static ToolDefinition definition(String name,String description,ToolRisk risk,ObjectNode schema){return new ToolDefinition(name,1,description,risk,Set.of(risk==ToolRisk.R1?"task:read":"task:write"),schema);}
    static ObjectNode idSchema(ObjectMapper mapper){ObjectNode schema=ToolSchemas.object(mapper);ToolSchemas.stringProperty(schema,"taskId","任务公开 ID",null);ToolSchemas.required(schema,"taskId");return schema;}
    static ObjectNode taskSchema(ObjectMapper mapper){
        ObjectNode schema=ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema,"title","任务标题",null);
        ToolSchemas.stringProperty(schema,"description","任务描述",null);
        ToolSchemas.stringProperty(schema,"listId","清单公开 ID",null);
        ToolSchemas.enumProperty(schema,"priority","优先级","NONE","LOW","MEDIUM","HIGH");
        ToolSchemas.stringProperty(schema,"startAt","开始时间 ISO-8601","date-time");
        ToolSchemas.stringProperty(schema,"dueAt","到期时间 ISO-8601","date-time");
        ToolSchemas.booleanProperty(schema,"allDay","是否全天");
        ToolSchemas.stringProperty(schema,"timezone","IANA 时区",null);
        ToolSchemas.stringProperty(schema,"rrule","重复规则 RRULE",null);
        ToolSchemas.enumProperty(schema,"recurrenceAnchor","重复基准","DUE_DATE","COMPLETION_DATE");
        ToolSchemas.integerProperty(schema,"durationMinutes","预计时长（分钟）",30,0,1440);
        ToolSchemas.stringProperty(schema,"parentId","父任务公开 ID；填了就是创建子任务，子任务必须与父任务同清单",null);
        ToolSchemas.arrayProperty(schema,"tagIds","标签公开 ID 列表；先用 task.tags.list 取得真实 ID",mapper.createObjectNode().put("type","string"),0,20);
        ToolSchemas.arrayProperty(schema,"checklist","检查项列表；提供时整体替换原检查项",checklistSchema(mapper),0,50);
        ToolSchemas.objectProperty(schema,"reminder","新增一条站内提醒；只做新增，不覆盖已有提醒。RELATIVE 按到期时间提前 N 分钟，ABSOLUTE 直接给时刻",reminderSchema(mapper));
        return schema;
    }

    static ObjectNode checklistSchema(ObjectMapper mapper){
        ObjectNode item=mapper.createObjectNode().put("type","object");
        ObjectNode properties=item.putObject("properties");
        properties.putObject("title").put("type","string").put("description","检查项内容");
        properties.putObject("completed").put("type","boolean").put("description","是否已完成");
        return ToolSchemas.required(item,"title");
    }

    /** 新增提醒：RELATIVE 按到期时间提前 N 分钟，ABSOLUTE 直接给时刻。 */
    static ObjectNode reminderSchema(ObjectMapper mapper){
        ObjectNode reminder=mapper.createObjectNode().put("type","object")
                .put("description","新增一条站内提醒；只做新增，不覆盖已有提醒");
        ObjectNode properties=reminder.putObject("properties");
        properties.putObject("kind").put("type","string").put("description","RELATIVE 相对到期时间 / ABSOLUTE 绝对时间");
        properties.putObject("offsetMinutes").put("type","integer").put("description","RELATIVE 时提前的分钟数，0-10080");
        properties.putObject("remindAt").put("type","string").put("description","ABSOLUTE 时的提醒时刻 ISO-8601");
        properties.putObject("dailyUntilDone").put("type","boolean").put("description","完成后是否停止每日重复提醒");
        return reminder;
    }

    static List<String> stringList(JsonNode value,String name){
        if(!value.path(name).isArray())return List.of();
        var values=new java.util.ArrayList<String>();
        value.path(name).forEach(item->{String text=item.asText("");if(!text.isBlank())values.add(text);});
        return values;
    }

    static List<TaskModels.ChecklistCommand> checklist(JsonNode value){
        if(!value.path("checklist").isArray())return List.of();
        var items=new java.util.ArrayList<TaskModels.ChecklistCommand>();
        int order=0;
        for(JsonNode item:value.path("checklist")){
            String title=item.path("title").asText("").trim();
            if(title.isEmpty())continue;
            items.add(new TaskModels.ChecklistCommand(null,title,item.path("completed").asBoolean(false),order++));
        }
        return items;
    }

    static TaskModels.TaskCommand command(JsonNode value){
        return new TaskModels.TaskCommand(text(value,"listId"),ToolInputs.requiredText(value,"title"),
                text(value,"description"),text(value,"priority"),text(value,"startAt"),text(value,"dueAt"),
                value.path("allDay").asBoolean(false),text(value,"timezone"),
                value.path("durationMinutes").isInt()?value.path("durationMinutes").asInt():null,
                text(value,"parentId"),stringList(value,"tagIds"),checklist(value),
                text(value,"rrule"),text(value,"recurrenceAnchor"));
    }
    static String text(JsonNode node,String name){String value=ToolInputs.optionalText(node,name);return value==null?null:value;}
    /**
     * 区分「没传」与「传了空串」：没传返回 null（保持原值），传了空串返回 ""（清空该字段）。
     * 更新类 commit 必须用它，否则「清空提醒/备注/解除关联」会被 optionalText 的 trim-空→null 吞掉。
     */
    static String raw(JsonNode node,String name){
        if(!node.has(name)||node.get(name).isNull())return null;
        return node.path(name).asText();
    }
    static int integer(JsonNode node,String name,int fallback){return node.path(name).isInt()?node.path(name).asInt():fallback;}
    static void copy(JsonNode from,ObjectNode to,String...names){for(String name:names)if(from.hasNonNull(name))to.put(name,from.path(name).asText());}
    /** 数组/对象字段必须整节点拷贝，用 put 会把它们变成字符串。 */
    static void copyRaw(JsonNode from,ObjectNode to,String...names){for(String name:names)if(from.hasNonNull(name))to.set(name,from.get(name));}
    @FunctionalInterface interface Reader{Object read(JsonNode input);}
    @FunctionalInterface interface Normalizer{ObjectNode normalize(JsonNode input);}
    @FunctionalInterface interface Presenter{Presentation present(ObjectNode normalized);}
    /** 卡片标题（人类可读）+ 结构化预览内容（actionType/preview/diff 由前端按域渲染）。 */
    record Presentation(String summary,ObjectNode content){}
    @FunctionalInterface interface Committer{Object commit(JsonNode snapshot,String actionId);}
}
