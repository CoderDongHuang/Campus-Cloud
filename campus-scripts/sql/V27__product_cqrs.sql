USE campus_product;
CREATE TABLE IF NOT EXISTS event_outbox (
 message_id VARCHAR(64) NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 exchange_name VARCHAR(100) NOT NULL, routing_key VARCHAR(100) NOT NULL,
 payload LONGTEXT NOT NULL, delay_ms INT NOT NULL DEFAULT 0,
 delivered TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(message_id), KEY idx_pending(delivered, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
DROP PROCEDURE IF EXISTS ensure_projection_version;
DELIMITER $$
CREATE PROCEDURE ensure_projection_version()
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='campus_product'
                AND table_name='product_spu' AND column_name='projection_version') THEN
  ALTER TABLE product_spu ADD COLUMN projection_version BIGINT NOT NULL DEFAULT 0;
 END IF;
END$$
DELIMITER ;
CALL ensure_projection_version();
DROP PROCEDURE ensure_projection_version;
DROP TRIGGER IF EXISTS product_projection_version;
CREATE TRIGGER product_projection_version BEFORE UPDATE ON product_spu
FOR EACH ROW SET NEW.projection_version = OLD.projection_version + 1;
