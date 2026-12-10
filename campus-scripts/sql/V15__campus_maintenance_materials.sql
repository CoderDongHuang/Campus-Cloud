-- Execute after V14 on physical MySQL. Safe to run repeatedly.
USE order_db0;
CREATE TABLE IF NOT EXISTS maintenance_material (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, material_code VARCHAR(64) NOT NULL,
 name VARCHAR(120) NOT NULL, unit VARCHAR(20) NOT NULL, stock_quantity INT NOT NULL DEFAULT 0,
 status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_material_code(tenant_id,material_code), KEY idx_material_status(tenant_id,status)
);
CREATE TABLE IF NOT EXISTS maintenance_material_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, operation_id VARCHAR(64) NOT NULL,
 material_id BIGINT NOT NULL, request_id BIGINT, actor_id BIGINT NOT NULL, action VARCHAR(20) NOT NULL,
 quantity INT NOT NULL, note VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_material_operation(tenant_id,operation_id), KEY idx_material_history(tenant_id,material_id,id),
 KEY idx_material_request(tenant_id,request_id,id)
);

USE order_db1;
CREATE TABLE IF NOT EXISTS maintenance_material LIKE order_db0.maintenance_material;
CREATE TABLE IF NOT EXISTS maintenance_material_log LIKE order_db0.maintenance_material_log;

USE order_db2;
CREATE TABLE IF NOT EXISTS maintenance_material LIKE order_db0.maintenance_material;
CREATE TABLE IF NOT EXISTS maintenance_material_log LIKE order_db0.maintenance_material_log;

USE order_db3;
CREATE TABLE IF NOT EXISTS maintenance_material LIKE order_db0.maintenance_material;
CREATE TABLE IF NOT EXISTS maintenance_material_log LIKE order_db0.maintenance_material_log;
