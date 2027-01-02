package com.salarytracker.ledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.salarytracker.platform.ConflictException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.salarytracker.ledger.LedgerModels.*;

/**
 * 账本资源服务共享辅助：表映射、审计/同步追加、视图转换、配色与参数校验。
 */
final class LedgerBookSupport {
    static final Set<String> ROLE_PERMISSIONS = Set.of(
            "BOOK_DELETE", "RESOURCE_MANAGE", "MEMBER_MANAGE", "ROLE_MANAGE",
            "TRANSACTION_ANY_WRITE", "TRANSACTION_OWN_WRITE", "AUDIT_ALL_READ",
            "AUDIT_ALL_CLEAR", "AUDIT_SELF_READ", "RECYCLE_ALL", "RECYCLE_SELF",
            "IMPORT_EXPORT");
    static final Set<String> RESOURCE_ICONS = Set.of(
            "wallet", "bank-card", "cash", "coin", "food", "transport", "home",
            "shopping", "health", "education", "entertainment", "travel", "work",
            "user", "shop", "folder", "tag", "other", "bank-boc", "bank-abc",
            "bank-icbc", "bank-ccb", "bank-cmb", "bank-bocom", "bank-psbc",
            "alipay", "wechat-pay", "bills", "gift", "service", "location",
            "goods", "ticket", "trophy", "chat");
    /**
     * 账户列表余额拆分聚合再 join，避免 OR 条件引发全账本扫表。
     */
    static final String ACCOUNT_MAIN_DELTA =
            "SELECT t.account_id acc,SUM(CASE " +
                    "WHEN t.kind IN ('INCOME','BORROW_IN','COLLECT_DEBT') THEN t.amount " +
                    "WHEN t.kind IN ('EXPENSE','LEND_OUT','REPAY_DEBT','TRANSFER_OUT') THEN -t.amount " +
                    "WHEN t.kind='TRANSFER_IN' AND paired.gid IS NULL THEN t.amount ELSE 0 END) delta " +
                    "FROM ledger_transaction t LEFT JOIN (SELECT transfer_group_id gid FROM ledger_transaction " +
                    "WHERE book_id=? AND deleted=FALSE AND kind='TRANSFER_OUT' AND transfer_group_id IS NOT NULL " +
                    "GROUP BY transfer_group_id) paired ON paired.gid=t.transfer_group_id " +
                    "WHERE t.book_id=? AND t.deleted=FALSE AND t.account_id IS NOT NULL GROUP BY t.account_id";
    static final String ACCOUNT_COUNTERPARTY_DELTA =
            "SELECT t.counterparty_account_id acc,SUM(t.amount) delta FROM ledger_transaction t " +
                    "WHERE t.book_id=? AND t.deleted=FALSE AND t.counterparty_account_id IS NOT NULL " +
                    "AND t.kind='TRANSFER_OUT' GROUP BY t.counterparty_account_id";
    private static final double CATEGORY_HUE_BASE = 178;
    private static final double CATEGORY_HUE_STEP = 137.508;
    private static final Pattern HSL_COLOR = Pattern.compile(
            "hsl\\(\\s*(\\d{1,3})(?:deg)?[\\s,]+(\\d{1,3})%[\\s,]+(\\d{1,3})%\\s*\\)",
            Pattern.CASE_INSENSITIVE);

    final JdbcTemplate jdbc;
    final ObjectMapper mapper;
    final LedgerBookAccess access;
    final LedgerAuditService audit;

