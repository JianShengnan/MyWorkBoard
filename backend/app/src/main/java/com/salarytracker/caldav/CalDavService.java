package com.salarytracker.caldav;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.client.RestClient;
import com.salarytracker.identity.CurrentUser;
import com.salarytracker.task.TaskModels;
import com.salarytracker.task.TaskService;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CalDAV 单向导出：任务与倒数日 → Radicale。
 *
 * <p>为什么不用 ICS 订阅：订阅是只读的一次性投影，客户端不能改，也拿不到「改了回写」的能力。
 * CalDAV 是协议而不是某个厂商的功能，iOS 日历 / DAVx5 / Thunderbird 都原生支持，
 * 后续把客户端修改回写网站也只需要同一套通道。</p>
 *
 * <p>同步是期望状态式的：每个实体一个 .ics（UID 稳定 = 客户端不会重复建事件），
 * 内容指纹没变就不 PUT，网站删了才 DELETE。</p>
 */
@Service
public class CalDavService {
    private static final Logger log = LoggerFactory.getLogger(CalDavService.class);

    /** 只导出这个窗口，避免一次性把几年历史灌进客户端。 */
    private static final int TASK_PAST_DAYS = 7;
    private static final int TASK_FUTURE_DAYS = 60;
    private static final int COUNTDOWN_PAST_DAYS = 7;
    private static final int COUNTDOWN_FUTURE_DAYS = 365;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneId.of("UTC"));

    private final JdbcTemplate jdbc;
    private final RestClient client;
    private final String baseUrl;
    private final String publicBaseUrl;
    private final String username;
    private final String password;
    private final TaskService tasks;
    private final com.salarytracker.identity.AuthService authService;
    private final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.locks.ReentrantLock> userLocks =
            new java.util.concurrent.ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public CalDavService(JdbcTemplate jdbc, TaskService tasks,
                         com.salarytracker.identity.AuthService authService,
                         @Value("${app.caldav.url:}") String baseUrl,
                         @Value("${app.caldav.public-url:}") String publicBaseUrl,
                         @Value("${app.caldav.username:}") String username,
                         @Value("${app.caldav.password:}") String password) {
        this.jdbc = jdbc;
        this.tasks = tasks;
        this.authService = authService;
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.publicBaseUrl = publicBaseUrl == null ? "" : publicBaseUrl.trim();
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.client = RestClient.builder().requestFactory(factory).build();
    }

    public CalDavService(JdbcTemplate jdbc, TaskService tasks, String baseUrl, String username, String password) {
        this(jdbc, tasks, null, baseUrl, "", username, password);
    }

    public record SyncStatus(boolean configured, boolean enabled, String url, String username,
                             String collection, String lastSyncedAt, int lastEventCount, String lastError) {
    }

    public record SyncResult(boolean ok, int created, int updated, int deleted, int total, String detail) {
    }

    record Desired(String uid, String kind, String ics, String fingerprint) {
    }

    private record Row(String uid, String kind, String fingerprint, String etag) {
    }

    // ---------------------------------------------------------------- 状态与开关

    public boolean configured() {
        return !baseUrl.isEmpty() && !username.isEmpty();
    }

    public SyncStatus status(long userId) {
        String defaultPath = defaultCollection(userId);
        List<SyncStatus> rows = jdbc.query("SELECT enabled,collection_path,last_synced_at,last_event_count,last_error " +
                        "FROM caldav_sync WHERE user_id=?",
                (result, index) -> new SyncStatus(configured(), result.getBoolean(1), publicUrl(),
                        username, normalizeCollection(userId, result.getString(2)), text(result.getTimestamp(3)),
                        result.getInt(4), result.getString(5)), userId);
        if (!rows.isEmpty()) return rows.get(0);
        return new SyncStatus(configured(), true, publicUrl(), username, defaultPath, null, 0, null);
    }

    /** 客户端公网地址通过 app.caldav.public-url 外置配置，避免硬编码域名。 */
    public String publicUrl() {
        if (!configured()) return "";
        if (!publicBaseUrl.isEmpty()) {
            return publicBaseUrl.endsWith("/") ? publicBaseUrl : publicBaseUrl + "/";
        }
        return "";
    }

    public void setEnabled(long userId, boolean enabled) {
        ensureRow(userId);
        jdbc.update("UPDATE caldav_sync SET enabled=?,revision=revision+1 WHERE user_id=?", enabled, userId);
    }

    private void ensureRow(long userId) {
        jdbc.update("INSERT IGNORE INTO caldav_sync(user_id,enabled,collection_path) VALUES(?,TRUE,?)",
                userId, defaultCollection(userId));
    }

    private String collection(long userId) {
        List<String> rows = jdbc.query("SELECT collection_path FROM caldav_sync WHERE user_id=?",
                (result, index) -> result.getString(1), userId);
        return rows.isEmpty() ? defaultCollection(userId) : normalizeCollection(userId, rows.get(0));
    }

    private String defaultCollection(long userId) {
        return "/" + username + "/u-" + userId + "/";
    }

    private String normalizeCollection(long userId, String configuredPath) {
        if (configuredPath == null || configuredPath.isBlank() || "/workboard/workboard/".equals(configuredPath)) {
            return defaultCollection(userId);
        }
        return configuredPath;
    }

    private void ensureCollection(String collection) {
        String path = collection.endsWith("/") ? collection : collection + "/";
        String mkcolBody = """
                <?xml version="1.0" encoding="utf-8"?>
                <D:mkcol xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
                  <D:set><D:prop><D:resourcetype><D:collection/><C:calendar/></D:resourcetype></D:prop></D:set>
                </D:mkcol>""";
        try {
            client.method(org.springframework.http.HttpMethod.valueOf("MKCOL"))
                    .uri(baseUrl + path)
                    .header("Authorization", authorization())
                    .header("Content-Type", "application/xml; charset=utf-8")
                    .body(mkcolBody)
                    .retrieve()
                    .toBodilessEntity();
        } catch (org.springframework.web.client.HttpClientErrorException exception) {
            // 405 Method Not Allowed means collection already exists in Radicale.
            if (exception.getStatusCode().value() != 405) {
                log.debug("CalDAV MKCOL {} 返回 {}", path, exception.getStatusCode());
            }
        } catch (RuntimeException exception) {
            log.debug("CalDAV MKCOL {} 忽略异常：{}", path, exception.getMessage());
        }
    }

    // ---------------------------------------------------------------- 同步

    @Scheduled(initialDelay = 120_000, fixedDelayString = "${app.caldav.sync-interval-ms:300000}")
    @net.javacrumbs.shedlock.spring.annotation.SchedulerLock(name = "caldavSyncAll", lockAtMostFor = "PT4M", lockAtLeastFor = "PT5S")
    public void syncAll() {
        if (!configured()) return;
        List<Long> users = jdbc.queryForList("SELECT user_id FROM caldav_sync WHERE enabled=TRUE", Long.class);
        for (Long userId : users) {
            try {
                sync(userId);
            } catch (RuntimeException exception) {
                log.warn("CalDAV 同步失败 user={}：{}", userId, exception.getMessage());
            }
        }
    }

    public SyncResult sync(long userId) {
        if (!configured()) return new SyncResult(false, 0, 0, 0, 0, "服务端未配置 CalDAV");
        java.util.concurrent.locks.ReentrantLock lock = userLocks.computeIfAbsent(userId,
                ignored -> new java.util.concurrent.locks.ReentrantLock());
        if (!lock.tryLock()) {
            return new SyncResult(true, 0, 0, 0, 0, "同步正在进行中");
        }
        try {
            return syncLocked(userId);
        } finally {
            lock.unlock();
        }
    }

    private SyncResult syncLocked(long userId) {
        ensureRow(userId);
        try {
            ZoneId zone = zone(userId);
            String collection = collection(userId);
            ensureCollection(collection);

            // 先拉远端回写客户端改动，再构建本地期望态，避免旧快照覆盖刚回写的客户端编辑
            int pulled = pull(userId, collection, zone);

            List<Desired> desired = new ArrayList<>(taskEvents(userId, zone));
            desired.addAll(countdownEvents(userId, zone));
            boolean[] partialReadFailure = {false};
            desired.addAll(dayEvents(userId, zone, partialReadFailure));

            Map<String, Row> existing = new LinkedHashMap<>();
            jdbc.query("SELECT event_uid,kind,fingerprint,etag FROM caldav_event WHERE user_id=?",
                    (result, index) -> {
                        existing.put(result.getString(1),
                                new Row(result.getString(1), result.getString(2), result.getString(3),
                                        result.getString(4)));
                        return null;
                    }, userId);

            int created = 0;
            int updated = 0;
            int deleted = 0;
            int failed = 0;
            Set<String> kept = new HashSet<>();
            for (Desired item : desired) {
                kept.add(item.uid());
                Row row = existing.get(item.uid());
                try {
                    if (row == null) {
                        String pushedEtag = put(collection, item);
                        jdbc.update("INSERT INTO caldav_event(user_id,event_uid,kind,fingerprint,etag) VALUES(?,?,?,?,?) " +
                                        "ON DUPLICATE KEY UPDATE fingerprint=?,kind=?,etag=?",
                                userId, item.uid(), item.kind(), item.fingerprint(), pushedEtag,
                                item.fingerprint(), item.kind(), pushedEtag);
                        created += 1;
                    } else if (!item.fingerprint().equals(row.fingerprint())) {
                        String pushedEtag = put(collection, item);
                        jdbc.update("UPDATE caldav_event SET fingerprint=?,kind=?,etag=?,synced_at=CURRENT_TIMESTAMP(3) " +
                                "WHERE user_id=? AND event_uid=?", item.fingerprint(), item.kind(), pushedEtag, userId, item.uid());
                        updated += 1;
                    }
                } catch (RuntimeException exception) {
                    failed += 1;
                    log.warn("CalDAV 写入失败 uid={}：{}", item.uid(), exception.getMessage());
                }
            }
            if (partialReadFailure[0]) {
                log.warn("CalDAV 部分事件源读取失败，本轮跳过远端删除防止误删 user={}", userId);
            } else {
                for (Row row : existing.values()) {
                    if (kept.contains(row.uid())) continue;
                    try {
                        delete(collection, row.uid());
                        jdbc.update("DELETE FROM caldav_event WHERE user_id=? AND event_uid=?", userId, row.uid());
                        deleted += 1;
                    } catch (RuntimeException exception) {
                        failed += 1;
                        log.warn("CalDAV 删除失败 uid={}：{}", row.uid(), exception.getMessage());
                    }
                }
            }

            jdbc.update("UPDATE caldav_sync SET last_synced_at=CURRENT_TIMESTAMP(3),last_event_count=?," +
                            "last_error=? WHERE user_id=?",
                    desired.size(), failed == 0 ? null : (failed + " 条失败，详见日志"), userId);
            log.info("CalDAV 同步完成 user={} +{} ~{} -{} 回写{} 失败{} 共{}",
                    userId, created, updated, deleted, pulled, failed, desired.size());
            String detail = (failed == 0 ? "同步完成" : failed + " 条失败")
                    + (pulled > 0 ? "，回写 " + pulled + " 条" : "");
            return new SyncResult(failed == 0, created, updated, deleted, desired.size(), detail);
        } catch (RuntimeException exception) {
            jdbc.update("UPDATE caldav_sync SET last_error=? WHERE user_id=?",
                    shorten(exception.getMessage()), userId);
            throw exception;
        }
    }

    // ---------------------------------------------------------------- 事件组装

    List<Desired> taskEvents(long userId, ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        Instant from = today.minusDays(TASK_PAST_DAYS).atStartOfDay(zone).toInstant();
        Instant to = today.plusDays(TASK_FUTURE_DAYS).atStartOfDay(zone).toInstant();
        return jdbc.query("SELECT t.public_id,t.title,t.description,t.start_at,t.due_at,t.all_day,t.priority," +
                        "t.revision,l.name," +
                        "(SELECT COUNT(*) FROM task_checklist_item c WHERE c.task_id=t.id AND c.deleted=FALSE)," +
                        "(SELECT COUNT(*) FROM task_checklist_item c WHERE c.task_id=t.id AND c.deleted=FALSE" +
                        " AND c.completed=TRUE) " +
                        "FROM task t JOIN task_list l ON l.id=t.list_id " +
                        "WHERE t.user_id=? AND t.deleted=FALSE AND l.deleted=FALSE AND l.archived=FALSE" +
                        " AND t.status='OPEN' AND t.due_at IS NOT NULL" +
                        " AND t.due_at>=? AND COALESCE(LEAST(t.start_at,t.due_at),t.due_at)<? " +
                        "ORDER BY t.due_at,t.id",
                (result, index) -> {
                    String publicId = result.getString(1);
                    String title = result.getString(2);
                    String description = result.getString(3);
                    Timestamp startStamp = result.getTimestamp(4);
                    Instant due = result.getTimestamp(5).toInstant();
                    boolean allDay = result.getBoolean(6);
                    String priority = result.getString(7);
                    int revision = result.getInt(8);
                    String listName = result.getString(9);
                    int total = result.getInt(10);
                    int done = result.getInt(11);
                    Instant start = startStamp == null ? null : startStamp.toInstant();

                    String note = note(listName, priority, total, done, description);
                    String uid = "task-" + publicId + "@workboard";
                    String summary = title == null ? "任务" : title;

                    String fingerprint;
                    String ics;
                    if (allDay) {
                        LocalDate first = (start == null ? due : start).atZone(zone).toLocalDate();
                        LocalDate last = due.atZone(zone).toLocalDate();
                        if (last.isBefore(first)) last = first;
                        fingerprint = sha256(String.join("|", "V", summary, note,
                                first.toString(), last.toString()));
                        ics = allDayEvent(uid, summary, note, first, last, revision);
                    } else {
                        boolean syntheticPoint = !(start != null && start.isBefore(due));
                        Instant endsAt = syntheticPoint ? due.plusSeconds(1800) : due;
                        Instant beginsAt = syntheticPoint ? due : start;
                        fingerprint = sha256(String.join("|", "T", summary, note,
                                String.valueOf(beginsAt.getEpochSecond()), String.valueOf(endsAt.getEpochSecond()),
                                syntheticPoint ? "P" : "R"));
                        ics = timedEvent(uid, summary, note, beginsAt, endsAt, revision, syntheticPoint);
                    }
                    return new Desired(uid, "TASK", ics, fingerprint);
                }, userId, Timestamp.from(from), Timestamp.from(to));
    }

    List<Desired> countdownEvents(long userId, ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        return jdbc.query("SELECT c.public_id,c.title,c.target_date,c.precise_time,c.note,COALESCE(g.name,'') " +
                        "FROM countdown c LEFT JOIN countdown_group g ON g.public_id=c.group_id AND g.deleted_at IS NULL " +
                        "WHERE c.user_id=? AND c.deleted_at IS NULL AND c.archived=0 AND c.target_date>=? " +
                        "AND c.target_date<? ORDER BY c.target_date,c.id",
                (result, index) -> {
                    String publicId = result.getString(1);
                    String title = result.getString(2);
                    LocalDate day = result.getDate(3).toLocalDate();
                    String precise = result.getString(4);
                    String note = result.getString(5);
                    String group = result.getString(6);
                    String uid = "countdown-" + publicId + "@workboard";
                    String summary = title == null ? "倒数日" : title;
                    StringBuilder description = new StringBuilder();
                    if (group != null && !group.isBlank()) description.append("分组：").append(group);
                    if (note != null && !note.isBlank()) {
                        if (description.length() > 0) description.append('\n');
                        description.append(note.trim());
                    }
                    LocalTime time = parseTime(precise);
                    if (time == null) {
                        return new Desired(uid, "COUNTDOWN",
                                allDayEvent(uid, summary, description.toString(), day, day, 0),
                                sha256(String.join("|", "CD", summary, description.toString(), day.toString())));
                    }
                    Instant at = day.atTime(time).atZone(zone).toInstant();
                    return new Desired(uid, "COUNTDOWN",
                            timedEvent(uid, summary, description.toString(), at, at.plusSeconds(1800), 0),
                            sha256(String.join("|", "CDT", summary, description.toString(),
                                    String.valueOf(at.getEpochSecond()))));
                }, userId, java.sql.Date.valueOf(today.minusDays(COUNTDOWN_PAST_DAYS)),
                java.sql.Date.valueOf(today.plusDays(COUNTDOWN_FUTURE_DAYS)));
    }


    /**
     * 每日记录：一天一条全天日程，把当天的工时、专注、流水都写进 DESCRIPTION。
     *
     * <p>为什么合成一条而不是各发一条：一天里流水可能有十几笔，逐条铺到日历上会把时间轴淹掉；
     * 合成「日报」之后，日历上每天只有一个条目，点开就是当天的全部明细。</p>
     *
     * <p>只导出有数据的日子，且仅回看 14 天 + 明天，避免一次性灌几百条空日程。</p>
     */
    List<Desired> dayEvents(long userId, ZoneId zone) {
        return dayEvents(userId, zone, new boolean[]{false});
    }

    List<Desired> dayEvents(long userId, ZoneId zone, boolean[] partialReadFailure) {
        LocalDate today = LocalDate.now(zone);
        LocalDate from = today.minusDays(14);
        LocalDate to = today.plusDays(1);

        Map<String, List<String>> work = new LinkedHashMap<>();
        Map<String, List<String>> focus = new LinkedHashMap<>();
        Map<String, List<String>> ledger = new LinkedHashMap<>();
        Map<String, Double> ledgerTotal = new LinkedHashMap<>();

        // 用 queryForList 而不是带 lambda 的 query：后者的重载在 RowMapper / RowCallbackHandler
        // 之间容易选错，表面上编译通过、副作用却不执行。
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT `date`,start_time,end_time,lunch_min,rest_min,overtime_min FROM work_record " +
                            "WHERE user_id=? AND deleted=FALSE AND `date`>=? AND `date`<? ORDER BY `date`",
                    userId, java.sql.Date.valueOf(from), java.sql.Date.valueOf(to))) {
                LocalDate day = ((java.sql.Date) row.get("date")).toLocalDate();
                LocalTime start = row.get("start_time") == null ? null : ((java.sql.Time) row.get("start_time")).toLocalTime();
                LocalTime end = row.get("end_time") == null ? null : ((java.sql.Time) row.get("end_time")).toLocalTime();
                int net = number(row.get("lunch_min")) + number(row.get("rest_min"));
                String range = (start == null ? "--:--" : start.toString()) + "–"
                        + (end == null ? "--:--" : end.toString());
                int minutes = (start != null && end != null)
                        ? (int) java.time.Duration.between(start, end).toMinutes() - net : 0;
                String text = range + " · 净 " + hoursText(minutes);
                int overtime = number(row.get("overtime_min"));
                if (overtime > 0) text += " · 加班 " + overtime + " 分钟";
                work.computeIfAbsent(day.toString(), key -> new ArrayList<>()).add(text);
            }
        } catch (RuntimeException exception) {
            partialReadFailure[0] = true;
            log.warn("CalDAV 读取工时记录失败 user={}: {}", userId, exception.getMessage());
        }

        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT DATE(f.started_at) d, COALESCE(t.title,h.name,'专注') title, SUM(f.actual_minutes) m " +
                            "FROM focus_session f LEFT JOIN task t ON t.id=f.task_id LEFT JOIN habit h ON h.id=f.habit_id " +
                            "WHERE f.user_id=? AND f.status='COMPLETED' AND f.started_at>=? AND f.started_at<? AND f.actual_minutes>0 " +
                            "GROUP BY DATE(f.started_at), COALESCE(t.title,h.name,'专注') ORDER BY m DESC",
                    userId, Timestamp.from(from.atStartOfDay(zone).toInstant()), Timestamp.from(to.atStartOfDay(zone).toInstant()))) {
                String day = String.valueOf(row.get("d"));
                focus.computeIfAbsent(day, key -> new ArrayList<>())
                        .add(row.get("title") + " " + hoursText(number(row.get("m"))));
            }
        } catch (RuntimeException exception) {
            partialReadFailure[0] = true;
            log.warn("CalDAV 读取专注记录失败 user={}: {}", userId, exception.getMessage());
        }

        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT x.occurred_on d, COALESCE(c.name,'未分类') name, x.amount, x.note " +
                            "FROM ledger_transaction x LEFT JOIN ledger_category c ON c.id=x.category_id " +
                            "WHERE x.user_id=? AND x.deleted=FALSE AND x.kind='EXPENSE' AND x.occurred_on>=? AND x.occurred_on<? " +
                            "ORDER BY x.occurred_on, x.amount DESC",
                    userId, java.sql.Date.valueOf(from), java.sql.Date.valueOf(to))) {
                String day = String.valueOf(row.get("d"));
                double amount = row.get("amount") == null ? 0 : ((java.math.BigDecimal) row.get("amount")).doubleValue();
                String note = row.get("note") == null ? null : String.valueOf(row.get("note")).trim();
                List<String> list = ledger.computeIfAbsent(day, key -> new ArrayList<>());
                if (list.size() < 10) {
                    list.add(row.get("name") + " ¥" + fmt(amount) + (note == null || note.isBlank() ? "" : " · " + note));
                }
                ledgerTotal.merge(day, amount, Double::sum);
            }
        } catch (RuntimeException exception) {
            partialReadFailure[0] = true;
            log.warn("CalDAV 读取账本流水失败 user={}: {}", userId, exception.getMessage());
        }

        java.util.LinkedHashSet<String> days = new java.util.LinkedHashSet<>();
        days.addAll(work.keySet());
        days.addAll(focus.keySet());
        days.addAll(ledger.keySet());

        List<Desired> events = new ArrayList<>();
        for (String day : days) {
            LocalDate date = LocalDate.parse(day);
            StringBuilder body = new StringBuilder();
            List<String> workLines = work.get(day);
            if (workLines != null && !workLines.isEmpty()) {
                body.append("工时\n");
                workLines.forEach(line -> body.append("· ").append(line).append('\n'));
            }
            List<String> focusLines = focus.get(day);
            if (focusLines != null && !focusLines.isEmpty()) {
                if (body.length() > 0) body.append('\n');
                body.append("专注\n");
                focusLines.forEach(line -> body.append("· ").append(line).append('\n'));
            }
            List<String> ledgerLines = ledger.get(day);
            if (ledgerLines != null && !ledgerLines.isEmpty()) {
                if (body.length() > 0) body.append('\n');
                body.append("流水\n");
                ledgerLines.forEach(line -> body.append("· ").append(line).append('\n'));
                Double total = ledgerTotal.get(day);
                if (total != null) body.append("合计支出 ¥").append(fmt(total)).append('\n');
            }
            String raw = body.toString().trim();
            if (raw.isEmpty()) continue;
            String text = raw.length() > 2000 ? raw.substring(0, 2000) : raw;
            String uid = "day-u" + userId + "-" + day + "@workboard";
            events.add(new Desired(uid, "DAY",
                    allDayEvent(uid, dayLabel(date), text, date, date, 0),
                    sha256(text)));
        }
        log.info("CalDAV 每日记录 {} 条（工时 {} 天 / 专注 {} 天 / 流水 {} 天）",
                events.size(), work.size(), focus.size(), ledger.size());
        return events;
    }

    private static int number(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }

    private static String fmt(double value) {
        return java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
    }

    private static String dayLabel(LocalDate date) {
        return String.format("%02d-%02d 记录", date.getMonthValue(), date.getDayOfMonth());
    }

    private static String hoursText(int minutes) {
        if (minutes <= 0) return "0h";
        return (Math.round(minutes / 6.0) / 10.0) + "h";
    }

    private String note(String listName, String priority, int total, int done, String description) {
        StringBuilder note = new StringBuilder("清单：").append(listName == null ? "收集箱" : listName);
        if (priority != null && !"NONE".equals(priority)) {
            note.append("\n优先级：").append(switch (priority) {
                case "HIGH" -> "高";
                case "MEDIUM" -> "中";
                case "LOW" -> "低";
                default -> priority;
            });
        }
        if (total > 0) note.append("\n检查项：").append(done).append('/').append(total);
        if (description != null && !description.isBlank()) {
            String trimmed = description.trim();
            note.append("\n\n").append(trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed);
        }
        return note.toString();
    }

    /**
     * 全天事件：iCal 的 DTEND 是**不含**的次日，所以结束日要 +1。
     * 这与飞书日历 API 的闭区间语义正好相反，两边不能共用同一套日期计算。
     */
    private String allDayEvent(String uid, String summary, String description,
                               LocalDate first, LocalDate last, int revision) {
        StringBuilder sb = calendar();
        sb.append("BEGIN:VEVENT\r\n")
                .append("UID:").append(uid).append("\r\n")
                .append("DTSTAMP:").append(UTC.format(Instant.now())).append("\r\n")
                .append("SEQUENCE:").append(Math.max(0, revision)).append("\r\n")
                .append("SUMMARY:").append(escape(summary)).append("\r\n");
        if (description != null && !description.isBlank()) {
            sb.append("DESCRIPTION:").append(escape(description)).append("\r\n");
        }
        sb.append("DTSTART;VALUE=DATE:").append(DATE.format(first)).append("\r\n")
                .append("DTEND;VALUE=DATE:").append(DATE.format(last.plusDays(1))).append("\r\n")
                .append("TRANSP:TRANSPARENT\r\n")
                .append("STATUS:CONFIRMED\r\n")
                .append("END:VEVENT\r\n")
                .append("END:VCALENDAR\r\n");
        return sb.toString();
    }

    private String timedEvent(String uid, String summary, String description,
                              Instant beginsAt, Instant endsAt, int revision) {
        return timedEvent(uid, summary, description, beginsAt, endsAt, revision, false);
    }

    private String timedEvent(String uid, String summary, String description,
                              Instant beginsAt, Instant endsAt, int revision, boolean syntheticPoint) {
        StringBuilder sb = calendar();
        sb.append("BEGIN:VEVENT\r\n")
                .append("UID:").append(uid).append("\r\n")
                .append("DTSTAMP:").append(UTC.format(Instant.now())).append("\r\n")
                .append("SEQUENCE:").append(Math.max(0, revision)).append("\r\n")
                .append("SUMMARY:").append(escape(summary)).append("\r\n");
        if (description != null && !description.isBlank()) {
            sb.append("DESCRIPTION:").append(escape(description)).append("\r\n");
        }
        // 用 UTC 而不是 TZID：省掉 VTIMEZONE 定义，客户端会按本地时区正确换算
        sb.append("DTSTART:").append(UTC.format(beginsAt)).append("\r\n")
                .append("DTEND:").append(UTC.format(endsAt)).append("\r\n");
        if (syntheticPoint) {
            // 标记由服务端补齐的 30 分钟默认时长，避免回写时把截止时间每次 +30 分钟漂移
            sb.append("X-WORKBOARD-POINT:1\r\n");
        }
        sb.append("TRANSP:TRANSPARENT\r\n")
                .append("STATUS:CONFIRMED\r\n")
                .append("END:VEVENT\r\n")
                .append("END:VCALENDAR\r\n");
        return sb.toString();
    }

    private StringBuilder calendar() {
        return new StringBuilder("BEGIN:VCALENDAR\r\n")
                .append("VERSION:2.0\r\n")
                .append("PRODID:-//WorkBoard//CalDAV//CN\r\n")
                .append("CALSCALE:GREGORIAN\r\n")
                .append("METHOD:PUBLISH\r\n");
    }


    // ---------------------------------------------------------------- 回写（客户端 → 网站）

    /**
     * 拉远端 etag，只有「etag 变了」的事件才回读内容。
     *
     * <p>判断依据是 etag 而不是「内容 hash」：我们自己 PUT 之后也会拿到新 etag，
     * 处理完把它记下来，下一轮就不会再进这里。真正需要防的是来回振荡，
     * 所以在回写前会逐字段比对，完全一致就只更新 etag、不写库。</p>
     */
    private int pull(long userId, String collection, ZoneId zone) {
        Map<String, String> etags;
        try {
            etags = propfindEtags(collection);
        } catch (RuntimeException exception) {
            log.warn("CalDAV 拉取远端事件失败：{}", exception.getMessage());
            return 0;
        }
        int written = 0;
        for (Map.Entry<String, String> entry : etags.entrySet()) {
            String uid = uidOf(entry.getKey());
            if (uid == null || uid.startsWith("countdown-") || uid.startsWith("day-")) continue;
            String etag = entry.getValue();
            List<Row> rows = jdbc.query("SELECT event_uid,kind,fingerprint,etag FROM caldav_event " +
                            "WHERE user_id=? AND event_uid=?",
                    (rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)),
                    userId, uid);
            if (rows.isEmpty()) continue;
            Row row = rows.get(0);
            if (etag != null && etag.equals(row.etag())) continue;

            String ics = fetch(collection, uid);
            if (ics == null) continue;
            try {
                boolean updated = apply(userId, uid, ics, zone);
                if (updated) {
                    written += 1;
                    // 回写成功后立刻刷新 fingerprint，避免紧随其后的推送把客户端刚改的属性重新覆盖
                    String nextFingerprint = taskFingerprintFor(userId, uid, zone);
                    if (nextFingerprint != null) {
                        jdbc.update("UPDATE caldav_event SET etag=?,fingerprint=?,synced_at=CURRENT_TIMESTAMP(3) " +
                                        "WHERE user_id=? AND event_uid=?",
                                etag, nextFingerprint, userId, uid);
                        continue;
                    }
                }
                // 只有成功处理才记录 etag；失败要保留旧值，否则下一轮会被跳过、永远不再重试
                jdbc.update("UPDATE caldav_event SET etag=? WHERE user_id=? AND event_uid=?", etag, userId, uid);
            } catch (RuntimeException exception) {
                log.warn("CalDAV 回写失败 uid={}：{}", uid, exception.getMessage());
            }
        }
        return written;
    }

    private Map<String, String> propfindEtags(String collection) {
        String path = collection.endsWith("/") ? collection : collection + "/";
        String body = """
                <?xml version="1.0" encoding="utf-8"?>
                <D:propfind xmlns:D="DAV:"><D:prop><D:getetag/></D:prop></D:propfind>""";
        var response = client.method(org.springframework.http.HttpMethod.valueOf("PROPFIND"))
                .uri(baseUrl + path)
                .header("Authorization", authorization())
                .header("Depth", "1")
                .header("Content-Type", "application/xml; charset=utf-8")
                .body(body)
                .retrieve()
                .toEntity(String.class);
        Map<String, String> result = new LinkedHashMap<>();
        try {
            var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            var document = factory.newDocumentBuilder()
                    .parse(new java.io.ByteArrayInputStream(
                            response.getBody() == null ? new byte[0]
                                    : response.getBody().getBytes(StandardCharsets.UTF_8)));
            var responses = document.getElementsByTagNameNS("DAV:", "response");
            for (int i = 0; i < responses.getLength(); i += 1) {
                var element = (org.w3c.dom.Element) responses.item(i);
                var hrefs = element.getElementsByTagNameNS("DAV:", "href");
                var etags = element.getElementsByTagNameNS("DAV:", "getetag");
                if (hrefs.getLength() == 0 || etags.getLength() == 0) continue;
                String href = hrefs.item(0).getTextContent();
                String etag = etags.item(0).getTextContent();
                if (href == null || !href.endsWith(".ics")) continue;
                result.put(href, etag == null ? "" : etag.replace("\"", "").trim());
            }
        } catch (Exception exception) {
            throw new IllegalStateException("解析 PROPFIND 失败：" + exception.getMessage(), exception);
        }
        return result;
    }

    private String fetch(String collection, String uid) {
        String path = collection.endsWith("/") ? collection : collection + "/";
        try {
            var response = client.get().uri(baseUrl + path + uid + ".ics")
                    .header("Authorization", authorization())
                    .retrieve()
                    .toEntity(String.class);
            return response.getBody();
        } catch (RuntimeException exception) {
            return null;
        }
    }

    /** 把远端事件写回任务；完全一致时返回 false（只更新 etag，不写库）。 */
    private boolean apply(long userId, String uid, String ics, ZoneId zone) {
        Parsed parsed = parse(ics);
        if (parsed == null || parsed.summary() == null) return false;
        String publicId = uid.substring("task-".length(), uid.indexOf('@'));
        List<Object[]> rows = jdbc.query(
                "SELECT id,title,start_at,due_at,all_day FROM task WHERE public_id=? AND user_id=? AND deleted=FALSE",
                (rs, i) -> new Object[]{rs.getLong(1), rs.getString(2), rs.getTimestamp(3), rs.getTimestamp(4), rs.getBoolean(5)},
                publicId, userId);
        if (rows.isEmpty()) return false;
        Object[] row = rows.get(0);
        String currentTitle = (String) row[1];
        java.time.Instant currentStart = row[2] == null ? null : ((Timestamp) row[2]).toInstant();
        java.time.Instant currentDue = row[3] == null ? null : ((Timestamp) row[3]).toInstant();
        boolean currentAllDay = (Boolean) row[4];

        java.time.Instant newStart;
        java.time.Instant newDue;
        if (parsed.allDay()) {
            LocalDate startDay = LocalDate.parse(parsed.dtStart(), DATE);
            LocalDate endDay = parsed.dtEnd() == null ? startDay : LocalDate.parse(parsed.dtEnd(), DATE);
            newStart = startDay.atStartOfDay(zone).toInstant();
            // iCal 的 DTEND 是不含的次日，减一天才是占用的最后一天
            LocalDate inclusiveEnd = (parsed.dtEnd() != null && endDay.isAfter(startDay)) ? endDay.minusDays(1) : startDay;
            newDue = inclusiveEnd.atStartOfDay(zone).toInstant();
        } else {
            newStart = parseInstant(parsed.dtStart(), parsed.startTzid(), zone);
            newDue = parseInstant(parsed.dtEnd(), parsed.endTzid(), zone);
            if (parsed.point() && newStart != null) {
                newDue = newStart;
                if (currentStart == null) newStart = null;
            } else if (newDue == null) {
                newDue = newStart;
            }
        }
        if (!parsed.point() && newStart == null) return false;
        if (newDue == null) return false;

        boolean sameTitle = parsed.summary().equals(currentTitle);
        boolean sameAllDay = currentAllDay == parsed.allDay();
        boolean sameStart;
        boolean sameDue;
        if (parsed.allDay() && currentAllDay && currentDue != null) {
            LocalDate currentStartDay = (currentStart == null ? currentDue : currentStart).atZone(zone).toLocalDate();
            LocalDate currentDueDay = currentDue.atZone(zone).toLocalDate();
            LocalDate incomingStartDay = newStart.atZone(zone).toLocalDate();
            LocalDate incomingDueDay = newDue.atZone(zone).toLocalDate();
            sameStart = currentStartDay.equals(incomingStartDay);
            sameDue = currentDueDay.equals(incomingDueDay);
        } else {
            sameStart = java.util.Objects.equals(currentStart, newStart);
            sameDue = currentDue != null && currentDue.equals(newDue);
        }
        if (sameTitle && sameStart && sameDue && sameAllDay) return false;

        java.time.Instant finalStart = newStart;
        java.time.Instant finalDue = newDue;
        boolean finalAllDay = parsed.allDay();
        runAs(userId, () -> {
            TaskModels.TaskItem current = tasks.get(publicId);
            TaskModels.TaskCommand command = new TaskModels.TaskCommand(
                    current.listId(), parsed.summary(), current.description(), current.priority(),
                    finalStart == null ? null : finalStart.toString(), finalDue.toString(), finalAllDay, current.timezone(),
                    null, current.parentId(), current.tagIds(),
                    current.checklist().stream().map(item -> new TaskModels.ChecklistCommand(
                            item.publicId(), item.title(), item.completed(), item.sortOrder(), item.remindAt())).toList(),
                    current.rrule(), current.recurrenceAnchor(), current.sortOrder(), current.itemKind());
            tasks.update(publicId, command, String.valueOf(current.revision()));
        });
        return true;
    }

    private String taskFingerprintFor(long userId, String uid, ZoneId zone) {
        int at = uid.indexOf('@');
        if (!uid.startsWith("task-") || at <= "task-".length()) return null;
        String publicId = uid.substring("task-".length(), at);
        List<String> rows = jdbc.query("SELECT t.title,t.description,t.start_at,t.due_at,t.all_day,t.priority," +
                        "l.name," +
                        "(SELECT COUNT(*) FROM task_checklist_item c WHERE c.task_id=t.id AND c.deleted=FALSE)," +
                        "(SELECT COUNT(*) FROM task_checklist_item c WHERE c.task_id=t.id AND c.deleted=FALSE" +
                        " AND c.completed=TRUE) " +
                        "FROM task t JOIN task_list l ON l.id=t.list_id " +
                        "WHERE t.public_id=? AND t.user_id=? AND t.deleted=FALSE AND t.due_at IS NOT NULL",
                (result, index) -> {
                    String title = result.getString(1);
                    String description = result.getString(2);
                    Timestamp startStamp = result.getTimestamp(3);
                    Instant due = result.getTimestamp(4).toInstant();
                    boolean allDay = result.getBoolean(5);
                    String priority = result.getString(6);
                    String listName = result.getString(7);
                    int total = result.getInt(8);
                    int done = result.getInt(9);
                    Instant start = startStamp == null ? null : startStamp.toInstant();
                    String note = note(listName, priority, total, done, description);
                    String summary = title == null ? "任务" : title;
                    if (allDay) {
                        LocalDate first = (start == null ? due : start).atZone(zone).toLocalDate();
                        LocalDate last = due.atZone(zone).toLocalDate();
                        if (last.isBefore(first)) last = first;
                        return sha256(String.join("|", "V", summary, note, first.toString(), last.toString()));
                    }
                    boolean syntheticPoint = !(start != null && start.isBefore(due));
                    Instant endsAt = syntheticPoint ? due.plusSeconds(1800) : due;
                    Instant beginsAt = syntheticPoint ? due : start;
                    return sha256(String.join("|", "T", summary, note,
                            String.valueOf(beginsAt.getEpochSecond()), String.valueOf(endsAt.getEpochSecond()),
                            syntheticPoint ? "P" : "R"));
                }, publicId, userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void runAs(long userId, Runnable action) {
        CurrentUser user;
        if (authService != null) {
            user = authService.loadUser(userId);
            if (user == null || !user.authorities().contains("task:write") || !user.authorities().contains("task:read")) {
                log.debug("跳过 CalDAV 回写：用户不可用或缺少任务权限 userId={}", userId);
                return;
            }
        } else {
            List<Object[]> users = jdbc.query("SELECT username,nickname FROM app_user WHERE id=? AND status='ACTIVE'",
                    (rs, i) -> new Object[]{rs.getString(1), rs.getString(2)}, userId);
            if (users.isEmpty()) return;
            user = new CurrentUser(userId, (String) users.get(0)[0], (String) users.get(0)[1], Set.of("task:read", "task:write"));
        }
        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(user, null,
                user.authorities().stream().map(SimpleGrantedAuthority::new).toList()));
        SecurityContextHolder.setContext(context);
        try {
            action.run();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    private record Parsed(String summary, String dtStart, String startTzid, String dtEnd, String endTzid,
                          boolean allDay, boolean point) {
    }

    /** 只解析 VEVENT 的顶层属性；续行（以空格开头）先拼回去，否则长标题会被截断。 */
    private Parsed parse(String ics) {
        if (ics == null) return null;
        String unfolded = ics.replace("\r\n ", "").replace("\n ", "");
        String summary = null;
        String start = null;
        String startTzid = null;
        String end = null;
        String endTzid = null;
        boolean allDay = false;
        boolean point = false;
        boolean inEvent = false;
        for (String line : unfolded.split("\\r?\\n")) {
            if (line.startsWith("BEGIN:VEVENT")) {
                inEvent = true;
                continue;
            }
            if (line.startsWith("END:VEVENT")) break;
            if (!inEvent) continue;
            if (line.startsWith("SUMMARY:")) summary = unescape(line.substring(8));
            else if (line.startsWith("X-WORKBOARD-POINT:1")) point = true;
            else if (line.startsWith("DTSTART")) {
                int idx = line.indexOf(':');
                if (idx > 0) {
                    String meta = line.substring(0, idx);
                    allDay = meta.contains("VALUE=DATE");
                    startTzid = extractTzid(meta);
                    start = line.substring(idx + 1).trim();
                }
            } else if (line.startsWith("DTEND")) {
                int idx = line.indexOf(':');
                if (idx > 0) {
                    endTzid = extractTzid(line.substring(0, idx));
                    end = line.substring(idx + 1).trim();
                }
            }
        }
        if (start == null) return null;
        return new Parsed(summary, start, startTzid, end, endTzid, allDay, point);
    }

    private static String extractTzid(String meta) {
        int idx = meta.indexOf("TZID=");
        if (idx < 0) return null;
        String rest = meta.substring(idx + 5);
        int semi = rest.indexOf(';');
        return (semi >= 0 ? rest.substring(0, semi) : rest).replace("\"", "").trim();
    }

    private java.time.Instant parseInstant(String value, String tzid, ZoneId fallbackZone) {
        if (value == null || value.isBlank()) return null;
        try {
            if (value.endsWith("Z")) {
                return java.time.LocalDateTime.parse(value.substring(0, value.length() - 1),
                        java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")).toInstant(java.time.ZoneOffset.UTC);
            }
            if (value.contains("T")) {
                ZoneId zone = fallbackZone;
                if (tzid != null && !tzid.isBlank()) {
                    try { zone = ZoneId.of(tzid); } catch (Exception ignored) { }
                }
                return java.time.LocalDateTime.parse(value,
                        java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")).atZone(zone).toInstant();
            }
            return LocalDate.parse(value, DATE).atStartOfDay(fallbackZone).toInstant();
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private String unescape(String value) {
        return value.replace("\\n", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\");
    }

    private String uidOf(String href) {
        if (href == null) return null;
        int slash = href.lastIndexOf('/');
        String name = slash >= 0 ? href.substring(slash + 1) : href;
        if (!name.endsWith(".ics")) return null;
        try {
            return java.net.URLDecoder.decode(name.substring(0, name.length() - 4), StandardCharsets.UTF_8);
        } catch (RuntimeException exception) {
            return name.substring(0, name.length() - 4);
        }
    }

    // ---------------------------------------------------------------- CalDAV 调用

    private String put(String collection, Desired item) {
        String path = collection.endsWith("/") ? collection : collection + "/";
        String url = baseUrl + path + item.uid() + ".ics";
        String body = fold(item.ics());
        var response = client.put().uri(url)
                .header("Authorization", authorization())
                .header("Content-Type", "text/calendar; charset=utf-8")
                .body(body)
                .retrieve()
                .toBodilessEntity();
        String etag = response.getHeaders().getETag();
        return etag == null ? null : etag.replace("\"", "");
    }

    private void delete(String collection, String uid) {
        String path = collection.endsWith("/") ? collection : collection + "/";
        String url = baseUrl + path + uid + ".ics";
        try {
            client.delete().uri(url)
                    .header("Authorization", authorization())
                    .retrieve()
                    .toBodilessEntity();
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound ignored) {
            // 本地记录还在但服务端已没有，视为删除成功
        }
    }

    private String authorization() {
        String raw = username + ":" + password;
        return "Basic " + java.util.Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- 工具

    private ZoneId zone(long userId) {
        List<String> rows = jdbc.query("SELECT timezone FROM task_setting WHERE user_id=?",
                (result, index) -> result.getString(1), userId);
        String value = rows.isEmpty() ? null : rows.get(0);
        if (value == null || value.isBlank()) return ZoneId.of("Asia/Shanghai");
        try {
            return ZoneId.of(value);
        } catch (RuntimeException exception) {
            return ZoneId.of("Asia/Shanghai");
        }
    }

    /** RFC 5545 转义：反斜杠、分号、逗号、换行。 */
    static String escape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n");
    }

    /**
     * 按 75 字节折行（中文一个字符 3 字节，不能按字符数算），
     * 续行以单个空格开头。不折行时部分客户端会截断长描述。
     */
    static String fold(String ics) {
        StringBuilder out = new StringBuilder(ics.length() + 64);
        for (String line : ics.split("\r\n", -1)) {
            if (line.isEmpty()) continue;
            byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
            if (bytes.length <= 73) {
                out.append(line).append("\r\n");
                continue;
            }
            int offset = 0;
            boolean first = true;
            while (offset < line.length()) {
                int take = Math.min(first ? 73 : 72, line.length() - offset);
                // 确保不超过字节上限（3 字节字符最多回退 2 个）
                while (take > 1 && line.substring(offset, offset + take)
                        .getBytes(StandardCharsets.UTF_8).length > (first ? 73 : 72)) {
                    take -= 1;
                }
                if (!first) out.append(' ');
                out.append(line, offset, offset + take).append("\r\n");
                offset += take;
                first = false;
            }
        }
        return out.toString();
    }

    private static LocalTime parseTime(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalTime.parse(value.length() > 5 ? value.substring(0, 5) : value);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static String text(Timestamp value) {
        return value == null ? null : value.toInstant().toString();
    }

    private static String shorten(String value) {
        if (value == null) return null;
        return value.length() > 500 ? value.substring(0, 500) : value;
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) out.append(String.format("%02x", b));
            return out.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("指纹计算失败", exception);
        }
    }

}
