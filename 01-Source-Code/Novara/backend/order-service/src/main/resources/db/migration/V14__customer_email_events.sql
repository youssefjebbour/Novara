ALTER TABLE notifications MODIFY order_id BIGINT NULL;
ALTER TABLE notifications ADD target_path VARCHAR(255) NULL;
ALTER TABLE notifications MODIFY recipient VARCHAR(254) NOT NULL DEFAULT '';
ALTER TABLE customer_carts ADD reminder_cycle VARCHAR(36) NULL;
