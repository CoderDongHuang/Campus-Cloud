USE campus_user;
DROP PROCEDURE IF EXISTS add_worker_column;
DELIMITER //
CREATE PROCEDURE add_worker_column(IN target_db VARCHAR(64), IN target_table VARCHAR(64),
 IN target_column VARCHAR(64), IN definition_text VARCHAR(255))
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=target_db
     AND table_name=target_table AND column_name=target_column) THEN
  SET @worker_ddl=CONCAT('ALTER TABLE ',target_db,'.',target_table,' ADD COLUMN ',target_column,' ',definition_text);
  PREPARE worker_statement FROM @worker_ddl;
  EXECUTE worker_statement;
  DEALLOCATE PREPARE worker_statement;
 END IF;
END//
DELIMITER ;
CALL add_worker_column('campus_user','sys_user','service_skills','VARCHAR(2000) NULL');
CALL add_worker_column('campus_payment','pay_order','business_type','VARCHAR(20) NULL');
CALL add_worker_column('campus_payment','pay_order','related_order_no','VARCHAR(32) NULL');
CALL add_worker_column('campus_payment','pay_order','worker_id','BIGINT NULL');
CALL add_worker_column('campus_payment','pay_order','request_id','VARCHAR(64) NULL');
CALL add_worker_column('campus_settlement','withdraw_apply','payout_method','VARCHAR(20) NULL');
CALL add_worker_column('campus_settlement','withdraw_apply','payout_account_id','BIGINT NULL');
CALL add_worker_column('campus_settlement','withdraw_apply','recipient_name','VARCHAR(50) NULL');
CALL add_worker_column('campus_settlement','withdraw_apply','recipient_account','VARCHAR(100) NULL');
CALL add_worker_column('campus_settlement','withdraw_apply','bank_name','VARCHAR(100) NULL');
CALL add_worker_column('campus_settlement','withdraw_apply','request_id','VARCHAR(64) NULL');
DROP PROCEDURE add_worker_column;

DROP PROCEDURE IF EXISTS add_worker_index;
DELIMITER //
CREATE PROCEDURE add_worker_index(IN target_db VARCHAR(64), IN target_table VARCHAR(64),
 IN target_index_name VARCHAR(64), IN definition_text VARCHAR(255))
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.statistics WHERE table_schema=target_db
     AND table_name=target_table AND index_name=target_index_name) THEN
  SET @worker_ddl=CONCAT('ALTER TABLE ',target_db,'.',target_table,' ADD ',definition_text);
  PREPARE worker_statement FROM @worker_ddl;
  EXECUTE worker_statement;
  DEALLOCATE PREPARE worker_statement;
 END IF;
END//
DELIMITER ;
CALL add_worker_index('campus_payment','pay_order','uk_tip_request','UNIQUE KEY uk_tip_request(tenant_id,user_id,request_id)');
CALL add_worker_index('campus_payment','pay_order','idx_worker_tip','KEY idx_worker_tip(tenant_id,worker_id,business_type,status)');
CALL add_worker_index('campus_settlement','withdraw_apply','uk_withdraw_request','UNIQUE KEY uk_withdraw_request(tenant_id,user_id,request_id)');
DROP PROCEDURE add_worker_index;

USE campus_settlement;
CREATE TABLE IF NOT EXISTS payout_account (
 id BIGINT NOT NULL PRIMARY KEY,
 tenant_id BIGINT NOT NULL DEFAULT 0,
 user_id BIGINT NOT NULL,
 method VARCHAR(20) NOT NULL,
 recipient_name VARCHAR(50) NOT NULL,
 account VARCHAR(100) NOT NULL,
 bank_name VARCHAR(100) NOT NULL DEFAULT '',
 create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE KEY uk_payout_owner_method(tenant_id,user_id,method)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
