-- OIDC state/nonce/PKCE 一次性授权请求 [TD-7.4.4]
CREATE TABLE IF NOT EXISTS iam_oidc_auth_request (
    state_hash           VARCHAR(64) PRIMARY KEY,
    organization_id      UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
    idp_id               UUID NOT NULL REFERENCES iam_org_idp(id) ON DELETE CASCADE,
    redirect_uri         TEXT NOT NULL,
    nonce                VARCHAR(128) NOT NULL,
    code_verifier_cipher TEXT NOT NULL,
    code_challenge       VARCHAR(128) NOT NULL,
    expires_at           TIMESTAMP WITH TIME ZONE NOT NULL,
    consumed_at          TIMESTAMP WITH TIME ZONE,
    created_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS ix_iam_oidc_auth_request_org
    ON iam_oidc_auth_request(organization_id, idp_id);

CREATE INDEX IF NOT EXISTS ix_iam_oidc_auth_request_expiry
    ON iam_oidc_auth_request(expires_at);