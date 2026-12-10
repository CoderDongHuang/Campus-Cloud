USE campus_user;

CREATE TABLE IF NOT EXISTS school_person_profile (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, user_id BIGINT NOT NULL,
 external_subject VARCHAR(128) COLLATE utf8mb4_bin NOT NULL, person_no VARCHAR(50) NOT NULL,
 real_name VARCHAR(100) NOT NULL, person_type VARCHAR(20) NOT NULL, academic_status VARCHAR(20) NOT NULL,
 campus_name VARCHAR(100), building_name VARCHAR(100), room_number VARCHAR(50),
 source_version BIGINT NOT NULL, source_hash VARCHAR(64) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_school_person_user(tenant_id,user_id),
 UNIQUE KEY uk_school_subject(tenant_id,external_subject), KEY idx_school_person_no(tenant_id,person_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS school_sync_batch (
 tenant_id BIGINT NOT NULL, nonce VARCHAR(100) COLLATE utf8mb4_bin NOT NULL, body_hash VARCHAR(64) NOT NULL,
 accepted INT NOT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(tenant_id,nonce)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Execute after V23 on physical MySQL 8.0. Safe to run repeatedly.
DROP PROCEDURE IF EXISTS add_school_notify_column;
DELIMITER //
CREATE PROCEDURE add_school_notify_column(IN p_column VARCHAR(64), IN p_definition VARCHAR(255))
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='campus_notify'
     AND table_name='message_record' AND column_name=p_column) THEN
  SET @school_notify_sql=CONCAT('ALTER TABLE campus_notify.message_record ADD COLUMN `',p_column,'` ',p_definition);
  PREPARE school_notify_statement FROM @school_notify_sql;
  EXECUTE school_notify_statement;
  DEALLOCATE PREPARE school_notify_statement;
 END IF;
END//
DELIMITER ;
CALL add_school_notify_column('attempts','INT NOT NULL DEFAULT 0');
CALL add_school_notify_column('provider_receipt','VARCHAR(200) NULL');
CALL add_school_notify_column('last_error','VARCHAR(200) NULL');

DROP PROCEDURE add_school_notify_column;
