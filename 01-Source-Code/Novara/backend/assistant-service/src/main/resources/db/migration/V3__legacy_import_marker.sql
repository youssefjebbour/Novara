-- Deployment tooling records the one-time transfer from the former Order-owned chat tables.
CREATE TABLE assistant_imports (
  source VARCHAR(80) PRIMARY KEY,
  imported_at DATETIME(6) NOT NULL,
  conversations BIGINT NOT NULL,
  messages BIGINT NOT NULL
);
