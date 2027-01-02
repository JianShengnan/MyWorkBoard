package com.salarytracker.ledger;

import com.salarytracker.platform.ForbiddenException;

import java.util.ArrayList;
import java.util.List;

import static com.salarytracker.ledger.LedgerModels.*;

/**
 * 账本回收站、恢复与永久删除协作服务。
 */
final class LedgerRecycleService {
    private final LedgerBookSupport support;
    private final LedgerDictionaryService dictionaries;
    private final LedgerBudgetService budgets;
    private final LedgerMemberRoleService memberRoles;

    LedgerRecycleService(LedgerBookSupport support,
                         LedgerDictionaryService dictionaries,
                         LedgerBudgetService budgets,
                         LedgerMemberRoleService memberRoles) {
        this.support = support;
        this.dictionaries = dictionaries;
        this.budgets = budgets;
        this.memberRoles = memberRoles;
    }

    ResourceView restoreResource(String bookPublicId, String type, String resourceId, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        if (!context.isAdmin()) support.access.require(context, "RECYCLE_SELF");
        switch (type) {
            case "member" -> support.access.require(context, "MEMBER_MANAGE");
            case "role" -> support.access.require(context, "ROLE_MANAGE");
            case "account", "category", "merchant", "project", "budget" -> support.access.require(context, "RESOURCE_MANAGE");
            default -> { }
        }
        LedgerBookSupport.ResourceTable table = support.resourceTable(type);
        DeletedResource before = support.deletedResource(context, table, resourceId);
        support.checkRevision(ifMatch, before.revision());
        long createdBy = before.createdBy();
        if (!context.isAdmin() && createdBy != context.userId()) {
            throw new ForbiddenException("无权恢复他人删除的数据");
        }
        support.jdbc.update(
                "UPDATE " + table.table() + " SET deleted=FALSE,deleted_at=NULL,revision=revision+1 " +
                        "WHERE public_id=? AND book_id=?",
                resourceId, context.bookId());
        if ("member".equals(type) || "role".equals(type)) support.access.invalidateBook(context.bookId());
        ResourceView result = activeResource(context, table, resourceId);
        support.changed(context, opId, type + ".restore", type, resourceId, "UPSERT", before, result);
        return result;
    }

