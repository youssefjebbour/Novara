ALTER TABLE return_applications ADD COLUMN stock_receipt_status VARCHAR(20) NOT NULL DEFAULT 'NOT_RECEIVED';
ALTER TABLE return_applications ADD COLUMN received_by BIGINT;
ALTER TABLE return_applications ADD COLUMN stock_receipt_error VARCHAR(255);
