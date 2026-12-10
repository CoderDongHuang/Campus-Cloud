-- Execute after V18 on physical MySQL. Safe to run repeatedly.
USE order_db0;
CREATE TABLE IF NOT EXISTS maintenance_purchase_payment (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL,
 request_id VARCHAR(64) NOT NULL, amount DECIMAL(18,2) NOT NULL, payment_reference VARCHAR(100) NOT NULL,
 note VARCHAR(500), recorder_id BIGINT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_purchase_payment_request(tenant_id,purchase_id,request_id),
 UNIQUE KEY uk_purchase_payment_reference(tenant_id,purchase_id,payment_reference)
);
CREATE TABLE IF NOT EXISTS order_db1.maintenance_purchase_payment LIKE order_db0.maintenance_purchase_payment;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_purchase_payment LIKE order_db0.maintenance_purchase_payment;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_purchase_payment LIKE order_db0.maintenance_purchase_payment;

DROP PROCEDURE IF EXISTS add_purchase_paid_amount;
DELIMITER //
CREATE PROCEDURE add_purchase_paid_amount(IN p_schema_name VARCHAR(64))
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns AS existing_column
        WHERE existing_column.table_schema = p_schema_name
          AND existing_column.table_name = 'maintenance_purchase'
          AND existing_column.column_name = 'paid_amount'
    ) THEN
        SET @purchase_payment_sql = CONCAT('ALTER TABLE `', p_schema_name,
            '`.`maintenance_purchase` ADD COLUMN paid_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00');
        PREPARE purchase_payment_statement FROM @purchase_payment_sql;
        EXECUTE purchase_payment_statement;
        DEALLOCATE PREPARE purchase_payment_statement;
    END IF;
END//
DELIMITER ;
CALL add_purchase_paid_amount('order_db0');
CALL add_purchase_paid_amount('order_db1');
CALL add_purchase_paid_amount('order_db2');
CALL add_purchase_paid_amount('order_db3');
DROP PROCEDURE add_purchase_paid_amount;
