CREATE TABLE t_order(
              order_id BIGINT NOT NULL,
              tenant_id BIGINT NOT NULL DEFAULT 0,
              order_no VARCHAR(32) NOT NULL,
              user_id BIGINT NOT NULL,
              sku_id BIGINT NOT NULL,
              spu_id BIGINT NOT NULL,
              address_id BIGINT,
              status VARCHAR(20) NOT NULL DEFAULT 'PENDING_PAY',
              original_amount DECIMAL(10,2),
              discount_amount DECIMAL(10,2) DEFAULT 0,
              actual_amount DECIMAL(10,2) NOT NULL,
              coupon_id BIGINT,
              worker_id BIGINT,
              appointment_time DATETIME,
              paid_time DATETIME,
              accepted_time DATETIME,
              complete_time DATETIME,
              cancel_time DATETIME,
              cancel_reason VARCHAR(500),
              version INT DEFAULT 0,
              create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
              update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
              PRIMARY KEY (order_id),
              KEY test_index_1 (tenant_id, user_id, status, create_time),
              KEY test_index_2 (worker_id, status)
            );
CREATE TABLE t_order_snapshot(
              snapshot_id BIGINT NOT NULL,
              tenant_id BIGINT NOT NULL DEFAULT 0,
              order_id BIGINT NOT NULL,
              order_no VARCHAR(32),
              snapshot_data TEXT,
              create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
              PRIMARY KEY (snapshot_id),
              KEY test_index_3 (order_id)
            );
CREATE TABLE IF NOT EXISTS t_order_log (
 log_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32),
 from_status VARCHAR(20), to_status VARCHAR(20), operator_id BIGINT, remark VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(log_id), KEY test_index_4(tenant_id,order_no)
);
CREATE TABLE IF NOT EXISTS t_order_refund (
 refund_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 order_no VARCHAR(32), user_id BIGINT, refund_amount DECIMAL(10,2), reason VARCHAR(500), status VARCHAR(20),
 apply_time DATETIME, audit_time DATETIME, complete_time DATETIME,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 PRIMARY KEY(refund_id), KEY test_index_5(tenant_id,status)
);
CREATE TABLE tenant_operation_guard (tenant_id BIGINT NOT NULL, operation_key VARCHAR(40) NOT NULL, PRIMARY KEY(tenant_id, operation_key));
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
