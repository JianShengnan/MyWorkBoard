-- F093: 覆盖 pendingQueues() 的联合索引，以及 ledger_category 含 deleted 前缀过滤
ALTER TABLE agent_turn
    DROP INDEX idx_agent_turn_status_created,
    ADD INDEX idx_agent_turn_status_created (status, queue_position, created_at, session_id, user_id),
    ALGORITHM=INPLACE, LOCK=NONE;

ALTER TABLE ledger_category
    DROP INDEX idx_ledger_category_book_parent,
    ADD INDEX idx_ledger_category_book_parent (book_id, deleted, parent_id),
    ALGORITHM=INPLACE, LOCK=NONE;

-- F098: 清理经生产 sys.schema_unused_indexes 验证未命中且已被现有联合索引覆盖的非外键冗余索引
ALTER TABLE ledger_transaction
    DROP INDEX idx_ledger_transaction_user_date,
    DROP INDEX idx_ledger_transaction_book_active_date,
    ALGORITHM=INPLACE, LOCK=NONE;

ALTER TABLE task
    DROP INDEX idx_task_user_updated,
    DROP INDEX idx_task_user_order,
    ALGORITHM=INPLACE, LOCK=NONE;
