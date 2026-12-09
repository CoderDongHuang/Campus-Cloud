-- Execute after V13 on physical MySQL. Safe for databases where V13 already ran.
DROP PROCEDURE IF EXISTS campus_user.ensure_column_if_missing;
DROP PROCEDURE IF EXISTS campus_user.ensure_index_if_missing;
DELIMITER $$
CREATE PROCEDURE campus_user.ensure_column_if_missing(
  IN target_db VARCHAR(64), IN target_table VARCHAR(64), IN target_column VARCHAR(64), IN definition TEXT
)
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                 WHERE table_schema=target_db AND table_name=target_table AND column_name=target_column) THEN
    SET @ddl=CONCAT('ALTER TABLE `',target_db,'`.`',target_table,'` ADD COLUMN `',target_column,'` ',definition);
    PREPARE stmt FROM @ddl;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END$$
CREATE PROCEDURE campus_user.ensure_index_if_missing(
  IN target_db VARCHAR(64), IN target_table VARCHAR(64), IN target_index VARCHAR(64), IN definition TEXT
)
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.statistics
                 WHERE table_schema=target_db AND table_name=target_table AND index_name=target_index) THEN
    SET @ddl=CONCAT('ALTER TABLE `',target_db,'`.`',target_table,'` ADD ',definition);
    PREPARE stmt FROM @ddl;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END$$
DELIMITER ;

CALL campus_user.ensure_column_if_missing('order_db0','aftercare_case','active_order_id','BIGINT NULL');
CALL campus_user.ensure_index_if_missing('order_db0','aftercare_case','uk_active_order','UNIQUE INDEX uk_active_order (tenant_id, active_order_id)');
CALL campus_user.ensure_column_if_missing('order_db1','aftercare_case','active_order_id','BIGINT NULL');
CALL campus_user.ensure_index_if_missing('order_db1','aftercare_case','uk_active_order','UNIQUE INDEX uk_active_order (tenant_id, active_order_id)');
CALL campus_user.ensure_column_if_missing('order_db2','aftercare_case','active_order_id','BIGINT NULL');
CALL campus_user.ensure_index_if_missing('order_db2','aftercare_case','uk_active_order','UNIQUE INDEX uk_active_order (tenant_id, active_order_id)');
CALL campus_user.ensure_column_if_missing('order_db3','aftercare_case','active_order_id','BIGINT NULL');
CALL campus_user.ensure_index_if_missing('order_db3','aftercare_case','uk_active_order','UNIQUE INDEX uk_active_order (tenant_id, active_order_id)');

DROP PROCEDURE campus_user.ensure_column_if_missing;
DROP PROCEDURE campus_user.ensure_index_if_missing;

USE order_db0;
CREATE TABLE IF NOT EXISTS maintenance_space (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, parent_id BIGINT, space_type VARCHAR(20) NOT NULL,
 space_code VARCHAR(64) NOT NULL, name VARCHAR(120) NOT NULL, location_desc VARCHAR(255), status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_space_code(tenant_id,space_code), KEY idx_space_parent(tenant_id,parent_id)
);
CREATE TABLE IF NOT EXISTS campus_asset (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, space_id BIGINT NOT NULL, asset_code VARCHAR(64) NOT NULL,
 name VARCHAR(120) NOT NULL, category VARCHAR(64) NOT NULL, public_facility TINYINT NOT NULL DEFAULT 1, warranty_until DATE, status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_asset_code(tenant_id,asset_code), KEY idx_asset_space(tenant_id,space_id,status)
);
CREATE TABLE IF NOT EXISTS maintenance_sla_policy (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, priority VARCHAR(20) NOT NULL,
 response_minutes INT NOT NULL, arrival_minutes INT NOT NULL, resolution_minutes INT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_sla_priority(tenant_id,priority)
);
CREATE TABLE IF NOT EXISTS maintenance_request (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, request_no VARCHAR(32) NOT NULL, request_id VARCHAR(64) NOT NULL,
 user_id BIGINT NOT NULL, space_id BIGINT NOT NULL, asset_id BIGINT, worker_id BIGINT, title VARCHAR(120) NOT NULL,
 description VARCHAR(1000) NOT NULL, priority VARCHAR(20) NOT NULL, payer VARCHAR(20) NOT NULL DEFAULT 'SCHOOL',
 fee_amount DECIMAL(10,2) NOT NULL DEFAULT 0, payment_status VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED', status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
 response_due_at DATETIME NOT NULL, arrival_due_at DATETIME NOT NULL, resolution_due_at DATETIME NOT NULL,
 responded_at DATETIME, arrived_at DATETIME, resolved_at DATETIME, sla_state VARCHAR(32) NOT NULL DEFAULT 'ON_TRACK', escalation_level INT NOT NULL DEFAULT 0,
 checkin_note VARCHAR(500), checkin_photo VARCHAR(500), result_text VARCHAR(1000), before_photos VARCHAR(2000), after_photos VARCHAR(2000), labor_minutes INT,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_request_no(tenant_id,request_no), UNIQUE KEY uk_request_id(tenant_id,user_id,request_id),
 KEY idx_request_status(tenant_id,status,priority), KEY idx_request_worker(tenant_id,worker_id,status),
 KEY idx_request_sla(tenant_id,status,response_due_at,arrival_due_at,resolution_due_at)
);
CREATE TABLE IF NOT EXISTS maintenance_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, request_id BIGINT NOT NULL, actor_id BIGINT NOT NULL,
 action VARCHAR(32) NOT NULL, from_status VARCHAR(24), to_status VARCHAR(24), detail VARCHAR(1000),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, KEY idx_maintenance_log(tenant_id,request_id,id)
);

