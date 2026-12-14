CREATE TABLE receipt_archives (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 receipt_key VARCHAR(80) NOT NULL UNIQUE,
 customer_id BIGINT NOT NULL,
 order_id BIGINT NOT NULL,
 number VARCHAR(80) NOT NULL UNIQUE,
 kind VARCHAR(20) NOT NULL,
 pdf MEDIUMBLOB NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(order_id) REFERENCES orders(id),
 INDEX idx_receipts_owner(customer_id,created_at)
);
