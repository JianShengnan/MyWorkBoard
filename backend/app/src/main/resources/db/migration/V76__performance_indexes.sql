-- Phase 4 全栈性能优化：补齐高频路径复合/覆盖索引并清理冗余索引。
-- 全部索引列均为定长或短 VARCHAR，远低于 InnoDB 3072 字节单索引上限。

-- 1. Agent 队列兜底扫描覆盖索引（30s 定时任务无需回表）
CREATE INDEX idx_agent_turn_status_created
    ON agent_turn (status, created_at, session_id, user_id);

-- 2. 账本流水高频查询与账户余额/预算/报表覆盖索引
CREATE INDEX idx_ledger_tx_book_del_date_id
    ON ledger_transaction (book_id, deleted, occurred_on, id);

CREATE INDEX idx_ledger_tx_book_del_acct_cov
    ON ledger_transaction (book_id, deleted, account_id, kind, amount, transfer_group_id);

CREATE INDEX idx_ledger_tx_book_del_cpty_cov
    ON ledger_transaction (book_id, deleted, kind, counterparty_account_id, amount);

CREATE INDEX idx_ledger_tx_book_del_tgrp
    ON ledger_transaction (book_id, deleted, kind, transfer_group_id);

CREATE INDEX idx_ledger_tx_book_del_kind_date_cat_amt
    ON ledger_transaction (book_id, deleted, kind, occurred_on, category_id, amount);

CREATE INDEX idx_ledger_tx_user_del_date_kind_amt
    ON ledger_transaction (user_id, deleted, occurred_on, kind, amount);

CREATE INDEX idx_ledger_tx_book_client_op
    ON ledger_transaction (book_id, client_op_id);

-- 3. 账本分类、预算、审计保留清理索引
CREATE INDEX idx_ledger_category_book_parent
    ON ledger_category (book_id, parent_id, deleted);

CREATE INDEX idx_ledger_budget_book_month_del
    ON ledger_budget (book_id, month_key, deleted);

CREATE INDEX idx_ledger_audit_created
    ON ledger_audit_log (created_at);

-- 4. 任务看板/四象限/子任务聚合/周期任务扫描索引
CREATE INDEX idx_task_user_del_status_updated
    ON task (user_id, deleted, status, updated_at);

CREATE INDEX idx_task_parent_user_del_status
    ON task (parent_id, user_id, deleted, status);

CREATE INDEX idx_task_user_del_status_created
    ON task (user_id, deleted, status, created_at);

CREATE INDEX idx_task_user_series_seq
    ON task (user_id, series_id, series_sequence, status, deleted);

-- 5. 节假日按年查询覆盖索引（原表仅 date 有索引，year_key 全表扫）
CREATE INDEX idx_holiday_year_date
    ON holiday (year_key, date, is_off);

-- 6. 工时记录增加 deleted 前缀复合索引，并删除与 uk_work_record_user_date 完全重复的冗余索引
CREATE INDEX idx_work_record_user_del_date
    ON work_record (user_id, deleted, date);

DROP INDEX idx_work_record_user_date ON work_record;
