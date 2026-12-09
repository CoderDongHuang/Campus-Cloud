-- Execute after V12 on physical MySQL. Re-runnable.
USE campus_file;
CREATE TABLE IF NOT EXISTS storage_guard (tenant_id BIGINT NOT NULL PRIMARY KEY, inventory_ready TINYINT NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS stored_object (object_name VARCHAR(255) NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL, user_id BIGINT NOT NULL, size_bytes BIGINT NOT NULL, status VARCHAR(20) NOT NULL, delete_after DATETIME, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, KEY idx_tenant(tenant_id,status), KEY idx_pending(status,created_at));
USE order_db0;
CREATE TABLE IF NOT EXISTS aftercare_case (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, order_id BIGINT NOT NULL, order_no VARCHAR(32) NOT NULL,
 user_id BIGINT NOT NULL, worker_id BIGINT, active_order_id BIGINT, request_id VARCHAR(64) NOT NULL, type VARCHAR(20) NOT NULL,
 reason VARCHAR(500) NOT NULL, status VARCHAR(20) NOT NULL, resolution VARCHAR(500), appeal_count INT NOT NULL DEFAULT 0,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_request(tenant_id,user_id,request_id), UNIQUE KEY uk_active_order(tenant_id,active_order_id), KEY idx_order(tenant_id,order_id,status)
);
CREATE TABLE IF NOT EXISTS aftercare_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, case_id BIGINT NOT NULL, operator_id BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL, remark VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 KEY idx_case(tenant_id,case_id,id)
);

USE order_db1;
CREATE TABLE IF NOT EXISTS aftercare_case (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, order_id BIGINT NOT NULL, order_no VARCHAR(32) NOT NULL,
 user_id BIGINT NOT NULL, worker_id BIGINT, active_order_id BIGINT, request_id VARCHAR(64) NOT NULL, type VARCHAR(20) NOT NULL,
 reason VARCHAR(500) NOT NULL, status VARCHAR(20) NOT NULL, resolution VARCHAR(500), appeal_count INT NOT NULL DEFAULT 0,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_request(tenant_id,user_id,request_id), UNIQUE KEY uk_active_order(tenant_id,active_order_id), KEY idx_order(tenant_id,order_id,status)
);
CREATE TABLE IF NOT EXISTS aftercare_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, case_id BIGINT NOT NULL, operator_id BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL, remark VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 KEY idx_case(tenant_id,case_id,id)
);

USE order_db2;
CREATE TABLE IF NOT EXISTS aftercare_case (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, order_id BIGINT NOT NULL, order_no VARCHAR(32) NOT NULL,
 user_id BIGINT NOT NULL, worker_id BIGINT, active_order_id BIGINT, request_id VARCHAR(64) NOT NULL, type VARCHAR(20) NOT NULL,
 reason VARCHAR(500) NOT NULL, status VARCHAR(20) NOT NULL, resolution VARCHAR(500), appeal_count INT NOT NULL DEFAULT 0,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_request(tenant_id,user_id,request_id), UNIQUE KEY uk_active_order(tenant_id,active_order_id), KEY idx_order(tenant_id,order_id,status)
);
CREATE TABLE IF NOT EXISTS aftercare_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, case_id BIGINT NOT NULL, operator_id BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL, remark VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 KEY idx_case(tenant_id,case_id,id)
);

USE order_db3;
CREATE TABLE IF NOT EXISTS aftercare_case (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, order_id BIGINT NOT NULL, order_no VARCHAR(32) NOT NULL,
 user_id BIGINT NOT NULL, worker_id BIGINT, active_order_id BIGINT, request_id VARCHAR(64) NOT NULL, type VARCHAR(20) NOT NULL,
 reason VARCHAR(500) NOT NULL, status VARCHAR(20) NOT NULL, resolution VARCHAR(500), appeal_count INT NOT NULL DEFAULT 0,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_request(tenant_id,user_id,request_id), UNIQUE KEY uk_active_order(tenant_id,active_order_id), KEY idx_order(tenant_id,order_id,status)
);
CREATE TABLE IF NOT EXISTS aftercare_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, case_id BIGINT NOT NULL, operator_id BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL, remark VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 KEY idx_case(tenant_id,case_id,id)
);
