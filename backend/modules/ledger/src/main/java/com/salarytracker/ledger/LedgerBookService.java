package com.salarytracker.ledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.salarytracker.platform.ForbiddenException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Statement;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.salarytracker.ledger.LedgerModels.*;

/**
 * 账本领域门面服务：保留既有公开签名与事务语义，
 * 内部将字典资源、成员角色、预算与回收站职责委托给协作服务。
 */
@Service
public class LedgerBookService {
    private final JdbcTemplate jdbc;
    private final LedgerBookAccess access;
    private final LedgerAuditService audit;
    private final LedgerBookSupport support;
    private final LedgerDictionaryService dictionaries;
    private final LedgerMemberRoleService memberRoles;
    private final LedgerBudgetService budgets;
    private final LedgerRecycleService recycleService;

    public LedgerBookService(JdbcTemplate jdbc,
                             ObjectMapper mapper,
                             LedgerBookAccess access,
                             LedgerAuditService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
        this.support = new LedgerBookSupport(jdbc, mapper, access, audit);
        this.dictionaries = new LedgerDictionaryService(support);
        this.memberRoles = new LedgerMemberRoleService(support);
        this.budgets = new LedgerBudgetService(support);
        this.recycleService = new LedgerRecycleService(support, dictionaries, budgets, memberRoles);
    }

    @Transactional
    public List<Book> books() {
        access.ensureDefaultBook();
        long userId = access.resolve("default").userId();
        return DbRow.query(jdbc,
                "SELECT b.id,b.public_id,b.name,b.currency,b.owner_user_id,b.revision,b.archived,b.created_at," +
                        "r.code role_code,r.name role_name," +
                        "(SELECT GROUP_CONCAT(permission_code ORDER BY permission_code) FROM ledger_role_permission WHERE role_id=r.id) role_permissions," +
                        "(SELECT COUNT(*) FROM ledger_book_member all_members WHERE all_members.book_id=b.id AND all_members.deleted=FALSE) member_count," +
                        "(SELECT COUNT(*) FROM ledger_transaction all_transactions WHERE all_transactions.book_id=b.id " +
                        "AND all_transactions.deleted=FALSE AND all_transactions.kind<>'TRANSFER_IN') transaction_count " +
                        "FROM ledger_book b JOIN ledger_book_member m ON m.book_id=b.id " +
                        "JOIN ledger_role r ON r.id=m.role_id " +
                        "WHERE m.user_id=? AND m.deleted=FALSE AND b.deleted=FALSE AND r.deleted=FALSE ORDER BY b.created_at,b.id",
                userId).stream().map(support::bookView).toList();
    }

    @Transactional
    public Book createBook(BookCommand input) {
        LedgerBookAccess.Context defaultContext = access.resolve("default");
        String publicId = support.requestedPublicId(input == null ? null : input.id());
        String name = support.required(input == null ? null : input.name(), "name");
        String currency = support.currency(input == null ? null : input.currency());
        jdbc.update("INSERT INTO ledger_book(public_id,owner_user_id,name,currency) VALUES(?,?,?,?)",
                publicId, defaultContext.userId(), name, currency);
        long bookId = jdbc.queryForObject("SELECT id FROM ledger_book WHERE public_id=?", Long.class, publicId);
        access.seedRolesAndOwner(bookId, defaultContext.userId());

        String mode = input == null || input.mode() == null ? "" : input.mode().name();
        if ("SYSTEM_TEMPLATE".equals(mode)) {
            seedSystemTemplate(bookId, defaultContext.userId());
        } else if ("COPY".equals(mode)) {
            String sourceId = support.required(input.sourceBookId(), "sourceBookId");
            copyResources(access.resolve(sourceId), bookId, defaultContext.userId());
        }
        LedgerBookAccess.Context created = access.resolve(publicId);
        access.invalidateUser(created.userId());
        Book result = book(publicId, created.userId());
        audit.record(created, "book.create", "book", publicId, null, result);
        appendSync(created, UUID.randomUUID().toString(), "book", publicId, "UPSERT", result);
        return result;
    }

