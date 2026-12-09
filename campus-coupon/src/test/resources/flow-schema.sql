CREATE TABLE IF NOT EXISTS coupon_template (
    id BIGINT NOT NULL,
    tenant_id BIGINT DEFAULT 0,
    name VARCHAR(100) NOT NULL,
    type VARCHAR(20) NOT NULL,
    use_threshold DECIMAL(10,2),
    discount_value DECIMAL(10,2) NOT NULL,
    total_stock INT NOT NULL,
    grab_type VARCHAR(20) NOT NULL,
    grab_start_time DATETIME,
    grab_end_time DATETIME,
    user_limit INT DEFAULT 1,
    valid_days INT,
    status TINYINT DEFAULT 1,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id),
    KEY test_index_1 (tenant_id, grab_type, grab_start_time)
);
CREATE TABLE IF NOT EXISTS user_coupon (
    id BIGINT NOT NULL,
    tenant_id BIGINT DEFAULT 0,
    template_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'UNUSED',
    discount_value DECIMAL(10,2) NOT NULL,
    use_threshold DECIMAL(10,2),
    expire_time DATETIME NOT NULL,
    used_order_no VARCHAR(32),
    used_time DATETIME, locked_time DATETIME,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id),
    KEY test_index_2 (user_id, status),
    KEY test_index_3 (template_id, user_id)
);
CREATE TABLE IF NOT EXISTS coupon_use_log (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, coupon_id BIGINT NOT NULL,
 template_id BIGINT, user_id BIGINT NOT NULL, order_no VARCHAR(32), action VARCHAR(20),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 PRIMARY KEY(id), KEY test_index_4(tenant_id,coupon_id,create_time)
);