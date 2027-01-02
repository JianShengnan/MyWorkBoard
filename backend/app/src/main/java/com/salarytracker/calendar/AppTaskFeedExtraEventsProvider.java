package com.salarytracker.calendar;

import com.salarytracker.task.TaskFeedExtraEventsProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Date;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 在 app 装配层将工时记录与账本流水注入任务域 ICS 订阅流。
 */
@Component
public class AppTaskFeedExtraEventsProvider implements TaskFeedExtraEventsProvider {
    private static final DateTimeFormatter ICS_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter ICS_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final JdbcTemplate jdbc;

    public AppTaskFeedExtraEventsProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void appendEvents(StringBuilder out, long userId, ZoneId zone) {
        appendEvents(out, userId, zone, false);
    }

    @Override
    public void appendEvents(StringBuilder out, long userId, ZoneId zone, boolean includeLedger) {
        appendWorkRecords(out, userId, zone);
        if (includeLedger && hasLedgerReadPermission(userId)) {
            appendLedger(out, userId, zone);
        }
    }

    private boolean hasLedgerReadPermission(long userId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_role ur " +
                        "JOIN role_permission rp ON rp.role_id = ur.role_id " +
                        "JOIN permission p ON p.id = rp.permission_id " +
                        "WHERE ur.user_id = ? AND p.code = 'ledger:read'",
                Integer.class, userId);
        return count != null && count > 0;
    }

    private void appendWorkRecords(StringBuilder out, long userId, ZoneId zone) {
        LocalDate since = LocalDate.now(zone).minusDays(90);
        List<WorkEvent> rows = jdbc.query("SELECT id,date,start_time,end_time,rest_min,overtime_min,note " +
                        "FROM work_record WHERE user_id=? AND deleted=FALSE AND date>=? ORDER BY date DESC,id DESC",
                (result, row) -> new WorkEvent(result.getLong(1), result.getDate(2).toLocalDate(),
                        result.getTime(3).toLocalTime(),
                        result.getTime(4) == null ? null : result.getTime(4).toLocalTime(),
                        result.getInt(5), result.getInt(6), result.getString(7)), userId, Date.valueOf(since));
        String stamp = ICS_TIME.format(Instant.now());
        for (WorkEvent item : rows) {
            if (item.endTime() == null) continue;
            LocalDateTime start = item.day().atTime(item.startTime());
            LocalDateTime end = item.day().atTime(item.endTime());
            if (!end.isAfter(start)) end = end.plusDays(1);
            StringBuilder description = new StringBuilder("工时记录");
            if (item.restMinutes() > 0) description.append("\n休息：").append(item.restMinutes()).append(" 分钟");
            if (item.overtimeMinutes() > 0) description.append("\n加班：").append(item.overtimeMinutes()).append(" 分钟");
            if (item.note() != null && !item.note().isBlank()) {
                description.append("\n备注：").append(item.note().trim());
            }
            out.append("BEGIN:VEVENT\r\nUID:work-").append(item.id()).append("@worktime\r\n")
                    .append("DTSTAMP:").append(stamp).append("\r\n")
                    .append("DTSTART:").append(ICS_TIME.format(start.atZone(zone).toInstant())).append("\r\n")
                    .append("DTEND:").append(ICS_TIME.format(end.atZone(zone).toInstant())).append("\r\n")
                    .append("SUMMARY:").append(escape("上班 " + item.startTime().toString().substring(0, 5)
                            + "–" + item.endTime().toString().substring(0, 5))).append("\r\n")
                    .append("CATEGORIES:").append(escape("工时")).append("\r\n")
                    .append("DESCRIPTION:").append(escape(description.toString())).append("\r\n")
                    .append("TRANSP:OPAQUE\r\nSTATUS:CONFIRMED\r\nEND:VEVENT\r\n");
        }
    }

    private void appendLedger(StringBuilder out, long userId, ZoneId zone) {
        LocalDate since = LocalDate.now(zone).minusDays(90);
        List<LedgerEvent> rows = jdbc.query("SELECT t.public_id,t.kind,t.amount,t.currency,t.occurred_on," +
                        "t.payee,t.note,t.member_name,COALESCE(c.name,''),COALESCE(a.name,'') " +
                        "FROM ledger_transaction t " +
                        "LEFT JOIN ledger_category c ON c.id=t.category_id " +
                        "LEFT JOIN ledger_account a ON a.id=t.account_id " +
                        "WHERE t.user_id=? AND t.deleted=FALSE AND t.occurred_on>=? " +
                        "AND t.kind IN ('EXPENSE','INCOME','BORROW_IN','LEND_OUT','COLLECT_DEBT','REPAY_DEBT') " +
                        "ORDER BY t.occurred_on DESC,t.id DESC",
                (result, row) -> new LedgerEvent(result.getString(1), result.getString(2),
                        result.getBigDecimal(3), result.getString(4), result.getDate(5).toLocalDate(),
                        result.getString(6), result.getString(7), result.getString(8),
                        result.getString(9), result.getString(10)), userId, Date.valueOf(since));
        String stamp = ICS_TIME.format(Instant.now());
        for (LedgerEvent item : rows) {
            boolean income = "INCOME".equals(item.kind()) || "BORROW_IN".equals(item.kind()) || "COLLECT_DEBT".equals(item.kind());
            String amount = money(item.currency(), item.amount());
            String label = item.payee() != null && !item.payee().isBlank() ? item.payee().trim()
                    : (!item.category().isBlank() ? item.category() : (income ? "收入" : "支出"));
            out.append("BEGIN:VEVENT\r\nUID:").append(item.publicId()).append("@ledger\r\n")
                    .append("DTSTAMP:").append(stamp).append("\r\n")
                    .append("DTSTART;VALUE=DATE:").append(ICS_DATE.format(item.day())).append("\r\n")
                    .append("DTEND;VALUE=DATE:").append(ICS_DATE.format(item.day().plusDays(1))).append("\r\n")
                    .append("SUMMARY:").append(escape(label + " " + (income ? "+" : "") + amount)).append("\r\n")
                    .append("CATEGORIES:").append(escape(item.category().isBlank()
                            ? (income ? "收入" : "支出") : item.category())).append("\r\n")
                    .append("DESCRIPTION:").append(escape(ledgerDescription(item, amount))).append("\r\n")
                    .append("TRANSP:TRANSPARENT\r\nSTATUS:CONFIRMED\r\nEND:VEVENT\r\n");
        }
    }

    private String ledgerDescription(LedgerEvent item, String amount) {
        StringBuilder description = new StringBuilder("金额：").append(amount)
                .append("（").append(switch (item.kind()) {
                    case "INCOME" -> "收入";
                    case "BORROW_IN" -> "借入";
                    case "LEND_OUT" -> "借出";
                    case "COLLECT_DEBT" -> "收回借款";
                    case "REPAY_DEBT" -> "还款";
                    default -> "支出";
                }).append("）");
        if (!item.category().isBlank()) description.append("\n分类：").append(item.category());
        if (!item.account().isBlank()) description.append("\n账户：").append(item.account());
        if (item.member() != null && !item.member().isBlank()) description.append("\n成员：").append(item.member());
        if (item.payee() != null && !item.payee().isBlank()) description.append("\n商户：").append(item.payee());
        if (item.note() != null && !item.note().isBlank()) description.append("\n备注：").append(item.note().trim());
        return description.toString();
    }

    private String money(String currency, BigDecimal amount) {
        String symbol = currency == null || "CNY".equals(currency) ? "¥" : currency + " ";
        return symbol + new DecimalFormat("#,##0.00").format(amount == null ? BigDecimal.ZERO : amount);
    }

    private String escape(String value) {
        return value.replace("\\", "\\\\").replace("\r", "")
                .replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;");
    }

    private record WorkEvent(long id, LocalDate day, LocalTime startTime, LocalTime endTime,
                             int restMinutes, int overtimeMinutes, String note) {
    }

    private record LedgerEvent(String publicId, String kind, BigDecimal amount, String currency,
                               LocalDate day, String payee, String note, String member,
                               String category, String account) {
    }
}
