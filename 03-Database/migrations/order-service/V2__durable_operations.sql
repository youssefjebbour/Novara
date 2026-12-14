CREATE TABLE checkout_operations (
 id VARCHAR(80) PRIMARY KEY, customer_id BIGINT NOT NULL, idempotency_key VARCHAR(80) NOT NULL, request_hash VARCHAR(64) NOT NULL, request_json JSON NOT NULL,
 state VARCHAR(30) NOT NULL, order_id BIGINT, error_status INT, error_message VARCHAR(255), lease_owner VARCHAR(80), lease_until DATETIME(6),
 created_at DATETIME(6) NOT NULL, updated_at DATETIME(6) NOT NULL, UNIQUE KEY uq_operation(customer_id,idempotency_key), INDEX idx_recovery(state,lease_until));
CREATE TABLE order_mutations (id VARCHAR(80) PRIMARY KEY, order_id BIGINT NOT NULL, actor_id BIGINT NOT NULL, kind VARCHAR(20) NOT NULL, reason VARCHAR(255), simulation VARCHAR(20), reservation_id VARCHAR(80), state VARCHAR(30) NOT NULL, error_status INT, lease_owner VARCHAR(80), lease_until DATETIME(6), created_at DATETIME(6) NOT NULL, INDEX idx_mutation_recovery(state,lease_until), FOREIGN KEY(order_id) REFERENCES orders(id));
