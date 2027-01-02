ALTER TABLE task_setting
    ADD COLUMN feed_include_ledger BOOLEAN NOT NULL DEFAULT FALSE AFTER feed_include_description;
