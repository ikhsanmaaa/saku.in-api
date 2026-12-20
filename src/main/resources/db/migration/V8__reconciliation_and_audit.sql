CREATE TABLE reconciliation_run (
    id UUID PRIMARY KEY,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE,
    status VARCHAR(20) NOT NULL,
    checked_count INT NOT NULL DEFAULT 0,
    issue_count INT NOT NULL DEFAULT 0
);

CREATE TABLE reconciliation_issue (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES reconciliation_run(id),
    type VARCHAR(50) NOT NULL,
    reference_id UUID,
    expected NUMERIC(19, 2),
    actual NUMERIC(19, 2),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_reconciliation_issue_run ON reconciliation_issue (run_id);

CREATE TABLE audit_log (
    id UUID PRIMARY KEY,
    actor_user_id UUID,
    action VARCHAR(50) NOT NULL,
    target_type VARCHAR(50),
    target_id UUID,
    detail TEXT,
    ip_address VARCHAR(45),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_audit_actor_created ON audit_log (actor_user_id, created_at);
