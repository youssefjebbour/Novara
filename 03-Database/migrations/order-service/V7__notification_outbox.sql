CREATE TABLE IF NOT EXISTS notifications (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 event_key VARCHAR(160) NOT NULL UNIQUE,
 order_id BIGINT NOT NULL,
 customer_id BIGINT NOT NULL,
 recipient VARCHAR(254) NOT NULL,
 type VARCHAR(60) NOT NULL,
 note VARCHAR(1000),
 status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
 attempts INT NOT NULL DEFAULT 0,
 next_attempt_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 sent_at DATETIME(6),
 error VARCHAR(255),
 delivered_to VARCHAR(254),
 FOREIGN KEY(order_id) REFERENCES orders(id),
 INDEX idx_notifications_work(status,next_attempt_at),
 INDEX idx_notifications_owner(customer_id,created_at)
);
CREATE TABLE IF NOT EXISTS notification_preferences (
 customer_id BIGINT PRIMARY KEY,
 email_enabled BOOLEAN NOT NULL DEFAULT TRUE
);