    LedgerBookSupport(JdbcTemplate jdbc, ObjectMapper mapper, LedgerBookAccess access, LedgerAuditService audit) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.access = access;
        this.audit = audit;
    }

    Long internalId(LedgerBookAccess.Context context, String table, String publicId, boolean required) {
        if (publicId == null || publicId.isBlank()) {
            if (required) throw new IllegalArgumentException("资源 ID 必填");
            return null;
        }
        ResourceTable mapped = table.startsWith("ledger_") ? resourceTableByName(table) : resourceTable(table);
        List<Long> rows = DbRow.query(jdbc,
                "SELECT id FROM " + mapped.table() + " WHERE public_id=? AND book_id=? AND deleted=FALSE",
                Long.class, publicId, context.bookId());
        if (rows.isEmpty()) {
            if (required) throw new IllegalArgumentException(mapped.label() + "不存在");
            return null;
        }
        return rows.get(0);
    }

    long internalIdAny(LedgerBookAccess.Context context, ResourceTable table, String publicId) {
        List<Long> rows = DbRow.query(jdbc,
                "SELECT id FROM " + table.table() + " WHERE public_id=? AND book_id=?",
                Long.class, publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException(table.label() + "不存在");
        return rows.get(0);
    }

    void changed(LedgerBookAccess.Context context,
                 String opId,
                 String auditAction,
                 String entity,
                 String entityId,
                 String operation,
                 Object before,
                 Object after) {
        audit.record(context, auditAction, entity, entityId, before, after);
        appendSync(context, opId, entity, entityId, operation, after);
    }

    void appendSync(LedgerBookAccess.Context context,
                    String opId,
                    String entity,
                    String entityId,
                    String operation,
                    Object payload) {
        String id = opId == null || opId.isBlank() ? UUID.randomUUID().toString() : opId;
        if (id.length() > 160) id = id.substring(0, 160);
        jdbc.update(
                "INSERT IGNORE INTO ledger_sync_oplog(user_id,book_id,actor_user_id,op_id,entity_type,entity_id,operation,payload_json) " +
                        "VALUES(?,?,?,?,?,?,?,?)",
                context.userId(), context.bookId(), context.userId(), id, entity, entityId,
                operation, json(payload));
    }

    DeletedResource softDeleteResource(String bookPublicId,
                                       String type,
                                       String resourceId,
                                       String ifMatch,
                                       String opId,
                                       ResourceView before) {
        LedgerBookAccess.Context context = access.resolve(bookPublicId);
        access.require(context, "RESOURCE_MANAGE");
        ResourceTable table = resourceTable(type);
        long revision = resourceRevision(before);
        checkRevision(ifMatch, revision);
        jdbc.update(
                "UPDATE " + table.table() + " SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,revision=revision+1 " +
                        "WHERE public_id=? AND book_id=? AND deleted=FALSE",
                resourceId, context.bookId());
        Long createdBy = resourceCreatedBy(before);
        DeletedResource result = tombstone(resourceId, revision + 1, createdBy);
        changed(context, opId, type + ".delete", type, resourceId, "DELETE", before, result);
        return result;
    }

    long resourceRevision(ResourceView resource) {
        if (resource instanceof Account value) return value.revision();
        if (resource instanceof Category value) return value.revision();
        if (resource instanceof NamedResource value) return value.revision();
        if (resource instanceof Member value) return value.revision();
        if (resource instanceof Role value) return value.revision();
        if (resource instanceof Budget value) return value.revision();
        throw new IllegalArgumentException("不支持的资源类型");
    }

    Long resourceCreatedBy(ResourceView resource) {
        if (resource instanceof Member value) return value.createdBy();
        if (resource instanceof Role value) return value.createdBy();
        return null;
    }

    DeletedResource deletedResource(LedgerBookAccess.Context context, ResourceTable table, String publicId) {
        List<DbRow> rows = DbRow.query(jdbc,
                "SELECT public_id,revision,created_by,deleted_at FROM " + table.table() +
                        " WHERE public_id=? AND book_id=? AND deleted=TRUE",
                publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException("回收站中不存在该资源");
        DbRow row = rows.get(0);
        return new DeletedResource(String.valueOf(row.get("public_id")), number(row.get("revision")),
                true, text(row.get("deleted_at")), number(row.get("created_by")), null, null);
    }

    static String primaryCategoryColor(String kind, String name, int index) {
        int hue = Math.floorMod((int) Math.round(CATEGORY_HUE_BASE + Math.max(0, index) * CATEGORY_HUE_STEP), 360);
        int lightness = 46 + Math.floorMod(index, 3) * 5;
        return "hsl(" + hue + " 64% " + lightness + "%)";
    }

    static String childCategoryColor(String parentColor, String familyKey, int index) {
        int hue = Math.floorMod(String.valueOf(familyKey).hashCode(), 360);
        Matcher matcher = HSL_COLOR.matcher(parentColor == null ? "" : parentColor.trim());
        if (matcher.matches()) hue = Math.floorMod(Integer.parseInt(matcher.group(1)), 360);
        int saturation = 58 + Math.floorMod(index, 2) * 8;
        int lightness = 38 + Math.floorMod(index, 6) * 8;
        return "hsl(" + hue + " " + saturation + "% " + lightness + "%)";
    }

    Book bookView(DbRow row) {
        return new Book(text(row.get("public_id")), text(row.get("name")), text(row.get("currency")),
                number(row.get("owner_user_id")), number(row.get("revision")), bool(row.get("archived")),
                text(row.get("role_code")), text(row.get("role_name")),
                row.get("role_permissions") == null ? List.of() : List.of(text(row.get("role_permissions")).split(",")),
                number(row.get("member_count")), number(row.get("transaction_count")), text(row.get("created_at")));
    }

    Account accountView(DbRow row) {
        return new Account(text(row.get("public_id")), text(row.get("name")), text(row.get("icon")),
                text(row.get("account_type")), text(row.get("currency")), decimal(row.get("opening_balance")),
                decimal(row.get("balance")), bool(row.get("hidden")), number(row.get("revision")),
                text(row.get("created_at")));
    }

    Category categoryView(DbRow row) {
        return new Category(text(row.get("public_id")), text(row.get("name")), text(row.get("icon")),
                CategoryKind.valueOf(text(row.get("kind"))), nullableText(row.get("parent_public_id")),
                text(row.get("color")), bool(row.get("hidden")), number(row.get("revision")),
                text(row.get("created_at")));
    }

    NamedResource namedView(String type, DbRow row) {
        return new NamedResource(text(row.get("public_id")), text(row.get("name")), text(row.get("icon")),
                nullableText(row.get("note")), "project".equals(type) ? nullableText(row.get("color")) : null,
                bool(row.get("hidden")), number(row.get("revision")), text(row.get("created_at")));
    }

    Member memberView(DbRow row) {
        String nickname = nullableText(row.get("nickname"));
        return new Member(text(row.get("public_id")), number(row.get("user_id")),
                row.get("created_by") == null ? null : number(row.get("created_by")), text(row.get("username")),
                nickname, nickname == null || nickname.isBlank() ? text(row.get("username")) : nickname,
                text(row.get("role_public_id")), text(row.get("role_code")), text(row.get("role_name")),
                text(row.get("icon")), number(row.get("revision")), text(row.get("created_at")));
    }

    Role roleView(DbRow row) {
        String permissions = text(row.get("permissions"));
        return new Role(text(row.get("public_id")), text(row.get("code")), text(row.get("name")),
                bool(row.get("system_role")), row.get("created_by") == null ? null : number(row.get("created_by")),
                permissions.isBlank() ? List.of() : List.of(permissions.split(",")), number(row.get("revision")),
                text(row.get("created_at")));
    }

    ResourceTable resourceTable(String type) {
        return switch (type) {
            case "account" -> new ResourceTable("account", "ledger_account", "账户");
            case "category" -> new ResourceTable("category", "ledger_category", "分类");
            case "merchant" -> new ResourceTable("merchant", "ledger_merchant", "商家");
            case "project" -> new ResourceTable("project", "ledger_project", "项目");
            case "budget" -> new ResourceTable("budget", "ledger_budget", "预算");
            case "role" -> new ResourceTable("role", "ledger_role", "角色");
            case "member" -> new ResourceTable("member", "ledger_book_member", "成员");
            default -> throw new IllegalArgumentException("不支持的资源类型：" + type);
        };
    }

    ResourceTable resourceTableByName(String table) {
        return switch (table) {
            case "ledger_account" -> resourceTable("account");
            case "ledger_category" -> resourceTable("category");
            case "ledger_merchant" -> resourceTable("merchant");
            case "ledger_project" -> resourceTable("project");
            case "ledger_budget" -> resourceTable("budget");
            case "ledger_role" -> resourceTable("role");
            case "ledger_book_member" -> resourceTable("member");
            default -> throw new IllegalArgumentException("不支持的数据表");
        };
    }

    DeletedResource tombstone(String publicId, long revision, Long createdBy) {
        return new DeletedResource(publicId, revision, true, java.time.Instant.now().toString(),
                createdBy, null, null);
    }

    String requestedPublicId(String id) {
        String value = text(id);
        if (value.isBlank()) return UUID.randomUUID().toString();
        try {
            UUID.fromString(value);
            return value;
        } catch (Exception exception) {
            throw new IllegalArgumentException("id 必须是 UUID");
        }
    }

    String required(Object input, String key) {
        String value = text(input);
        if (value.isBlank()) throw new IllegalArgumentException(key + " 必填");
        return value;
    }

    String optionalText(Object input, String key, String fallback) {
        if (input == null) return fallback;
        String value = text(input);
        if (value.isBlank()) throw new IllegalArgumentException(key + " 不能为空");
        return value;
    }

    String currency(Object value) {
        String result = textOr(value, "CNY").toUpperCase(Locale.ROOT);
        if (!result.matches("[A-Z]{3}")) throw new IllegalArgumentException("currency 必须是三位货币代码");
        return result;
    }

    String accountType(Object value) {
        String type = textOr(value, "cash").toLowerCase(Locale.ROOT);
        if (!Set.of("cash", "bank", "card", "wallet", "other").contains(type)) {
            throw new IllegalArgumentException("账户类型不正确");
        }
        return type;
    }

    String icon(Object value, String fallback) {
        String result = textOr(value, fallback).toLowerCase(Locale.ROOT);
        if (!RESOURCE_ICONS.contains(result) && !result.matches("[a-z0-9][a-z0-9-]{0,39}")) {
            throw new IllegalArgumentException("图标类型不正确");
        }
        return result;
    }

    String categoryKind(Object value) {
        String kind = text(value).toUpperCase(Locale.ROOT);
        if ("收入".equals(value)) kind = "INCOME";
        if ("支出".equals(value)) kind = "EXPENSE";
        if (!Set.of("INCOME", "EXPENSE").contains(kind)) throw new IllegalArgumentException("分类类型不正确");
        return kind;
    }

    BigDecimal amount(Object value) {
        try {
            return new BigDecimal(String.valueOf(value == null ? 0 : value))
                    .setScale(2, java.math.RoundingMode.HALF_UP);
        } catch (Exception exception) {
            throw new IllegalArgumentException("金额格式不正确");
        }
    }

    String textOr(Object value, String fallback) {
        String result = text(value);
        return result.isBlank() ? fallback : result;
    }

    String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    String nullableText(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    boolean bool(Object value) {
        return Boolean.TRUE.equals(value) || value instanceof Number number && number.intValue() != 0;
    }

    BigDecimal decimal(Object value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(value));
    }

    long number(Object value) {
        return value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value));
    }

    void checkRevision(String ifMatch, long revision) {
        if (ifMatch == null || ifMatch.isBlank()) return;
        try {
            long expected = Long.parseLong(ifMatch.replace("W/", "").replace("\"", ""));
            if (expected != revision) throw new ConflictException("资源版本已变化", revision);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("If-Match 必须是 revision");
        }
    }

    String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception exception) {
            return "{}";
        }
    }

    record ResourceTable(String type, String table, String label) {
    }
}
