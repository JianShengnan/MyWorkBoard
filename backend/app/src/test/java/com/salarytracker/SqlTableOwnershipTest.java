package com.salarytracker;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 静态扫描各物理 Maven 模块的 Java 源码，守护 SQL 表归属边界，防止模块越界直查他域表。
 * 跨模块聚合必须留在 {@code app} 装配层或通过显式 SPI/领域服务协作完成。
 */
class SqlTableOwnershipTest {
    private static final Path BACKEND_ROOT = backendRoot();
    private static final Pattern CREATE_TABLE = Pattern.compile(
            "CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?`?([a-z][a-z0-9_]+)`?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SQL_TABLE_REF = Pattern.compile(
            "\\b(?:FROM|JOIN|INTO|UPDATE)\\s+`?([a-z][a-z0-9_]+)`?",
            Pattern.CASE_INSENSITIVE);

    private static final Map<String, List<String>> ALLOWED_PREFIXES = new LinkedHashMap<>();

    static {
        ALLOWED_PREFIXES.put("platform", List.of("audit_log", "app_user"));
        ALLOWED_PREFIXES.put("identity", List.of(
                "app_user", "role", "permission", "user_role", "role_permission", "refresh_token",
                "work_setting"));
        ALLOWED_PREFIXES.put("worktime", List.of("work_", "salary_monthly", "holiday", "idempotency_key"));
        ALLOWED_PREFIXES.put("ledger", List.of("ledger_", "app_user"));
        ALLOWED_PREFIXES.put("task", List.of(
                "task", "focus_", "habit", "countdown", "user_task_stats",
                "push_", "domain_event", "holiday", "app_user"));
        ALLOWED_PREFIXES.put("tools", List.of("quit_smoking_", "tool_preference", "idempotency_key", "app_user"));
        ALLOWED_PREFIXES.put("ai", List.of("ai_", "agent_", "mcp_", "ledger_book", "ledger_book_member"));
    }

    @Test
    void modulesOnlyQueryOwnedSqlTables() throws IOException {
        Set<String> knownTables = loadKnownTables();
        assertTrue(knownTables.size() >= 50, "Expected migration table catalog to be populated");

        List<String> violations = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : ALLOWED_PREFIXES.entrySet()) {
            String module = entry.getKey();
            List<String> allowed = entry.getValue();
            Path sourceRoot = BACKEND_ROOT.resolve("modules").resolve(module).resolve("src/main/java");
            if (!Files.isDirectory(sourceRoot)) continue;
            try (Stream<Path> files = Files.walk(sourceRoot)) {
                List<Path> javaFiles = files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
                for (Path file : javaFiles) {
                    String content = Files.readString(file, StandardCharsets.UTF_8);
                    Matcher matcher = SQL_TABLE_REF.matcher(content);
                    Set<String> seenInFile = new HashSet<>();
                    while (matcher.find()) {
                        String table = matcher.group(1).toLowerCase(Locale.ROOT);
                        if (!knownTables.contains(table) || !seenInFile.add(table)) continue;
                        if (!isAllowed(table, allowed)) {
                            Path relative = BACKEND_ROOT.relativize(file);
                            violations.add(module + " -> " + table + " (" + relative + ")");
                        }
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                () -> "发现跨模块越界 SQL 表引用:\n" + String.join("\n", violations));
    }

    private static boolean isAllowed(String table, List<String> allowed) {
        for (String rule : allowed) {
            if (rule.endsWith("_")) {
                if (table.startsWith(rule)) return true;
            } else if ("task".equals(rule) || "habit".equals(rule) || "countdown".equals(rule)) {
                if (table.equals(rule) || table.startsWith(rule + "_")) return true;
            } else if (table.equals(rule)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> loadKnownTables() throws IOException {
        Path migrationDir = BACKEND_ROOT.resolve("app/src/main/resources/db/migration");
        Set<String> tables = new HashSet<>();
        try (Stream<Path> files = Files.list(migrationDir)) {
            for (Path sql : files.filter(path -> path.toString().endsWith(".sql")).toList()) {
                Matcher matcher = CREATE_TABLE.matcher(Files.readString(sql, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    tables.add(matcher.group(1).toLowerCase(Locale.ROOT));
                }
            }
        }
        return tables;
    }

    private static Path backendRoot() {
        String configured = System.getProperty("maven.multiModuleProjectDirectory");
        if (configured != null && !configured.isBlank()) return Path.of(configured);
        Path workingDirectory = Path.of("").toAbsolutePath().normalize();
        return "app".equals(String.valueOf(workingDirectory.getFileName()))
                ? workingDirectory.getParent() : workingDirectory;
    }
}
