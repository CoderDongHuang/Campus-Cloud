-- Execute after V19 on physical MySQL 8.0. Safe to run repeatedly.
USE order_db0;
CREATE TABLE IF NOT EXISTS maintenance_quote (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, supplier_id BIGINT NOT NULL, material_id BIGINT NOT NULL,
 quote_no VARCHAR(64) NOT NULL, unit_price DECIMAL(10,2) NOT NULL, min_quantity INT NOT NULL, lead_days INT NOT NULL,
 valid_from DATE NOT NULL, valid_until DATE NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', note VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_quote_no(tenant_id,quote_no), KEY idx_quote_compare(tenant_id,material_id,status)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase_receipt (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, request_id VARCHAR(64) NOT NULL,
 receiver_id BIGINT NOT NULL, note VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_receipt_request(tenant_id,purchase_id,request_id)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase_receipt_line (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, receipt_id BIGINT NOT NULL,
 item_id BIGINT NOT NULL, material_id BIGINT NOT NULL, accepted_quantity INT NOT NULL, rejected_quantity INT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_receipt_item(tenant_id,receipt_id,item_id), KEY idx_receipt_purchase(tenant_id,purchase_id)
);
CREATE TABLE IF NOT EXISTS order_db1.maintenance_quote LIKE order_db0.maintenance_quote;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_quote LIKE order_db0.maintenance_quote;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_quote LIKE order_db0.maintenance_quote;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_purchase_receipt LIKE order_db0.maintenance_purchase_receipt;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_purchase_receipt LIKE order_db0.maintenance_purchase_receipt;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_purchase_receipt LIKE order_db0.maintenance_purchase_receipt;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_purchase_receipt_line LIKE order_db0.maintenance_purchase_receipt_line;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_purchase_receipt_line LIKE order_db0.maintenance_purchase_receipt_line;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_purchase_receipt_line LIKE order_db0.maintenance_purchase_receipt_line;

DROP PROCEDURE IF EXISTS add_procurement_delivery_column;
DELIMITER //
CREATE PROCEDURE add_procurement_delivery_column(
    IN p_schema_name VARCHAR(64), IN p_table_name VARCHAR(64), IN p_column_name VARCHAR(64), IN p_definition VARCHAR(255)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns AS existing_column
        WHERE existing_column.table_schema = p_schema_name AND existing_column.table_name = p_table_name
            AND existing_column.column_name = p_column_name
    ) THEN
        SET @procurement_delivery_sql = CONCAT('ALTER TABLE `', p_schema_name, '`.`', p_table_name,
            '` ADD COLUMN `', p_column_name, '` ', p_definition);
        PREPARE procurement_delivery_statement FROM @procurement_delivery_sql;
        EXECUTE procurement_delivery_statement;
        DEALLOCATE PREPARE procurement_delivery_statement;
    END IF;
END//
DELIMITER ;
CALL add_procurement_delivery_column('order_db0','maintenance_purchase','expected_delivery_on','DATE');
CALL add_procurement_delivery_column('order_db0','maintenance_purchase','requested_delivery_on','DATE');
CALL add_procurement_delivery_column('order_db0','maintenance_purchase_item','received_quantity','INT NOT NULL DEFAULT 0');
CALL add_procurement_delivery_column('order_db0','maintenance_purchase_item','rejected_quantity','INT NOT NULL DEFAULT 0');
CALL add_procurement_delivery_column('order_db0','maintenance_purchase_item','quote_id','BIGINT');
CALL add_procurement_delivery_column('order_db0','maintenance_purchase_item','quote_no','VARCHAR(64)');
CALL add_procurement_delivery_column('order_db0','maintenance_purchase_item','quote_lead_days','INT');
CALL add_procurement_delivery_column('order_db1','maintenance_purchase','expected_delivery_on','DATE');
CALL add_procurement_delivery_column('order_db1','maintenance_purchase','requested_delivery_on','DATE');
CALL add_procurement_delivery_column('order_db1','maintenance_purchase_item','received_quantity','INT NOT NULL DEFAULT 0');
CALL add_procurement_delivery_column('order_db1','maintenance_purchase_item','rejected_quantity','INT NOT NULL DEFAULT 0');
CALL add_procurement_delivery_column('order_db1','maintenance_purchase_item','quote_id','BIGINT');
CALL add_procurement_delivery_column('order_db1','maintenance_purchase_item','quote_no','VARCHAR(64)');
CALL add_procurement_delivery_column('order_db1','maintenance_purchase_item','quote_lead_days','INT');
CALL add_procurement_delivery_column('order_db2','maintenance_purchase','expected_delivery_on','DATE');
CALL add_procurement_delivery_column('order_db2','maintenance_purchase','requested_delivery_on','DATE');
CALL add_procurement_delivery_column('order_db2','maintenance_purchase_item','received_quantity','INT NOT NULL DEFAULT 0');
CALL add_procurement_delivery_column('order_db2','maintenance_purchase_item','rejected_quantity','INT NOT NULL DEFAULT 0');
CALL add_procurement_delivery_column('order_db2','maintenance_purchase_item','quote_id','BIGINT');
CALL add_procurement_delivery_column('order_db2','maintenance_purchase_item','quote_no','VARCHAR(64)');
CALL add_procurement_delivery_column('order_db2','maintenance_purchase_item','quote_lead_days','INT');
CALL add_procurement_delivery_column('order_db3','maintenance_purchase','expected_delivery_on','DATE');
CALL add_procurement_delivery_column('order_db3','maintenance_purchase','requested_delivery_on','DATE');
CALL add_procurement_delivery_column('order_db3','maintenance_purchase_item','received_quantity','INT NOT NULL DEFAULT 0');
CALL add_procurement_delivery_column('order_db3','maintenance_purchase_item','rejected_quantity','INT NOT NULL DEFAULT 0');
CALL add_procurement_delivery_column('order_db3','maintenance_purchase_item','quote_id','BIGINT');
CALL add_procurement_delivery_column('order_db3','maintenance_purchase_item','quote_no','VARCHAR(64)');
CALL add_procurement_delivery_column('order_db3','maintenance_purchase_item','quote_lead_days','INT');
DROP PROCEDURE add_procurement_delivery_column;

-- Historical completed receipts represent the full ordered quantity. This backfill never changes stock.
UPDATE order_db0.maintenance_purchase_item i JOIN order_db0.maintenance_purchase p ON p.id=i.purchase_id AND p.tenant_id=i.tenant_id
 SET i.received_quantity=i.quantity WHERE p.status='RECEIVED' AND i.received_quantity=0;
UPDATE order_db1.maintenance_purchase_item i JOIN order_db1.maintenance_purchase p ON p.id=i.purchase_id AND p.tenant_id=i.tenant_id
 SET i.received_quantity=i.quantity WHERE p.status='RECEIVED' AND i.received_quantity=0;
UPDATE order_db2.maintenance_purchase_item i JOIN order_db2.maintenance_purchase p ON p.id=i.purchase_id AND p.tenant_id=i.tenant_id
 SET i.received_quantity=i.quantity WHERE p.status='RECEIVED' AND i.received_quantity=0;
UPDATE order_db3.maintenance_purchase_item i JOIN order_db3.maintenance_purchase p ON p.id=i.purchase_id AND p.tenant_id=i.tenant_id
 SET i.received_quantity=i.quantity WHERE p.status='RECEIVED' AND i.received_quantity=0;
