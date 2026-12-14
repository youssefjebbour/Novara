CREATE TABLE ai_features (
 conversation_id CHAR(36) PRIMARY KEY,
 owner_id BIGINT NOT NULL,
 feature VARCHAR(30) NOT NULL,
 FOREIGN KEY(conversation_id) REFERENCES assistant_conversations(id) ON DELETE CASCADE,
 INDEX idx_ai_feature_owner(owner_id,feature)
);
CREATE TABLE ai_drafts (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 owner_id BIGINT NOT NULL,
 product_id BIGINT NOT NULL,
 title VARCHAR(150) NOT NULL,
 content TEXT NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 INDEX idx_ai_drafts_owner(owner_id,created_at)
);
