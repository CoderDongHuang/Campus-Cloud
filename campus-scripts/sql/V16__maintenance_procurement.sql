-- Execute after V15 on physical MySQL. Safe to run repeatedly.
USE order_db0;
CREATE TABLE IF NOT EXISTS maintenance_supplier (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, supplier_code VARCHAR(64) NOT NULL,
 name VARCHAR(120) NOT NULL, contact_name VARCHAR(64) NOT NULL, contact_phone VARCHAR(32) NOT NULL,
 service_scope VARCHAR(500), status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_supplier_code(tenant_id,supplier_code)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, request_id VARCHAR(64) NOT NULL,
 purchase_no VARCHAR(32) NOT NULL, creator_id BIGINT NOT NULL, supplier_id BIGINT NOT NULL,
 supplier_code VARCHAR(64) NOT NULL, supplier_name VARCHAR(120) NOT NULL, note VARCHAR(500),
 status VARCHAR(20) NOT NULL DEFAULT 'OPEN', total_amount DECIMAL(18,2) NOT NULL,
 receiver_id BIGINT, received_at DATETIME, cancelled_by BIGINT, cancelled_at DATETIME, cancel_reason VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_purchase_request(tenant_id,request_id),
 UNIQUE KEY uk_purchase_no(tenant_id,purchase_no), KEY idx_purchase_status(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase_item (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL,
 material_id BIGINT NOT NULL, material_code VARCHAR(64) NOT NULL, material_name VARCHAR(120) NOT NULL,
 unit VARCHAR(20) NOT NULL, quantity INT NOT NULL, unit_price DECIMAL(10,2) NOT NULL,
 line_amount DECIMAL(14,2) NOT NULL, stock_operation_id VARCHAR(64) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_purchase_material(tenant_id,purchase_id,material_id),
 UNIQUE KEY uk_purchase_stock_operation(tenant_id,stock_operation_id)
);

USE order_db1;
CREATE TABLE IF NOT EXISTS maintenance_supplier LIKE order_db0.maintenance_supplier;
CREATE TABLE IF NOT EXISTS maintenance_purchase LIKE order_db0.maintenance_purchase;
CREATE TABLE IF NOT EXISTS maintenance_purchase_item LIKE order_db0.maintenance_purchase_item;

USE order_db2;
CREATE TABLE IF NOT EXISTS maintenance_supplier LIKE order_db0.maintenance_supplier;
CREATE TABLE IF NOT EXISTS maintenance_purchase LIKE order_db0.maintenance_purchase;
CREATE TABLE IF NOT EXISTS maintenance_purchase_item LIKE order_db0.maintenance_purchase_item;

USE order_db3;
CREATE TABLE IF NOT EXISTS maintenance_supplier LIKE order_db0.maintenance_supplier;
CREATE TABLE IF NOT EXISTS maintenance_purchase LIKE order_db0.maintenance_purchase;
CREATE TABLE IF NOT EXISTS maintenance_purchase_item LIKE order_db0.maintenance_purchase_item;
