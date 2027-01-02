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
public class HabitToolsConfiguration {
    @Bean public DomainTool habitCheckinPrepareTool(TaskEfficiencyService efficiency, TaskService tasks,
                                                    PendingActionService actions, CurrentUserResolver currentUser,
                                                    ObjectMapper mapper) {
        ObjectNode schema=ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema,"habitId","习惯公开 ID；先用 habit.list 取得",null);
        ToolSchemas.stringProperty(schema,"date","打卡日期 yyyy-MM-dd，默认今天；不能早于习惯开始日期、不能是未来","date");
        ToolSchemas.enumProperty(schema,"status",
                "打卡状态：DONE 完成（默认）；SKIP 主动跳过（不断连击，不进完成率分母）；MISS 未完成（会断连击）；CLEAR 取消该日打卡（等价于没有记录，服务端不支持删除）",
                "DONE","SKIP","MISS","CLEAR");
        ToolSchemas.integerProperty(schema,"count","当天打卡次数，仅 DONE 有效，默认 1",1,1,999);
        ToolSchemas.integerProperty(schema,"amount","完成量，仅对按量习惯有效",0,0,999999);
        ToolSchemas.stringProperty(schema,"mood","心情，最长 16 字",null);
        ToolSchemas.stringProperty(schema,"note","心得，最长 500 字",null);
        ToolSchemas.stringProperty(schema,"skipReason","跳过原因，仅 SKIP 时保存",null);
        ToolSchemas.required(schema,"habitId");
        ToolDefinition definition=definition("habit.checkin.prepare",
                "给某个习惯打卡或改打卡状态并生成确认预览，不写入数据。取消打卡请用 status=CLEAR，不要尝试删除。",
                ToolRisk.R2,schema);
        return prepare(definition,actions,currentUser,mapper,input->{
            String habitId=ToolInputs.requiredText(input,"habitId");
            var habit=findHabit(efficiency,habitId);
            if(habit.archived()) throw new IllegalArgumentException("习惯「"+habit.name()+"」已归档，不能打卡");
            ZoneId zone=ZoneId.of(tasks.settings().timezone());
            LocalDate today=LocalDate.now(zone);
            String rawDate=text(input,"date");
            LocalDate date=rawDate==null?today:LocalDate.parse(rawDate);
            if(date.isAfter(today)) throw new IllegalArgumentException("不能给未来日期打卡");
            if(date.isBefore(LocalDate.parse(habit.startDate()))) throw new IllegalArgumentException("打卡日期不能早于习惯开始日期 "+habit.startDate());
            String status=text(input,"status")==null?"DONE":text(input,"status");
            ObjectNode normalized=mapper.createObjectNode().put("habitId",habitId).put("habitName",habit.name())
                    .put("date",date.toString()).put("status",status);
            copy(input,normalized,"mood","note","skipReason");
            copyRaw(input,normalized,"count","amount");
            return normalized;
        }, normalized -> {
            String status=text(normalized,"status");
            ObjectNode p=preview(mapper);
            row(p,"habit",text(normalized,"habitName"));
            row(p,"date",text(normalized,"date"));
            row(p,"status",checkinLabel(status));
            if("DONE".equals(status)){
                row(p,"count",normalized.path("count").isInt()?normalized.path("count").asInt()+" 次":null);
                row(p,"amount",normalized.path("amount").isInt()?String.valueOf(normalized.path("amount").asInt()):null);
            }
            row(p,"mood",text(normalized,"mood"));
            row(p,"note",text(normalized,"note"));
            row(p,"skipReason",text(normalized,"skipReason"));
            ObjectNode content=mapper.createObjectNode().set("preview",p);
            String summary=switch (status) {
                case "SKIP" -> "跳过打卡：" + text(normalized,"habitName");
                case "MISS" -> "记为未完成：" + text(normalized,"habitName");
                case "CLEAR" -> "取消打卡：" + text(normalized,"habitName");
                default -> "习惯打卡：" + text(normalized,"habitName") + "（" + text(normalized,"date") + "）";
            };
            return new Presentation(summary,content);
        });
    }

    @Bean public DomainTool habitCheckinCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                   CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("habit.checkin.commit","habit.checkin.prepare",ToolRisk.R2,actions,currentUser,mapper,
                (snapshot,actionId)->efficiency.checkin(ToolInputs.requiredText(snapshot,"habitId"),
                        new TaskEfficiencyModels.HabitCheckinCommand(text(snapshot,"date"),
                                snapshot.path("count").isInt()?snapshot.path("count").asInt():null,
                                text(snapshot,"status"),
                                snapshot.path("amount").isInt()?snapshot.path("amount").asInt():null,
                                text(snapshot,"mood"),text(snapshot,"note"),text(snapshot,"skipReason"))));
    }

    private static String checkinLabel(String status) {
        return switch (status == null ? "" : status) {
            case "DONE" -> "已完成"; case "SKIP" -> "跳过（不断连击）"; case "MISS" -> "未完成（断连击）";
            case "CLEAR" -> "取消打卡"; default -> status;
        };
    }

    /**
     * habits(boolean) 是「只看归档 / 只看未归档」，一次查不到，必须查两次才能区分「不存在」和「已归档」。
     */


    @Bean public DomainTool habitCreatePrepareTool(TaskEfficiencyService efficiency, TaskService tasks,
                                                   PendingActionService actions, CurrentUserResolver currentUser,
                                                   ObjectMapper mapper) {
        ObjectNode schema = habitSchema(mapper);
        ToolSchemas.required(schema, "name");
        ToolDefinition definition = definition("habit.create.prepare",
                "新建一个习惯并生成确认预览，不写入数据。frequency 默认 DAILY；CUSTOM 必须给 customDays（1=周一 … 7=周日）；"
                        + "WEEKLY_N / MONTHLY_N 用 targetCount 表示次数。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            String name = ToolInputs.requiredText(input, "name").trim();
            if (name.isEmpty()) throw new IllegalArgumentException("习惯名称不能为空");
            if (name.length() > 120) throw new IllegalArgumentException("习惯名称不能超过 120 字");
            String frequency = text(input, "frequency") == null ? "DAILY" : text(input, "frequency");
            List<Integer> days = customDays(input);
            if ("CUSTOM".equals(frequency) && days.isEmpty()) throw new IllegalArgumentException("自定义频率至少要选一天");
            int count = input.path("targetCount").isInt() ? input.path("targetCount").asInt() : 1;
            if (count < 1 || count > 999) throw new IllegalArgumentException("目标次数必须在 1 到 999 之间");
            String remindAt = remindTimes(text(input, "remindAt"));
            String startDate = text(input, "startDate") == null
                    ? LocalDate.now(ZoneId.of(tasks.settings().timezone())).toString()
                    : LocalDate.parse(text(input, "startDate")).toString();
            String groupKey = habitGroupKey(text(input, "groupKey"), "other");
            ObjectNode normalized = mapper.createObjectNode().put("name", name).put("frequency", frequency)
                    .put("targetCount", count).put("startDate", startDate).put("groupKey", groupKey)
                    .put("frequencyLabel", habitFrequencyLabel(frequency, count, days))
                    .put("remindAt", remindAt);
            normalized.set("customDays", mapper.valueToTree(days));
            return normalized;
        }, normalized -> {
            Card card = card(mapper)
                    .text("name", "习惯", text(normalized, "name"))
                    .text("frequency", "频率", text(normalized, "frequencyLabel"))
                    .text("targetCount", "目标次数", "WEEKLY_N".equals(text(normalized, "frequency"))
                            || "MONTHLY_N".equals(text(normalized, "frequency"))
                            ? normalized.path("targetCount").asInt() + " 次" : null)
                    .text("remindAt", "提醒", text(normalized, "remindAt"))
                    .text("startDate", "开始日期", text(normalized, "startDate"))
                    .text("groupKey", "分组", text(normalized, "groupKey"));
            return new Presentation("新建习惯：" + text(normalized, "name"), card.content());
        });
    }

    @Bean public DomainTool habitCreateCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("habit.create.commit", "habit.create.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> efficiency.createHabit(new TaskEfficiencyModels.HabitCommand(
                        text(snapshot, "name"), null, null, text(snapshot, "frequency"),
                        snapshot.path("targetCount").asInt(), intList(snapshot, "customDays"),
                        text(snapshot, "remindAt"), text(snapshot, "startDate"), false, 0,
                        text(snapshot, "groupKey"), null, null, null, null, null, null, null, null, null, null)));
    }

    @Bean public DomainTool habitUpdatePrepareTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = habitSchema(mapper);
        ToolSchemas.stringProperty(schema, "habitId", "习惯公开 ID；先用 habit.list 取得", null);
        ToolSchemas.required(schema, "habitId");
        ToolDefinition definition = definition("habit.update.prepare",
                "修改习惯的名称、频率、目标次数、提醒、开始日期或分组并生成确认预览，不写入数据。"
                        + "只传要改的字段，没传的保持原样；归档请到站内操作。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            String habitId = ToolInputs.requiredText(input, "habitId");
            var habit = findHabit(efficiency, habitId);
            var changed = new java.util.ArrayList<String>();
            ObjectNode normalized = mapper.createObjectNode().put("habitId", habit.publicId())
                    .put("revision", habit.revision()).put("habitName", habit.name());
            if (input.hasNonNull("name")) {
                String name = input.path("name").asText("").trim();
                if (name.isEmpty()) throw new IllegalArgumentException("习惯名称不能为空");
                if (name.length() > 120) throw new IllegalArgumentException("习惯名称不能超过 120 字");
                normalized.put("name", name);
                changed.add("name");
            }
            String frequency = text(input, "frequency");
            if (frequency != null) {
                normalized.put("frequency", frequency);
                if (!frequency.equals(habit.frequency())) changed.add("frequency");
            }
            if (input.path("targetCount").isInt()) {
                int count = input.path("targetCount").asInt();
                if (count < 1 || count > 999) throw new IllegalArgumentException("目标次数必须在 1 到 999 之间");
                normalized.put("targetCount", count);
                if (count != habit.targetCount()) changed.add("targetCount");
            }
            List<Integer> days = customDays(input);
            String effectiveFrequency = frequency == null ? habit.frequency() : frequency;
            if (!days.isEmpty()) {
                normalized.set("customDays", mapper.valueToTree(days));
                if (!days.equals(habit.customDays())) changed.add("customDays");
            }
            if ("CUSTOM".equals(effectiveFrequency)) {
                List<Integer> effectiveDays = days.isEmpty() ? habit.customDays() : days;
                if (effectiveDays.isEmpty()) throw new IllegalArgumentException("自定义频率至少要选一天");
            }
            if (input.hasNonNull("remindAt")) {
                String remindAt = remindTimes(input.path("remindAt").asText(""));
                normalized.put("remindAt", remindAt);
                if (!remindAt.equals(habit.remindAt() == null ? "" : habit.remindAt())) changed.add("remindAt");
            }
            if (input.hasNonNull("startDate")) {
                String startDate = LocalDate.parse(input.path("startDate").asText()).toString();
                normalized.put("startDate", startDate);
                if (!startDate.equals(habit.startDate())) changed.add("startDate");
            }
            if (input.hasNonNull("groupKey")) {
                String groupKey = habitGroupKey(input.path("groupKey").asText(""), habit.groupKey());
                normalized.put("groupKey", groupKey);
                if (!groupKey.equals(habit.groupKey())) changed.add("groupKey");
            }
            if (changed.isEmpty()) throw new IllegalArgumentException("没有要修改的字段");
            normalized.put("changedFields", String.join(",", changed));
            normalized.put("beforeName", habit.name());
            normalized.put("beforeFrequency", habitFrequencyLabel(habit.frequency(), habit.targetCount(), habit.customDays()));
            normalized.put("beforeTargetCount", habit.targetCount());
            normalized.put("beforeRemindAt", habit.remindAt() == null ? "" : habit.remindAt());
            normalized.put("beforeStartDate", habit.startDate());
            normalized.put("beforeGroupKey", habit.groupKey());
            int effectiveCount = normalized.path("targetCount").isInt() ? normalized.path("targetCount").asInt() : habit.targetCount();
            normalized.put("frequencyLabel", habitFrequencyLabel(effectiveFrequency, effectiveCount,
                    days.isEmpty() ? habit.customDays() : days));
            return normalized;
        }, normalized -> {
            ObjectNode content = mapper.createObjectNode();
            var changed = java.util.Arrays.asList(text(normalized, "changedFields").split(","));
            if (changed.contains("name"))
                diffRow(content, mapper, "名称", text(normalized, "beforeName"), text(normalized, "name"));
            if (changed.contains("frequency") || changed.contains("targetCount") || changed.contains("customDays"))
                diffRow(content, mapper, "频率", text(normalized, "beforeFrequency"),
                        text(normalized, "frequencyLabel"));
            if (changed.contains("remindAt"))
                diffRow(content, mapper, "提醒", text(normalized, "beforeRemindAt"), text(normalized, "remindAt"));
            if (changed.contains("startDate"))
                diffRow(content, mapper, "开始日期", text(normalized, "beforeStartDate"), text(normalized, "startDate"));
            if (changed.contains("groupKey"))
                diffRow(content, mapper, "分组", text(normalized, "beforeGroupKey"), text(normalized, "groupKey"));
            content.set("preview", mapper.createObjectNode().put("name", text(normalized, "habitName")));
            return new Presentation("修改习惯：" + text(normalized, "habitName"), content);
        });
    }

    @Bean public DomainTool habitUpdateCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("habit.update.commit", "habit.update.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> efficiency.updateHabit(ToolInputs.requiredText(snapshot, "habitId"),
                        new TaskEfficiencyModels.HabitCommand(text(snapshot, "name"), null, null,
                                text(snapshot, "frequency"),
                                snapshot.path("targetCount").isInt() ? snapshot.path("targetCount").asInt() : null,
                                snapshot.has("customDays") ? intList(snapshot, "customDays") : null,
                                raw(snapshot, "remindAt"), text(snapshot, "startDate"), null, null,
                                text(snapshot, "groupKey"), null, null, null, null, null, null, null, null, null, null),
                        String.valueOf(snapshot.path("revision").asLong())));
    }

    @Bean public DomainTool habitDeletePrepareTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                   CurrentUserResolver currentUser, ObjectMapper mapper) {
        ObjectNode schema = ToolSchemas.object(mapper);
        ToolSchemas.stringProperty(schema, "habitId", "要删除的习惯公开 ID；先用 habit.list 取得", null);
        ToolSchemas.required(schema, "habitId");
        ToolDefinition definition = definition("habit.delete.prepare",
                "删除一个习惯（软删除，打卡记录一并不可见）并生成确认预览，不修改数据。删了就找不回来，"
                        + "只是不想再打卡请考虑用 habit.update 或站内归档。", ToolRisk.R3, schema);
        return prepare(definition, actions, currentUser, mapper, input -> {
            var habit = findHabit(efficiency, ToolInputs.requiredText(input, "habitId"));
            var stats = efficiency.habitStats(habit.publicId(), null, null);
            return mapper.createObjectNode().put("habitId", habit.publicId()).put("revision", habit.revision())
                    .put("name", habit.name()).put("frequencyLabel",
                            habitFrequencyLabel(habit.frequency(), habit.targetCount(), habit.customDays()))
                    .put("groupKey", habit.groupKey()).put("totalCompleted", stats.totalCompleted())
                    .put("currentStreak", stats.currentStreak());
        }, normalized -> {
            Card card = card(mapper)
                    .text("name", "习惯", text(normalized, "name"))
                    .text("frequency", "频率", text(normalized, "frequencyLabel"))
                    .text("groupKey", "分组", text(normalized, "groupKey"))
                    .text("totalCompleted", "累计打卡", normalized.path("totalCompleted").asInt() + " 次")
                    .text("currentStreak", "当前连续", normalized.path("currentStreak").asInt() + " 天")
                    .text("hint", "影响", "删除后该习惯与它的打卡记录都不再显示，无法撤销");
            return new Presentation("删除习惯：" + text(normalized, "name"), card.content());
        });
    }

    @Bean public DomainTool habitDeleteCommitTool(TaskEfficiencyService efficiency, PendingActionService actions,
                                                  CurrentUserResolver currentUser, ObjectMapper mapper) {
        return commit("habit.delete.commit", "habit.delete.prepare", ToolRisk.R3, actions, currentUser, mapper,
                (snapshot, actionId) -> {
                    efficiency.deleteHabit(ToolInputs.requiredText(snapshot, "habitId"),
                            String.valueOf(snapshot.path("revision").asLong()));
                    return mapper.createObjectNode().put("habitId", snapshot.path("habitId").asText()).put("deleted", true);
                });
    }

}
