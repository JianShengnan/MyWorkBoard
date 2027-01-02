package com.salarytracker.worktime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.InputStream;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class WorkdayCalendar {
    /** 类路径内置节假日 JSON 只读不变，整个 JVM 生命周期内每年只解析一次。 */
    private static final Map<Integer, Map<LocalDate, Boolean>> BUILTIN_BY_YEAR = new ConcurrentHashMap<>();

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    /** DB 节假日表按年缓存 10 分钟，消除重算历史工时或批量预览时的逐行 SELECT。 */
    private final Cache<Integer, Map<LocalDate, Boolean>> dbByYear = Caffeine.newBuilder()
            .maximumSize(32)
            .expireAfterWrite(Duration.ofMinutes(10))
            .build();

    WorkdayCalendar(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    boolean isOffDay(LocalDate date) {
        int year = date.getYear();
        Boolean dbOverride = loadDbYear(year).get(date);
        if (dbOverride != null) return dbOverride;

        Boolean builtin = loadBuiltinYear(year).get(date);
        if (builtin != null) return builtin;

        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

    int workdaysInMonth(YearMonth month) {
        int count = 0;
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            if (!isOffDay(month.atDay(day))) count++;
        }
        return count;
    }

    void evictYear(int year) {
        dbByYear.invalidate(year);
    }

    private Map<LocalDate, Boolean> loadDbYear(int year) {
        return dbByYear.get(year, y -> {
            Map<LocalDate, Boolean> map = new HashMap<>();
            jdbcTemplate.query(
                    "SELECT date, is_off FROM holiday WHERE year_key = ?",
                    rs -> {
                        java.sql.Date sqlDate = rs.getDate("date");
                        if (sqlDate != null) {
                            map.put(sqlDate.toLocalDate(), rs.getBoolean("is_off"));
                        }
                    }, y);
            return Map.copyOf(map);
        });
    }

    private Map<LocalDate, Boolean> loadBuiltinYear(int year) {
        return BUILTIN_BY_YEAR.computeIfAbsent(year, y -> {
            ClassPathResource resource = new ClassPathResource("holidays/" + y + ".json");
            if (!resource.exists()) return Map.of();
            Map<LocalDate, Boolean> map = new HashMap<>();
            try (InputStream input = resource.getInputStream()) {
                JsonNode days = objectMapper.readTree(input).path("days");
                for (JsonNode day : days) {
                    String raw = day.path("date").asText("");
                    if (!raw.isEmpty()) {
                        map.put(LocalDate.parse(raw), day.path("isOffDay").asBoolean(false));
                    }
                }
            } catch (Exception ignored) {
                // Fall back to the natural weekend when bundled calendar data cannot be read.
            }
            return Map.copyOf(map);
        });
    }
}
