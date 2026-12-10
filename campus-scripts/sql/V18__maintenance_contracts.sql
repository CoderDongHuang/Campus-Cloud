-- Execute after V17 on physical MySQL. Safe to run repeatedly.
USE order_db0;
CREATE TABLE IF NOT EXISTS maintenance_contract (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, supplier_id BIGINT NOT NULL,
 contract_no VARCHAR(64) NOT NULL, title VARCHAR(120) NOT NULL, starts_on DATE NOT NULL, ends_on DATE NOT NULL,
 payment_days INT NOT NULL DEFAULT 0, terms VARCHAR(2000) NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_contract_no(tenant_id,contract_no), KEY idx_contract_supplier(tenant_id,supplier_id,status)
);
CREATE TABLE IF NOT EXISTS order_db1.maintenance_contract LIKE order_db0.maintenance_contract;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_contract LIKE order_db0.maintenance_contract;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_contract LIKE order_db0.maintenance_contract;

DROP PROCEDURE IF EXISTS add_purchase_contract_column;
DELIMITER //
CREATE PROCEDURE add_purchase_contract_column(
    IN p_schema_name VARCHAR(64), IN p_column_name VARCHAR(64), IN p_column_definition VARCHAR(255)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns AS existing_column
        WHERE existing_column.table_schema = p_schema_name
          AND existing_column.table_name = 'maintenance_purchase'
          AND existing_column.column_name = p_column_name
    ) THEN
        SET @purchase_contract_sql = CONCAT('ALTER TABLE `', p_schema_name,
            '`.`maintenance_purchase` ADD COLUMN `', p_column_name, '` ', p_column_definition);
        PREPARE purchase_contract_statement FROM @purchase_contract_sql;
        EXECUTE purchase_contract_statement;
        DEALLOCATE PREPARE purchase_contract_statement;
    END IF;
END//
DELIMITER ;
CALL add_purchase_contract_column('order_db0', 'contract_id', 'BIGINT AFTER supplier_name');
CALL add_purchase_contract_column('order_db0', 'contract_no', 'VARCHAR(64) AFTER contract_id');
CALL add_purchase_contract_column('order_db0', 'contract_title', 'VARCHAR(120) AFTER contract_no');
CALL add_purchase_contract_column('order_db0', 'contract_terms', 'VARCHAR(2000) AFTER contract_title');
CALL add_purchase_contract_column('order_db0', 'payment_days', 'INT AFTER contract_terms');
CALL add_purchase_contract_column('order_db0', 'payment_due_on', 'DATE AFTER payment_days');
CALL add_purchase_contract_column('order_db1', 'contract_id', 'BIGINT AFTER supplier_name');
CALL add_purchase_contract_column('order_db1', 'contract_no', 'VARCHAR(64) AFTER contract_id');
CALL add_purchase_contract_column('order_db1', 'contract_title', 'VARCHAR(120) AFTER contract_no');
CALL add_purchase_contract_column('order_db1', 'contract_terms', 'VARCHAR(2000) AFTER contract_title');
CALL add_purchase_contract_column('order_db1', 'payment_days', 'INT AFTER contract_terms');
CALL add_purchase_contract_column('order_db1', 'payment_due_on', 'DATE AFTER payment_days');
CALL add_purchase_contract_column('order_db2', 'contract_id', 'BIGINT AFTER supplier_name');
CALL add_purchase_contract_column('order_db2', 'contract_no', 'VARCHAR(64) AFTER contract_id');
CALL add_purchase_contract_column('order_db2', 'contract_title', 'VARCHAR(120) AFTER contract_no');
CALL add_purchase_contract_column('order_db2', 'contract_terms', 'VARCHAR(2000) AFTER contract_title');
CALL add_purchase_contract_column('order_db2', 'payment_days', 'INT AFTER contract_terms');
CALL add_purchase_contract_column('order_db2', 'payment_due_on', 'DATE AFTER payment_days');
CALL add_purchase_contract_column('order_db3', 'contract_id', 'BIGINT AFTER supplier_name');
CALL add_purchase_contract_column('order_db3', 'contract_no', 'VARCHAR(64) AFTER contract_id');
CALL add_purchase_contract_column('order_db3', 'contract_title', 'VARCHAR(120) AFTER contract_no');
CALL add_purchase_contract_column('order_db3', 'contract_terms', 'VARCHAR(2000) AFTER contract_title');
CALL add_purchase_contract_column('order_db3', 'payment_days', 'INT AFTER contract_terms');
CALL add_purchase_contract_column('order_db3', 'payment_due_on', 'DATE AFTER payment_days');
DROP PROCEDURE add_purchase_contract_column;
