-- Execute after V20 on physical MySQL 8.0. Safe to run repeatedly.
USE order_db0;

CREATE TABLE IF NOT EXISTS maintenance_payment_application (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, request_id VARCHAR(64) NOT NULL,
 amount DECIMAL(18,2) NOT NULL, note VARCHAR(500), applicant_id BIGINT NOT NULL, status VARCHAR(32) NOT NULL,
 reviewer_id BIGINT, reviewed_at DATETIME, review_note VARCHAR(500), channel VARCHAR(32), channel_trade_no VARCHAR(100),
 paid_at DATETIME, payment_id BIGINT, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_payment_application_request(tenant_id,purchase_id,request_id), KEY idx_payment_application_status(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_payment_reversal (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, payment_id BIGINT NOT NULL,
 request_id VARCHAR(64) NOT NULL, amount DECIMAL(18,2) NOT NULL, return_reference VARCHAR(100) NOT NULL, reason VARCHAR(500) NOT NULL,
 applicant_id BIGINT NOT NULL, status VARCHAR(32) NOT NULL, reviewer_id BIGINT, reviewed_at DATETIME, review_note VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_payment_reversal_request(tenant_id,payment_id,request_id), KEY idx_payment_reversal_status(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_payment_reminder (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, reminder_date DATE NOT NULL,
 payment_due_on DATE NOT NULL, remaining_amount DECIMAL(18,2) NOT NULL, status VARCHAR(20) NOT NULL, acknowledged_on DATE,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_payment_reminder_daily(tenant_id,purchase_id,reminder_date)
);
CREATE TABLE IF NOT EXISTS maintenance_supplier_statement (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, supplier_id BIGINT NOT NULL, supplier_code VARCHAR(64) NOT NULL,
 supplier_name VARCHAR(120) NOT NULL, period_start DATE NOT NULL, period_end DATE NOT NULL, purchase_count INT NOT NULL,
 purchase_amount DECIMAL(18,2) NOT NULL, payment_amount DECIMAL(18,2) NOT NULL, reversal_amount DECIMAL(18,2) NOT NULL,
 remaining_amount DECIMAL(18,2) NOT NULL, archived_by BIGINT NOT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_supplier_statement_period(tenant_id,supplier_id,period_start)
);
CREATE TABLE IF NOT EXISTS maintenance_supplier_statement_line (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, statement_id BIGINT NOT NULL, purchase_id BIGINT NOT NULL,
 purchase_no VARCHAR(32) NOT NULL, payment_due_on DATE, purchase_amount DECIMAL(18,2) NOT NULL, paid_amount DECIMAL(18,2) NOT NULL,
 reversed_amount DECIMAL(18,2) NOT NULL, remaining_amount DECIMAL(18,2) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 KEY idx_statement_line(tenant_id,statement_id,id)
);

CREATE TABLE IF NOT EXISTS order_db1.maintenance_payment_application LIKE order_db0.maintenance_payment_application;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_payment_application LIKE order_db0.maintenance_payment_application;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_payment_application LIKE order_db0.maintenance_payment_application;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_payment_reversal LIKE order_db0.maintenance_payment_reversal;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_payment_reversal LIKE order_db0.maintenance_payment_reversal;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_payment_reversal LIKE order_db0.maintenance_payment_reversal;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_payment_reminder LIKE order_db0.maintenance_payment_reminder;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_payment_reminder LIKE order_db0.maintenance_payment_reminder;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_payment_reminder LIKE order_db0.maintenance_payment_reminder;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_supplier_statement LIKE order_db0.maintenance_supplier_statement;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_supplier_statement LIKE order_db0.maintenance_supplier_statement;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_supplier_statement LIKE order_db0.maintenance_supplier_statement;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_supplier_statement_line LIKE order_db0.maintenance_supplier_statement_line;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_supplier_statement_line LIKE order_db0.maintenance_supplier_statement_line;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_supplier_statement_line LIKE order_db0.maintenance_supplier_statement_line;

DROP PROCEDURE IF EXISTS add_payment_control_column;
DELIMITER //
CREATE PROCEDURE add_payment_control_column(IN p_schema VARCHAR(64), IN p_column VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=p_schema
     AND table_name='maintenance_purchase_payment' AND column_name=p_column) THEN
  SET @payment_control_sql=CONCAT('ALTER TABLE `',p_schema,'`.maintenance_purchase_payment ADD COLUMN `',p_column,'` ',p_definition);
  PREPARE payment_control_statement FROM @payment_control_sql;
  EXECUTE payment_control_statement;
  DEALLOCATE PREPARE payment_control_statement;
 END IF;
END//
DELIMITER ;
CALL add_payment_control_column('order_db0','application_id','BIGINT');
CALL add_payment_control_column('order_db0','channel','VARCHAR(32)');
CALL add_payment_control_column('order_db0','channel_trade_no','VARCHAR(100)');
CALL add_payment_control_column('order_db1','application_id','BIGINT');
CALL add_payment_control_column('order_db1','channel','VARCHAR(32)');
CALL add_payment_control_column('order_db1','channel_trade_no','VARCHAR(100)');
CALL add_payment_control_column('order_db2','application_id','BIGINT');
CALL add_payment_control_column('order_db2','channel','VARCHAR(32)');
CALL add_payment_control_column('order_db2','channel_trade_no','VARCHAR(100)');
CALL add_payment_control_column('order_db3','application_id','BIGINT');
CALL add_payment_control_column('order_db3','channel','VARCHAR(32)');
CALL add_payment_control_column('order_db3','channel_trade_no','VARCHAR(100)');
DROP PROCEDURE add_payment_control_column;
