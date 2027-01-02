package com.salarytracker.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.salarytracker.ai.action.ActionStatus;
import com.salarytracker.ai.action.InteractionPolicy;
import com.salarytracker.ai.action.JdbcPendingActionRepository;
import com.salarytracker.ai.action.PendingAction;
import com.salarytracker.ai.action.PendingActionService;
import com.salarytracker.ai.mcp.McpExternalActionService;
import com.salarytracker.ai.mcp.McpPersonalTokenService;
import com.salarytracker.ai.session.AgentTurnRepository;
import com.salarytracker.ai.session.JdbcAgentTurnRepository;
import com.salarytracker.ai.tool.DomainTool;
import com.salarytracker.ai.tool.DomainToolRegistry;
import com.salarytracker.ai.tool.ToolDefinition;
import com.salarytracker.ai.tool.ToolResult;
import com.salarytracker.ai.tool.ToolRisk;
import com.salarytracker.identity.AuthService;
import com.salarytracker.identity.CurrentUser;
import com.salarytracker.identity.CurrentUserResolver;
import com.salarytracker.platform.ConflictException;
import com.salarytracker.task.TaskEfficiencyModels.FocusSession;
import com.salarytracker.task.TaskEfficiencyModels.FocusStartCommand;
import com.salarytracker.task.TaskEfficiencyService;
import com.salarytracker.task.TaskModels.TaskCommand;
import com.salarytracker.task.TaskService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Constructor;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConcurrencyIntegrationTest extends MySqlIntegrationTestSupport {

    @Test
    void concurrentTaskCreationProducesUniqueMonotonicSyncSeq() throws Exception {
        long userId = createUser("seq");
        DriverManagerDataSource dataSource = newDataSource();
        JdbcTemplate txJdbc = new JdbcTemplate(dataSource);
        TransactionTemplate txTemplate = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        TaskService tasks = createTaskService(txJdbc, userId);

        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    return txTemplate.execute(status -> tasks.create(
                            new TaskCommand(null, "并发任务-" + idx, "", "NONE", null, null,
                                    false, "Asia/Shanghai", null),
                            "op-seq-" + userId + "-" + idx));
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        List<Long> seqs = txJdbc.queryForList(
                "SELECT sync_seq FROM task_sync_oplog WHERE user_id=? ORDER BY sync_seq ASC",
                Long.class, userId);
        assertEquals(threads, seqs.size(), "每次并发创建都应生成一条 oplog");
        Set<Long> unique = new HashSet<>(seqs);
        assertEquals(threads, unique.size(), "sync_seq 不应重复");
        for (int i = 0; i < seqs.size(); i++) {
            assertEquals(i + 1L, seqs.get(i), "sync_seq 应从 1 起严格单调无空洞");
        }
        Long cursor = txJdbc.queryForObject(
                "SELECT last_seq FROM task_sync_cursor WHERE user_id=?", Long.class, userId);
        assertEquals((long) threads, cursor);
    }

    @Test
    void concurrentStartFocusWithSameIdempotencyKeyReturnsSameSession() throws Exception {
        long userId = createUser("focus-idem");
        DriverManagerDataSource dataSource = newDataSource();
        JdbcTemplate txJdbc = new JdbcTemplate(dataSource);
        TransactionTemplate txTemplate = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        TaskEfficiencyService efficiency = createEfficiencyService(txJdbc, userId);

        int threads = 6;
        String opKey = "idem-focus-" + UUID.randomUUID();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<FocusSession>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    return txTemplate.execute(status -> efficiency.startFocus(
                            new FocusStartCommand(null, null, 25, "concurrency-test", null, null, null, null),
                            opKey));
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            Set<String> sessionIds = Collections.synchronizedSet(new HashSet<>());
            for (Future<FocusSession> future : futures) {
                sessionIds.add(future.get(15, TimeUnit.SECONDS).publicId());
            }
            assertEquals(1, sessionIds.size(), "相同幂等键并发启动应返回同一个专注会话");
        } finally {
            pool.shutdownNow();
        }

        Long count = txJdbc.queryForObject(
                "SELECT COUNT(*) FROM focus_session WHERE user_id=?", Long.class, userId);
        assertEquals(1L, count);
    }

    @Test
    void concurrentStartFocusWithDistinctKeysAllowsOnlyOneWinner() throws Exception {
        long userId = createUser("focus-race");
        DriverManagerDataSource dataSource = newDataSource();
        JdbcTemplate txJdbc = new JdbcTemplate(dataSource);
        TransactionTemplate txTemplate = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        TaskEfficiencyService efficiency = createEfficiencyService(txJdbc, userId);

        int threads = 6;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                final String opKey = "race-focus-" + userId + "-" + i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    try {
                        txTemplate.execute(status -> efficiency.startFocus(
                                new FocusStartCommand(null, null, 25, "race-test", null, null, null, null),
                                opKey));
                        succeeded.incrementAndGet();
                    } catch (ConflictException expected) {
                        conflicts.incrementAndGet();
                    }
                    return null;
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, succeeded.get(), "不同幂等键并发启动只能有一个成功");
        assertEquals(threads - 1, conflicts.get(), "其余并发请求应抛 ConflictException");
        Long runningCount = txJdbc.queryForObject(
                "SELECT COUNT(*) FROM focus_session WHERE running_user_id=?", Long.class, userId);
        assertEquals(1L, runningCount);
    }

    @Test
    void concurrentAgentTurnClaimNextAllowsOnlyOneWinner() throws Exception {
        long userId = createUser("turn-claim");
        DriverManagerDataSource dataSource = newDataSource();
        JdbcTemplate txJdbc = new JdbcTemplate(dataSource);
        TransactionTemplate txTemplate = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        JdbcAgentTurnRepository turns = new JdbcAgentTurnRepository(txJdbc);

        String sessionId = "sess-" + UUID.randomUUID().toString().substring(0, 12);
        txJdbc.update("INSERT INTO agent_session(id,user_id,title) VALUES(?, ?, '并发会话')", sessionId, userId);
        String turn1 = "turn-1-" + UUID.randomUUID().toString().substring(0, 8);
        String turn2 = "turn-2-" + UUID.randomUUID().toString().substring(0, 8);
        turns.enqueue(turn1, sessionId, userId, "req-1-" + UUID.randomUUID(), "第一条", false, null);
        turns.enqueue(turn2, sessionId, userId, "req-2-" + UUID.randomUUID(), "第二条", false, null);

        int threads = 6;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<Optional<AgentTurnRepository.AgentTurnView>>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    return txTemplate.execute(status -> turns.claimNext(sessionId, userId));
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            List<String> claimedIds = new ArrayList<>();
            for (Future<Optional<AgentTurnRepository.AgentTurnView>> future : futures) {
                future.get(15, TimeUnit.SECONDS).ifPresent(view -> claimedIds.add(view.id()));
            }
            assertEquals(List.of(turn1), claimedIds, "同一会话并发 claimNext 只能有一个线程领取首条 QUEUED 回合");
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1L, txJdbc.queryForObject(
                "SELECT COUNT(*) FROM agent_turn WHERE session_id=? AND status='RECEIVED'", Long.class, sessionId));
        assertEquals(1L, txJdbc.queryForObject(
                "SELECT COUNT(*) FROM agent_turn WHERE session_id=? AND status='QUEUED'", Long.class, sessionId));
    }

    @Test
    void concurrentMcpExternalActionCommitExecutesOnceAndReplays() throws Exception {
        long userId = createUser("mcp-commit");
        String username = jdbc.queryForObject("SELECT username FROM app_user WHERE id=?", String.class, userId);
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        CurrentUser user = new CurrentUser(userId, username, "并发MCP",
                Set.of("worktime:read", "worktime:write", "ai:use"));
        CurrentUserResolver resolver = mockUser(userId);
        when(resolver.required()).thenReturn(user);
        AuthService auth = mock(AuthService.class);
        when(auth.loadUser(userId)).thenReturn(user);

        McpPersonalTokenService tokens = new McpPersonalTokenService(jdbc, mapper, resolver, auth);
        McpPersonalTokenService.CreatedToken created = tokens.create(new McpPersonalTokenService.CreateToken(
                "Concurrency MCP",
                Set.of(McpPersonalTokenService.WORKTIME_PREPARE, McpPersonalTokenService.WORKTIME_COMMIT),
                Set.of(), Instant.now().plus(1, ChronoUnit.DAYS)));
        McpPersonalTokenService.AuthenticatedToken token = tokens.authenticate(created.rawToken());

        PendingActionService actions = new PendingActionService(new JdbcPendingActionRepository(jdbc), mapper,
                new InteractionPolicy());
        McpExternalActionService external = new McpExternalActionService(jdbc, mapper, actions);

        var schema = mapper.createObjectNode().put("type", "object");
        schema.putObject("properties").putObject("actionId").put("type", "string");
        ToolDefinition prepareDef = new ToolDefinition("worktime.record.create.prepare", 1, "准备工时",
                ToolRisk.R2, Set.of("worktime:write"), schema);
        ToolDefinition commitDef = new ToolDefinition("worktime.record.create.commit", 1, "提交工时",
                ToolRisk.R2, Set.of("worktime:write"), schema);
        AtomicInteger invokeCount = new AtomicInteger();
        DomainTool prepareTool = new DomainTool() {
            @Override public ToolDefinition definition() { return prepareDef; }
            @Override public ToolResult execute(com.fasterxml.jackson.databind.JsonNode input) {
                return ToolResult.failed("unused", mapper.createObjectNode(), null);
            }
        };
        DomainTool commitTool = new DomainTool() {
            @Override public ToolDefinition definition() { return commitDef; }
            @Override public ToolResult execute(com.fasterxml.jackson.databind.JsonNode input) {
                invokeCount.incrementAndGet();
                try {
                    Thread.sleep(60);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                String actionId = input.path("actionId").asText();
                actions.beginCommit(actionId, userId);
                actions.transition(actionId, userId, ActionStatus.COMPLETED);
                return ToolResult.completed("并发提交成功", mapper.createObjectNode().put("ok", true));
            }
        };
        DomainToolRegistry registry = new DomainToolRegistry(resolver, List.of(prepareTool, commitTool));

        PendingAction action = actions.prepare(userId, prepareDef, mapper.createObjectNode().put("hours", 8),
                null, false, Duration.ofMinutes(15));
        ToolResult prepared = ToolResult.needsConfirmation("待确认", mapper.createObjectNode(),
                action.id(), action.expiresAt().toString());
        McpExternalActionService.Binding binding = external.bind(token, prepareDef, prepared,
                "ConcurrencyTest", "http://localhost");
        String confirmationToken = binding.confirmationUrl().substring(binding.confirmationUrl().indexOf("token=") + 6);
        external.approveConfirmation(confirmationToken, userId);

        int threads = 6;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        AtomicInteger freshCommits = new AtomicInteger();
        AtomicInteger replays = new AtomicInteger();
        AtomicInteger inProgressRejections = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    try {
                        McpExternalActionService.CommitResult result = external.commitForToken(
                                token, action.id(), registry, tokens);
                        if (result.replayed()) replays.incrementAndGet();
                        else freshCommits.incrementAndGet();
                    } catch (IllegalStateException expected) {
                        inProgressRejections.incrementAndGet();
                    }
                    return null;
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, invokeCount.get(), "底层 commit 工具只能被执行一次");
        assertEquals(1, freshCommits.get(), "只能有一个线程获得非 replay 的首次提交结果");
        assertEquals(threads - 1, replays.get() + inProgressRejections.get());
        McpExternalActionService.CommitResult followUp = external.commitForToken(token, action.id(), registry, tokens);
        assertTrue(followUp.replayed(), "完成后的重复调用必须返回 replay");
        assertEquals(1, invokeCount.get());
    }

    private DriverManagerDataSource newDataSource() {
        return new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
    }

    private long createUser(String prefix) {
        String username = prefix + "-" + UUID.randomUUID().toString().substring(0, 12);
        jdbc.update("INSERT INTO app_user(username,password_hash,nickname) VALUES(?, '!', '并发测试')", username);
        return jdbc.queryForObject("SELECT id FROM app_user WHERE username=?", Long.class, username);
    }

    private TaskService createTaskService(JdbcTemplate txJdbc, long userId) throws Exception {
        Class<?> changeLogClass = Class.forName("com.salarytracker.task.TaskChangeLog");
        Constructor<TaskService> ctor = TaskService.class.getDeclaredConstructor(
                JdbcTemplate.class, CurrentUserResolver.class, changeLogClass);
        return ctor.newInstance(txJdbc, mockUser(userId), newChangeLog(txJdbc));
    }

    private TaskEfficiencyService createEfficiencyService(JdbcTemplate txJdbc, long userId) throws Exception {
        Object changeLog = newChangeLog(txJdbc);
        CurrentUserResolver resolver = mockUser(userId);
        TaskService tasks = createTaskService(txJdbc, userId);
        Constructor<TaskEfficiencyService> ctor = TaskEfficiencyService.class.getDeclaredConstructor(
                JdbcTemplate.class, CurrentUserResolver.class, TaskService.class,
                Class.forName("com.salarytracker.task.TaskChangeLog"));
        return ctor.newInstance(txJdbc, resolver, tasks, changeLog);
    }

    private Object newChangeLog(JdbcTemplate txJdbc) throws Exception {
        Class<?> clazz = Class.forName("com.salarytracker.task.TaskChangeLog");
        Constructor<?> ctor = clazz.getDeclaredConstructor(JdbcTemplate.class, ObjectMapper.class);
        ctor.setAccessible(true);
        return ctor.newInstance(txJdbc, new ObjectMapper().findAndRegisterModules());
    }

    private CurrentUserResolver mockUser(long userId) {
        CurrentUserResolver resolver = mock(CurrentUserResolver.class);
        when(resolver.id()).thenReturn(userId);
        return resolver;
    }
}
