-- Run V2-V11 first, then run this script on the physical MySQL server.
-- Re-runnable migration for existing data. Configure Proxy routes from docs/本轮完善与验收.md.
DROP PROCEDURE IF EXISTS campus_user.add_column_if_missing;
DELIMITER $$
CREATE PROCEDURE campus_user.add_column_if_missing(IN db_name VARCHAR(64), IN tbl VARCHAR(64), IN col VARCHAR(64), IN definition TEXT)
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=db_name AND table_name=tbl AND column_name=col) THEN
  SET @ddl=CONCAT('ALTER TABLE `',db_name,'`.`',tbl,'` ADD COLUMN `',col,'` ',definition);
  PREPARE stmt FROM @ddl;
  EXECUTE stmt;
  DEALLOCATE PREPARE stmt;
 END IF;
END$$
DELIMITER ;
CALL campus_user.add_column_if_missing('campus_settlement','worker_wallet','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE campus_settlement.worker_wallet w JOIN campus_user.sys_user u ON w.user_id=u.id SET w.tenant_id=COALESCE(u.tenant_id,0) WHERE w.tenant_id=0;
CALL campus_user.add_column_if_missing('campus_settlement','withdraw_apply','audit_time','DATETIME NULL');
CALL campus_user.add_column_if_missing('campus_settlement','withdraw_apply','audit_remark','VARCHAR(500) NULL');
CALL campus_user.add_column_if_missing('campus_settlement','withdraw_apply','channel_trade_no','VARCHAR(100) NULL');
CALL campus_user.add_column_if_missing('campus_coupon','user_coupon','locked_time','DATETIME NULL');
UPDATE campus_coupon.user_coupon SET locked_time=COALESCE(update_time,create_time,NOW()) WHERE status='LOCKED' AND locked_time IS NULL;
CALL campus_user.add_column_if_missing('campus_review','order_review','status',"VARCHAR(20) NOT NULL DEFAULT 'APPROVED'");
CALL campus_user.add_column_if_missing('campus_review','order_review','tags','VARCHAR(500) NULL');
CALL campus_user.add_column_if_missing('campus_notify','message_record','event_key','VARCHAR(100) NULL');

CREATE TABLE IF NOT EXISTS campus_coupon.coupon_use_log (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, coupon_id BIGINT NOT NULL,
 template_id BIGINT, user_id BIGINT NOT NULL, order_no VARCHAR(32), action VARCHAR(20),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 PRIMARY KEY(id), KEY idx_coupon(tenant_id,coupon_id,create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS campus_payment.payment_guard (
 tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32) NOT NULL,
 PRIMARY KEY(tenant_id, order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS campus_product.service_reservation (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32) NOT NULL,
 sku_id BIGINT NOT NULL, unit_price DECIMAL(10,2) NOT NULL, slot_time DATETIME NOT NULL, status VARCHAR(20) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, PRIMARY KEY(id), UNIQUE KEY uk_order(tenant_id,order_no),
 KEY idx_slot(tenant_id,sku_id,slot_time,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS campus_settlement.wallet_ledger (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, user_id BIGINT NOT NULL,
 event_key VARCHAR(100) NOT NULL, type VARCHAR(30) NOT NULL, amount DECIMAL(12,2) NOT NULL,
 available_after DECIMAL(12,2) NOT NULL, frozen_after DECIMAL(12,2) NOT NULL, pending_after DECIMAL(12,2) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, PRIMARY KEY(id), UNIQUE KEY uk_event(tenant_id,event_key), KEY idx_user(tenant_id,user_id,create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS campus_review.worker_rating (
 worker_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 total_score INT NOT NULL DEFAULT 0, review_count INT NOT NULL DEFAULT 0, avg_rating DECIMAL(3,1) NOT NULL DEFAULT 0,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 PRIMARY KEY(worker_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CALL campus_user.add_column_if_missing('campus_review','worker_rating','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE campus_review.worker_rating w JOIN campus_user.sys_user u ON w.worker_id=u.id SET w.tenant_id=COALESCE(u.tenant_id,0) WHERE w.tenant_id=0;
CREATE TABLE IF NOT EXISTS campus_notify.user_message (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, user_id BIGINT NOT NULL,
 title VARCHAR(200), content TEXT, msg_type VARCHAR(20), is_read TINYINT DEFAULT 0, read_time DATETIME,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 PRIMARY KEY(id), KEY idx_user(tenant_id,user_id,is_read,create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS campus_tenant.tenant_package (
 id BIGINT NOT NULL, name VARCHAR(100), price DECIMAL(12,2), max_orders INT, max_storage_mb INT, max_workers INT,
 features TEXT, status TINYINT DEFAULT 1, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, PRIMARY KEY(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
DROP PROCEDURE IF EXISTS campus_user.ensure_notify_index;
DELIMITER $$
CREATE PROCEDURE campus_user.ensure_notify_index()
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.statistics WHERE table_schema='campus_notify' AND table_name='message_record' AND index_name='uk_event') THEN
  ALTER TABLE campus_notify.message_record ADD UNIQUE KEY uk_event(tenant_id,event_key);
 END IF;
END$$
DELIMITER ;
CALL campus_user.ensure_notify_index();
DROP PROCEDURE campus_user.ensure_notify_index;
CREATE TABLE IF NOT EXISTS campus_payment.event_outbox (
 message_id VARCHAR(64) NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 exchange_name VARCHAR(100) NOT NULL, routing_key VARCHAR(100) NOT NULL,
 payload LONGTEXT NOT NULL, delay_ms INT NOT NULL DEFAULT 0,
 delivered TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(message_id), KEY idx_pending(delivered, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db0.event_outbox (
 message_id VARCHAR(64) NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 exchange_name VARCHAR(100) NOT NULL, routing_key VARCHAR(100) NOT NULL,
 payload LONGTEXT NOT NULL, delay_ms INT NOT NULL DEFAULT 0,
 delivered TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(message_id), KEY idx_pending(delivered, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db0.t_order_log (
 log_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32),
 from_status VARCHAR(20), to_status VARCHAR(20), operator_id BIGINT, remark VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(log_id), KEY idx_order(tenant_id,order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db0.t_order_refund (
 refund_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 order_no VARCHAR(32), user_id BIGINT, refund_amount DECIMAL(10,2), reason VARCHAR(500), status VARCHAR(20),
 apply_time DATETIME, audit_time DATETIME, complete_time DATETIME,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 PRIMARY KEY(refund_id), KEY idx_status(tenant_id,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_0','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_0 s JOIN order_db0.t_order_0 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_1','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_1 s JOIN order_db0.t_order_1 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_2','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_2 s JOIN order_db0.t_order_2 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_3','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_3 s JOIN order_db0.t_order_3 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_4','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_4 s JOIN order_db0.t_order_4 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_5','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_5 s JOIN order_db0.t_order_5 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_6','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_6 s JOIN order_db0.t_order_6 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_7','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_7 s JOIN order_db0.t_order_7 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_8','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_8 s JOIN order_db0.t_order_8 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_9','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_9 s JOIN order_db0.t_order_9 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_10','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_10 s JOIN order_db0.t_order_10 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_11','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_11 s JOIN order_db0.t_order_11 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_12','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_12 s JOIN order_db0.t_order_12 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_13','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_13 s JOIN order_db0.t_order_13 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_14','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_14 s JOIN order_db0.t_order_14 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db0','t_order_snapshot_15','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db0.t_order_snapshot_15 s JOIN order_db0.t_order_15 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CREATE TABLE IF NOT EXISTS order_db1.event_outbox (
 message_id VARCHAR(64) NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 exchange_name VARCHAR(100) NOT NULL, routing_key VARCHAR(100) NOT NULL,
 payload LONGTEXT NOT NULL, delay_ms INT NOT NULL DEFAULT 0,
 delivered TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(message_id), KEY idx_pending(delivered, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db1.t_order_log (
 log_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32),
 from_status VARCHAR(20), to_status VARCHAR(20), operator_id BIGINT, remark VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(log_id), KEY idx_order(tenant_id,order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db1.t_order_refund (
 refund_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 order_no VARCHAR(32), user_id BIGINT, refund_amount DECIMAL(10,2), reason VARCHAR(500), status VARCHAR(20),
 apply_time DATETIME, audit_time DATETIME, complete_time DATETIME,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 PRIMARY KEY(refund_id), KEY idx_status(tenant_id,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_0','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_0 s JOIN order_db1.t_order_0 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_1','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_1 s JOIN order_db1.t_order_1 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_2','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_2 s JOIN order_db1.t_order_2 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_3','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_3 s JOIN order_db1.t_order_3 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_4','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_4 s JOIN order_db1.t_order_4 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_5','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_5 s JOIN order_db1.t_order_5 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_6','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_6 s JOIN order_db1.t_order_6 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_7','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_7 s JOIN order_db1.t_order_7 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_8','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_8 s JOIN order_db1.t_order_8 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_9','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_9 s JOIN order_db1.t_order_9 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_10','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_10 s JOIN order_db1.t_order_10 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_11','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_11 s JOIN order_db1.t_order_11 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_12','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_12 s JOIN order_db1.t_order_12 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_13','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_13 s JOIN order_db1.t_order_13 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_14','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_14 s JOIN order_db1.t_order_14 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db1','t_order_snapshot_15','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db1.t_order_snapshot_15 s JOIN order_db1.t_order_15 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CREATE TABLE IF NOT EXISTS order_db2.event_outbox (
 message_id VARCHAR(64) NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 exchange_name VARCHAR(100) NOT NULL, routing_key VARCHAR(100) NOT NULL,
 payload LONGTEXT NOT NULL, delay_ms INT NOT NULL DEFAULT 0,
 delivered TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(message_id), KEY idx_pending(delivered, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db2.t_order_log (
 log_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32),
 from_status VARCHAR(20), to_status VARCHAR(20), operator_id BIGINT, remark VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(log_id), KEY idx_order(tenant_id,order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db2.t_order_refund (
 refund_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 order_no VARCHAR(32), user_id BIGINT, refund_amount DECIMAL(10,2), reason VARCHAR(500), status VARCHAR(20),
 apply_time DATETIME, audit_time DATETIME, complete_time DATETIME,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 PRIMARY KEY(refund_id), KEY idx_status(tenant_id,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_0','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_0 s JOIN order_db2.t_order_0 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_1','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_1 s JOIN order_db2.t_order_1 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_2','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_2 s JOIN order_db2.t_order_2 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_3','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_3 s JOIN order_db2.t_order_3 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_4','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_4 s JOIN order_db2.t_order_4 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_5','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_5 s JOIN order_db2.t_order_5 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_6','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_6 s JOIN order_db2.t_order_6 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_7','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_7 s JOIN order_db2.t_order_7 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_8','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_8 s JOIN order_db2.t_order_8 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_9','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_9 s JOIN order_db2.t_order_9 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_10','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_10 s JOIN order_db2.t_order_10 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_11','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_11 s JOIN order_db2.t_order_11 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_12','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_12 s JOIN order_db2.t_order_12 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_13','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_13 s JOIN order_db2.t_order_13 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_14','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_14 s JOIN order_db2.t_order_14 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db2','t_order_snapshot_15','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db2.t_order_snapshot_15 s JOIN order_db2.t_order_15 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CREATE TABLE IF NOT EXISTS order_db3.event_outbox (
 message_id VARCHAR(64) NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 exchange_name VARCHAR(100) NOT NULL, routing_key VARCHAR(100) NOT NULL,
 payload LONGTEXT NOT NULL, delay_ms INT NOT NULL DEFAULT 0,
 delivered TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(message_id), KEY idx_pending(delivered, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db3.t_order_log (
 log_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32),
 from_status VARCHAR(20), to_status VARCHAR(20), operator_id BIGINT, remark VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(log_id), KEY idx_order(tenant_id,order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS order_db3.t_order_refund (
 refund_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 order_no VARCHAR(32), user_id BIGINT, refund_amount DECIMAL(10,2), reason VARCHAR(500), status VARCHAR(20),
 apply_time DATETIME, audit_time DATETIME, complete_time DATETIME,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 PRIMARY KEY(refund_id), KEY idx_status(tenant_id,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_0','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_0 s JOIN order_db3.t_order_0 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_1','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_1 s JOIN order_db3.t_order_1 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_2','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_2 s JOIN order_db3.t_order_2 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_3','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_3 s JOIN order_db3.t_order_3 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_4','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_4 s JOIN order_db3.t_order_4 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_5','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_5 s JOIN order_db3.t_order_5 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_6','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_6 s JOIN order_db3.t_order_6 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_7','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_7 s JOIN order_db3.t_order_7 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_8','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_8 s JOIN order_db3.t_order_8 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_9','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_9 s JOIN order_db3.t_order_9 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_10','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_10 s JOIN order_db3.t_order_10 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_11','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_11 s JOIN order_db3.t_order_11 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_12','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_12 s JOIN order_db3.t_order_12 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_13','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_13 s JOIN order_db3.t_order_13 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_14','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_14 s JOIN order_db3.t_order_14 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
CALL campus_user.add_column_if_missing('order_db3','t_order_snapshot_15','tenant_id','BIGINT NOT NULL DEFAULT 0');
UPDATE order_db3.t_order_snapshot_15 s JOIN order_db3.t_order_15 o ON s.order_id=o.order_id SET s.tenant_id=o.tenant_id;
DROP PROCEDURE campus_user.add_column_if_missing;

CREATE TABLE IF NOT EXISTS campus_user.tenant_operation_guard (
 tenant_id BIGINT NOT NULL, operation_key VARCHAR(40) NOT NULL,
 PRIMARY KEY(tenant_id,operation_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS order_db0.tenant_operation_guard (
 tenant_id BIGINT NOT NULL, operation_key VARCHAR(40) NOT NULL,
 PRIMARY KEY(tenant_id,operation_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS order_db1.tenant_operation_guard (
 tenant_id BIGINT NOT NULL, operation_key VARCHAR(40) NOT NULL,
 PRIMARY KEY(tenant_id,operation_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS order_db2.tenant_operation_guard (
 tenant_id BIGINT NOT NULL, operation_key VARCHAR(40) NOT NULL,
 PRIMARY KEY(tenant_id,operation_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS order_db3.tenant_operation_guard (
 tenant_id BIGINT NOT NULL, operation_key VARCHAR(40) NOT NULL,
 PRIMARY KEY(tenant_id,operation_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS campus_settlement.reconciliation_issue (
 tenant_id BIGINT NOT NULL, order_no VARCHAR(32) NOT NULL, status VARCHAR(20) NOT NULL,
 detail VARCHAR(500), checked_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(tenant_id,order_no), KEY idx_status(tenant_id,status,checked_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
