package com.salarytracker.platform;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditAspectTest {
    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void extractsUserIdFromAuthenticatedUserWithoutQueryingAppUser() throws Throwable {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CountDownLatch written = new CountDownLatch(1);
        AtomicReference<Object> capturedUserId = new AtomicReference<>();
        when(jdbc.update(contains("INSERT INTO audit_log"), any(Object[].class))).thenAnswer(invocation -> {
            capturedUserId.set(invocation.getArgument(1));
            written.countDown();
            return 1;
        });

        AuthenticatedUser principal = () -> 99L;
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));

        AuditAspect aspect = new AuditAspect(jdbc);
        try {
            ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
            Signature signature = mock(Signature.class);
            when(signature.getName()).thenReturn("updateSettings");
            when(joinPoint.getSignature()).thenReturn(signature);
            when(joinPoint.proceed()).thenReturn("ok");

            Audit audit = mock(Audit.class);
            when(audit.module()).thenReturn("worktime");
            when(audit.action()).thenReturn("settings.update");
            when(audit.targetType()).thenReturn("work_setting");

            Object result = aspect.record(joinPoint, audit);
            assertEquals("ok", result);
            assertTrue(written.await(3, TimeUnit.SECONDS));
            assertEquals(99L, capturedUserId.get());
            verify(jdbc, never()).query(contains("SELECT id FROM app_user"), any(org.springframework.jdbc.core.ResultSetExtractor.class), anyString());
        } finally {
            aspect.shutdown();
        }
    }
}
