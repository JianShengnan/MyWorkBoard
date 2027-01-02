package com.salarytracker.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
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
