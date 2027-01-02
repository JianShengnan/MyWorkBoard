package com.salarytracker.task;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.salarytracker.identity.CurrentUserResolver;
import com.salarytracker.platform.NotFoundException;
import com.salarytracker.platform.SecretCipher;
import com.salarytracker.platform.TooManyRequestsException;
import com.salarytracker.task.TaskModels.FeedToken;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TaskFeedService {
    private static final DateTimeFormatter ICS_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter ICS_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final long LAST_ACCESSED_THROTTLE_MS = 5 * 60_000L;
    private static final int MAX_REQUESTS_PER_IP_PER_HOUR = 120;
    private static final int MAX_REQUESTS_PER_TOKEN_PER_HOUR = 60;
    private final JdbcTemplate jdbc;
    private final CurrentUserResolver currentUser;
    private final SecretCipher cipher;
    private final List<TaskFeedExtraEventsProvider> extraProviders;
    private final SecureRandom random = new SecureRandom();
    private final Cache<String, java.util.concurrent.atomic.AtomicInteger> ipLimits = Caffeine.newBuilder()
            .maximumSize(20_000)
            .expireAfterWrite(java.time.Duration.ofHours(1))
            .build();
    private final Cache<String, java.util.concurrent.atomic.AtomicInteger> tokenLimits = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(java.time.Duration.ofHours(1))
            .build();
    private final Map<Long, Long> lastAccessTouchMs = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public TaskFeedService(JdbcTemplate jdbc, CurrentUserResolver currentUser, SecretCipher cipher,
                           List<TaskFeedExtraEventsProvider> extraProviders) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.cipher = cipher;
        this.extraProviders = extraProviders == null ? List.of() : List.copyOf(extraProviders);
    }

    public TaskFeedService(JdbcTemplate jdbc, CurrentUserResolver currentUser) {
        this(jdbc, currentUser, new SecretCipher("salary-tracker-dev-secret-key-change-me"), List.of());
    }

    /**
     * 订阅状态：库表内以 AES-256-GCM 密文存储令牌，读取时解密拼装链接以兼顾易用性与静态安全。
     */
    public FeedToken status(String baseUrl) {
        List<FeedTokenRow> rows = jdbc.query("SELECT id,token_hint,token_value,created_at,last_accessed_at " +
                        "FROM task_feed_token WHERE user_id=? AND revoked_at IS NULL ORDER BY id DESC LIMIT 1",
                (result, row) -> new FeedTokenRow(result.getLong(1), result.getString(2), result.getString(3),
                        instant(result.getTimestamp(4)), instant(result.getTimestamp(5))), currentUser.id());
        if (rows.isEmpty()) return new FeedToken(false, null, null, null, null);
        FeedTokenRow entry = rows.get(0);
        String rawStored = entry.tokenValue();
        String plain = cipher.decrypt(rawStored);
        if (rawStored != null && !rawStored.isBlank() && !cipher.isEncrypted(rawStored)) {
            backfillEncryptedToken(entry.id(), rawStored);
        }
        return new FeedToken(true, entry.tokenHint(), url(baseUrl, plain), entry.createdAt(), entry.lastAccessedAt());
    }

    private void backfillEncryptedToken(long id, String plaintext) {
        try {
            jdbc.update("UPDATE task_feed_token SET token_value=? WHERE id=? AND token_value=?",
                    cipher.encrypt(plaintext), id, plaintext);
        } catch (Exception exception) {
            org.slf4j.LoggerFactory.getLogger(TaskFeedService.class)
                    .warn("回填加密订阅令牌失败 id={}: {}", id, exception.getMessage());
        }
    }

    private record FeedTokenRow(long id, String tokenHint, String tokenValue, String createdAt, String lastAccessedAt) {
    }

    @Transactional
    public FeedToken create(String baseUrl) {
        if (status(baseUrl).active()) throw new IllegalStateException("已有有效订阅地址，请使用轮换");
        return issue(baseUrl);
    }

    @Transactional
    public FeedToken rotate(String baseUrl) {
        revoke();
        return issue(baseUrl);
    }

    @Transactional
    public FeedToken revoke() {
        jdbc.update("UPDATE task_feed_token SET revoked_at=CURRENT_TIMESTAMP(3) WHERE user_id=? AND revoked_at IS NULL",
                currentUser.id());
        return new FeedToken(false, null, null, null, null);
    }

    public String feed(String rawToken, String remoteAddress) {
        if (rawToken == null || !rawToken.matches("[A-Za-z0-9_-]{43}")) throw new NotFoundException("订阅不存在");
        String tokenHash = hash(rawToken);
        limit(remoteAddress, tokenHash);
        List<Owner> owners = jdbc.query("SELECT f.id,f.user_id,s.feed_include_description," +
                        "COALESCE(s.feed_include_ledger,FALSE),s.timezone " +
                        "FROM task_feed_token f JOIN task_setting s ON s.user_id=f.user_id " +
                        "WHERE f.token_hash=? AND f.revoked_at IS NULL",
                (result, row) -> new Owner(result.getLong(1), result.getLong(2), result.getBoolean(3),
                        result.getBoolean(4), result.getString(5)), tokenHash);
        if (owners.isEmpty()) throw new NotFoundException("订阅不存在");
        Owner owner = owners.get(0);
        ZoneId zone = zone(owner.timezone());
        touchLastAccessedIfDue(owner.id());
        // 去掉逐行 checklist 依赖子查询，改用 500 条分批 IN 聚合加载
        List<FeedTask> tasks = jdbc.query("SELECT t.id,t.public_id,t.title,t.description,t.due_at,t.start_at," +
                        "t.all_day,t.priority,l.name " +
                        "FROM task t JOIN task_list l ON l.id=t.list_id " +
                        "WHERE t.user_id=? AND t.deleted=FALSE AND l.deleted=FALSE AND t.status='OPEN' AND t.due_at IS NOT NULL " +
                        "ORDER BY t.due_at,t.id LIMIT 5000",
                (result, row) -> new FeedTask(result.getLong(1), result.getString(2), result.getString(3),
                        result.getString(4), result.getTimestamp(5).toInstant(),
                        result.getTimestamp(6) == null ? null : result.getTimestamp(6).toInstant(),
                        result.getBoolean(7), result.getString(8), result.getString(9),
                        0, 0), owner.userId());
        Map<Long, int[]> checklistCountsByTask = loadChecklistCounts(tasks);
        Map<Long, List<Integer>> remindersByTask = loadRelativeReminders(owner.userId(), tasks);
        String stamp = ICS_TIME.format(Instant.now());
        StringBuilder out = new StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//MyWorkBoard//Tasks//CN\r\nCALSCALE:GREGORIAN\r\nMETHOD:PUBLISH\r\nX-WR-CALNAME:")
                .append(escape("WorkBoard 日历")).append("\r\n");
        for (FeedTask task : tasks) {
            int[] clCounts = checklistCountsByTask.get(task.id());
            int clTotal = clCounts == null ? 0 : clCounts[0];
            int clDone = clCounts == null ? 0 : clCounts[1];
            out.append("BEGIN:VEVENT\r\nUID:").append(task.publicId()).append("@myworkboard\r\n")
                    .append("DTSTAMP:").append(stamp).append("\r\n");
            if (task.allDay()) {
                // 全天任务：DTEND 是「不含」的次日，写错会导致日历里多出一天
                LocalDate day = task.dueAt().atZone(zone).toLocalDate();
                out.append("DTSTART;VALUE=DATE:").append(ICS_DATE.format(day)).append("\r\n")
                        .append("DTEND;VALUE=DATE:").append(ICS_DATE.format(day.plusDays(1))).append("\r\n");
            } else if (task.startAt() != null && task.startAt().isBefore(task.dueAt())) {
                out.append("DTSTART:").append(ICS_TIME.format(task.startAt())).append("\r\n")
                        .append("DTEND:").append(ICS_TIME.format(task.dueAt())).append("\r\n");
            } else {
                // 只有截止时间：按「时间点」事件写，带上 DTEND 会在部分客户端拉出一个假时段
                out.append("DTSTART:").append(ICS_TIME.format(task.dueAt())).append("\r\n");
            }
            out.append("SUMMARY:").append(escape(task.title())).append("\r\n")
                    .append("CATEGORIES:").append(escape(task.listName())).append("\r\n")
                    .append("TRANSP:TRANSPARENT\r\n")
                    .append("STATUS:CONFIRMED\r\n");
            String description = description(task, clTotal, clDone, owner.includeDescription());
            if (!description.isEmpty()) out.append("DESCRIPTION:").append(escape(description)).append("\r\n");
            for (Integer minutes : remindersByTask.getOrDefault(task.id(), List.of())) out.append("BEGIN:VALARM\r\nACTION:DISPLAY\r\nDESCRIPTION:")
                    .append(escape(task.title())).append("\r\nTRIGGER:-PT").append(minutes).append("M\r\nEND:VALARM\r\n");
            out.append("END:VEVENT\r\n");
        }
        appendCountdowns(out, owner.userId(), zone);
        appendHabits(out, owner.userId(), zone);
        for (TaskFeedExtraEventsProvider provider : extraProviders) {
            provider.appendEvents(out, owner.userId(), zone, owner.includeLedger());
        }
        return out.append("END:VCALENDAR\r\n").toString();
    }

    /** 基于稳定日历内容（剔除易变的 DTSTAMP 行）生成弱 ETag，让外部日历高频轮询命中 304。 */
    public String computeEtag(String ics) {
        String normalized = ics.replaceAll("DTSTAMP:[^\\r\\n]*", "");
        return "W/\"" + hash(normalized).substring(0, 32) + "\"";
    }

    private void touchLastAccessedIfDue(long tokenId) {
        long now = System.currentTimeMillis();
        Long last = lastAccessTouchMs.get(tokenId);
        if (last != null && now - last < LAST_ACCESSED_THROTTLE_MS) return;
        jdbc.update("UPDATE task_feed_token SET last_accessed_at=CURRENT_TIMESTAMP(3) WHERE id=?", tokenId);
        if (lastAccessTouchMs.size() > 4096) lastAccessTouchMs.clear();
        lastAccessTouchMs.put(tokenId, now);
    }

    private Map<Long, int[]> loadChecklistCounts(List<FeedTask> tasks) {
        if (tasks.isEmpty()) return Map.of();
        Map<Long, int[]> counts = new java.util.HashMap<>();
        int chunkSize = 500;
        for (int offset = 0; offset < tasks.size(); offset += chunkSize) {
            List<FeedTask> chunk = tasks.subList(offset, Math.min(offset + chunkSize, tasks.size()));
            String placeholders = String.join(",", java.util.Collections.nCopies(chunk.size(), "?"));
            Object[] args = new Object[chunk.size()];
            for (int i = 0; i < chunk.size(); i++) args[i] = chunk.get(i).id();
            jdbc.query("SELECT task_id, COUNT(*), COALESCE(SUM(completed=TRUE),0) FROM task_checklist_item " +
                            "WHERE task_id IN (" + placeholders + ") AND deleted=FALSE GROUP BY task_id",
                    row -> { counts.put(row.getLong(1), new int[]{row.getInt(2), row.getInt(3)}); }, args);
        }
        return counts;
    }

    private Map<Long, List<Integer>> loadRelativeReminders(long userId, List<FeedTask> tasks) {
        if (tasks.isEmpty()) return Map.of();
        Map<Long, List<Integer>> byTask = new java.util.HashMap<>();
        int chunkSize = 500;
        for (int offset = 0; offset < tasks.size(); offset += chunkSize) {
            List<FeedTask> chunk = tasks.subList(offset, Math.min(offset + chunkSize, tasks.size()));
            String placeholders = String.join(",", java.util.Collections.nCopies(chunk.size(), "?"));
            Object[] args = new Object[chunk.size() + 1];
            args[0] = userId;
            for (int i = 0; i < chunk.size(); i++) args[i + 1] = chunk.get(i).id();
            jdbc.query("SELECT task_id, offset_minutes FROM task_reminder WHERE user_id=? AND task_id IN (" + placeholders + ") " +
                            "AND kind='RELATIVE' AND cancelled_at IS NULL AND offset_minutes IS NOT NULL ORDER BY offset_minutes",
                    row -> {
                        byTask.computeIfAbsent(row.getLong(1), ignored -> new java.util.ArrayList<>()).add(row.getInt(2));
                    }, args);
        }
        return byTask;
    }

    /** 事件详情：清单、优先级、检查项进度，任务描述按用户设置决定是否带出。 */
    private String description(FeedTask task, int checklistTotal, int checklistDone, boolean includeDescription) {
        StringBuilder description = new StringBuilder();
        description.append("清单：").append(task.listName());
        String priority = priorityLabel(task.priority());
        if (!priority.isEmpty()) description.append("\n优先级：").append(priority);
        if (checklistTotal > 0) {
            description.append("\n检查项：").append(checklistDone).append('/').append(checklistTotal)
                    .append(" 已完成");
        }
        if (includeDescription && task.description() != null && !task.description().isBlank()) {
            description.append("\n\n").append(task.description().trim());
        }
        return description.toString();
    }

    /** 倒数纪念日：没有「完成」概念，按目标日展开；`repeat_rule` 决定是否重复。 */
    private void appendCountdowns(StringBuilder out, long userId, ZoneId zone) {
        List<CountdownEvent> rows = jdbc.query("SELECT c.public_id,c.title,c.target_date,c.repeat_rule," +
                        "c.repeat_yearly,c.precise_time,c.note,COALESCE(g.name,'') " +
                        "FROM countdown c LEFT JOIN countdown_group g ON g.public_id=c.group_id AND g.deleted_at IS NULL " +
                        "WHERE c.user_id=? AND c.deleted_at IS NULL AND c.archived=0 ORDER BY c.target_date,c.id",
                (result, row) -> new CountdownEvent(result.getString(1), result.getString(2),
                        result.getDate(3).toLocalDate(), result.getString(4), result.getBoolean(5),
                        result.getString(6), result.getString(7), result.getString(8)), userId);
        String stamp = ICS_TIME.format(Instant.now());
        for (CountdownEvent item : rows) {
            out.append("BEGIN:VEVENT\r\nUID:").append(item.publicId()).append("@countdown\r\n")
                    .append("DTSTAMP:").append(stamp).append("\r\n");
            LocalTime time = parseTime(item.preciseTime());
            if (time == null) {
                out.append("DTSTART;VALUE=DATE:").append(ICS_DATE.format(item.day())).append("\r\n")
                        .append("DTEND;VALUE=DATE:").append(ICS_DATE.format(item.day().plusDays(1))).append("\r\n");
            } else {
                // 精确到时刻的倒数日只写起点，写 DTEND 会在客户端拉出一段假时长
                out.append("DTSTART:").append(ICS_TIME.format(item.day().atTime(time).atZone(zone).toInstant()))
                        .append("\r\n");
            }
            String rule = countdownRule(item.repeatRule(), item.repeatYearly());
            if (!rule.isEmpty()) out.append("RRULE:").append(rule).append("\r\n");
            out.append("SUMMARY:").append(escape(item.title())).append("\r\n");
            if (!item.group().isEmpty()) out.append("CATEGORIES:").append(escape(item.group())).append("\r\n");
            StringBuilder description = new StringBuilder();
            if (!item.group().isEmpty()) description.append("分组：").append(item.group());
            if (item.note() != null && !item.note().isBlank()) {
                if (description.length() > 0) description.append('\n');
                description.append(item.note().trim());
            }
            if (description.length() > 0) {
                out.append("DESCRIPTION:").append(escape(description.toString())).append("\r\n");
            }
            out.append("TRANSP:TRANSPARENT\r\nSTATUS:CONFIRMED\r\nEND:VEVENT\r\n");
        }
    }

    /**
     * 习惯：只导出有固定节律的（每日 / 自定义星期 / 每 N 天）。
     * WEEKLY_N、MONTHLY_N 是「周期目标制」，没有具体日期，写进日历只会误导。
     */
    private void appendHabits(StringBuilder out, long userId, ZoneId zone) {
        List<HabitEvent> rows = jdbc.query("SELECT public_id,name,frequency,custom_days,remind_at,start_date," +
                        "interval_days,target_count FROM habit " +
                        "WHERE user_id=? AND deleted_at IS NULL AND is_archived=FALSE ORDER BY sort_order,id",
                (result, row) -> new HabitEvent(result.getString(1), result.getString(2), result.getString(3),
                        result.getString(4), result.getString(5), result.getDate(6).toLocalDate(),
                        result.getInt(7), result.getInt(8)), userId);
        String stamp = ICS_TIME.format(Instant.now());
        for (HabitEvent item : rows) {
            String rule = habitRule(item.frequency(), item.customDays(), item.intervalDays());
            if (rule.isEmpty()) continue;
            LocalTime time = parseTime(item.remindAt());
            out.append("BEGIN:VEVENT\r\nUID:").append(item.publicId()).append("@habit\r\n")
                    .append("DTSTAMP:").append(stamp).append("\r\n");
            if (time == null) {
                out.append("DTSTART;VALUE=DATE:").append(ICS_DATE.format(item.startDate())).append("\r\n")
                        .append("DTEND;VALUE=DATE:").append(ICS_DATE.format(item.startDate().plusDays(1))).append("\r\n");
            } else {
                out.append("DTSTART:").append(ICS_TIME.format(item.startDate().atTime(time).atZone(zone).toInstant()))
                        .append("\r\n");
            }
            out.append("RRULE:").append(rule).append("\r\n")
                    .append("SUMMARY:").append(escape(item.name())).append("\r\n")
                    .append("CATEGORIES:").append(escape("习惯")).append("\r\n")
                    .append("DESCRIPTION:").append(escape(habitDescription(item))).append("\r\n")
                    // 打卡是提醒性质，不该把整段时间标记成忙碌
                    .append("TRANSP:TRANSPARENT\r\nSTATUS:CONFIRMED\r\nEND:VEVENT\r\n");
        }
    }

    private String countdownRule(String repeatRule, boolean repeatYearly) {
        String rule = repeatRule == null ? "" : repeatRule.trim().toUpperCase();
        if (rule.startsWith("CUSTOM:")) {
            try {
                int interval = Math.max(1, Integer.parseInt(rule.substring(7).trim()));
                return "FREQ=DAILY;INTERVAL=" + interval;
            } catch (NumberFormatException exception) {
                return "";
            }
        }
        return switch (rule) {
            case "DAILY", "WEEKLY", "MONTHLY", "YEARLY" -> "FREQ=" + rule;
            case "" -> repeatYearly ? "FREQ=YEARLY" : "";
            default -> repeatYearly ? "FREQ=YEARLY" : "";
        };
    }

    private String habitRule(String frequency, String customDays, int intervalDays) {
        if ("DAILY".equals(frequency)) return "FREQ=DAILY";
        if ("INTERVAL".equals(frequency)) return "FREQ=DAILY;INTERVAL=" + Math.max(1, intervalDays);
        if ("CUSTOM".equals(frequency)) {
            String byDay = weekDays(customDays);
            return byDay.isEmpty() ? "" : "FREQ=WEEKLY;BYDAY=" + byDay;
        }
        return "";
    }

    private String weekDays(String customDays) {
        if (customDays == null || customDays.isBlank()) return "";
        String[] names = {"MO", "TU", "WE", "TH", "FR", "SA", "SU"};
        StringBuilder out = new StringBuilder();
        for (String part : customDays.split(",")) {
            try {
                int day = Integer.parseInt(part.trim());
                if (day < 1 || day > 7) continue;
                if (out.length() > 0) out.append(',');
                out.append(names[day - 1]);
            } catch (NumberFormatException ignored) {
                // 脏数据直接跳过，不让整份订阅失败
            }
        }
        return out.toString();
    }

    private String habitDescription(HabitEvent item) {
        StringBuilder description = new StringBuilder();
        description.append(switch (item.frequency() == null ? "" : item.frequency()) {
            case "CUSTOM" -> "频率：每周 " + weekDays(item.customDays()).replace(",", "、");
            case "INTERVAL" -> "频率：每 " + Math.max(1, item.intervalDays()) + " 天";
            default -> "频率：每天";
        });
        if (item.targetCount() > 1) description.append("\n目标：每天 ").append(item.targetCount()).append(" 次");
        description.append("\n打卡请在 WorkBoard 里完成，这里只是提醒。");
        return description.toString();
    }

    private LocalTime parseTime(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalTime.parse(value.trim());
        } catch (Exception exception) {
            return null;
        }
    }

    private String priorityLabel(String priority) {
        if (priority == null) return "";
        return switch (priority) {
            case "HIGH" -> "高";
            case "MEDIUM" -> "中";
            case "LOW" -> "低";
            default -> "";
        };
    }

    private ZoneId zone(String timezone) {
        try {
            return timezone == null || timezone.isBlank() ? ZoneId.of("Asia/Shanghai") : ZoneId.of(timezone);
        } catch (Exception exception) {
            return ZoneId.of("Asia/Shanghai");
        }
    }

    private FeedToken issue(String baseUrl) {
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hint = raw.substring(0, 4) + "…" + raw.substring(raw.length() - 4);
        jdbc.update("INSERT INTO task_feed_token(user_id,token_hash,token_hint,token_value) VALUES(?,?,?,?)",
                currentUser.id(), hash(raw), hint, cipher.encrypt(raw));
        return new FeedToken(true, hint, url(baseUrl, raw), Instant.now().toString(), null);
    }

    private String url(String baseUrl, String raw) {
        return raw == null || raw.isBlank() ? null : baseUrl + "/api/v1/tasks/feed/" + raw + ".ics";
    }

    private void limit(String address, String hash) {
        String ipKey = address == null || address.isBlank() ? "unknown" : address.trim();
        var ipCounter = ipLimits.get(ipKey, ignored -> new java.util.concurrent.atomic.AtomicInteger());
        if (ipCounter != null && ipCounter.incrementAndGet() > MAX_REQUESTS_PER_IP_PER_HOUR) {
            throw new TooManyRequestsException("订阅访问过于频繁，请稍后重试");
        }
        var tokenCounter = tokenLimits.get(hash, ignored -> new java.util.concurrent.atomic.AtomicInteger());
        if (tokenCounter != null && tokenCounter.incrementAndGet() > MAX_REQUESTS_PER_TOKEN_PER_HOUR) {
            throw new TooManyRequestsException("订阅访问过于频繁，请稍后重试");
        }
    }

    private String hash(String value) {
        try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception exception) { throw new IllegalStateException("无法生成订阅摘要", exception); }
    }

    private String escape(String value) { return value.replace("\\", "\\\\").replace("\r", "")
            .replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;"); }
    private String instant(Timestamp value) { return value == null ? null : value.toInstant().toString(); }
    private record Owner(long id, long userId, boolean includeDescription, boolean includeLedger, String timezone) { }
    private record FeedTask(long id, String publicId, String title, String description, Instant dueAt,
                            Instant startAt, boolean allDay, String priority, String listName,
                            int checklistTotal, int checklistDone) { }
    private record CountdownEvent(String publicId, String title, LocalDate day, String repeatRule,
                                  boolean repeatYearly, String preciseTime, String note, String group) { }
    private record HabitEvent(String publicId, String name, String frequency, String customDays, String remindAt,
                              LocalDate startDate, int intervalDays, int targetCount) { }
    private record Window(long hour, int count) { }
}