    RecyclePage recycle(String bookPublicId, int page, int pageSize) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        boolean all = context.isAdmin() || context.permissions().contains("RECYCLE_ALL");
        if (!all) support.access.require(context, "RECYCLE_SELF");
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), 100);
        List<RecycleItem> items = new ArrayList<>();
        addDeleted(items, context, "account", "ledger_account", "name", all);
        addDeleted(items, context, "category", "ledger_category", "name", all);
        addDeleted(items, context, "merchant", "ledger_merchant", "name", all);
        addDeleted(items, context, "project", "ledger_project", "name", all);
        addDeleted(items, context, "budget", "ledger_budget", "month_key", all);
        addDeleted(items, context, "role", "ledger_role", "name", all);
        addDeleted(items, context, "member", "ledger_book_member", "public_id", all);
        addDeletedTransactions(items, context, all);
        items.sort((left, right) -> String.valueOf(right.deletedAt())
                .compareTo(String.valueOf(left.deletedAt())));
        int from = Math.min((safePage - 1) * safeSize, items.size());
        int to = Math.min(from + safeSize, items.size());
        return new RecyclePage(items.subList(from, to), safePage, safeSize, items.size(),
                Math.max(1, (items.size() + safeSize - 1L) / safeSize));
    }

    DeletedResource purgeResource(String bookPublicId, String type, String resourceId, String ifMatch) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        if (!context.isAdmin()) throw new ForbiddenException("只有主人或管理员可以永久删除");
        LedgerBookSupport.ResourceTable table = support.resourceTable(type);
        DeletedResource before = support.deletedResource(context, table, resourceId);
        support.checkRevision(ifMatch, before.revision());
        if (isReferenced(table, context.bookId(), support.internalIdAny(context, table, resourceId))) {
            if ("member".equals(type) || "role".equals(type)) {
                throw new IllegalArgumentException("该资源仍被历史数据引用，不能永久删除");
            }
            support.jdbc.update(
                    "UPDATE " + table.table() + " SET name='已删除',revision=revision+1 WHERE public_id=? AND book_id=?",
                    resourceId, context.bookId());
            DeletedResource result = new DeletedResource(resourceId, before.revision() + 1,
                    true, before.deletedAt(), before.createdBy(), true, null);
            support.audit.record(context, type + ".anonymize", type, resourceId, before, result);
            return result;
        }
        if ("role".equals(type)) {
            long roleId = support.internalIdAny(context, table, resourceId);
            support.jdbc.update("DELETE FROM ledger_role_permission WHERE role_id=?", roleId);
        }
        support.jdbc.update("DELETE FROM " + table.table() + " WHERE public_id=? AND book_id=? AND deleted=TRUE",
                resourceId, context.bookId());
        support.audit.record(context, type + ".purge", type, resourceId, before, null);
        return new DeletedResource(resourceId, before.revision(), true,
                before.deletedAt(), before.createdBy(), null, true);
    }

    private ResourceView activeResource(LedgerBookAccess.Context context,
                                        LedgerBookSupport.ResourceTable table,
                                        String publicId) {
        return switch (table.type()) {
            case "account" -> dictionaries.account(context, publicId, true);
            case "category" -> dictionaries.category(context, publicId, true);
            case "merchant", "project" -> dictionaries.namedResource(context, table, publicId, true);
            case "budget" -> budgets.budget(context, publicId, true);
            case "member" -> memberRoles.member(context, publicId, true);
            case "role" -> memberRoles.role(context, publicId, true);
            default -> throw new IllegalArgumentException("不支持的资源类型");
        };
    }

    private void addDeleted(List<RecycleItem> target,
                            LedgerBookAccess.Context context,
                            String type,
                            String table,
                            String labelColumn,
                            boolean all) {
        String scope = all ? "" : " AND created_by=?";
        List<Object> args = new ArrayList<>();
        args.add(context.bookId());
        if (!all) args.add(context.userId());
        for (DbRow row : DbRow.query(support.jdbc,
                "SELECT public_id," + labelColumn + " label,created_by,revision,deleted_at FROM " + table +
                        " WHERE book_id=? AND deleted=TRUE" + scope,
                args.toArray())) {
            target.add(new RecycleItem(ResourceType.valueOf(type), String.valueOf(row.get("public_id")),
                    support.text(row.get("label")), support.text(row.get("deleted_at")), support.number(row.get("revision")),
                    support.number(row.get("created_by")), null, null));
        }
    }

    private void addDeletedTransactions(List<RecycleItem> target, LedgerBookAccess.Context context, boolean all) {
        String scope = all ? "" : " AND t.created_by=?";
        List<Object> args = new ArrayList<>();
        args.add(context.bookId());
        if (!all) args.add(context.userId());
        for (DbRow row : DbRow.query(support.jdbc,
                "SELECT t.public_id,t.occurred_on,t.payee,t.amount," +
                        "t.created_by,t.revision,t.deleted_at FROM ledger_transaction t " +
                        "WHERE t.book_id=? AND t.deleted=TRUE AND t.kind<>'TRANSFER_IN'" + scope,
                args.toArray())) {
            target.add(new RecycleItem(ResourceType.transaction, String.valueOf(row.get("public_id")),
                    support.text(row.get("payee")), support.text(row.get("deleted_at")), support.number(row.get("revision")),
                    support.number(row.get("created_by")), support.text(row.get("occurred_on")), support.decimal(row.get("amount"))));
        }
    }

    private boolean isReferenced(LedgerBookSupport.ResourceTable table, long bookId, long internalId) {
        return switch (table.type()) {
            case "account" -> support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_transaction WHERE book_id=? AND (account_id=? OR counterparty_account_id=?)",
                    Long.class, bookId, internalId, internalId) > 0
                    || support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_balance_snapshot WHERE account_id=?",
                    Long.class, internalId) > 0;
            case "category" -> support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_transaction WHERE book_id=? AND category_id=?",
                    Long.class, bookId, internalId) > 0
                    || support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_budget WHERE book_id=? AND category_id=?",
                    Long.class, bookId, internalId) > 0
                    || support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_category WHERE book_id=? AND parent_id=?",
                    Long.class, bookId, internalId) > 0;
            case "merchant" -> support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_transaction WHERE book_id=? AND merchant_id=?",
                    Long.class, bookId, internalId) > 0;
            case "project" -> support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_transaction WHERE book_id=? AND project_id=?",
                    Long.class, bookId, internalId) > 0;
            case "member" -> support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_transaction WHERE book_id=? AND member_id=?",
                    Long.class, bookId, internalId) > 0;
            case "role" -> support.jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ledger_book_member WHERE role_id=?",
                    Long.class, internalId) > 0;
            case "budget" -> false;
            default -> true;
        };
    }
}
