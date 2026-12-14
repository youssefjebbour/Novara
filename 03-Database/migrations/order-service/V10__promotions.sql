CREATE TABLE promotions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 code VARCHAR(40) NOT NULL UNIQUE,
 name VARCHAR(120) NOT NULL,
 kind VARCHAR(12) NOT NULL,
 value DECIMAL(12,2) NOT NULL,
 minimum_cart DECIMAL(12,2) NOT NULL DEFAULT 0,
 maximum_discount DECIMAL(12,2),
 starts_at DATETIME(6) NOT NULL,
 expires_at DATETIME(6) NOT NULL,
 global_limit INT NOT NULL,
 customer_limit INT NOT NULL,
 product_id BIGINT,
 category_id BIGINT,
 customer_id BIGINT,
 first_order_only BOOLEAN NOT NULL,
 active BOOLEAN NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 CHECK(value>0),CHECK(global_limit>0),CHECK(customer_limit>0)
);
CREATE TABLE promotion_redemptions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 promotion_id BIGINT NOT NULL,
 order_id BIGINT NOT NULL UNIQUE,
 customer_id BIGINT NOT NULL,
 discount DECIMAL(12,2) NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(promotion_id) REFERENCES promotions(id),
 FOREIGN KEY(order_id) REFERENCES orders(id),
 INDEX idx_promotion_customer(promotion_id,customer_id)
);
ALTER TABLE orders ADD COLUMN discount DECIMAL(12,2) NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN coupon_code VARCHAR(40);
ALTER TABLE order_items ADD COLUMN discount DECIMAL(12,2) NOT NULL DEFAULT 0;
ALTER TABLE return_items ADD COLUMN line_amount DECIMAL(12,2) NOT NULL DEFAULT 0;
UPDATE return_items SET line_amount=quantity*unit_price;