USE order_db1;
CREATE TABLE IF NOT EXISTS maintenance_space (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, parent_id BIGINT, space_type VARCHAR(20) NOT NULL,
 space_code VARCHAR(64) NOT NULL, name VARCHAR(120) NOT NULL, location_desc VARCHAR(255), status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_space_code(tenant_id,space_code), KEY idx_space_parent(tenant_id,parent_id)
);
CREATE TABLE IF NOT EXISTS campus_asset (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, space_id BIGINT NOT NULL, asset_code VARCHAR(64) NOT NULL,
 name VARCHAR(120) NOT NULL, category VARCHAR(64) NOT NULL, public_facility TINYINT NOT NULL DEFAULT 1, warranty_until DATE, status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_asset_code(tenant_id,asset_code), KEY idx_asset_space(tenant_id,space_id,status)
);
CREATE TABLE IF NOT EXISTS maintenance_sla_policy (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, priority VARCHAR(20) NOT NULL,
 response_minutes INT NOT NULL, arrival_minutes INT NOT NULL, resolution_minutes INT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_sla_priority(tenant_id,priority)
);
CREATE TABLE IF NOT EXISTS maintenance_request (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, request_no VARCHAR(32) NOT NULL, request_id VARCHAR(64) NOT NULL,
 user_id BIGINT NOT NULL, space_id BIGINT NOT NULL, asset_id BIGINT, worker_id BIGINT, title VARCHAR(120) NOT NULL,
 description VARCHAR(1000) NOT NULL, priority VARCHAR(20) NOT NULL, payer VARCHAR(20) NOT NULL DEFAULT 'SCHOOL',
 fee_amount DECIMAL(10,2) NOT NULL DEFAULT 0, payment_status VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED', status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
 response_due_at DATETIME NOT NULL, arrival_due_at DATETIME NOT NULL, resolution_due_at DATETIME NOT NULL,
 responded_at DATETIME, arrived_at DATETIME, resolved_at DATETIME, sla_state VARCHAR(32) NOT NULL DEFAULT 'ON_TRACK', escalation_level INT NOT NULL DEFAULT 0,
 checkin_note VARCHAR(500), checkin_photo VARCHAR(500), result_text VARCHAR(1000), before_photos VARCHAR(2000), after_photos VARCHAR(2000), labor_minutes INT,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_request_no(tenant_id,request_no), UNIQUE KEY uk_request_id(tenant_id,user_id,request_id),
 KEY idx_request_status(tenant_id,status,priority), KEY idx_request_worker(tenant_id,worker_id,status),
 KEY idx_request_sla(tenant_id,status,response_due_at,arrival_due_at,resolution_due_at)
);
CREATE TABLE IF NOT EXISTS maintenance_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, request_id BIGINT NOT NULL, actor_id BIGINT NOT NULL,
 action VARCHAR(32) NOT NULL, from_status VARCHAR(24), to_status VARCHAR(24), detail VARCHAR(1000),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, KEY idx_maintenance_log(tenant_id,request_id,id)
);

USE order_db2;
CREATE TABLE IF NOT EXISTS maintenance_space LIKE order_db0.maintenance_space;
CREATE TABLE IF NOT EXISTS campus_asset LIKE order_db0.campus_asset;
CREATE TABLE IF NOT EXISTS maintenance_sla_policy LIKE order_db0.maintenance_sla_policy;
CREATE TABLE IF NOT EXISTS maintenance_request LIKE order_db0.maintenance_request;
CREATE TABLE IF NOT EXISTS maintenance_log LIKE order_db0.maintenance_log;

USE order_db3;
CREATE TABLE IF NOT EXISTS maintenance_space LIKE order_db0.maintenance_space;
CREATE TABLE IF NOT EXISTS campus_asset LIKE order_db0.campus_asset;
CREATE TABLE IF NOT EXISTS maintenance_sla_policy LIKE order_db0.maintenance_sla_policy;
CREATE TABLE IF NOT EXISTS maintenance_request LIKE order_db0.maintenance_request;
CREATE TABLE IF NOT EXISTS maintenance_log LIKE order_db0.maintenance_log;
