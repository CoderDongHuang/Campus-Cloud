USE campus_settlement;
SET @withdraw_remark_ddl = IF(
    EXISTS(SELECT 1 FROM information_schema.columns
        WHERE table_schema='campus_settlement' AND table_name='withdraw_apply' AND column_name='apply_remark'),
    'SELECT 1',
    'ALTER TABLE withdraw_apply ADD COLUMN apply_remark VARCHAR(200) NULL'
);
PREPARE withdraw_remark_statement FROM @withdraw_remark_ddl;
EXECUTE withdraw_remark_statement;
DEALLOCATE PREPARE withdraw_remark_statement;
