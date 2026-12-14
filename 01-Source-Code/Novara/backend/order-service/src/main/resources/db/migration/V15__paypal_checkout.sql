-- Keep CARD/COD for historical records only. New checkout accepts PAYPAL only.
ALTER TABLE payments MODIFY method ENUM('CARD','COD','PAYPAL') NOT NULL;
ALTER TABLE payments ADD currency CHAR(3) NOT NULL DEFAULT 'USD';
CREATE TABLE paypal_checkouts (
 order_id BIGINT PRIMARY KEY,
 provider_order_id VARCHAR(64) UNIQUE,
 capture_id VARCHAR(64) UNIQUE,
 create_key CHAR(36) NOT NULL UNIQUE,
 capture_key CHAR(36) NOT NULL UNIQUE,
 state VARCHAR(24) NOT NULL,
 approval_url VARCHAR(1000),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 capture_started_at DATETIME(6),
 next_sync_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(order_id) REFERENCES orders(id),
 INDEX idx_paypal_sync(state,next_sync_at)
);
CREATE TABLE paypal_refunds (
 operation_key VARCHAR(80) PRIMARY KEY,
 order_id BIGINT NOT NULL,
 request_key CHAR(36) NOT NULL UNIQUE,
 provider_refund_id VARCHAR(64) UNIQUE,
 amount DECIMAL(12,2) NOT NULL,
 state VARCHAR(24) NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(order_id) REFERENCES orders(id)
);
-- Historical simulation columns are retained to preserve existing audit data.
