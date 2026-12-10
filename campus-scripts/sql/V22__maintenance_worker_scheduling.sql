-- Execute after V21 on physical MySQL 8.0. Safe to run repeatedly.
USE order_db0;

CREATE TABLE IF NOT EXISTS maintenance_worker_profile (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_maintenance_worker_profile(tenant_id,worker_id)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_schedule (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL, day_of_week INT NOT NULL,
 start_time TIME NOT NULL, end_time TIME NOT NULL, valid_from DATE NOT NULL, valid_until DATE NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, KEY idx_worker_schedule(tenant_id,worker_id,day_of_week)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_skill (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL, skill_code VARCHAR(64) NOT NULL,
 status VARCHAR(20) NOT NULL, reviewed_by BIGINT, reviewed_at DATETIME, review_note VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_worker_skill(tenant_id,worker_id,skill_code), KEY idx_worker_skill_review(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_area (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL, space_id BIGINT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_worker_area(tenant_id,worker_id,space_id)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_leave (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL,
 starts_at DATETIME NOT NULL, ends_at DATETIME NOT NULL, reason VARCHAR(500) NOT NULL, status VARCHAR(20) NOT NULL,
 reviewed_by BIGINT, reviewed_at DATETIME, review_note VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, KEY idx_worker_leave(tenant_id,worker_id,status,starts_at,ends_at), KEY idx_worker_leave_review(tenant_id,status,id)
);

CREATE TABLE IF NOT EXISTS order_db1.maintenance_worker_profile LIKE order_db0.maintenance_worker_profile;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_worker_profile LIKE order_db0.maintenance_worker_profile;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_worker_profile LIKE order_db0.maintenance_worker_profile;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_worker_schedule LIKE order_db0.maintenance_worker_schedule;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_worker_schedule LIKE order_db0.maintenance_worker_schedule;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_worker_schedule LIKE order_db0.maintenance_worker_schedule;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_worker_skill LIKE order_db0.maintenance_worker_skill;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_worker_skill LIKE order_db0.maintenance_worker_skill;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_worker_skill LIKE order_db0.maintenance_worker_skill;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_worker_area LIKE order_db0.maintenance_worker_area;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_worker_area LIKE order_db0.maintenance_worker_area;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_worker_area LIKE order_db0.maintenance_worker_area;
CREATE TABLE IF NOT EXISTS order_db1.maintenance_worker_leave LIKE order_db0.maintenance_worker_leave;
CREATE TABLE IF NOT EXISTS order_db2.maintenance_worker_leave LIKE order_db0.maintenance_worker_leave;
CREATE TABLE IF NOT EXISTS order_db3.maintenance_worker_leave LIKE order_db0.maintenance_worker_leave;

DROP PROCEDURE IF EXISTS add_maintenance_schedule_column;
DELIMITER //
CREATE PROCEDURE add_maintenance_schedule_column(IN p_schema VARCHAR(64), IN p_column VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=p_schema
     AND table_name='maintenance_request' AND column_name=p_column) THEN
  SET @maintenance_schedule_sql=CONCAT('ALTER TABLE `',p_schema,'`.maintenance_request ADD COLUMN `',p_column,'` ',p_definition);
  PREPARE maintenance_schedule_statement FROM @maintenance_schedule_sql;
  EXECUTE maintenance_schedule_statement;
  DEALLOCATE PREPARE maintenance_schedule_statement;
 END IF;
END//
DELIMITER ;
CALL add_maintenance_schedule_column('order_db0','scheduled_start_at','DATETIME');
CALL add_maintenance_schedule_column('order_db0','scheduled_end_at','DATETIME');
CALL add_maintenance_schedule_column('order_db0','required_skill','VARCHAR(64)');
CALL add_maintenance_schedule_column('order_db1','scheduled_start_at','DATETIME');
CALL add_maintenance_schedule_column('order_db1','scheduled_end_at','DATETIME');
CALL add_maintenance_schedule_column('order_db1','required_skill','VARCHAR(64)');
CALL add_maintenance_schedule_column('order_db2','scheduled_start_at','DATETIME');
CALL add_maintenance_schedule_column('order_db2','scheduled_end_at','DATETIME');
CALL add_maintenance_schedule_column('order_db2','required_skill','VARCHAR(64)');
CALL add_maintenance_schedule_column('order_db3','scheduled_start_at','DATETIME');
CALL add_maintenance_schedule_column('order_db3','scheduled_end_at','DATETIME');
CALL add_maintenance_schedule_column('order_db3','required_skill','VARCHAR(64)');
DROP PROCEDURE add_maintenance_schedule_column;
