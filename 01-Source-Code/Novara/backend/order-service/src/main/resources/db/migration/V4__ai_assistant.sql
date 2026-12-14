CREATE TABLE assistant_conversations (
  id CHAR(36) PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  title VARCHAR(120) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  INDEX idx_assistant_owner (owner_id, updated_at)
);
CREATE TABLE assistant_messages (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  conversation_id CHAR(36) NOT NULL,
  request_id CHAR(36) NOT NULL,
  role VARCHAR(10) NOT NULL,
  content TEXT NOT NULL,
  status VARCHAR(12) NOT NULL,
  error_message VARCHAR(255),
  days INT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  FOREIGN KEY (conversation_id) REFERENCES assistant_conversations(id) ON DELETE CASCADE,
  UNIQUE KEY uq_assistant_request (conversation_id, request_id, role),
  INDEX idx_assistant_history (conversation_id, id),
  CHECK (role IN ('user','assistant')),
  CHECK (status IN ('pending','completed','failed'))
);
-- Serializes request admission per administrator across service replicas.
CREATE TABLE assistant_limits (
  owner_id BIGINT PRIMARY KEY,
  window_start DATETIME(6) NOT NULL,
  requests INT NOT NULL DEFAULT 0,
  active_until DATETIME(6)
);
