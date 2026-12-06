CREATE TABLE idempotency_key (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    key VARCHAR(64) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,   -- SHA-256 body
    status VARCHAR(20) NOT NULL,         -- IN_PROGRESS | COMPLETED
    transaction_id UUID,
    response_code INT,
    response_body TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_idempotency_user_key UNIQUE (user_id, key)
);