    @Transactional
    public Book updateBook(String bookPublicId, BookCommand input, String ifMatch) {
        LedgerBookAccess.Context context = access.resolve(bookPublicId);
        access.require(context, "RESOURCE_MANAGE");
        Book before = book(bookPublicId, context.userId());
        support.checkRevision(ifMatch, before.revision());
        String name = support.optionalText(input == null ? null : input.name(), "name", before.name());
        String currency = input != null && input.currency() != null
                ? support.currency(input.currency()) : before.currency();
        boolean archived = input == null || input.archived() == null ? before.archived() : input.archived();
        jdbc.update(
                "UPDATE ledger_book SET name=?,currency=?,archived=?,revision=revision+1 WHERE id=? AND deleted=FALSE",
                name, currency, archived, context.bookId());
        Book result = book(bookPublicId, context.userId());
        audit.record(context, "book.update", "book", bookPublicId, before, result);
        appendSync(context, UUID.randomUUID().toString(), "book", bookPublicId, "UPSERT", result);
        return result;
    }

    @Transactional
    public DeletedResource deleteBook(String bookPublicId, String ifMatch) {
        LedgerBookAccess.Context context = access.resolve(bookPublicId);
        if (!context.isOwner()) throw new ForbiddenException("只有账本主人可以删除账本");
        Book before = book(bookPublicId, context.userId());
        support.checkRevision(ifMatch, before.revision());
        long activeBooks = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_book_member m JOIN ledger_book b ON b.id=m.book_id " +
                        "WHERE m.user_id=? AND m.deleted=FALSE AND b.deleted=FALSE",
                Long.class, context.userId());
        if (activeBooks <= 1) throw new IllegalArgumentException("至少保留一个可用账本");
        jdbc.update(
                "UPDATE ledger_book SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,revision=revision+1 WHERE id=?",
                context.bookId());
        access.invalidateBook(context.bookId());
        DeletedResource result = support.tombstone(bookPublicId, before.revision() + 1, null);
        audit.record(context, "book.delete", "book", bookPublicId, before, result);
        appendSync(context, UUID.randomUUID().toString(), "book", bookPublicId, "DELETE", result);
        return result;
    }

    public BookDeletionImpact bookDeletionImpact(String bookPublicId) {
        LedgerBookAccess.Context context = access.resolve(bookPublicId);
        if (!context.isOwner()) throw new ForbiddenException("只有账本主人可以删除账本");
        Book value = book(bookPublicId, context.userId());
        long activeBooks = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_book_member m JOIN ledger_book b ON b.id=m.book_id " +
                        "WHERE m.user_id=? AND m.deleted=FALSE AND b.deleted=FALSE",
                Long.class, context.userId());
        return new BookDeletionImpact(value,
                count(context, "ledger_account", "deleted=FALSE"),
                count(context, "ledger_category", "deleted=FALSE"),
                count(context, "ledger_merchant", "deleted=FALSE"),
                count(context, "ledger_project", "deleted=FALSE"),
                count(context, "ledger_budget", "deleted=FALSE"),
                count(context, "ledger_book_member", "deleted=FALSE"),
                count(context, "ledger_role", "deleted=FALSE"),
                count(context, "ledger_transaction", "deleted=FALSE AND kind<>'TRANSFER_IN'"),
                count(context, "ledger_scheduled_task", "deleted=FALSE"),
                recycle(bookPublicId, 1, 1).total(),
                Math.max(0, activeBooks - 1));
    }

    public List<Account> accounts(String bookPublicId, boolean includeHidden) {
        return dictionaries.accounts(bookPublicId, includeHidden);
    }

    @Transactional
    public Account createAccount(String bookPublicId, AccountCommand input, String opId) {
        return dictionaries.createAccount(bookPublicId, input, opId);
    }

    @Transactional
    public Account updateAccount(String bookPublicId, String resourceId, AccountCommand input,
                                 String ifMatch, String opId) {
        return dictionaries.updateAccount(bookPublicId, resourceId, input, ifMatch, opId);
    }

    @Transactional
    public DeletedResource deleteAccount(String bookPublicId, String resourceId, String ifMatch, String opId) {
        return dictionaries.deleteAccount(bookPublicId, resourceId, ifMatch, opId);
    }

    public List<Category> categories(String bookPublicId, boolean includeHidden) {
        return dictionaries.categories(bookPublicId, includeHidden);
    }

    @Transactional
    public Category createCategory(String bookPublicId, CategoryCommand input, String opId) {
        return dictionaries.createCategory(bookPublicId, input, opId);
    }

    @Transactional
    public Category updateCategory(String bookPublicId, String resourceId, CategoryCommand input,
                                   String ifMatch, String opId) {
        return dictionaries.updateCategory(bookPublicId, resourceId, input, ifMatch, opId);
    }

    @Transactional
    public DeletedResource deleteCategory(String bookPublicId, String resourceId, String ifMatch, String opId) {
        return dictionaries.deleteCategory(bookPublicId, resourceId, ifMatch, opId);
    }

    public List<NamedResource> merchants(String bookPublicId, boolean includeHidden) {
        return dictionaries.merchants(bookPublicId, includeHidden);
    }

    public List<NamedResource> projects(String bookPublicId, boolean includeHidden) {
        return dictionaries.projects(bookPublicId, includeHidden);
    }

    public long namedResourceUsageCount(String bookPublicId, String type, String resourceId) {
        return dictionaries.namedResourceUsageCount(bookPublicId, type, resourceId);
    }

    @Transactional
    public NamedResource createNamedResource(String bookPublicId, String type,
                                             NamedResourceCommand input, String opId) {
        return dictionaries.createNamedResource(bookPublicId, type, input, opId);
    }

    @Transactional
    public NamedResource updateNamedResource(String bookPublicId, String type, String resourceId,
                                             NamedResourceCommand input, String ifMatch, String opId) {
        return dictionaries.updateNamedResource(bookPublicId, type, resourceId, input, ifMatch, opId);
    }

    @Transactional
    public DeletedResource deleteNamedResource(String bookPublicId, String type, String resourceId,
                                               String ifMatch, String opId) {
        return dictionaries.deleteNamedResource(bookPublicId, type, resourceId, ifMatch, opId);
    }

    public List<Member> members(String bookPublicId) {
        return memberRoles.members(bookPublicId);
    }

    public MemberCandidate memberCandidate(String bookPublicId, String username) {
        return memberRoles.memberCandidate(bookPublicId, username);
    }

    public long memberTransactionCount(String bookPublicId, String memberPublicId) {
        return memberRoles.memberTransactionCount(bookPublicId, memberPublicId);
    }

    public long roleMemberCount(String bookPublicId, String rolePublicId) {
        return memberRoles.roleMemberCount(bookPublicId, rolePublicId);
    }

    public List<String> validateCustomRolePermissions(Collection<?> raw) {
        return memberRoles.validateCustomRolePermissions(raw);
    }

    @Transactional
    public Member addMember(String bookPublicId, MemberCommand input, String opId) {
        return memberRoles.addMember(bookPublicId, input, opId);
    }

    @Transactional
    public Member updateMember(String bookPublicId, String memberPublicId, MemberCommand input,
                               String ifMatch, String opId) {
        return memberRoles.updateMember(bookPublicId, memberPublicId, input, ifMatch, opId);
    }

    @Transactional
    public DeletedResource deleteMember(String bookPublicId, String memberPublicId, String ifMatch, String opId) {
        return memberRoles.deleteMember(bookPublicId, memberPublicId, ifMatch, opId);
    }

    public List<Role> roles(String bookPublicId) {
        return memberRoles.roles(bookPublicId);
    }

    @Transactional
    public Role createRole(String bookPublicId, RoleCommand input, String opId) {
        return memberRoles.createRole(bookPublicId, input, opId);
    }

    @Transactional
    public Role updateRole(String bookPublicId, String rolePublicId, RoleCommand input,
                           String ifMatch, String opId) {
        return memberRoles.updateRole(bookPublicId, rolePublicId, input, ifMatch, opId);
    }

    @Transactional
    public DeletedResource deleteRole(String bookPublicId, String rolePublicId, String ifMatch, String opId) {
        return memberRoles.deleteRole(bookPublicId, rolePublicId, ifMatch, opId);
    }

    public List<Budget> budgets(String bookPublicId, String month) {
        return budgets.budgets(bookPublicId, month);
    }

    public BigDecimal budgetSpent(String bookPublicId, String month, String categoryPublicId) {
        return budgets.budgetSpent(bookPublicId, month, categoryPublicId);
    }

    @Transactional
    public Budget upsertBudget(String bookPublicId, BudgetCommand input, String opId) {
        return budgets.upsertBudget(bookPublicId, input, null, opId);
    }

    @Transactional
    public Budget upsertBudget(String bookPublicId, BudgetCommand input, String ifMatch, String opId) {
        return budgets.upsertBudget(bookPublicId, input, ifMatch, opId);
    }

    @Transactional
    public DeletedResource deleteBudget(String bookPublicId, String budgetPublicId, String ifMatch, String opId) {
        return budgets.deleteBudget(bookPublicId, budgetPublicId, ifMatch, opId);
    }

    @Transactional
    public ResourceView restoreResource(String bookPublicId, String type, String resourceId, String opId) {
        return recycleService.restoreResource(bookPublicId, type, resourceId, null, opId);
    }

    @Transactional
    public ResourceView restoreResource(String bookPublicId, String type, String resourceId,
                                        String ifMatch, String opId) {
        return recycleService.restoreResource(bookPublicId, type, resourceId, ifMatch, opId);
    }

    public RecyclePage recycle(String bookPublicId, int page, int pageSize) {
        return recycleService.recycle(bookPublicId, page, pageSize);
    }

    @Transactional
    public DeletedResource purgeResource(String bookPublicId, String type, String resourceId) {
        return recycleService.purgeResource(bookPublicId, type, resourceId, null);
    }

    @Transactional
    public DeletedResource purgeResource(String bookPublicId, String type, String resourceId, String ifMatch) {
        return recycleService.purgeResource(bookPublicId, type, resourceId, ifMatch);
    }

    // ---------- 包级共享桥接方法（供同包 Service 与单测调用） ----------

    String budgetMonth(BudgetCommand input) { return budgets.budgetMonth(input); }

    BigDecimal positiveBudgetAmount(Object value) { return budgets.positiveBudgetAmount(value); }

    Long budgetCategoryId(LedgerBookAccess.Context context, Object value) {
        return budgets.budgetCategoryId(context, value);
    }

    Account account(LedgerBookAccess.Context context, String publicId, boolean includeHidden) {
        return dictionaries.account(context, publicId, includeHidden);
    }

    Category category(LedgerBookAccess.Context context, String publicId, boolean includeHidden) {
        return dictionaries.category(context, publicId, includeHidden);
    }

    Long internalId(LedgerBookAccess.Context context, String table, String publicId, boolean required) {
        return support.internalId(context, table, publicId, required);
    }

    void appendSync(LedgerBookAccess.Context context, String opId, String entity,
                    String entityId, String operation, Object payload) {
        support.appendSync(context, opId, entity, entityId, operation, payload);
    }

    Book findBookOptional(String publicId, long userId) {
        try { return book(publicId, userId); } catch (IllegalArgumentException ignored) { return null; }
    }

    Account findAccountOptional(LedgerBookAccess.Context context, String publicId) {
        try { return dictionaries.account(context, publicId, true); } catch (IllegalArgumentException ignored) { return null; }
    }

    Category findCategoryOptional(LedgerBookAccess.Context context, String publicId) {
        try { return dictionaries.category(context, publicId, true); } catch (IllegalArgumentException ignored) { return null; }
    }

    NamedResource findNamedResourceOptional(LedgerBookAccess.Context context, String type, String publicId) {
        try { return dictionaries.namedResource(context, support.resourceTable(type), publicId, true); }
        catch (IllegalArgumentException ignored) { return null; }
    }

    Member findMemberOptional(LedgerBookAccess.Context context, String publicId) {
        try { return memberRoles.member(context, publicId, true); } catch (IllegalArgumentException ignored) { return null; }
    }

    Role findRoleOptional(LedgerBookAccess.Context context, String publicId) {
        try { return memberRoles.role(context, publicId, true); } catch (IllegalArgumentException ignored) { return null; }
    }

    static String primaryCategoryColor(String kind, String name, int index) {
        return LedgerBookSupport.primaryCategoryColor(kind, name, index);
    }

    static String childCategoryColor(String parentColor, String familyKey, int index) {
        return LedgerBookSupport.childCategoryColor(parentColor, familyKey, index);
    }

    private long count(LedgerBookAccess.Context context, String table, String condition) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE book_id=? AND " + condition,
                Long.class, context.bookId());
    }

    private Book book(String publicId, long userId) {
        List<DbRow> rows = DbRow.query(jdbc,
                "SELECT b.public_id,b.name,b.currency,b.owner_user_id,b.revision,b.archived,b.created_at," +
                        "r.code role_code,r.name role_name," +
                        "(SELECT GROUP_CONCAT(permission_code ORDER BY permission_code) FROM ledger_role_permission WHERE role_id=r.id) role_permissions," +
                        "(SELECT COUNT(*) FROM ledger_book_member all_members WHERE all_members.book_id=b.id AND all_members.deleted=FALSE) member_count," +
                        "(SELECT COUNT(*) FROM ledger_transaction all_transactions WHERE all_transactions.book_id=b.id " +
                        "AND all_transactions.deleted=FALSE AND all_transactions.kind<>'TRANSFER_IN') transaction_count " +
                        "FROM ledger_book b JOIN ledger_book_member m ON m.book_id=b.id " +
                        "JOIN ledger_role r ON r.id=m.role_id " +
                        "WHERE b.public_id=? AND m.user_id=? AND m.deleted=FALSE AND b.deleted=FALSE AND r.deleted=FALSE",
                publicId, userId);
        if (rows.isEmpty()) throw new IllegalArgumentException("账本不存在");
        return support.bookView(rows.get(0));
    }

    private void seedSystemTemplate(long bookId, long userId) {
        for (Object[] account : List.of(
                new Object[]{"现金", "cash"},
                new Object[]{"银行卡", "bank"},
                new Object[]{"支付宝", "wallet"},
                new Object[]{"微信钱包", "wallet"})) {
            jdbc.update(
                    "INSERT INTO ledger_account(public_id,user_id,book_id,name,account_type,created_by) VALUES(?,?,?,?,?,?)",
                    UUID.randomUUID().toString(), userId, bookId, account[0], account[1], userId);
        }
        seedCategory(bookId, userId, "日常支出", "EXPENSE", List.of("餐饮", "交通", "购物", "居住", "其他"));
        seedCategory(bookId, userId, "职业收入", "INCOME", List.of("工资收入", "奖金", "兼职", "其他"));
        seedCategory(bookId, userId, "资金往来", "EXPENSE", List.of("转账", "借出", "还债"));
        seedCategory(bookId, userId, "资金往来", "INCOME", List.of("转账", "借入", "收债"));
    }

    private void seedCategory(long bookId, long userId, String parentName, String kind, List<String> children) {
        String parentPublicId = UUID.randomUUID().toString();
        String parentColor = primaryCategoryColor(kind, parentName,
                jdbc.queryForObject("SELECT COUNT(*) FROM ledger_category WHERE book_id=? AND parent_id IS NULL",
                        Integer.class, bookId));
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                    "INSERT INTO ledger_category(public_id,user_id,book_id,name,kind,color,created_by) VALUES(?,?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, parentPublicId);
            statement.setLong(2, userId);
            statement.setLong(3, bookId);
            statement.setString(4, parentName);
            statement.setString(5, kind);
            statement.setString(6, parentColor);
            statement.setLong(7, userId);
            return statement;
        }, keyHolder);
        long parentId = keyHolder.getKey().longValue();
        for (String child : children) {
            jdbc.update(
                    "INSERT INTO ledger_category(public_id,user_id,book_id,name,kind,parent_id,color,created_by) VALUES(?,?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(), userId, bookId, child, kind, parentId,
                    childCategoryColor(parentColor, parentPublicId, children.indexOf(child)), userId);
        }
    }

    private void copyResources(LedgerBookAccess.Context source, long targetBookId, long userId) {
        for (DbRow account : DbRow.query(jdbc,
                "SELECT name,icon,account_type,currency,opening_balance,hidden FROM ledger_account " +
                        "WHERE book_id=? AND deleted=FALSE ORDER BY id",
                source.bookId())) {
            jdbc.update(
                    "INSERT INTO ledger_account(public_id,user_id,book_id,name,icon,account_type,currency,opening_balance,hidden,created_by) " +
                            "VALUES(?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(), userId, targetBookId, account.get("name"),
                    account.get("icon"), account.get("account_type"), account.get("currency"), account.get("opening_balance"),
                    account.get("hidden"), userId);
        }
        Map<Long, Long> categoryIds = new LinkedHashMap<>();
        for (DbRow category : DbRow.query(jdbc,
                "SELECT id,name,icon,kind,color,hidden FROM ledger_category WHERE book_id=? AND deleted=FALSE AND parent_id IS NULL ORDER BY id",
                source.bookId())) {
            long newId = insertCopiedCategory(targetBookId, userId, category, null);
            categoryIds.put(support.number(category.get("id")), newId);
        }
        for (DbRow category : DbRow.query(jdbc,
                "SELECT id,parent_id,name,icon,kind,color,hidden FROM ledger_category WHERE book_id=? AND deleted=FALSE AND parent_id IS NOT NULL ORDER BY id",
                source.bookId())) {
            Long parentId = categoryIds.get(support.number(category.get("parent_id")));
            insertCopiedCategory(targetBookId, userId, category, parentId);
        }
        for (DbRow merchant : DbRow.query(jdbc,
                "SELECT name,icon,note,hidden FROM ledger_merchant WHERE book_id=? AND deleted=FALSE ORDER BY id",
                source.bookId())) {
            jdbc.update(
                    "INSERT INTO ledger_merchant(public_id,book_id,name,icon,note,hidden,created_by) VALUES(?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(), targetBookId, merchant.get("name"), merchant.get("icon"), merchant.get("note"),
                    merchant.get("hidden"), userId);
        }
        for (DbRow project : DbRow.query(jdbc,
                "SELECT name,icon,color,note,hidden FROM ledger_project WHERE book_id=? AND deleted=FALSE ORDER BY id",
                source.bookId())) {
            jdbc.update(
                    "INSERT INTO ledger_project(public_id,book_id,name,icon,color,note,hidden,created_by) VALUES(?,?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(), targetBookId, project.get("name"), project.get("icon"), project.get("color"),
                    project.get("note"), project.get("hidden"), userId);
        }
    }

    private long insertCopiedCategory(long targetBookId, long userId, DbRow category, Long parentId) {
        KeyHolder holder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                    "INSERT INTO ledger_category(public_id,user_id,book_id,name,icon,kind,parent_id,color,hidden,created_by) " +
                            "VALUES(?,?,?,?,?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, UUID.randomUUID().toString());
            statement.setLong(2, userId);
            statement.setLong(3, targetBookId);
            statement.setString(4, String.valueOf(category.get("name")));
            statement.setString(5, String.valueOf(category.get("icon")));
            statement.setString(6, String.valueOf(category.get("kind")));
            if (parentId == null) statement.setNull(7, java.sql.Types.BIGINT);
            else statement.setLong(7, parentId);
            statement.setString(8, String.valueOf(category.get("color")));
            statement.setBoolean(9, Boolean.TRUE.equals(category.get("hidden")));
            statement.setLong(10, userId);
            return statement;
        }, holder);
        return holder.getKey().longValue();
    }
}
