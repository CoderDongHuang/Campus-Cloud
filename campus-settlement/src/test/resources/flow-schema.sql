CREATE TABLE IF NOT EXISTS settlement_order (
    id BIGINT NOT NULL, tenant_id BIGINT DEFAULT 0,
    order_id BIGINT NOT NULL, order_no VARCHAR(32) NOT NULL,
    user_id BIGINT NOT NULL,
    total_amount DECIMAL(10,2) NOT NULL,
    platform_commission DECIMAL(10,2) NOT NULL,
    worker_amount DECIMAL(10,2) NOT NULL,
    commission_rate DECIMAL(5,4),
    status VARCHAR(20) NOT NULL DEFAULT 'WAIT_SETTLE',
    settled_time DATETIME,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id), UNIQUE KEY test_index_1 (order_id)
);
CREATE TABLE IF NOT EXISTS worker_wallet (
    tenant_id BIGINT DEFAULT 0,
    user_id BIGINT NOT NULL,
    pending_amount DECIMAL(12,2) DEFAULT 0,
    available_amount DECIMAL(12,2) DEFAULT 0,
    frozen_amount DECIMAL(12,2) DEFAULT 0,
    withdrawn_amount DECIMAL(12,2) DEFAULT 0,
    total_earned DECIMAL(12,2) DEFAULT 0,
    version INT DEFAULT 0,
    PRIMARY KEY (user_id)
);
CREATE TABLE IF NOT EXISTS withdraw_apply (
    id BIGINT NOT NULL, tenant_id BIGINT DEFAULT 0,
    withdraw_no VARCHAR(32) NOT NULL,
    user_id BIGINT NOT NULL,
    amount DECIMAL(10,2) NOT NULL,
    channel VARCHAR(20),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    audit_time DATETIME, audit_remark VARCHAR(500), channel_trade_no VARCHAR(100),
    apply_time DATETIME,
    complete_time DATETIME,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id), UNIQUE KEY test_index_2 (withdraw_no)
);
CREATE TABLE IF NOT EXISTS settlement_config (
    id BIGINT NOT NULL, tenant_id BIGINT DEFAULT 0,
    category_id BIGINT,
    platform_rate DECIMAL(5,4) NOT NULL DEFAULT 0.1500,
    worker_rate DECIMAL(5,4) NOT NULL DEFAULT 0.8500,
    status TINYINT DEFAULT 1,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id)
);
CREATE TABLE IF NOT EXISTS wallet_ledger (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, user_id BIGINT NOT NULL,
 event_key VARCHAR(100) NOT NULL, type VARCHAR(30) NOT NULL, amount DECIMAL(12,2) NOT NULL,
 available_after DECIMAL(12,2) NOT NULL, frozen_after DECIMAL(12,2) NOT NULL, pending_after DECIMAL(12,2) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, PRIMARY KEY(id), UNIQUE KEY test_index_3(tenant_id,event_key), KEY test_index_4(tenant_id,user_id,create_time)
);
CREATE TABLE reconciliation_issue (tenant_id BIGINT, order_no VARCHAR(32), status VARCHAR(20), detail VARCHAR(500), checked_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(tenant_id,order_no));
