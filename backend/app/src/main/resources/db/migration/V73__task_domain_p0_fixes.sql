-- Phase A (P0): 任务域表结构约束、唯一索引、统计汇总表与严格单调同步序号修复

-- DB-P0-1: habit.remind_at 扩容，支持最多 8 个逗号分隔 HH:mm 提醒时间（原 VARCHAR(5) 会在 >=2 个提醒时截断报错）
ALTER TABLE habit
    MODIFY COLUMN remind_at VARCHAR(64) NULL;

-- DB-P0-2: task_tag 软删除与唯一索引冲突修复，使用生成列仅对未删除标签约束唯一
ALTER TABLE task_tag
    ADD COLUMN active_normalized_name VARCHAR(30)
        GENERATED ALWAYS AS (CASE WHEN deleted = FALSE THEN normalized_name ELSE NULL END) STORED,
    DROP INDEX uk_task_tag_user_name,
    ADD UNIQUE KEY uk_task_tag_user_active_name (user_id, active_normalized_name);

-- DB-P0-3: focus_session 外键改为 ON DELETE SET NULL，避免永久删除任务/习惯时触发 FK Error 1451
ALTER TABLE focus_session
    DROP FOREIGN KEY fk_focus_task,
    DROP FOREIGN KEY fk_focus_habit;

ALTER TABLE focus_session
    ADD CONSTRAINT fk_focus_task FOREIGN KEY (task_id) REFERENCES task(id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_focus_habit FOREIGN KEY (habit_id) REFERENCES habit(id) ON DELETE SET NULL;

-- DB-P0-4: 用户任务完成数汇总表，消除 TaskStatsService.percentile() 跨用户全表扫描
CREATE TABLE IF NOT EXISTS user_task_stats (
    user_id BIGINT NOT NULL,
    completed_count BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    KEY idx_user_task_stats_completed (completed_count),
    CONSTRAINT fk_user_task_stats_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO user_task_stats (user_id, completed_count)
SELECT s.user_id, s.completed_count
FROM (
    SELECT user_id, SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_count
    FROM task
    WHERE deleted = FALSE
    GROUP BY user_id
) AS s
ON DUPLICATE KEY UPDATE completed_count = s.completed_count;

-- BE-P0-2: 为本地优先同步引入按用户行锁保护的严格单调游标表 task_sync_cursor，消除 InnoDB 自增 ID MVCC 空洞
CREATE TABLE IF NOT EXISTS task_sync_cursor (
    user_id BIGINT NOT NULL,
    last_seq BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_task_sync_cursor_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE task_sync_oplog
    ADD COLUMN sync_seq BIGINT NOT NULL DEFAULT 0 AFTER id;

UPDATE task_sync_oplog SET sync_seq = id WHERE sync_seq = 0;

INSERT INTO task_sync_cursor (user_id, last_seq)
SELECT c.user_id, c.last_seq
FROM (
    SELECT user_id, MAX(sync_seq) AS last_seq
    FROM task_sync_oplog
    GROUP BY user_id
) AS c
ON DUPLICATE KEY UPDATE last_seq = c.last_seq;

ALTER TABLE task_sync_oplog
    ADD UNIQUE KEY uk_task_sync_user_seq (user_id, sync_seq);
