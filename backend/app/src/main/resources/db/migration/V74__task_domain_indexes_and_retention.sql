-- Phase B (P1): 高频查询复合索引、提醒扫描索引优化、日志/临时表清理索引、冗余索引清理与加密令牌列扩容

-- 1. task_checklist_item: 修复列序颠倒，等值列 (fired_at, deleted) 在前，范围列 remind_at 在后
DROP INDEX idx_checklist_remind ON task_checklist_item;
CREATE INDEX idx_checklist_remind_due ON task_checklist_item (fired_at, deleted, remind_at);

-- 2. task_reminder: 使用存储生成列消除 OR 导致的索引退化
ALTER TABLE task_reminder
    ADD COLUMN pending_remind_at TIMESTAMP(3)
        GENERATED ALWAYS AS (
            CASE WHEN cancelled_at IS NULL AND (sent_at IS NULL OR daily_until_done = TRUE)
                 THEN remind_at ELSE NULL END
        ) STORED,
    ADD KEY idx_task_reminder_pending (pending_remind_at);

-- 3. task: 补齐统计、增强视图与清单页高频复合索引，重建中文 ngram 全文索引，移除无用索引
ALTER TABLE task
    ADD KEY idx_task_user_completed (user_id, deleted, status, completed_at, due_at),
    ADD KEY idx_task_user_updated (user_id, deleted, updated_at DESC),
    ADD INDEX idx_task_user_list_order (user_id, list_id, deleted, (status = 'COMPLETED'), sort_order, created_at, id),
    DROP INDEX ft_task_title_description,
    ADD FULLTEXT KEY ft_task_title_description (title, description) WITH PARSER ngram,
    DROP INDEX idx_task_item_kind,
    DROP INDEX idx_task_user_status_abandoned;

-- 4. task_activity: 按用户时间倒序索引
ALTER TABLE task_activity
    ADD KEY idx_task_activity_user_time (user_id, created_at DESC, id DESC);

-- 5. focus_session: 统计查询覆盖索引
ALTER TABLE focus_session
    DROP INDEX idx_focus_user_started,
    ADD KEY idx_focus_user_status_started (user_id, status, started_at, actual_minutes);

-- 6. task_inbox_message & push_delivery: 分页排序与过期清理索引
ALTER TABLE task_inbox_message
    ADD KEY idx_task_inbox_user_time (user_id, created_at DESC, id DESC),
    ADD KEY idx_task_inbox_expires (expires_at);

ALTER TABLE push_delivery
    ADD KEY idx_push_delivery_user_id (user_id, id DESC),
    ADD KEY idx_push_delivery_created (created_at);

-- 7. 其余只增不减日志/临时表的清理索引与冗余索引清理
ALTER TABLE task_sync_oplog
    ADD KEY idx_task_sync_created (created_at);

ALTER TABLE task_import_batch
    ADD KEY idx_task_import_expires (expires_at);

ALTER TABLE task_reminder_fire
    ADD KEY idx_task_reminder_fire_time (fired_at);

ALTER TABLE feishu_card_action
    ADD KEY idx_feishu_card_action_created (created_at);

ALTER TABLE feishu_bind_code
    ADD KEY idx_feishu_bind_code_expires (expires_at);

ALTER TABLE feishu_calendar_event
    DROP INDEX idx_fce_user;

-- 8. task_feed_token: 扩容 token_value 以容纳 AES-256-GCM 密文（enc:v1:...）
ALTER TABLE task_feed_token
    MODIFY COLUMN token_value VARCHAR(256) NULL;
