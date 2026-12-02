package cn.sec.hn.lqedu.iam;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * OIDC state 一次性与 code_verifier 加密落库。
 */
class OidcAuthRequestStoreTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID idpId = UUID.randomUUID();

    private JdbcTemplate jdbc;
    private OidcAuthRequestStore store;

    @BeforeEach
    void setUp() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:oidc-" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
        jdbc = new JdbcTemplate(dataSource);

        jdbc.execute("""
                CREATE TABLE iam_setting (
                    setting_key VARCHAR(120) PRIMARY KEY,
                    setting_value TEXT NOT NULL,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_organization (
                    id UUID PRIMARY KEY
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_org_idp (
                    id UUID PRIMARY KEY
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_oidc_auth_request (
                    state_hash VARCHAR(64) PRIMARY KEY,
                    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
                    idp_id UUID NOT NULL REFERENCES iam_org_idp(id) ON DELETE CASCADE,
                    redirect_uri TEXT NOT NULL,
                    nonce VARCHAR(128) NOT NULL,
                    code_verifier_cipher TEXT NOT NULL,
                    code_challenge VARCHAR(128) NOT NULL,
                    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    consumed_at TIMESTAMP WITH TIME ZONE,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
        jdbc.update("INSERT INTO iam_organization(id) VALUES (?)", organizationId);
        jdbc.update("INSERT INTO iam_org_idp(id) VALUES (?)", idpId);

        store = new OidcAuthRequestStore(jdbc, new IamSecretCodec(jdbc));
    }

    @Test
    void consumeIsOneTimeAndDecryptsPkceVerifier() {
        OidcAuthRequest request = request("state-hash-1", "verifier-123",
                OffsetDateTime.now().plusMinutes(10));
        store.save(request);

        Optional<OidcAuthRequest> first = store.consume(request.stateHash(), organizationId, idpId);
        assertThat(first).isPresent();
        assertThat(first.get().codeVerifier()).isEqualTo("verifier-123");
        assertThat(first.get().nonce()).isEqualTo("nonce-1");

        assertThat(store.consume(request.stateHash(), organizationId, idpId)).isEmpty();
        assertThat(jdbc.queryForObject(
                "SELECT code_verifier_cipher FROM iam_oidc_auth_request WHERE state_hash = ?",
                String.class, request.stateHash())).isNotEqualTo("verifier-123");
    }

    @Test
    void expiredRequestCannotBeConsumed() {
        OidcAuthRequest request = request("state-hash-2", "verifier-456",
                OffsetDateTime.now().minusSeconds(1));
        store.save(request);

        assertThat(store.consume(request.stateHash(), organizationId, idpId)).isEmpty();
    }

    @Test
    void requestIsBoundToOrganizationAndIdp() {
        OidcAuthRequest request = request("state-hash-3", "verifier-789",
                OffsetDateTime.now().plusMinutes(10));
        store.save(request);

        assertThat(store.consume(request.stateHash(), UUID.randomUUID(), idpId)).isEmpty();
        assertThat(store.consume(request.stateHash(), organizationId, UUID.randomUUID())).isEmpty();
        assertThat(store.consume(request.stateHash(), organizationId, idpId)).isPresent();
    }

    private OidcAuthRequest request(String stateHash, String verifier, OffsetDateTime expiresAt) {
        return new OidcAuthRequest(
                stateHash,
                organizationId,
                idpId,
                "https://edu.example/oidc/callback",
                "nonce-1",
                verifier,
                "challenge-1",
                expiresAt
        );
    }
}