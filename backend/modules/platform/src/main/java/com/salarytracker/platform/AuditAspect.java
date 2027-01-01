package com.salarytracker.platform;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Component
@org.aspectj.lang.annotation.Aspect
public class AuditAspect {
    private final JdbcTemplate jdbcTemplate;
    /** 审计落库走单线程有界队列异步写入，不阻塞业务请求的数据库事务与连接归还。 */
    private final ExecutorService auditWriter = new ThreadPoolExecutor(
            1, 1, 60L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(1024),
            runnable -> {
                Thread thread = new Thread(runnable, "audit-log-writer");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.DiscardOldestPolicy());

    public AuditAspect(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @org.aspectj.lang.annotation.Around("@annotation(audit)")
    public Object record(org.aspectj.lang.ProceedingJoinPoint joinPoint, Audit audit) throws Throwable {
        long started = System.currentTimeMillis();
        try {
            return joinPoint.proceed();
        } finally {
            try {
                Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                Long directUserId = null;
                String fallbackUsername = null;
                if (authentication != null && authentication.isAuthenticated()) {
                    Object principal = authentication.getPrincipal();
                    if (principal instanceof AuthenticatedUser user) {
                        directUserId = user.id();
                    } else if (authentication.getName() != null && !"anonymousUser".equals(authentication.getName())) {
                        fallbackUsername = authentication.getName();
                    }
                }
                HttpServletRequest request = null;
                if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
                    request = attributes.getRequest();
                }
                final Long resolvedUserId = directUserId;
                final String lookupUsername = fallbackUsername;
                final String module = audit.module();
                final String action = audit.action();
                final String targetType = audit.targetType();
                final String detailJson = "{\"method\":\"" + joinPoint.getSignature().getName() + "\"}";
                final String ip = request == null ? "" : request.getRemoteAddr();
                final String userAgent = request == null ? "" : request.getHeader("User-Agent");
                final long costMs = System.currentTimeMillis() - started;
                auditWriter.execute(() -> writeAudit(resolvedUserId, lookupUsername, module, action, targetType, detailJson, ip, userAgent, costMs));
            } catch (Exception ignored) {
            }
        }
    }

    private void writeAudit(Long resolvedUserId, String lookupUsername, String module, String action,
                            String targetType, String detailJson, String ip, String userAgent, long costMs) {
        try {
            Long userId = resolvedUserId;
            if (userId == null && lookupUsername != null) {
                userId = jdbcTemplate.query(
                        "SELECT id FROM app_user WHERE username=?",
                        result -> result.next() ? result.getLong(1) : null,
                        lookupUsername);
            }
            jdbcTemplate.update(
                    "INSERT INTO audit_log (user_id, module, action, target_type, detail_json, ip, user_agent, cost_ms) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    userId, module, action, targetType, detailJson, ip, userAgent, costMs);
        } catch (Exception ignored) {
        }
    }

    @PreDestroy
    void shutdown() {
        auditWriter.shutdown();
        try {
            if (!auditWriter.awaitTermination(3, TimeUnit.SECONDS)) {
                auditWriter.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            auditWriter.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
