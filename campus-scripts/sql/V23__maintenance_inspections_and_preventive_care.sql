-- Execute after V22 on physical MySQL 8.0. Safe to run repeatedly.
USE order_db0;

CREATE TABLE IF NOT EXISTS maintenance_inspection_plan (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, asset_id BIGINT NOT NULL, worker_id BIGINT NOT NULL,
 title VARCHAR(120) NOT NULL, inspection_interval_days INT NOT NULL, next_inspection_on DATE NOT NULL,
 checklist VARCHAR(2000) NOT NULL, maintenance_interval_days INT, next_maintenance_on DATE, status VARCHAR(20) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_inspection_plan_asset(tenant_id,asset_id),
 KEY idx_inspection_plan_due(tenant_id,status,next_inspection_on), KEY idx_maintenance_due(tenant_id,status,next_maintenance_on)
);
CREATE TABLE IF NOT EXISTS maintenance_inspection_task (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, plan_id BIGINT NOT NULL, asset_id BIGINT NOT NULL,
 worker_id BIGINT NOT NULL, scheduled_on DATE NOT NULL, status VARCHAR(20) NOT NULL, checklist_result VARCHAR(8000),
 result_note VARCHAR(1000), completed_by BIGINT, completed_at DATETIME, abnormal TINYINT NOT NULL DEFAULT 0,
 maintenance_request_id BIGINT, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_inspection_task_date(tenant_id,plan_id,scheduled_on),
 KEY idx_inspection_task_worker(tenant_id,worker_id,status,scheduled_on), KEY idx_inspection_task_asset(tenant_id,asset_id,scheduled_on)
);
CREATE TABLE IF NOT EXISTS maintenance_reminder (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, plan_id BIGINT NOT NULL, asset_id BIGINT NOT NULL,
 due_on DATE NOT NULL, status VARCHAR(20) NOT NULL, acknowledged_by BIGINT, acknowledged_at DATETIME,
 completed_on DATE, note VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_maintenance_reminder_due(tenant_id,plan_id,due_on),
 KEY idx_maintenance_reminder_status(tenant_id,status,due_on)
);

CREATE TABLE IF NOT EXISTS order_db1.maintenance_inspection_plan LIKE order_db0.maintenance_inspection_plan;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_inspection_plan LIKE order_db0.maintenance_inspection_plan;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_inspection_plan LIKE order_db0.maintenance_inspection_plan;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_inspection_task LIKE order_db0.maintenance_inspection_task;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_inspection_task LIKE order_db0.maintenance_inspection_task;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_inspection_task LIKE order_db0.maintenance_inspection_task;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_reminder LIKE order_db0.maintenance_reminder;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_reminder LIKE order_db0.maintenance_reminder;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_reminder LIKE order_db0.maintenance_reminder;
