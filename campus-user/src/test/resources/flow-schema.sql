CREATE TABLE IF NOT EXISTS sys_user (
    id BIGINT NOT NULL,
    tenant_id BIGINT DEFAULT 0,
    phone VARCHAR(20) NOT NULL,
    password VARCHAR(255),
    nickname VARCHAR(50),
    avatar VARCHAR(255),
    user_type VARCHAR(20) NOT NULL DEFAULT 'STUDENT',
    status TINYINT DEFAULT 1,
    last_login_time DATETIME,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY test_index_1 (phone),
    KEY test_index_2 (tenant_id, user_type)
);
CREATE TABLE IF NOT EXISTS user_address (
    id BIGINT NOT NULL,
    tenant_id BIGINT DEFAULT 0,
    user_id BIGINT NOT NULL,
    contact_name VARCHAR(50),
    contact_phone VARCHAR(20),
    campus_name VARCHAR(100),
    building_name VARCHAR(100),
    room_number VARCHAR(50),
    is_default TINYINT DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id),
    KEY test_index_3 (user_id)
);
CREATE TABLE IF NOT EXISTS worker_certification (
    id BIGINT NOT NULL,
    tenant_id BIGINT DEFAULT 0,
    user_id BIGINT NOT NULL,
    real_name VARCHAR(50),
    id_card VARCHAR(18),
    id_card_front VARCHAR(255),
    id_card_back VARCHAR(255),
    skill_certificate VARCHAR(255),
    skills VARCHAR(500),
    status TINYINT DEFAULT 0,
    audit_remark VARCHAR(500),
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id),
    KEY test_index_4 (user_id)
);
CREATE TABLE tenant_operation_guard (tenant_id BIGINT NOT NULL, operation_key VARCHAR(40) NOT NULL, PRIMARY KEY(tenant_id, operation_key));
