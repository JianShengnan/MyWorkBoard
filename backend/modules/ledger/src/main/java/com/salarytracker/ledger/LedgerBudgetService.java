package com.salarytracker.ledger;

import com.salarytracker.platform.ConflictException;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.salarytracker.ledger.LedgerModels.*;

/**
 * 账本预算管理协作服务。
 */
final class LedgerBudgetService {
    private final LedgerBookSupport support;

    LedgerBudgetService(LedgerBookSupport support) {
        this.support = support;
    }

    List<Budget> budgets(String bookPublicId, String month) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        YearMonth ym = month == null || month.isBlank() ? YearMonth.now() : YearMonth.parse(month);
        String monthKey = ym.toString();
        List<DbRow> rows = DbRow.query(support.jdbc,
                "SELECT b.public_id,b.month_key,b.amount budget,b.revision,b.category_id,c.public_id category_public_id,c.name category " +
                        "FROM ledger_budget b LEFT JOIN ledger_category c ON c.id=b.category_id " +
                        "WHERE b.book_id=? AND b.month_key=? AND b.deleted=FALSE ORDER BY b.category_id IS NOT NULL,c.name",
                context.bookId(), monthKey);
        if (rows.isEmpty()) return List.of();

        LocalDate start = ym.atDay(1);
        LocalDate endExclusive = ym.plusMonths(1).atDay(1);
        BigDecimal totalSpent = BigDecimal.ZERO;
        Map<Long, BigDecimal> spentByCategory = new HashMap<>();
        for (DbRow agg : DbRow.query(support.jdbc,
                "SELECT t.category_id, c.parent_id, COALESCE(SUM(t.amount),0) spent " +
                        "FROM ledger_transaction t LEFT JOIN ledger_category c ON c.id=t.category_id " +
                        "WHERE t.book_id=? AND t.deleted=FALSE AND t.kind='EXPENSE' " +
                        "AND t.occurred_on>=? AND t.occurred_on<? GROUP BY t.category_id, c.parent_id",
                context.bookId(), Date.valueOf(start), Date.valueOf(endExclusive))) {
            BigDecimal amount = support.decimal(agg.get("spent"));
            totalSpent = totalSpent.add(amount);
            Object catObj = agg.get("category_id");
            if (catObj != null) {
                spentByCategory.merge(support.number(catObj), amount, BigDecimal::add);
            }
            Object parentObj = agg.get("parent_id");
            if (parentObj != null) {
                spentByCategory.merge(support.number(parentObj), amount, BigDecimal::add);
            }
        }
        List<Budget> result = new ArrayList<>(rows.size());
        for (DbRow row : rows) {
            Object catObj = row.get("category_id");
            BigDecimal spent = catObj == null ? totalSpent : spentByCategory.getOrDefault(support.number(catObj), BigDecimal.ZERO);
            result.add(new Budget(support.text(row.get("public_id")), support.nullableText(row.get("category_public_id")),
                    row.get("category") == null ? "月度总预算" : support.text(row.get("category")),
                    catObj == null ? "TOTAL" : "CATEGORY", support.text(row.get("month_key")),
                    support.decimal(row.get("budget")), spent, support.number(row.get("revision"))));
        }
        return result;
    }

    BigDecimal budgetSpent(String bookPublicId, String month, String categoryPublicId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        YearMonth ym = YearMonth.parse(month);
        Long categoryId = budgetCategoryId(context, categoryPublicId);
        return budgetSpentByCategoryId(context.bookId(), ym, categoryId);
    }

    private BigDecimal budgetSpentByCategoryId(long bookId, YearMonth ym, Long categoryId) {
        Date start = Date.valueOf(ym.atDay(1));
        Date endExclusive = Date.valueOf(ym.plusMonths(1).atDay(1));
        BigDecimal spent;
        if (categoryId == null) {
            spent = support.jdbc.queryForObject(
                    "SELECT COALESCE(SUM(t.amount),0) FROM ledger_transaction t " +
                            "WHERE t.book_id=? AND t.deleted=FALSE AND t.kind='EXPENSE' " +
                            "AND t.occurred_on>=? AND t.occurred_on<?",
                    BigDecimal.class, bookId, start, endExclusive);
        } else {
            spent = support.jdbc.queryForObject(
                    "SELECT COALESCE(SUM(t.amount),0) FROM ledger_transaction t " +
                            "LEFT JOIN ledger_category tc ON tc.id=t.category_id " +
                            "WHERE t.book_id=? AND t.deleted=FALSE AND t.kind='EXPENSE' " +
                            "AND t.occurred_on>=? AND t.occurred_on<? " +
                            "AND (t.category_id=? OR tc.parent_id=?)",
                    BigDecimal.class, bookId, start, endExclusive, categoryId, categoryId);
        }
        return spent == null ? BigDecimal.ZERO : spent;
    }

    Budget upsertBudget(String bookPublicId, BudgetCommand input, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        String month = budgetMonth(input);
        Object categoryInput = input == null ? null : input.categoryId();
        Long categoryId = budgetCategoryId(context, categoryInput);
        BigDecimal budgetAmount = positiveBudgetAmount(input == null ? null : input.budget());
        String publicId = support.requestedPublicId(input == null ? null : input.id());
        List<DbRow> existing = DbRow.query(support.jdbc,
                "SELECT public_id,deleted FROM ledger_budget WHERE book_id=? AND month_key=? " +
                        "AND ((category_id IS NULL AND ? IS NULL) OR category_id=?)",
                context.bookId(), month, categoryId, categoryId);
        Budget before = null;
        if (existing.isEmpty()) {
            if (ifMatch != null && !ifMatch.isBlank() && !"0".equals(ifMatch.trim())) {
                throw new ConflictException("预算已不存在或范围已变化", 0L);
            }
            support.jdbc.update(
                    "INSERT INTO ledger_budget(public_id,user_id,book_id,category_id,month_key,amount,created_by) " +
                            "VALUES(?,?,?,?,?,?,?)",
                    publicId, context.userId(), context.bookId(), categoryId, month,
                    budgetAmount, context.userId());
        } else {
            publicId = String.valueOf(existing.get(0).get("public_id"));
            boolean wasDeleted = support.bool(existing.get(0).get("deleted"));
            if (!wasDeleted) {
                before = budget(context, publicId, true);
                support.checkRevision(ifMatch, before.revision());
            }
            support.jdbc.update(
                    "UPDATE ledger_budget SET amount=?,deleted=FALSE,deleted_at=NULL,revision=revision+1 " +
                            "WHERE public_id=? AND book_id=?",
                    budgetAmount, publicId, context.bookId());
        }
        Budget result = budget(context, publicId, true);
        support.changed(context, opId, before == null ? "budget.create" : "budget.update",
                "budget", publicId, "UPSERT", before, result);
        return result;
    }

    DeletedResource deleteBudget(String bookPublicId, String budgetPublicId, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "RESOURCE_MANAGE");
        Budget before = budget(context, budgetPublicId, true);
        return support.softDeleteResource(bookPublicId, "budget", budgetPublicId, ifMatch, opId, before);
    }

    Budget budget(LedgerBookAccess.Context context, String publicId, boolean activeOnly) {
        String deleted = activeOnly ? " AND b.deleted=FALSE" : "";
        List<DbRow> rows = DbRow.query(support.jdbc,
                "SELECT b.public_id,b.month_key,b.amount budget,b.revision,b.category_id,c.public_id category_public_id,c.name category " +
                        "FROM ledger_budget b LEFT JOIN ledger_category c ON c.id=b.category_id " +
                        "WHERE b.public_id=? AND b.book_id=?" + deleted,
                publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException("预算不存在");
        DbRow row = rows.get(0);
        Object catObj = row.get("category_id");
        Long categoryId = catObj == null ? null : support.number(catObj);
        BigDecimal spent = budgetSpentByCategoryId(context.bookId(), YearMonth.parse(support.text(row.get("month_key"))), categoryId);
        return new Budget(support.text(row.get("public_id")), support.nullableText(row.get("category_public_id")),
                row.get("category") == null ? "月度总预算" : support.text(row.get("category")),
                categoryId == null ? "TOTAL" : "CATEGORY", support.text(row.get("month_key")),
                support.decimal(row.get("budget")), spent, support.number(row.get("revision")));
    }

    String budgetMonth(BudgetCommand input) {
        String value = support.required(input == null ? null : input.monthKey(), "monthKey");
        try {
            return YearMonth.parse(value).toString();
        } catch (Exception exception) {
            throw new IllegalArgumentException("monthKey 格式不正确，应为 YYYY-MM");
        }
    }

    BigDecimal positiveBudgetAmount(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            throw new IllegalArgumentException("amount 必填");
        }
        BigDecimal result = support.amount(value);
        if (result.signum() <= 0) throw new IllegalArgumentException("预算金额必须大于 0");
        return result;
    }

    Long budgetCategoryId(LedgerBookAccess.Context context, Object value) {
        String publicId = support.text(value);
        if (publicId.isBlank() || "0".equals(publicId)) return null;
        List<DbRow> rows = DbRow.query(support.jdbc,
                "SELECT id,kind,hidden FROM ledger_category " +
                        "WHERE public_id=? AND book_id=? AND deleted=FALSE",
                publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException("分类不存在");
        DbRow category = rows.get(0);
        if (!"EXPENSE".equals(String.valueOf(category.get("kind")))) {
            throw new IllegalArgumentException("预算只能关联支出分类");
        }
        Object hidden = category.get("hidden");
        if (Boolean.TRUE.equals(hidden) || (hidden instanceof Number number && number.intValue() != 0)) {
            throw new IllegalArgumentException("隐藏分类不能设置预算");
        }
        return support.number(category.get("id"));
    }
}
