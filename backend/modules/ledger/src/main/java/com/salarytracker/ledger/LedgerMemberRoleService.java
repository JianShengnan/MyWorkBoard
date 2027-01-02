package com.salarytracker.ledger;

import com.salarytracker.platform.ForbiddenException;
import org.springframework.dao.DuplicateKeyException;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static com.salarytracker.ledger.LedgerModels.*;

/**
 * 账本成员与自定义角色管理协作服务。
 */
final class LedgerMemberRoleService {
    private final LedgerBookSupport support;

    LedgerMemberRoleService(LedgerBookSupport support) {
        this.support = support;
    }

    List<Member> members(String bookPublicId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        return DbRow.query(support.jdbc,
                "SELECT m.public_id,m.user_id,m.created_by,m.icon,u.username,u.nickname,r.public_id role_public_id,r.code role_code,r.name role_name," +
                        "m.revision,m.created_at FROM ledger_book_member m JOIN app_user u ON u.id=m.user_id " +
                        "JOIN ledger_role r ON r.id=m.role_id WHERE m.book_id=? AND m.deleted=FALSE ORDER BY m.created_at,m.id",
                context.bookId()).stream().map(support::memberView).toList();
    }

    MemberCandidate memberCandidate(String bookPublicId, String username) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "MEMBER_MANAGE");
        String normalized = support.required(username, "username");
        List<DbRow> users = DbRow.query(support.jdbc,
                "SELECT id,username,nickname FROM app_user WHERE username=? AND status='ACTIVE'", normalized);
        if (users.isEmpty()) throw new IllegalArgumentException("该用户名未注册或账号不可用，请先确认用户名");
        DbRow user = users.get(0);
        long userId = support.number(user.get("id"));
        Integer existing = support.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_book_member WHERE book_id=? AND user_id=? AND deleted=FALSE",
                Integer.class, context.bookId(), userId);
        if (existing != null && existing > 0) throw new IllegalArgumentException("该用户已是当前账本成员");
        String nickname = support.text(user.get("nickname"));
        return new MemberCandidate(userId, normalized, nickname,
                nickname.isBlank() ? normalized : nickname);
    }

    long memberTransactionCount(String bookPublicId, String memberPublicId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        Member member = member(context, memberPublicId, true);
        Long count = support.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_transaction WHERE book_id=? AND member_id=" +
                        "(SELECT id FROM ledger_book_member WHERE public_id=? AND book_id=?)",
                Long.class, context.bookId(), member.id(), context.bookId());
        return count == null ? 0 : count;
    }

    long roleMemberCount(String bookPublicId, String rolePublicId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        Role role = role(context, rolePublicId, true);
        Long count = support.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_book_member WHERE book_id=? AND role_id=" +
                        "(SELECT id FROM ledger_role WHERE public_id=? AND book_id=?) AND deleted=FALSE",
                Long.class, context.bookId(), role.id(), context.bookId());
        return count == null ? 0 : count;
    }

    List<String> validateCustomRolePermissions(Collection<?> raw) {
        Set<String> requested = new LinkedHashSet<>();
        if (raw != null) {
            for (Object value : raw) {
                String permission = support.text(value).toUpperCase(Locale.ROOT);
                if (!LedgerBookSupport.ROLE_PERMISSIONS.contains(permission)
                        || "BOOK_DELETE".equals(permission)
                        || "AUDIT_ALL_CLEAR".equals(permission)
                        || "AUDIT_ALL_READ".equals(permission)) {
                    throw new IllegalArgumentException("不支持的角色权限: " + permission);
                }
                requested.add(permission);
            }
        }
        requested.add("AUDIT_SELF_READ");
        return List.copyOf(requested);
    }

    Member addMember(String bookPublicId, MemberCommand input, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "MEMBER_MANAGE");
        String username = support.required(input == null ? null : input.username(), "username");
        List<DbRow> users = DbRow.query(support.jdbc,
                "SELECT id FROM app_user WHERE username=? AND status='ACTIVE' FOR UPDATE", username);
        if (users.isEmpty()) throw new IllegalArgumentException("该用户名未注册或账号不可用，请先确认用户名");
        long userId = support.number(users.get(0).get("id"));
        Integer existingActive = support.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_book_member WHERE book_id=? AND user_id=? AND deleted=FALSE",
                Integer.class, context.bookId(), userId);
        if (existingActive != null && existingActive > 0) {
            throw new IllegalArgumentException("该用户已是当前账本成员");
        }
        String rolePublicId = support.text(input == null ? null : input.roleId());
        Long roleId = rolePublicId.isBlank()
                ? support.jdbc.queryForObject("SELECT id FROM ledger_role WHERE book_id=? AND code='MEMBER'", Long.class, context.bookId())
                : support.internalId(context, "ledger_role", rolePublicId, true);
        enforceRoleAssignmentAllowed(context, roleId, null);
        String memberPublicId = support.requestedPublicId(input == null ? null : input.id());
        try {
            support.jdbc.update(
                    "INSERT INTO ledger_book_member(public_id,book_id,user_id,role_id,icon,created_by) VALUES(?,?,?,?,?,?) " +
                            "ON DUPLICATE KEY UPDATE role_id=VALUES(role_id),icon=VALUES(icon),deleted=FALSE,deleted_at=NULL,revision=revision+1",
                    memberPublicId, context.bookId(), userId, roleId,
                    support.icon(input == null ? null : input.icon(), "user"), context.userId());
        } catch (DuplicateKeyException exception) {
            throw new IllegalArgumentException("该用户已是当前账本成员，请刷新后重试", exception);
        }
        Member result = memberByUser(context, userId);
        support.access.invalidateBook(context.bookId());
        support.changed(context, opId, "member.add", "member", result.id(), "UPSERT", null, result);
        return result;
    }

    Member updateMember(String bookPublicId, String memberPublicId, MemberCommand input, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "MEMBER_MANAGE");
        Member before = member(context, memberPublicId, true);
        support.checkRevision(ifMatch, before.revision());
        String rolePublicId = input != null && input.roleId() != null
                ? support.required(input.roleId(), "roleId") : before.roleId();
        long roleId = support.internalId(context, "ledger_role", rolePublicId, true);
        if ("OWNER".equals(before.roleCode()) && !rolePublicId.equals(before.roleId())) {
            throw new IllegalArgumentException("不能修改账本主人的角色");
        }
        String roleCode = support.jdbc.queryForObject(
                "SELECT code FROM ledger_role WHERE id=? AND book_id=? AND deleted=FALSE",
                String.class, roleId, context.bookId());
        if ("OWNER".equals(roleCode) && !"OWNER".equals(before.roleCode())) {
            throw new IllegalArgumentException("不能通过成员编辑转移账本所有权");
        }
        if (!rolePublicId.equals(before.roleId())) {
            if (!context.isOwner() && before.userId() == context.userId()) {
                throw new ForbiddenException("不能修改自己的角色");
            }
            if (!context.isOwner() && "ADMIN".equals(before.roleCode())) {
                throw new ForbiddenException("非账本主人不能修改管理员角色");
            }
            enforceRoleAssignmentAllowed(context, roleId, before.roleCode());
        }
        support.jdbc.update(
                "UPDATE ledger_book_member SET role_id=?,icon=?,revision=revision+1 WHERE public_id=? AND book_id=? AND deleted=FALSE",
                roleId,
                input != null && input.icon() != null ? support.icon(input.icon(), "user") : before.icon(),
                memberPublicId, context.bookId());
        Member result = member(context, memberPublicId, true);
        support.access.invalidateBook(context.bookId());
        support.changed(context, opId, "member.update", "member", memberPublicId, "UPSERT", before, result);
        return result;
    }

    DeletedResource deleteMember(String bookPublicId, String memberPublicId, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "MEMBER_MANAGE");
        Member before = member(context, memberPublicId, true);
        support.checkRevision(ifMatch, before.revision());
        if ("OWNER".equals(before.roleCode())) throw new IllegalArgumentException("不能移除账本主人");
        support.jdbc.update(
                "UPDATE ledger_book_member SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,revision=revision+1 " +
                        "WHERE public_id=? AND book_id=?",
                memberPublicId, context.bookId());
        DeletedResource result = support.tombstone(memberPublicId, before.revision() + 1, before.createdBy());
        support.access.invalidateBook(context.bookId());
        support.changed(context, opId, "member.delete", "member", memberPublicId, "DELETE", before, result);
        return result;
    }

    List<Role> roles(String bookPublicId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        return DbRow.query(support.jdbc,
                "SELECT r.public_id,r.code,r.name,r.system_role,r.created_by,r.revision,r.created_at," +
                        "GROUP_CONCAT(rp.permission_code ORDER BY rp.permission_code SEPARATOR ',') permissions " +
                        "FROM ledger_role r LEFT JOIN ledger_role_permission rp ON rp.role_id=r.id " +
                        "WHERE r.book_id=? AND r.deleted=FALSE GROUP BY r.id ORDER BY r.system_role DESC,r.id",
                context.bookId()).stream().map(support::roleView).toList();
    }

    Role createRole(String bookPublicId, RoleCommand input, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "ROLE_MANAGE");
        String publicId = support.requestedPublicId(input == null ? null : input.id());
        String code = "CUSTOM_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        support.jdbc.update(
                "INSERT INTO ledger_role(public_id,book_id,code,name,system_role,created_by) VALUES(?,?,?,?,FALSE,?)",
                publicId, context.bookId(), code, support.required(input == null ? null : input.name(), "name"), context.userId());
        long roleId = support.jdbc.queryForObject("SELECT id FROM ledger_role WHERE public_id=?", Long.class, publicId);
        enforcePermissionSubsetForCaller(context, input == null ? null : input.permissions());
        replacePermissions(roleId, input == null ? null : input.permissions());
        Role result = role(context, publicId, true);
        support.changed(context, opId, "role.create", "role", publicId, "UPSERT", null, result);
        return result;
    }

    Role updateRole(String bookPublicId, String rolePublicId, RoleCommand input, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "ROLE_MANAGE");
        Role before = role(context, rolePublicId, true);
        support.checkRevision(ifMatch, before.revision());
        if (before.systemRole()) throw new IllegalArgumentException("系统角色不可编辑");
        long editingRoleId = support.internalId(context, "ledger_role", rolePublicId, true);
        if (!context.isOwner() && editingRoleId == context.roleId()) {
            throw new ForbiddenException("非账本主人不能修改自身当前角色");
        }
        if (!context.isOwner() && input != null && input.permissions() != null) {
            enforcePermissionSubsetForCaller(context, input.permissions());
        }
        support.jdbc.update(
                "UPDATE ledger_role SET name=?,revision=revision+1 WHERE public_id=? AND book_id=? AND deleted=FALSE",
                support.optionalText(input == null ? null : input.name(), "name", before.name()),
                rolePublicId, context.bookId());
        if (input != null && input.permissions() != null) {
            replacePermissions(editingRoleId, input.permissions());
        }
        Role result = role(context, rolePublicId, true);
        support.access.invalidateBook(context.bookId());
        support.changed(context, opId, "role.update", "role", rolePublicId, "UPSERT", before, result);
        return result;
    }

    DeletedResource deleteRole(String bookPublicId, String rolePublicId, String ifMatch, String opId) {
        LedgerBookAccess.Context context = support.access.resolve(bookPublicId);
        support.access.require(context, "ROLE_MANAGE");
        Role before = role(context, rolePublicId, true);
        support.checkRevision(ifMatch, before.revision());
        if (before.systemRole()) throw new IllegalArgumentException("系统角色不可删除");
        long roleId = support.internalId(context, "ledger_role", rolePublicId, true);
        long members = support.jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_book_member WHERE role_id=? AND deleted=FALSE", Long.class, roleId);
        if (members > 0) throw new IllegalArgumentException("请先为使用该角色的成员更换角色");
        support.jdbc.update(
                "UPDATE ledger_role SET deleted=TRUE,deleted_at=CURRENT_TIMESTAMP,revision=revision+1 WHERE id=?",
                roleId);
        DeletedResource result = support.tombstone(rolePublicId, before.revision() + 1, before.createdBy());
        support.access.invalidateBook(context.bookId());
        support.changed(context, opId, "role.delete", "role", rolePublicId, "DELETE", before, result);
        return result;
    }

    Member member(LedgerBookAccess.Context context, String publicId, boolean activeOnly) {
        String deleted = activeOnly ? " AND m.deleted=FALSE" : "";
        List<DbRow> rows = DbRow.query(support.jdbc,
                "SELECT m.public_id,m.user_id,m.created_by,m.icon,u.username,u.nickname,r.public_id role_public_id,r.code role_code,r.name role_name," +
                        "m.revision,m.created_at FROM ledger_book_member m JOIN app_user u ON u.id=m.user_id " +
                        "JOIN ledger_role r ON r.id=m.role_id WHERE m.public_id=? AND m.book_id=?" + deleted,
                publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException("成员不存在");
        return support.memberView(rows.get(0));
    }

    private Member memberByUser(LedgerBookAccess.Context context, long userId) {
        DbRow row = DbRow.one(support.jdbc,
                "SELECT m.public_id,m.user_id,m.created_by,m.icon,u.username,u.nickname,r.public_id role_public_id,r.code role_code,r.name role_name," +
                        "m.revision,m.created_at FROM ledger_book_member m JOIN app_user u ON u.id=m.user_id " +
                        "JOIN ledger_role r ON r.id=m.role_id WHERE m.user_id=? AND m.book_id=? AND m.deleted=FALSE",
                userId, context.bookId());
        return support.memberView(row);
    }

    Role role(LedgerBookAccess.Context context, String publicId, boolean activeOnly) {
        String deleted = activeOnly ? " AND r.deleted=FALSE" : "";
        List<DbRow> rows = DbRow.query(support.jdbc,
                "SELECT r.public_id,r.code,r.name,r.system_role,r.created_by,r.revision,r.created_at," +
                        "GROUP_CONCAT(rp.permission_code ORDER BY rp.permission_code SEPARATOR ',') permissions " +
                        "FROM ledger_role r LEFT JOIN ledger_role_permission rp ON rp.role_id=r.id " +
                        "WHERE r.public_id=? AND r.book_id=?" + deleted + " GROUP BY r.id",
                publicId, context.bookId());
        if (rows.isEmpty()) throw new IllegalArgumentException("角色不存在");
        return support.roleView(rows.get(0));
    }

    private void enforceRoleAssignmentAllowed(LedgerBookAccess.Context context, long targetRoleId, String previousRoleCode) {
        String targetCode = support.jdbc.queryForObject(
                "SELECT code FROM ledger_role WHERE id=? AND book_id=? AND deleted=FALSE",
                String.class, targetRoleId, context.bookId());
        if ("OWNER".equals(targetCode)) {
            throw new ForbiddenException("不能直接授予账本主人角色");
        }
        if (context.isOwner()) return;
        if ("ADMIN".equals(targetCode) && !"ADMIN".equals(previousRoleCode)) {
            throw new ForbiddenException("只有账本主人可以授予管理员角色");
        }
        List<String> targetPerms = DbRow.query(support.jdbc,
                "SELECT permission_code FROM ledger_role_permission WHERE role_id=?", String.class, targetRoleId);
        if (!context.permissions().containsAll(targetPerms)) {
            throw new ForbiddenException("不能授予超出自身权限范围的角色");
        }
    }

    private void enforcePermissionSubsetForCaller(LedgerBookAccess.Context context, Object rawPermissions) {
        if (context.isOwner()) return;
        Collection<?> values = rawPermissions instanceof Collection<?> collection ? collection : List.of();
        List<String> requested = validateCustomRolePermissions(values);
        if (!context.permissions().containsAll(requested)) {
            throw new ForbiddenException("自定义角色权限不能超出自身当前权限");
        }
    }

    private void replacePermissions(long roleId, Object raw) {
        Collection<?> values = raw instanceof Collection<?> collection ? collection : List.of();
        List<String> requested = validateCustomRolePermissions(values);
        support.jdbc.update("DELETE FROM ledger_role_permission WHERE role_id=?", roleId);
        for (String permission : requested) {
            support.jdbc.update("INSERT INTO ledger_role_permission(role_id,permission_code) VALUES(?,?)",
                    roleId, permission);
        }
    }
}
