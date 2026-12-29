-- Phase C (P2): 清理只写不读死表、task.sort_order 升级 BIGINT、补齐缺失外键并统一 V69 排序规则

-- 1. 移除只写不读的冗余表 task_recurrence_instance（由 task.uk_task_series_due 已唯一约束）
DROP TABLE IF EXISTS task_recurrence_instance;

-- 2. task.sort_order 升级为 BIGINT，与 task_list(V46) 对齐以支持稀疏拖拽排序
ALTER TABLE task
    MODIFY COLUMN sort_order BIGINT NOT NULL DEFAULT 0;

-- 3. 统一 feishu_calendar_* 排序规则为数据库默认 utf8mb4_0900_ai_ci，避免跨表关联报 Illegal mix of collations
ALTER TABLE feishu_calendar_sync
    CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

ALTER TABLE feishu_calendar_event
    CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

-- 4. 为 countdown_group / feishu_calendar_sync / feishu_calendar_event 补齐 user_id 外键
ALTER TABLE countdown_group
    ADD CONSTRAINT fk_countdown_group_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE;

ALTER TABLE feishu_calendar_sync
    ADD CONSTRAINT fk_fcs_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE;

ALTER TABLE feishu_calendar_event
    ADD CONSTRAINT fk_fce_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE;
