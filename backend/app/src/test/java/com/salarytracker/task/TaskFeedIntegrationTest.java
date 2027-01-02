package com.salarytracker.task;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.salarytracker.identity.CurrentUserResolver;
import com.salarytracker.platform.SecretCipher;
import com.salarytracker.push.PushService;
import com.salarytracker.integration.MySqlIntegrationTestSupport;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TaskFeedIntegrationTest extends MySqlIntegrationTestSupport {
    @Test
    void feedStoresOnlyHashAndRotationRevokesOldTokenImmediately() {
        long userId = createUser();
        CurrentUserResolver resolver = mock(CurrentUserResolver.class);
        when(resolver.id()).thenReturn(userId);
        TaskService tasks = new TaskService(jdbc, resolver, new TaskChangeLog(jdbc, new ObjectMapper().findAndRegisterModules()));
        var list = tasks.createList(new TaskModels.TaskListCommand("订阅", null, null, 1, false), "feed-list");
        var task = tasks.create(new TaskModels.TaskCommand(list.publicId(), "公开标题", "私密描述", "HIGH", null,
                Instant.now().plusSeconds(3600).toString(), false, "Asia/Shanghai", null), "feed-task");
        TaskReminderService reminders = new TaskReminderService(jdbc, resolver, new TaskInboxStream(), mock(PushService.class));
        reminders.create(task.publicId(), new TaskModels.ReminderCommand("RELATIVE", 30, null, "IN_APP", false));
        TaskFeedService feeds = new TaskFeedService(jdbc, resolver,
                new SecretCipher("salary-tracker-dev-secret-key-change-me"),
                List.of(new com.salarytracker.calendar.AppTaskFeedExtraEventsProvider(jdbc)));

        var created = feeds.create("https://work.example");
        assertTrue(created.feedUrl().startsWith("https://work.example/api/v1/tasks/feed/"));
        String raw = created.feedUrl().substring(created.feedUrl().lastIndexOf('/') + 1).replace(".ics", "");
        assertFalse(jdbc.queryForObject("SELECT token_hash FROM task_feed_token WHERE user_id=? AND revoked_at IS NULL", String.class, userId).contains(raw));
        String calendar = feeds.feed(raw, "127.0.0.1");
        assertTrue(calendar.contains("SUMMARY:公开标题"));
        assertTrue(calendar.contains("BEGIN:VALARM"));
        // 清单与优先级要能在日历里看出来，否则只有一个标题，订阅等于没用
        assertTrue(calendar.contains("CATEGORIES:订阅"));
        assertTrue(calendar.contains("优先级：高"));
        assertFalse(calendar.contains("DUE:"), "VEVENT 里不应出现 VTODO 的 DUE 属性");
        assertFalse(calendar.contains("私密描述"));

        var rotated = feeds.rotate("https://work.example");
        assertThrows(RuntimeException.class, () -> feeds.feed(raw, "127.0.0.1"));
        String next = rotated.feedUrl().substring(rotated.feedUrl().lastIndexOf('/') + 1).replace(".ics", "");
        assertTrue(feeds.feed(next, "127.0.0.1").contains("公开标题"));
        assertNotNull(feeds.status("https://work.example").lastAccessedAt());
        // 刷新页面后必须还能看到地址，否则用户想复制只能重新生成（旧地址立即失效）
        assertTrue(feeds.status("https://work.example").feedUrl().endsWith(".ics"));
        feeds.revoke();
        assertThrows(RuntimeException.class, () -> feeds.feed(next, "127.0.0.1"));
    }

    @Test
    void feedAlsoExportsCountdownsHabitsAndWorktime() {
        long userId = createUser();
        CurrentUserResolver resolver = mock(CurrentUserResolver.class);
        when(resolver.id()).thenReturn(userId);
        TaskService tasks = new TaskService(jdbc, resolver, new TaskChangeLog(jdbc, new ObjectMapper().findAndRegisterModules()));
        tasks.createList(new TaskModels.TaskListCommand("订阅", null, null, 1, false), "feed-mixed");
        String countdown = UUID.randomUUID().toString();
        String habit = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO countdown(public_id,user_id,title,target_date,kind,repeat_rule,note,archived,precise_time) " +
                        "VALUES(?,?,?,?,?,?,?,?,?)", countdown, userId, "妈妈生日", java.sql.Date.valueOf("2026-12-25"),
                "BIRTHDAY", "YEARLY", "记得订蛋糕", 0, "");
        jdbc.update("INSERT INTO habit(public_id,user_id,name,frequency,custom_days,remind_at,start_date) " +
                        "VALUES(?,?,?,?,?,?,?)", habit, userId, "晨跑", "CUSTOM", "1,3,5", "07:30",
                java.sql.Date.valueOf("2026-11-01"));
        jdbc.update("INSERT INTO work_record(user_id,date,start_time,end_time,rest_min,overtime_min) VALUES(?,?,?,?,?,?)",
                userId, java.sql.Date.valueOf("2026-11-24"), java.sql.Time.valueOf("09:00:00"),
                java.sql.Time.valueOf("18:30:00"), 90, 30);
        TaskFeedService feeds = new TaskFeedService(jdbc, resolver,
                new SecretCipher("salary-tracker-dev-secret-key-change-me"),
                List.of(new com.salarytracker.calendar.AppTaskFeedExtraEventsProvider(jdbc)));
        String raw = feeds.create("https://work.example").feedUrl();
        raw = raw.substring(raw.lastIndexOf('/') + 1).replace(".ics", "");

        String calendar = feeds.feed(raw, "127.0.0.1");
        // 倒数日：全天 + 每年重复
        assertTrue(calendar.contains("UID:" + countdown + "@countdown"));
        assertTrue(calendar.contains("RRULE:FREQ=YEARLY"));
        assertTrue(calendar.contains("SUMMARY:妈妈生日"));
        assertTrue(calendar.contains("DTSTART;VALUE=DATE:20261225"));
        assertTrue(calendar.contains("记得订蛋糕"));
        // 习惯：自定义星期 → BYDAY，带提醒时间的写成时刻
        assertTrue(calendar.contains("UID:" + habit + "@habit"));
        assertTrue(calendar.contains("RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR"));
        assertTrue(calendar.contains("SUMMARY:晨跑"));
        // 工时：上班到下班作为一个时段，并标为忙碌
        assertTrue(calendar.contains("UID:work-"));
        assertTrue(calendar.contains("SUMMARY:上班 09:00"));
        assertTrue(calendar.contains("CATEGORIES:工时"));
        assertTrue(calendar.contains("TRANSP:OPAQUE"));
        assertFalse(calendar.contains("VTODO"));
    }

    @Test
    void feedExportsLedgerTransactionsButSkipsTransfers() {
        long userId = createUser();
        CurrentUserResolver resolver = mock(CurrentUserResolver.class);
        when(resolver.id()).thenReturn(userId);
        TaskService tasks = new TaskService(jdbc, resolver, new TaskChangeLog(jdbc, new ObjectMapper().findAndRegisterModules()));
        tasks.createList(new TaskModels.TaskListCommand("订阅", null, null, 1, false), "feed-ledger");
        jdbc.update("INSERT INTO ledger_book(public_id,owner_user_id,name) VALUES(?,?,?)",
                UUID.randomUUID().toString(), userId, "生活账本");
        long bookId = jdbc.queryForObject("SELECT id FROM ledger_book WHERE owner_user_id=?", Long.class, userId);
        jdbc.update("INSERT INTO ledger_account(public_id,book_id,user_id,created_by,name) VALUES(?,?,?,?,?)",
                UUID.randomUUID().toString(), bookId, userId, userId, "微信");
        long accountId = jdbc.queryForObject("SELECT id FROM ledger_account WHERE user_id=?", Long.class, userId);
        String expense = UUID.randomUUID().toString();
        String transfer = UUID.randomUUID().toString();
        insertTransaction(bookId, userId, accountId, expense, "EXPENSE", "35.00", "午饭", "2026-11-24");
        insertTransaction(bookId, userId, accountId, transfer, "TRANSFER_OUT", "200.00", "转出", "2026-11-24");
        TaskFeedService feeds = new TaskFeedService(jdbc, resolver,
                new SecretCipher("salary-tracker-dev-secret-key-change-me"),
                List.of(new com.salarytracker.calendar.AppTaskFeedExtraEventsProvider(jdbc)));
        String raw = feeds.create("https://work.example").feedUrl();
        raw = raw.substring(raw.lastIndexOf('/') + 1).replace(".ics", "");

        // 1. 默认关闭 feed_include_ledger，不导出账本流水
        String defaultCalendar = feeds.feed(raw, "127.0.0.1");
        assertFalse(defaultCalendar.contains(expense + "@ledger"), "默认应不导出账本流水");

        // 2. 开启开关但账号无 ledger:read 权限，仍不得越权导出
        jdbc.update("UPDATE task_setting SET feed_include_ledger=TRUE WHERE user_id=?", userId);
        String noPermCalendar = feeds.feed(raw, "127.0.0.1");
        assertFalse(noPermCalendar.contains(expense + "@ledger"), "缺少 ledger:read 权限时应跳过账本流水");

        // 3. 授予包含 ledger:read 的角色（role_id=2）后正常导出，且仍跳过转账
        jdbc.update("INSERT IGNORE INTO user_role(user_id, role_id) VALUES(?, 2)", userId);
        String calendar = feeds.feed(raw, "127.0.0.1");
        assertTrue(calendar.contains("UID:" + expense + "@ledger"));
        assertTrue(calendar.contains("SUMMARY:午饭 ¥35.00"));
        assertTrue(calendar.contains("CATEGORIES:支出"));
        assertTrue(calendar.contains("账户：微信"));
        assertTrue(calendar.contains("DTSTART;VALUE=DATE:20261124"));
        // 账户间转账不是收支，同一笔钱会出现两腿，必须排除
        assertFalse(calendar.contains(transfer + "@ledger"));
    }

    private void insertTransaction(long bookId, long userId, long accountId, String publicId,
                                   String kind, String amount, String payee, String day) {
        jdbc.update("INSERT INTO ledger_transaction(public_id,book_id,user_id,account_id,kind,amount,occurred_on," +
                        "payee,created_by) VALUES(?,?,?,?,?,?,?,?,?)", publicId, bookId, userId, accountId, kind,
                new java.math.BigDecimal(amount), java.sql.Date.valueOf(day), payee, userId);
    }

    private long createUser() {
        String username = "feed-" + UUID.randomUUID();
        jdbc.update("INSERT INTO app_user(username,password_hash,nickname) VALUES(?, '!', '订阅测试')", username);
        return jdbc.queryForObject("SELECT id FROM app_user WHERE username=?", Long.class, username);
    }
}
