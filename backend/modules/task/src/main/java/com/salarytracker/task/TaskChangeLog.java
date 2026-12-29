package com.salarytracker.task;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class TaskChangeLog {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    TaskChangeLog(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    void append(long userId, String opId, String entityId, String operation, Object payload) {
        append(userId, opId, "task", entityId, operation, payload);
    }

    void append(long userId, String opId, String entityType, String entityId, String operation, Object payload) {
        try {
            long seq = nextSyncSeq(userId);
            jdbc.update("INSERT INTO task_sync_oplog(sync_seq,user_id,op_id,entity_type,entity_id,operation,payload_json) " +
                            "VALUES(?,?,?,?,?,?,?)",
                    seq, userId, opId, entityType, entityId, operation, mapper.writeValueAsString(payload));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("任务同步数据序列化失败", exception);
        }
    }

    /**
     * 通过锁定当前用户的 task_sync_cursor 行分配严格单调且无空洞的 sync_seq，
     * 避免并发事务使用 InnoDB 自增 id 提交乱序导致 pull() 永久漏掉变更。
     */
    private long nextSyncSeq(long userId) {
        jdbc.update("INSERT IGNORE INTO task_sync_cursor(user_id,last_seq) VALUES(?,0)", userId);
        Long current = jdbc.queryForObject("SELECT last_seq FROM task_sync_cursor WHERE user_id=? FOR UPDATE",
                Long.class, userId);
        long next = (current == null ? 0L : current) + 1L;
        jdbc.update("UPDATE task_sync_cursor SET last_seq=? WHERE user_id=?", next, userId);
        return next;
    }

    String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("任务活动数据序列化失败", exception);
        }
    }
}
