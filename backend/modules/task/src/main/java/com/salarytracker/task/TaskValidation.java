package com.salarytracker.task;

import com.salarytracker.platform.NotFoundException;

import java.sql.Timestamp;
import java.time.ZoneId;
import java.util.UUID;

/**
 * 任务域共享参数校验与转换工具，消除各 Service 间重复的 If-Match / UUID / 时区解析逻辑。
 */
final class TaskValidation {
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    private TaskValidation() {
    }

    static long requiredRevision(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 40) {
            throw new IllegalArgumentException("If-Match 必须是 revision");
        }
        String normalized = raw.trim().replace("W/", "").replace("\"", "");
        try {
            return Long.parseLong(normalized);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("If-Match 必须是 revision");
        }
    }

    static String requireUuid(String raw, String notFoundMessage) {
        try {
            return UUID.fromString(raw).toString();
        } catch (Exception exception) {
            throw new NotFoundException(notFoundMessage);
        }
    }

    static ZoneId safeZone(String raw) {
        try {
            return raw == null || raw.isBlank() ? DEFAULT_ZONE : ZoneId.of(raw.trim());
        } catch (Exception ignored) {
            return DEFAULT_ZONE;
        }
    }

    static String instant(Timestamp value) {
        return value == null ? null : value.toInstant().toString();
    }
}
