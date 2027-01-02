package com.salarytracker.task;

import com.salarytracker.identity.CurrentUserResolver;
import com.salarytracker.platform.ConflictException;
import com.salarytracker.platform.NotFoundException;
import com.salarytracker.push.PushContent;
import com.salarytracker.push.PushService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class TaskReminderService {
    private final JdbcTemplate jdbc;
    private final CurrentUserResolver currentUser;
    private final TaskInboxStream stream;
    private final PushService push;
    private final TransactionTemplate transactions;

    @Autowired
    public TaskReminderService(JdbcTemplate jdbc, CurrentUserResolver currentUser, TaskInboxStream stream,
                               PushService push, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.stream = stream;
        this.push = push;
        this.transactions = transactionManager == null ? null : new TransactionTemplate(transactionManager);
    }

    public TaskReminderService(JdbcTemplate jdbc, CurrentUserResolver currentUser, TaskInboxStream stream, PushService push) {
        this(jdbc, currentUser, stream, push,
                jdbc.getDataSource() == null ? null : new DataSourceTransactionManager(jdbc.getDataSource()));
    }

    public List<TaskModels.Reminder> list(String taskPublicId) {
        return jdbc.query("SELECT r.public_id,t.public_id task_public_id,r.kind,r.offset_minutes,r.remind_at,r.channel," +
                        "r.sent_at,r.daily_until_done,r.revision FROM task_reminder r JOIN task t ON t.id=r.task_id " +
                        "WHERE t.public_id=? AND r.user_id=? AND r.cancelled_at IS NULL ORDER BY r.remind_at,r.id",
                (row, number) -> reminder(row), uuid(taskPublicId), currentUser.id());
    }

    @Transactional
    public TaskModels.Reminder create(String taskPublicId, TaskModels.ReminderCommand command) {
        long userId = currentUser.id();
        TaskRef task = task(userId, taskPublicId);
        Values values = values(command, task, null);
        String publicId = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO task_reminder(public_id,user_id,task_id,kind,offset_minutes,remind_at,channel,daily_until_done) " +
                        "VALUES(?,?,?,?,?,?,?,?)", publicId, userId, task.id(), values.kind(), values.offsetMinutes(),
                Timestamp.from(values.remindAt()), values.channel(), values.daily());
        return get(userId, publicId);
    }

    @Transactional
    public TaskModels.Reminder update(String taskPublicId, String publicId, TaskModels.ReminderCommand command, long revision) {
        long userId = currentUser.id();
        TaskRef task = task(userId, taskPublicId);
        TaskModels.Reminder before = get(userId, publicId);
        if (!before.taskId().equals(taskPublicId)) throw new NotFoundException("任务提醒不存在");
        Values values = values(command, task, before);
        int changed = jdbc.update("UPDATE task_reminder SET kind=?,offset_minutes=?,remind_at=?,channel=?,daily_until_done=?," +
                        "sent_at=NULL,cancelled_at=NULL,revision=revision+1 WHERE public_id=? AND user_id=? AND revision=?",
                values.kind(), values.offsetMinutes(), Timestamp.from(values.remindAt()), values.channel(), values.daily(),
                uuid(publicId), userId, revision);
        if (changed == 0) throw new ConflictException("提醒版本已变化", before.revision());
        // 改期后清理对应日期的已触发去重记录，否则会被 task_reminder_fire 唯一键静默吞掉
        LocalDate newFireDate = values.remindAt().atZone(safeZone(task.timezone())).toLocalDate();
        jdbc.update("DELETE f FROM task_reminder_fire f JOIN task_reminder r ON r.id=f.reminder_id " +
                        "WHERE r.public_id=? AND f.user_id=? AND f.fire_date=?",
                uuid(publicId), userId, newFireDate);
        return get(userId, publicId);
    }

    @Transactional
    public void delete(String taskPublicId, String publicId, long revision) {
        long userId = currentUser.id();
        TaskModels.Reminder before = get(userId, publicId);
        if (!before.taskId().equals(taskPublicId)) throw new NotFoundException("任务提醒不存在");
        if (before.revision() != revision) throw new ConflictException("提醒版本已变化", before.revision());
        int changed = jdbc.update("UPDATE task_reminder r JOIN task t ON t.id=r.task_id SET r.cancelled_at=CURRENT_TIMESTAMP(3)," +
                        "r.revision=r.revision+1 WHERE r.public_id=? AND t.public_id=? AND r.user_id=? AND r.revision=?",
                uuid(publicId), uuid(taskPublicId), userId, revision);
        if (changed == 0) throw new ConflictException("提醒版本已变化", before.revision());
    }

    public TaskModels.InboxPage inbox(boolean unreadOnly, int page, int size) {
        int safePage = Math.max(0, page), safeSize = Math.min(100, Math.max(1, size));
        String where = " FROM task_inbox_message m LEFT JOIN task t ON t.id=m.task_id WHERE m.user_id=? AND " +
                "(m.expires_at IS NULL OR m.expires_at>CURRENT_TIMESTAMP(3))" + (unreadOnly ? " AND m.read_at IS NULL" : "");
        long total = jdbc.queryForObject("SELECT COUNT(*)" + where, Long.class, currentUser.id());
        List<TaskModels.InboxMessage> items = jdbc.query("SELECT m.public_id,m.category,m.type,m.title,m.body,m.level," +
                        "t.public_id task_public_id,m.deep_link,m.read_at,m.created_at" + where +
                        " ORDER BY m.created_at DESC,m.id DESC LIMIT ? OFFSET ?", (row, number) -> message(row),
                currentUser.id(), safeSize, safePage * safeSize);
        return new TaskModels.InboxPage(items, safePage, safeSize, total);
    }

    public TaskModels.InboxUnread unread() {
        long unread = jdbc.queryForObject("SELECT COUNT(*) FROM task_inbox_message WHERE user_id=? AND read_at IS NULL " +
                "AND (expires_at IS NULL OR expires_at>CURRENT_TIMESTAMP(3))", Long.class, currentUser.id());
        long overdue = jdbc.queryForObject("SELECT COUNT(*) FROM task t JOIN task_list l ON l.id=t.list_id " +
                "WHERE t.user_id=? AND t.deleted=FALSE AND l.deleted=FALSE AND t.status='OPEN' " +
                "AND t.due_at<CURRENT_TIMESTAMP(3)", Long.class, currentUser.id());
        return new TaskModels.InboxUnread(unread, overdue);
    }

    public SseEmitter stream() { return stream.connect(currentUser.id()); }

    @Transactional
    public TaskModels.InboxUnread read(TaskModels.InboxReadCommand command) {
        long userId = currentUser.id();
        if (command != null && Boolean.TRUE.equals(command.all())) {
            jdbc.update("UPDATE task_inbox_message SET read_at=COALESCE(read_at,CURRENT_TIMESTAMP(3)) WHERE user_id=?", userId);
        } else if (command != null && command.ids() != null) {
            for (String id : command.ids()) jdbc.update("UPDATE task_inbox_message SET read_at=COALESCE(read_at,CURRENT_TIMESTAMP(3)) " +
                    "WHERE public_id=? AND user_id=?", uuid(id), userId);
        }
        return unread();
    }

    @Transactional
    public long clearRead() {
        return jdbc.update("DELETE FROM task_inbox_message WHERE user_id=? AND read_at IS NOT NULL", currentUser.id());
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 5000)
    @SchedulerLock(name = "taskReminderScan", lockAtMostFor = "PT25S", lockAtLeastFor = "PT1S")
    public void scan() {
        List<Long> ids = jdbc.query("SELECT r.id FROM task_reminder r JOIN task t ON t.id=r.task_id " +
                "JOIN task_list l ON l.id=t.list_id " +
                "WHERE r.pending_remind_at<=TIMESTAMPADD(SECOND,30,CURRENT_TIMESTAMP(3)) " +
                "AND t.deleted=FALSE AND l.deleted=FALSE AND t.status='OPEN'",
                (row, number) -> row.getLong(1));
        for (Long id : ids) fire(id);
    }

    /** 检查项级提醒：扫描到点且未触发的检查项，写入站内消息并标记已触发 */
    @Scheduled(fixedDelay = 30000, initialDelay = 12000)
    @SchedulerLock(name = "taskChecklistReminderScan", lockAtMostFor = "PT25S", lockAtLeastFor = "PT1S")
    public void scanChecklist() {
        List<Long> ids = jdbc.query("SELECT c.id FROM task_checklist_item c JOIN task t ON t.id=c.task_id " +
                        "JOIN task_list l ON l.id=t.list_id " +
                        "WHERE c.fired_at IS NULL AND c.deleted=FALSE AND c.remind_at<=CURRENT_TIMESTAMP(3) " +
                        "AND t.deleted=FALSE AND l.deleted=FALSE AND t.status='OPEN'",
                (row, number) -> row.getLong(1));
        for (Long id : ids) fireChecklist(id);
    }

    public void fireChecklist(long checklistId) {
        ChecklistFired fired = executeInTx(() -> {
            List<Object[]> rows = jdbc.query("SELECT c.id,c.user_id,c.title,c.remind_at,t.id task_id,t.public_id task_public_id,t.title task_title " +
                            "FROM task_checklist_item c JOIN task t ON t.id=c.task_id JOIN task_list l ON l.id=t.list_id " +
                            "WHERE c.id=? AND c.fired_at IS NULL AND c.deleted=FALSE AND t.deleted=FALSE AND l.deleted=FALSE FOR UPDATE",
                    (row, number) -> new Object[]{row.getLong("id"), row.getLong("user_id"), row.getString("title"),
                            row.getTimestamp("remind_at"), row.getLong("task_id"), row.getString("task_public_id"),
                            row.getString("task_title")}, checklistId);
            if (rows.isEmpty()) return null;
            Object[] ref = rows.get(0);
            int claimed = jdbc.update("UPDATE task_checklist_item SET fired_at=CURRENT_TIMESTAMP(3),revision=revision+1 " +
                    "WHERE id=? AND fired_at IS NULL", (Long) ref[0]);
            if (claimed == 0) return null;
            long userId = (Long) ref[1];
            String itemTitle = (String) ref[2];
            Timestamp remindAtTs = (Timestamp) ref[3];
            long taskId = (Long) ref[4];
            String taskPublicId = (String) ref[5];
            String taskTitle = (String) ref[6];
            String messageId = UUID.randomUUID().toString();
            String dedupe = "checklist-reminder:" + checklistId + ":" + (remindAtTs == null ? "0" : remindAtTs.toInstant().toEpochMilli());
            jdbc.update("INSERT IGNORE INTO task_inbox_message(public_id,user_id,category,type,title,body,level,task_id,deep_link,dedupe_key,expires_at) " +
                            "VALUES(?,?,'REMINDER','CHECKLIST_DUE',?,?,'INFO',?,?,?,TIMESTAMPADD(DAY,90,CURRENT_TIMESTAMP(3)))",
                    messageId, userId, taskTitle, itemTitle, taskId, "/tasks/all?task=" + taskPublicId, dedupe);
            jdbc.update("INSERT INTO task_activity(public_id,user_id,task_id,event_type,summary) VALUES(?,?,?,?,?)",
                    UUID.randomUUID().toString(), userId, taskId, "CHECKLIST_REMINDER", "触发了检查项提醒：" + itemTitle);
            List<TaskModels.InboxMessage> message = jdbc.query("SELECT m.public_id,m.category,m.type,m.title,m.body,m.level,t.public_id task_public_id," +
                    "m.deep_link,m.read_at,m.created_at FROM task_inbox_message m LEFT JOIN task t ON t.id=m.task_id " +
                    "WHERE m.user_id=? AND m.dedupe_key=?", (row, number) -> message(row), userId, dedupe);
            return new ChecklistFired(userId, taskPublicId, itemTitle, brief(taskId),
                    message.isEmpty() ? null : message.get(0));
        });
        if (fired == null) return;
        if (fired.inboxMessage() != null) stream.publish(fired.userId(), fired.inboxMessage());
        push.dispatch(fired.userId(), "CHECKLIST_REMINDER",
                PushContent.checklist(fired.notice(), fired.itemTitle(), fired.taskPublicId()));
    }

    public void fire(long reminderId) {
        TaskFired fired = executeInTx(() -> {
            List<FireRef> rows = jdbc.query("SELECT r.id,r.user_id,r.channel,r.remind_at,r.daily_until_done,t.id task_id," +
                            "t.public_id task_public_id,t.title,t.timezone FROM task_reminder r JOIN task t ON t.id=r.task_id " +
                            "JOIN task_list l ON l.id=t.list_id " +
                            "WHERE r.id=? AND r.cancelled_at IS NULL AND t.deleted=FALSE AND l.deleted=FALSE AND t.status='OPEN' FOR UPDATE",
                    (row, number) -> new FireRef(row.getLong("id"), row.getLong("user_id"), row.getString("channel"),
                            row.getTimestamp("remind_at").toInstant(), row.getBoolean("daily_until_done"), row.getLong("task_id"),
                            row.getString("task_public_id"), row.getString("title"), row.getString("timezone")), reminderId);
            if (rows.isEmpty()) return null;
            FireRef ref = rows.get(0);
            ZoneId zone = safeZone(ref.timezone());
            LocalDate fireDate = ref.remindAt().atZone(zone).toLocalDate();
            int inserted = jdbc.update("INSERT IGNORE INTO task_reminder_fire(reminder_id,user_id,fire_date,channel,result) VALUES(?,?,?,?,?)",
                    ref.id(), ref.userId(), fireDate, ref.channel(), "SENT");
            if (inserted == 0) return null;
            String messageId = UUID.randomUUID().toString();
            String dedupe = "task-reminder:" + ref.id() + ":" + fireDate;
            jdbc.update("INSERT IGNORE INTO task_inbox_message(public_id,user_id,category,type,title,body,level,task_id,deep_link,dedupe_key,expires_at) " +
                            "VALUES(?,?,'REMINDER','TASK_DUE',?,?,'INFO',?,?,?,TIMESTAMPADD(DAY,90,CURRENT_TIMESTAMP(3)))",
                    messageId, ref.userId(), ref.title(), "任务提醒", ref.taskId(), "/tasks/all?task=" + ref.taskPublicId(), dedupe);
            if (ref.daily()) {
                Instant nextRemindAt = nextDailyRemindAt(ref.remindAt(), zone, Instant.now());
                jdbc.update("UPDATE task_reminder SET sent_at=CURRENT_TIMESTAMP(3),remind_at=?,revision=revision+1 WHERE id=?",
                        Timestamp.from(nextRemindAt), ref.id());
            } else {
                jdbc.update("UPDATE task_reminder SET sent_at=CURRENT_TIMESTAMP(3),revision=revision+1 WHERE id=?", ref.id());
            }
            jdbc.update("INSERT INTO task_activity(public_id,user_id,task_id,event_type,summary) VALUES(?,?,?,?,?)",
                    UUID.randomUUID().toString(), ref.userId(), ref.taskId(), "REMINDER_FIRED", "触发了任务提醒");
            List<TaskModels.InboxMessage> message = jdbc.query("SELECT m.public_id,m.category,m.type,m.title,m.body,m.level,t.public_id task_public_id," +
                    "m.deep_link,m.read_at,m.created_at FROM task_inbox_message m LEFT JOIN task t ON t.id=m.task_id " +
                    "WHERE m.user_id=? AND m.dedupe_key=?", (row, number) -> message(row), ref.userId(), dedupe);
            return new TaskFired(ref.userId(), ref.taskPublicId(), brief(ref.taskId()).withDaily(ref.daily()),
                    message.isEmpty() ? null : message.get(0));
        });
        if (fired == null) return;
        if (fired.inboxMessage() != null) stream.publish(fired.userId(), fired.inboxMessage());
        push.dispatch(fired.userId(), "TASK_REMINDER", PushContent.task(fired.notice(), fired.taskPublicId()));
    }

    private <T> T executeInTx(java.util.function.Supplier<T> action) {
        return transactions == null ? action.get() : transactions.execute(status -> action.get());
    }

    private static ZoneId safeZone(String raw) {
        try {
            return raw == null || raw.isBlank() ? ZoneId.of("Asia/Shanghai") : ZoneId.of(raw);
        } catch (Exception ignored) {
            return ZoneId.of("Asia/Shanghai");
        }
    }

    /** 按任务本地时区推进下一次每日提醒，同时跨过停机期间积压的多天，避免补发风暴与夏令时漂移。 */
    private static Instant nextDailyRemindAt(Instant current, ZoneId zone, Instant now) {
        java.time.ZonedDateTime candidate = current.atZone(zone).plusDays(1);
        while (!candidate.toInstant().isAfter(now)) {
            candidate = candidate.plusDays(1);
        }
        return candidate.toInstant();
    }

    private record ChecklistFired(long userId, String taskPublicId, String itemTitle, PushContent.TaskNotice notice,
                                  TaskModels.InboxMessage inboxMessage) {
    }

    private record TaskFired(long userId, String taskPublicId, PushContent.TaskNotice notice,
                             TaskModels.InboxMessage inboxMessage) {
    }

    /**
     * 推送卡片要展示「什么任务、在哪个清单、几点截止、检查项还差几个、描述讲了什么」，
     * 这里一次查齐；检查项明细再补一条轻量查询（最多 3 条未完成）。
     */
    private PushContent.TaskNotice brief(long taskId) {
        List<PushContent.TaskNotice> rows = jdbc.query("SELECT t.title,t.priority,t.due_at,t.all_day,t.timezone,t.description," +
                        "l.name list_name," +
                        "(SELECT COUNT(*) FROM task_checklist_item c WHERE c.task_id=t.id AND c.deleted=FALSE) checklist_total," +
                        "(SELECT COUNT(*) FROM task_checklist_item c WHERE c.task_id=t.id AND c.deleted=FALSE AND c.completed=TRUE) checklist_done," +
                        "(SELECT GROUP_CONCAT(g.name ORDER BY g.sort_order,g.id SEPARATOR '/') FROM task_tag_link k " +
                        " JOIN task_tag g ON g.id=k.tag_id WHERE k.task_id=t.id) tags " +
                        "FROM task t LEFT JOIN task_list l ON l.id=t.list_id WHERE t.id=?",
                (row, number) -> new PushContent.TaskNotice(row.getString("title"), row.getString("list_name"),
                        row.getString("priority"),
                        row.getTimestamp("due_at") == null ? null : row.getTimestamp("due_at").toInstant(),
                        row.getBoolean("all_day"), row.getString("timezone"), row.getString("description"),
                        row.getInt("checklist_total"), row.getInt("checklist_done"),
                        List.of(), splitTags(row.getString("tags")), false, null), taskId);
        if (rows.isEmpty()) {
            return new PushContent.TaskNotice("任务", null, null, null, false, null, null, 0, 0, List.of(), List.of(), false, null);
        }
        PushContent.TaskNotice base = rows.get(0);
        if (base.checklistTotal() == 0) return base;
        List<String> pending = jdbc.query("SELECT title FROM task_checklist_item WHERE task_id=? AND deleted=FALSE " +
                        "AND completed=FALSE ORDER BY sort_order,id LIMIT 3",
                (row, number) -> row.getString(1), taskId);
        return new PushContent.TaskNotice(base.title(), base.listName(), base.priority(), base.dueAt(), base.allDay(),
                base.timezone(), base.description(), base.checklistTotal(), base.checklistDone(), pending, base.tags(),
                base.daily(), base.remindAt());
    }

    private List<String> splitTags(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return List.of(raw.split("/"));
    }

    private TaskModels.Reminder get(long userId, String publicId) {
        List<TaskModels.Reminder> rows = jdbc.query("SELECT r.public_id,t.public_id task_public_id,r.kind,r.offset_minutes,r.remind_at," +
                        "r.channel,r.sent_at,r.daily_until_done,r.revision FROM task_reminder r JOIN task t ON t.id=r.task_id " +
                        "WHERE r.public_id=? AND r.user_id=? AND r.cancelled_at IS NULL", (row, number) -> reminder(row), uuid(publicId), userId);
        if (rows.isEmpty()) throw new NotFoundException("任务提醒不存在");
        return rows.get(0);
    }

    private Values values(TaskModels.ReminderCommand command, TaskRef task, TaskModels.Reminder before) {
        if (command == null) throw new IllegalArgumentException("提醒内容不能为空");
        String kind = value(command.kind(), before == null ? null : before.kind(), List.of("RELATIVE", "ABSOLUTE"), "kind");
        String channel = value(command.channel(), before == null ? "IN_APP" : before.channel(), List.of("IN_APP"), "channel");
        Integer offset = command.offsetMinutes() == null && before != null ? before.offsetMinutes() : command.offsetMinutes();
        Instant remindAt;
        if ("RELATIVE".equals(kind)) {
            if (task.dueAt() == null) throw new IllegalArgumentException("相对提醒要求任务设置到期时间");
            if (offset == null || offset < 0 || offset > 525600) throw new IllegalArgumentException("offsetMinutes 无效");
            remindAt = task.dueAt().minusSeconds(offset * 60L);
        } else {
            offset = null;
            String raw = command.remindAt() == null && before != null ? before.remindAt() : command.remindAt();
            try { remindAt = Instant.parse(raw); } catch (Exception exception) { throw new IllegalArgumentException("remindAt 无效"); }
        }
        return new Values(kind, offset, remindAt, channel, command.dailyUntilDone() != null
                ? command.dailyUntilDone() : before != null && before.dailyUntilDone());
    }

    private TaskRef task(long userId, String publicId) {
        List<TaskRef> rows = jdbc.query("SELECT id,due_at,timezone FROM task WHERE public_id=? AND user_id=? AND deleted=FALSE",
                (row, number) -> new TaskRef(row.getLong(1),
                        row.getTimestamp(2) == null ? null : row.getTimestamp(2).toInstant(),
                        row.getString(3)),
                uuid(publicId), userId);
        if (rows.isEmpty()) throw new NotFoundException("任务不存在");
        return rows.get(0);
    }

    private TaskModels.Reminder reminder(ResultSet row) throws SQLException {
        Timestamp sent = row.getTimestamp("sent_at");
        return new TaskModels.Reminder(row.getString("public_id"), row.getString("task_public_id"), row.getString("kind"),
                (Integer) row.getObject("offset_minutes"), row.getTimestamp("remind_at").toInstant().toString(),
                row.getString("channel"), sent != null, sent == null ? null : sent.toInstant().toString(),
                row.getBoolean("daily_until_done"), row.getLong("revision"));
    }

    private TaskModels.InboxMessage message(ResultSet row) throws SQLException {
        Timestamp read = row.getTimestamp("read_at");
        return new TaskModels.InboxMessage(row.getString("public_id"), row.getString("category"), row.getString("type"),
                row.getString("title"), row.getString("body"), row.getString("level"), row.getString("task_public_id"),
                row.getString("deep_link"), read == null ? null : read.toInstant().toString(), row.getTimestamp("created_at").toInstant().toString());
    }

    private String value(String raw, String fallback, List<String> allowed, String field) {
        String normalized = raw == null || raw.isBlank() ? fallback : raw.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) throw new IllegalArgumentException(field + " 无效");
        return normalized;
    }

    private String uuid(String raw) { try { return UUID.fromString(raw).toString(); }
        catch (Exception exception) { throw new IllegalArgumentException("ID 必须是 UUID"); } }
    private record TaskRef(long id, Instant dueAt, String timezone) { }
    private record Values(String kind, Integer offsetMinutes, Instant remindAt, String channel, boolean daily) { }
    private record FireRef(long id, long userId, String channel, Instant remindAt, boolean daily, long taskId,
                           String taskPublicId, String title, String timezone) { }
}
