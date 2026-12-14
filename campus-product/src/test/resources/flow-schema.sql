CREATE TABLE IF NOT EXISTS product_category (
    id BIGINT NOT NULL,
    tenant_id BIGINT DEFAULT 0,
    parent_id BIGINT DEFAULT 0,
    name VARCHAR(50) NOT NULL,
    sort_order INT DEFAULT 0,
    icon VARCHAR(255),
    status TINYINT DEFAULT 1,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id),
    KEY test_index_1 (parent_id)
);
CREATE TABLE IF NOT EXISTS product_spu (
    projection_version BIGINT NOT NULL DEFAULT 0,
    id BIGINT NOT NULL,
    tenant_id BIGINT DEFAULT 0,
    category_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    main_image VARCHAR(255),
    status TINYINT DEFAULT 1,
    sales_count INT DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id),
    KEY test_index_2 (category_id),
    KEY test_index_3 (name)
);
CREATE TABLE IF NOT EXISTS product_sku (
    id BIGINT NOT NULL,
    tenant_id BIGINT DEFAULT 0,
    spu_id BIGINT NOT NULL,
    name VARCHAR(100),
    price DECIMAL(10,2) NOT NULL,
    original_price DECIMAL(10,2),
    stock INT DEFAULT 9999,
    duration INT,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted TINYINT DEFAULT 0,
    PRIMARY KEY (id),
    KEY test_index_4 (spu_id)
);
CREATE TABLE IF NOT EXISTS service_reservation (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32) NOT NULL,
 sku_id BIGINT NOT NULL, unit_price DECIMAL(10,2) NOT NULL, slot_time DATETIME NOT NULL, status VARCHAR(20) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, PRIMARY KEY(id), UNIQUE KEY test_index_5(tenant_id,order_no),
 KEY test_index_6(tenant_id,sku_id,slot_time,status)
);