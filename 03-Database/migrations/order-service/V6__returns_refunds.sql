CREATE TABLE return_applications (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_id BIGINT NOT NULL,
  customer_id BIGINT NOT NULL,
  status VARCHAR(24) NOT NULL,
  reason VARCHAR(80) NOT NULL,
  explanation VARCHAR(1000),
  decision_note VARCHAR(1000),
  refund_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
  reviewed_by BIGINT,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_return_order FOREIGN KEY(order_id) REFERENCES orders(id),
  INDEX idx_return_owner(customer_id,created_at),
  INDEX idx_return_status(status,created_at)
);
CREATE TABLE return_items (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  application_id BIGINT NOT NULL,
  order_item_id BIGINT NOT NULL,
  product_name VARCHAR(160) NOT NULL,
  sku VARCHAR(80) NOT NULL,
  quantity INT NOT NULL,
  unit_price DECIMAL(12,2) NOT NULL,
  CONSTRAINT fk_return_item_application FOREIGN KEY(application_id) REFERENCES return_applications(id),
  CONSTRAINT fk_return_order_item FOREIGN KEY(order_item_id) REFERENCES order_items(id),
  CHECK(quantity > 0)
);
CREATE TABLE refunds (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  application_id BIGINT NOT NULL UNIQUE,
  payment_id BIGINT NOT NULL,
  amount DECIMAL(12,2) NOT NULL,
  reference VARCHAR(64) NOT NULL UNIQUE,
  status VARCHAR(20) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  completed_at DATETIME(6),
  simulation VARCHAR(10) NOT NULL DEFAULT 'SUCCESS',
  CONSTRAINT fk_refund_application FOREIGN KEY(application_id) REFERENCES return_applications(id),
  CONSTRAINT fk_refund_payment FOREIGN KEY(payment_id) REFERENCES payments(id),
  CHECK(amount > 0)
);
CREATE TABLE return_history (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  application_id BIGINT NOT NULL,
  status VARCHAR(24) NOT NULL,
  actor_id BIGINT NOT NULL,
  note VARCHAR(1000),
  correlation_id VARCHAR(100),
  created_at DATETIME(6) NOT NULL,
  FOREIGN KEY(application_id) REFERENCES return_applications(id),
  INDEX idx_return_history(application_id,id)
);
