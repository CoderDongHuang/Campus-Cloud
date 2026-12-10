CREATE TABLE IF NOT EXISTS message_record (
    id BIGINT NOT NULL, tenant_id BIGINT DEFAULT 0,
    event_key VARCHAR(100),
    user_id BIGINT NOT NULL,
    type VARCHAR(20),
    title VARCHAR(200),
    content TEXT,
    template_code VARCHAR(50),
    status TINYINT DEFAULT 0,
    attempts INT NOT NULL DEFAULT 0, provider_receipt VARCHAR(200), last_error VARCHAR(200),
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id), UNIQUE KEY test_index_1(tenant_id,event_key), KEY test_index_2 (user_id, create_time)
);
CREATE TABLE IF NOT EXISTS user_message (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, user_id BIGINT NOT NULL,
 title VARCHAR(200), content TEXT, msg_type VARCHAR(20), is_read TINYINT DEFAULT 0, read_time DATETIME,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 PRIMARY KEY(id), KEY test_index_3(tenant_id,user_id,is_read,create_time)
);