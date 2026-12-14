CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE CHECK (email = lower(email)),
    password_hash VARCHAR(100),
    role VARCHAR(20) NOT NULL CHECK (role IN ('CONTADOR', 'CLIENTE')),
    active BOOLEAN NOT NULL DEFAULT false,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE company (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    rtn VARCHAR(14) NOT NULL UNIQUE CHECK (rtn ~ '^[0-9]{14}$'),
    currency CHAR(3) NOT NULL DEFAULT 'HNL' CHECK (currency = 'HNL'),
    created_by UUID NOT NULL REFERENCES app_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE company_client (
    company_id UUID NOT NULL REFERENCES company(id),
    client_id UUID NOT NULL REFERENCES app_user(id),
    PRIMARY KEY (company_id, client_id)
);
CREATE TABLE auth_session (
    token_hash CHAR(64) PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX auth_session_user_idx ON auth_session(user_id);
CREATE TABLE invitation (
    token_hash CHAR(64) PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id),
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE audit_event (
    id UUID PRIMARY KEY,
    actor_id UUID REFERENCES app_user(id),
    action VARCHAR(80) NOT NULL,
    entity_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
