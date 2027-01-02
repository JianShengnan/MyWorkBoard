package com.salarytracker;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 架构约束只约束生产代码。集成测试必须放在业务包内（要构造包私有的 TaskChangeLog），
 * 它们会引用 ai 模块的工具装配，不能被算作「业务模块依赖 ai」，所以显式排除测试类。
 */
@AnalyzeClasses(packages = "com.salarytracker", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureBoundaryTest {
    private static final Path BACKEND_ROOT = backendRoot();

    private static Path backendRoot() {
        String configured = System.getProperty("maven.multiModuleProjectDirectory");
        if (configured != null && !configured.isBlank()) return Path.of(configured);
        Path workingDirectory = Path.of("").toAbsolutePath().normalize();
        return "app".equals(String.valueOf(workingDirectory.getFileName()))
                ? workingDirectory.getParent() : workingDirectory;
    }

    @Test
    void businessSourcesAreOwnedByTheirPhysicalMavenModules() {
        assertModuleOwns("platform");
        assertModuleOwns("identity");
        assertModuleOwns("worktime");
        assertModuleOwns("ledger");
        assertModuleOwns("task");
        assertModuleOwns("tools");
        assertModuleOwns("ai");
        Path legacySource = BACKEND_ROOT.resolve("src/main/java/com/salarytracker");
        for (String module : new String[]{"platform", "identity", "worktime", "ledger", "task", "tools", "ai"}) {
            assertFalse(Files.exists(legacySource.resolve(module)),
                    () -> "central source root still owns " + module);
        }
        assertNoJavaSources(BACKEND_ROOT.resolve("app/src/main/java/com/salarytracker/ai"),
                "app source root must not own ai module sources");
        assertNoJavaSources(BACKEND_ROOT.resolve("modules/task/src/main/java/com/salarytracker/report"),
                "report assembly classes must live in app, not modules/task");
        assertNoJavaSources(BACKEND_ROOT.resolve("modules/ai/src/main/java/com/salarytracker/ai/tool/report"),
                "report tool configuration must live in app, not modules/ai");
    }

    private void assertModuleOwns(String module) {
        Path source = BACKEND_ROOT.resolve("modules").resolve(module)
                .resolve("src/main/java/com/salarytracker").resolve(module);
        assertTrue(Files.isDirectory(source), () -> module + " module source root is missing: " + source);
        try (var files = Files.list(source)) {
            assertTrue(files.anyMatch(path -> path.getFileName().toString().endsWith(".java")),
                    () -> module + " module contains no Java sources");
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("cannot inspect module sources", exception);
        }
    }

    private void assertNoJavaSources(Path source, String message) {
        if (!Files.isDirectory(source)) return;
        try (var files = Files.walk(source)) {
            assertFalse(files.anyMatch(path -> path.getFileName().toString().endsWith(".java")), message);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("cannot inspect source directory", exception);
        }
    }

    @ArchTest
    static final ArchRule identity_does_not_depend_on_worktime = noClasses()
            .that().resideInAnyPackage("com.salarytracker.identity..")
            .should().dependOnClassesThat().resideInAnyPackage("com.salarytracker.worktime..");

    @ArchTest
    static final ArchRule worktime_does_not_depend_on_controllers = noClasses()
            .that().resideInAnyPackage("com.salarytracker.worktime..")
            .should().dependOnClassesThat().resideInAnyPackage("com.salarytracker.controller..");

    @ArchTest
    static final ArchRule ledger_does_not_depend_on_worktime = noClasses()
            .that().resideInAnyPackage("com.salarytracker.ledger..")
            .should().dependOnClassesThat().resideInAnyPackage("com.salarytracker.worktime..");

    @ArchTest
    static final ArchRule worktime_does_not_depend_on_ledger = noClasses()
            .that().resideInAnyPackage("com.salarytracker.worktime..")
            .should().dependOnClassesThat().resideInAnyPackage("com.salarytracker.ledger..");

    @ArchTest
    static final ArchRule task_does_not_depend_on_worktime_or_ledger = noClasses()
            .that().resideInAnyPackage("com.salarytracker.task..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.salarytracker.worktime..", "com.salarytracker.ledger..");

    @ArchTest
    static final ArchRule worktime_and_ledger_do_not_depend_on_task = noClasses()
            .that().resideInAnyPackage("com.salarytracker.worktime..", "com.salarytracker.ledger..")
            .should().dependOnClassesThat().resideInAnyPackage("com.salarytracker.task..");

    @ArchTest
    static final ArchRule core_domains_do_not_depend_on_ai = noClasses()
            .that().resideInAnyPackage("com.salarytracker.identity..", "com.salarytracker.worktime..",
                    "com.salarytracker.ledger..", "com.salarytracker.task..")
            .should().dependOnClassesThat().resideInAnyPackage("com.salarytracker.ai..");

    @ArchTest
    static final ArchRule ai_does_not_depend_on_controllers_or_mappers = noClasses()
            .that().resideInAnyPackage("com.salarytracker.ai..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.salarytracker.controller..", "com.salarytracker.mapper..");

    @ArchTest
    static final ArchRule platform_does_not_depend_on_business_modules = noClasses()
            .that().resideInAnyPackage("com.salarytracker.platform..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.salarytracker.identity..", "com.salarytracker.worktime..",
                    "com.salarytracker.ledger..", "com.salarytracker.task..",
                    "com.salarytracker.push..", "com.salarytracker.tools..",
                    "com.salarytracker.ai..", "com.salarytracker.report..",
                    "com.salarytracker.caldav..", "com.salarytracker.calendar..",
                    "com.salarytracker.controller..", "com.salarytracker.mapper..",
                    "com.salarytracker.config..", "com.salarytracker.service..");

    @ArchTest
    static final ArchRule tools_does_not_depend_on_other_domains = noClasses()
            .that().resideInAnyPackage("com.salarytracker.tools..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.salarytracker.worktime..", "com.salarytracker.ledger..",
                    "com.salarytracker.task..", "com.salarytracker.push..",
                    "com.salarytracker.ai..", "com.salarytracker.report..",
                    "com.salarytracker.caldav..", "com.salarytracker.calendar..",
                    "com.salarytracker.controller..");

    @ArchTest
    static final ArchRule push_does_not_depend_on_task_or_other_domains = noClasses()
            .that().resideInAnyPackage("com.salarytracker.push..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.salarytracker.task..", "com.salarytracker.worktime..",
                    "com.salarytracker.ledger..", "com.salarytracker.tools..",
                    "com.salarytracker.ai..", "com.salarytracker.report..",
                    "com.salarytracker.caldav..", "com.salarytracker.calendar..");

    @ArchTest
    static final ArchRule core_domains_do_not_depend_on_app_assembly = noClasses()
            .that().resideInAnyPackage("com.salarytracker.identity..", "com.salarytracker.worktime..",
                    "com.salarytracker.ledger..", "com.salarytracker.task..",
                    "com.salarytracker.push..", "com.salarytracker.tools..",
                    "com.salarytracker.ai..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.salarytracker.caldav..", "com.salarytracker.calendar..",
                    "com.salarytracker.report..", "com.salarytracker.controller..",
                    "com.salarytracker.mapper..", "com.salarytracker.config..");
}
