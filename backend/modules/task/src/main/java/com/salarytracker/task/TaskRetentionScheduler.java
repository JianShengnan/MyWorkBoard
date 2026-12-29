package com.salarytracker.task;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 任务域及关联日志/临时表分批保留清理任务。
 * 每张表按 {@value #BATCH_SIZE} 条分批删除，避免单事务大删除锁表或撑爆 undo log。
 */
@Component
class TaskRetentionScheduler {
    private static final Logger log = LoggerFactory.getLogger(TaskRetentionScheduler.class);
    private static final int BATCH_SIZE = 5000;
    private static final int MAX_BATCHES_PER_TABLE = 40;

    private final JdbcTemplate jdbc;
    private final Path attachmentRoot;

    TaskRetentionScheduler(JdbcTemplate jdbc,
                           @Value("${task.attachments-dir:${java.io.tmpdir}/salary-tracker-attachments}") String root) {
        this.jdbc = jdbc;
        this.attachmentRoot = Path.of(root).toAbsolutePath().normalize();
    }

    @Scheduled(cron = "0 30 3 * * *")
    @SchedulerLock(name = "taskDataRetention", lockAtMostFor = "PT10M", lockAtLeastFor = "PT5S")
    public void purgeExpiredData() {
        int oplog = deleteBatched("task_sync_oplog",
                "DELETE FROM task_sync_oplog WHERE created_at < TIMESTAMPADD(DAY, -90, CURRENT_TIMESTAMP(3)) LIMIT " + BATCH_SIZE);
        int imports = deleteBatched("task_import_batch",
                "DELETE FROM task_import_batch WHERE expires_at < CURRENT_TIMESTAMP(3) LIMIT " + BATCH_SIZE);
        int inbox = deleteBatched("task_inbox_message",
                "DELETE FROM task_inbox_message WHERE expires_at < CURRENT_TIMESTAMP(3) LIMIT " + BATCH_SIZE);
        int fires = deleteBatched("task_reminder_fire",
                "DELETE FROM task_reminder_fire WHERE fired_at < TIMESTAMPADD(DAY, -180, CURRENT_TIMESTAMP(3)) LIMIT " + BATCH_SIZE);
        int activity = deleteBatched("task_activity",
                "DELETE FROM task_activity WHERE created_at < TIMESTAMPADD(MONTH, -12, CURRENT_TIMESTAMP(3)) LIMIT " + BATCH_SIZE);
        int pushDeliveries = deleteBatched("push_delivery",
                "DELETE FROM push_delivery WHERE created_at < TIMESTAMPADD(DAY, -30, CURRENT_TIMESTAMP(3)) LIMIT " + BATCH_SIZE);
        int feishuEvents = deleteBatched("feishu_event",
                "DELETE FROM feishu_event WHERE created_at < TIMESTAMPADD(DAY, -7, CURRENT_TIMESTAMP(3)) LIMIT " + BATCH_SIZE);
        int feishuActions = deleteBatched("feishu_card_action",
                "DELETE FROM feishu_card_action WHERE created_at < TIMESTAMPADD(DAY, -90, CURRENT_TIMESTAMP(3)) LIMIT " + BATCH_SIZE);
        int feishuCodes = deleteBatched("feishu_bind_code",
                "DELETE FROM feishu_bind_code WHERE expires_at < CURRENT_TIMESTAMP(3) LIMIT " + BATCH_SIZE);
        int attachments = purgeDeletedAttachments();
        int total = oplog + imports + inbox + fires + activity + pushDeliveries
                + feishuEvents + feishuActions + feishuCodes + attachments;
        if (total > 0) {
            log.info("任务域保留清理完成: oplog={} import={} inbox={} reminderFire={} activity={} push={} feishuEvent={} feishuAction={} feishuCode={} attachment={}",
                    oplog, imports, inbox, fires, activity, pushDeliveries, feishuEvents, feishuActions, feishuCodes, attachments);
        }
    }

    private int deleteBatched(String table, String sql) {
        int removed = 0;
        try {
            for (int i = 0; i < MAX_BATCHES_PER_TABLE; i++) {
                int count = jdbc.update(sql);
                removed += count;
                if (count < BATCH_SIZE) break;
            }
        } catch (RuntimeException exception) {
            log.warn("清理表 {} 失败: {}", table, exception.getMessage());
        }
        return removed;
    }

    private int purgeDeletedAttachments() {
        int removed = 0;
        try {
            List<Object[]> rows = jdbc.query(
                    "SELECT id, storage_key FROM task_attachment " +
                            "WHERE deleted = TRUE AND deleted_at < TIMESTAMPADD(DAY, -30, CURRENT_TIMESTAMP(3)) LIMIT 500",
                    (rs, rowNum) -> new Object[]{rs.getLong(1), rs.getString(2)});
            for (Object[] row : rows) {
                long id = (Long) row[0];
                String storageKey = (String) row[1];
                if (storageKey != null && !storageKey.isBlank()) {
                    Path target = attachmentRoot.resolve(storageKey).normalize();
                    if (target.startsWith(attachmentRoot)) {
                        try {
                            Files.deleteIfExists(target);
                        } catch (Exception ignored) {
                        }
                    }
                }
                removed += jdbc.update("DELETE FROM task_attachment WHERE id = ? AND deleted = TRUE", id);
            }
        } catch (RuntimeException exception) {
            log.warn("清理已删附件失败: {}", exception.getMessage());
        }
        return removed;
    }
}
