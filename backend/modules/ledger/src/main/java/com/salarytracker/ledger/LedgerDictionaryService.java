package com.salarytracker.ledger;

import java.math.BigDecimal;
import java.util.List;

import static com.salarytracker.ledger.LedgerModels.*;

/**
 * 账本字典资源协作服务：账户、分类、商家与项目。
 */
final class LedgerDictionaryService {
    private final LedgerBookSupport support;

    LedgerDictionaryService(LedgerBookSupport support) {
        this.support = support;
    }

    List<Account> accounts(String bookPublicId, boolean includeHidden) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        String hidden = includeHidden ? "" : " AND a.hidden=FALSE";
        return DbRow.query(support.jdbc,
                "SELECT a.public_id,a.name,a.icon,a.account_type,a.currency,a.opening_balance,a.hidden,a.revision,a.created_at," +
                        "a.opening_balance+COALESCE(m.delta,0)+COALESCE(c.delta,0) balance " +
                        "FROM ledger_account a " +
                        "LEFT JOIN (" + LedgerBookSupport.ACCOUNT_MAIN_DELTA + ") m ON m.acc=a.id " +
                        "LEFT JOIN (" + LedgerBookSupport.ACCOUNT_COUNTERPARTY_DELTA + ") c ON c.acc=a.id " +
                        "WHERE a.book_id=? AND a.deleted=FALSE" + hidden +
                        " ORDER BY a.created_at,a.id",
                context.bookId(), context.bookId(), context.bookId(), context.bookId())
                .stream().map(support::accountView).toList();
    }

    Account createAccount(String bookPublicId, AccountCommand input, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        String publicId = support.requestedPublicId(input == null ? null : input.id());
        support.jdbc.update(
                "INSERT INTO ledger_account(public_id,user_id,book_id,name,icon,account_type,currency,opening_balance,hidden,created_by) " +
                        "VALUES(?,?,?,?,?,?,?,?,?,?)",
                publicId, context.userId(), context.bookId(), support.required(input == null ? null : input.name(), "name"),
                support.icon(input == null ? null : input.icon(), "wallet"),
                support.accountType(input == null ? null : input.accountType()),
                support.currency(input == null ? null : input.currency()),
                support.amount(input == null || input.openingBalance() == null ? 0 : input.openingBalance()),
                input != null && Boolean.TRUE.equals(input.hidden()),
                context.userId());
        Account result = account(context, publicId, true);
        support.changed(context, opId, "account.create", "account", publicId, "UPSERT", null, result);
        return result;
    }

    Account updateAccount(String bookPublicId, String resourceId, AccountCommand input, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        Account before = account(context, resourceId, true);
        support.checkRevision(ifMatch, before.revision());
        support.jdbc.update(
                "UPDATE ledger_account SET name=?,icon=?,account_type=?,currency=?,opening_balance=?,hidden=?,revision=revision+1 " +
                        "WHERE public_id=? AND book_id=? AND deleted=FALSE",
                support.optionalText(input == null ? null : input.name(), "name", before.name()),
                input != null && input.icon() != null ? support.icon(input.icon(), "wallet") : before.icon(),
                input != null && input.accountType() != null ? support.accountType(input.accountType()) : before.accountType(),
                input != null && input.currency() != null ? support.currency(input.currency()) : before.currency(),
                input != null && input.openingBalance() != null ? support.amount(input.openingBalance()) : before.openingBalance(),
                input != null && input.hidden() != null ? input.hidden() : before.hidden(),
                resourceId, context.bookId());
        Account result = account(context, resourceId, true);
        support.changed(context, opId, "account.update", "account", resourceId, "UPSERT", before, result);
        return result;
    }

    DeletedResource deleteAccount(String bookPublicId, String resourceId, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        Account before = account(context, resourceId, true);
        return support.softDeleteResource(bookPublicId, "account", resourceId, ifMatch, opId, before);
    }

    Account account(LedgerBookAccess.Context context, String publicId, boolean includeHidden) {
        String hidden = includeHidden ? "" : " AND a.hidden=FALSE";
        List<DbRow> rows = DbRow.query(support.jdbc,
                "SELECT a.id,a.public_id,a.name,a.icon,a.account_type,a.currency,a.opening_balance,a.hidden,a.revision,a.created_at " +
                        "FROM ledger_account a WHERE a.public_id=? AND a.book_id=? AND a.deleted=FALSE" + hidden,
                publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException("账户不存在");
        DbRow row = rows.get(0);
        long accountId = support.number(row.get("id"));
        BigDecimal mainDelta = support.jdbc.queryForObject(
                "SELECT COALESCE(SUM(CASE " +
                        "WHEN t.kind IN ('INCOME','BORROW_IN','COLLECT_DEBT') THEN t.amount " +
                        "WHEN t.kind IN ('EXPENSE','LEND_OUT','REPAY_DEBT','TRANSFER_OUT') THEN -t.amount " +
                        "WHEN t.kind='TRANSFER_IN' AND paired.gid IS NULL THEN t.amount ELSE 0 END),0) " +
                        "FROM ledger_transaction t LEFT JOIN (SELECT transfer_group_id gid FROM ledger_transaction " +
                        "WHERE book_id=? AND deleted=FALSE AND kind='TRANSFER_OUT' AND transfer_group_id IS NOT NULL " +
                        "GROUP BY transfer_group_id) paired ON paired.gid=t.transfer_group_id " +
                        "WHERE t.book_id=? AND t.deleted=FALSE AND t.account_id=?",
                BigDecimal.class, context.bookId(), context.bookId(), accountId);
        BigDecimal counterpartyDelta = support.jdbc.queryForObject(
                "SELECT COALESCE(SUM(t.amount),0) FROM ledger_transaction t " +
                        "WHERE t.book_id=? AND t.deleted=FALSE AND t.kind='TRANSFER_OUT' AND t.counterparty_account_id=?",
                BigDecimal.class, context.bookId(), accountId);
        BigDecimal opening = support.decimal(row.get("opening_balance"));
        BigDecimal balance = opening
                .add(mainDelta == null ? BigDecimal.ZERO : mainDelta)
                .add(counterpartyDelta == null ? BigDecimal.ZERO : counterpartyDelta);
        return new Account(support.text(row.get("public_id")), support.text(row.get("name")), support.text(row.get("icon")),
                support.text(row.get("account_type")), support.text(row.get("currency")), opening,
                balance, support.bool(row.get("hidden")), support.number(row.get("revision")),
                support.text(row.get("created_at")));
    }

    List<Category> categories(String bookPublicId, boolean includeHidden) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        String hidden = includeHidden ? "" : " AND c.hidden=FALSE";
        return DbRow.query(support.jdbc,
                "SELECT c.public_id,c.name,c.icon,c.kind,c.color,c.hidden,c.revision,c.created_at,parent.public_id parent_public_id " +
                        "FROM ledger_category c LEFT JOIN ledger_category parent ON parent.id=c.parent_id " +
                        "WHERE c.book_id=? AND c.deleted=FALSE" + hidden + " ORDER BY c.kind,c.parent_id,c.name",
                context.bookId()).stream().map(support::categoryView).toList();
    }

    Category createCategory(String bookPublicId, CategoryCommand input, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        String publicId = support.requestedPublicId(input == null ? null : input.id());
        String kind = support.categoryKind(input == null ? null : input.kind());
        Long parentId = support.internalId(context, "ledger_category", support.text(input == null ? null : input.parentId()), false);
        DbRow parent = null;
        if (parentId != null) {
            parent = DbRow.one(support.jdbc,
                    "SELECT public_id,name,kind,parent_id,color FROM ledger_category WHERE id=? AND book_id=? AND deleted=FALSE",
                    parentId, context.bookId());
            if (parent.get("parent_id") != null) throw new IllegalArgumentException("分类最多支持两级");
            if (!kind.equals(parent.get("kind"))) throw new IllegalArgumentException("父子分类类型必须一致");
        }
        support.jdbc.update(
                "INSERT INTO ledger_category(public_id,user_id,book_id,name,icon,kind,parent_id,color,hidden,created_by) " +
                        "VALUES(?,?,?,?,?,?,?,?,?,?)",
                publicId, context.userId(), context.bookId(), support.required(input == null ? null : input.name(), "name"),
                support.icon(input == null ? null : input.icon(), "tag"), kind, parentId,
                categoryInputColor(input, context.bookId(), kind, parentId, parent),
                input != null && Boolean.TRUE.equals(input.hidden()),
                context.userId());
        Category result = category(context, publicId, true);
        support.changed(context, opId, "category.create", "category", publicId, "UPSERT", null, result);
        return result;
    }

    Category updateCategory(String bookPublicId, String resourceId, CategoryCommand input, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        Category before = category(context, resourceId, true);
        support.checkRevision(ifMatch, before.revision());
        String kind = input != null && input.kind() != null ? support.categoryKind(input.kind()) : before.kind().name();
        String parentPublicId = input != null && input.parentId() != null ? support.text(input.parentId()) : support.text(before.parentId());
        Long parentId = support.internalId(context, "ledger_category", parentPublicId, false);
        if (resourceId.equals(parentPublicId)) throw new IllegalArgumentException("分类不能作为自己的父级");
        if (parentId != null) {
            DbRow parent = DbRow.one(support.jdbc,
                    "SELECT kind,parent_id FROM ledger_category WHERE id=? AND book_id=? AND deleted=FALSE",
                    parentId, context.bookId());
            if (parent.get("parent_id") != null) throw new IllegalArgumentException("分类最多支持两级");
            if (!kind.equals(parent.get("kind"))) throw new IllegalArgumentException("父子分类类型必须一致");
        }
        support.jdbc.update(
                "UPDATE ledger_category SET name=?,icon=?,kind=?,parent_id=?,color=?,hidden=?,revision=revision+1 " +
                        "WHERE public_id=? AND book_id=? AND deleted=FALSE",
                support.optionalText(input == null ? null : input.name(), "name", before.name()),
                input != null && input.icon() != null ? support.icon(input.icon(), "tag") : before.icon(),
                kind, parentId,
                input != null && input.color() != null ? support.textOr(input.color(), "#0f5132") : before.color(),
                input != null && input.hidden() != null ? input.hidden() : before.hidden(),
                resourceId, context.bookId());
        Category result = category(context, resourceId, true);
        support.changed(context, opId, "category.update", "category", resourceId, "UPSERT", before, result);
        return result;
    }

    DeletedResource deleteCategory(String bookPublicId, String resourceId, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        Long id = support.internalId(context, "ledger_category", resourceId, true);
        if (support.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_category WHERE parent_id=? AND deleted=FALSE",
                Long.class, id) > 0) {
            throw new IllegalArgumentException("请先删除或移动该分类下的二级分类");
        }
        Category before = category(context, resourceId, true);
        return support.softDeleteResource(bookPublicId, "category", resourceId, ifMatch, opId, before);
    }

    Category category(LedgerBookAccess.Context context, String publicId, boolean includeHidden) {
        String hidden = includeHidden ? "" : " AND c.hidden=FALSE";
        List<DbRow> rows = DbRow.query(support.jdbc,
                "SELECT c.public_id,c.name,c.icon,c.kind,c.color,c.hidden,c.revision,c.created_at,parent.public_id parent_public_id " +
                        "FROM ledger_category c LEFT JOIN ledger_category parent ON parent.id=c.parent_id " +
                        "WHERE c.public_id=? AND c.book_id=? AND c.deleted=FALSE" + hidden,
                publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException("分类不存在");
        return support.categoryView(rows.get(0));
    }

    List<NamedResource> merchants(String bookPublicId, boolean includeHidden) {
        return namedResources(support.access.resolve(bookPublicId), "merchant", includeHidden);
    }

    List<NamedResource> projects(String bookPublicId, boolean includeHidden) {
        return namedResources(support.access.resolve(bookPublicId), "project", includeHidden);
    }

    long namedResourceUsageCount(String bookPublicId, String type, String resourceId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        String column = switch (type) {
            case "merchant" -> "merchant_id";
            case "project" -> "project_id";
            default -> throw new IllegalArgumentException("仅支持查询商家或项目的流水引用数量");
        };
        long resourceIdValue = support.internalId(context, support.resourceTable(type).table(), resourceId, true);
        Long count = support.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_transaction WHERE book_id=? AND " + column + "=? AND deleted=FALSE",
                Long.class, context.bookId(), resourceIdValue);
        return count == null ? 0L : count;
    }

    NamedResource createNamedResource(String bookPublicId, String type, NamedResourceCommand input, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        LedgerBookSupport.ResourceTable table = support.resourceTable(type);
        String publicId = support.requestedPublicId(input == null ? null : input.id());
        if ("project".equals(type)) {
            support.jdbc.update(
                    "INSERT INTO ledger_project(public_id,book_id,name,icon,color,note,hidden,created_by) VALUES(?,?,?,?,?,?,?,?)",
                    publicId, context.bookId(), support.required(input == null ? null : input.name(), "name"),
                    support.icon(input == null ? null : input.icon(), "folder"),
                    support.textOr(input == null ? null : input.color(), "#0f5132"), support.text(input == null ? null : input.note()),
                    input != null && Boolean.TRUE.equals(input.hidden()), context.userId());
        } else {
            support.jdbc.update(
                    "INSERT INTO ledger_merchant(public_id,book_id,name,icon,note,hidden,created_by) VALUES(?,?,?,?,?,?,?)",
                    publicId, context.bookId(), support.required(input == null ? null : input.name(), "name"),
                    support.icon(input == null ? null : input.icon(), "shop"), support.text(input == null ? null : input.note()),
                    input != null && Boolean.TRUE.equals(input.hidden()), context.userId());
        }
        NamedResource result = namedResource(context, table, publicId, true);
        support.changed(context, opId, type + ".create", type, publicId, "UPSERT", null, result);
        return result;
    }

    NamedResource updateNamedResource(String bookPublicId, String type, String resourceId,
                                      NamedResourceCommand input, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        LedgerBookSupport.ResourceTable table = support.resourceTable(type);
        NamedResource before = namedResource(context, table, resourceId, true);
        support.checkRevision(ifMatch, before.revision());
        if ("project".equals(type)) {
            support.jdbc.update(
                    "UPDATE ledger_project SET name=?,icon=?,color=?,note=?,hidden=?,revision=revision+1 " +
                            "WHERE public_id=? AND book_id=? AND deleted=FALSE",
                    support.optionalText(input == null ? null : input.name(), "name", before.name()),
                    input != null && input.icon() != null ? support.icon(input.icon(), "folder") : before.icon(),
                    input != null && input.color() != null ? support.textOr(input.color(), "#0f5132") : before.color(),
                    input != null && input.note() != null ? support.text(input.note()) : before.note(),
                    input != null && input.hidden() != null ? input.hidden() : before.hidden(),
                    resourceId, context.bookId());
        } else {
            support.jdbc.update(
                    "UPDATE ledger_merchant SET name=?,icon=?,note=?,hidden=?,revision=revision+1 " +
                            "WHERE public_id=? AND book_id=? AND deleted=FALSE",
                    support.optionalText(input == null ? null : input.name(), "name", before.name()),
                    input != null && input.icon() != null ? support.icon(input.icon(), "shop") : before.icon(),
                    input != null && input.note() != null ? support.text(input.note()) : before.note(),
                    input != null && input.hidden() != null ? input.hidden() : before.hidden(),
                    resourceId, context.bookId());
        }
        NamedResource result = namedResource(context, table, resourceId, true);
        support.changed(context, opId, type + ".update", type, resourceId, "UPSERT", before, result);
        return result;
    }

    DeletedResource deleteNamedResource(String bookPublicId, String type, String resourceId, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        NamedResource before = namedResource(context, support.resourceTable(type), resourceId, true);
        return support.softDeleteResource(bookPublicId, type, resourceId, ifMatch, opId, before);
    }

    private List<NamedResource> namedResources(LedgerBookAccess.Context context, String type, boolean includeHidden) {
        LedgerBookSupport.ResourceTable table = support.resourceTable(type);
        String hidden = includeHidden ? "" : " AND hidden=FALSE";
        return DbRow.query(support.jdbc,
                "SELECT public_id,name,icon,note,hidden,revision,created_at" +
                        ("project".equals(type) ? ",color" : "") +
                        " FROM " + table.table() + " WHERE book_id=? AND deleted=FALSE" + hidden +
                        " ORDER BY name",
                context.bookId()).stream().map(row -> support.namedView(type, row)).toList();
    }

    NamedResource namedResource(LedgerBookAccess.Context context, LedgerBookSupport.ResourceTable table,
                                String publicId, boolean includeHidden) {
        String hidden = includeHidden ? "" : " AND hidden=FALSE";
        List<DbRow> rows = DbRow.query(support.jdbc,
                "SELECT public_id,name,icon,note,hidden,revision,created_at" +
                        ("project".equals(table.type()) ? ",color" : "") +
                        " FROM " + table.table() + " WHERE public_id=? AND book_id=? AND deleted=FALSE" + hidden,
                publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException(table.label() + "不存在");
        return support.namedView(table.type(), rows.get(0));
    }

    private String categoryInputColor(CategoryCommand input, long bookId, String kind, Long parentId, DbRow parent) {
        String requested = support.text(input == null ? null : input.color());
        if (!requested.isBlank() && !"#0f5132".equalsIgnoreCase(requested)) return requested;
        String name = support.required(input == null ? null : input.name(), "name");
        if (parentId == null) {
            int index = support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_category WHERE book_id=? AND parent_id IS NULL",
                    Integer.class, bookId);
            return LedgerBookSupport.primaryCategoryColor(kind, name, index);
        }
        int index = support.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_category WHERE book_id=? AND parent_id=? AND deleted=FALSE",
                Integer.class, bookId, parentId);
        return LedgerBookSupport.childCategoryColor(
                support.text(parent.get("color")),
                support.text(parent.get("public_id")).isBlank() ? support.text(parent.get("name")) : support.text(parent.get("public_id")),
                index);
    }
}
