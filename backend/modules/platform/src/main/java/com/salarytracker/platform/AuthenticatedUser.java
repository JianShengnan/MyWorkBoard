package com.salarytracker.platform;

/**
 * 供跨模块组件（如 {@link AuditAspect}）直接从 {@code SecurityContext} 提取当前登录用户 ID，
 * 避免 {@code platform} 模块反向依赖 {@code identity}，也省去每次审计写库前的 {@code SELECT id FROM app_user}。
 */
public interface AuthenticatedUser {
    long id();
}
