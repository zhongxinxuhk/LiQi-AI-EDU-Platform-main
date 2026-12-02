package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * OIDC state/nonce/PKCE 的一次性存储。
 *
 * <p>回调只能消费未过期且未消费的记录；state 明文不落库，仅保存 SHA-256 哈希。</p>
 */
@Component
public class OidcAuthRequestStore {

    private final JdbcTemplate jdbc;
    private final IamSecretCodec secrets;

    public OidcAuthRequestStore(JdbcTemplate jdbc, IamSecretCodec secrets) {
        this.jdbc = jdbc;
        this.secrets = secrets;
    }

    public void save(OidcAuthRequest request) {
        jdbc.update("""
                DELETE FROM iam_oidc_auth_request
                 WHERE state_hash = ?
                   AND expires_at <= NOW()
                """, request.stateHash());
        try {
            jdbc.update("""
                    INSERT INTO iam_oidc_auth_request(
                        state_hash, organization_id, idp_id, redirect_uri, nonce,
                        code_verifier_cipher, code_challenge, expires_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    request.stateHash(),
                    request.organizationId(),
                    request.idpId(),
                    request.redirectUri(),
                    request.nonce(),
                    secrets.encrypt(request.codeVerifier()),
                    request.codeChallenge(),
                    request.expiresAt());
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "OIDC 登录请求重复，请重新发起。");
        }
    }

    @Transactional
    public Optional<OidcAuthRequest> consume(String stateHash, UUID organizationId, UUID idpId) {
        int consumed = jdbc.update("""
                UPDATE iam_oidc_auth_request
                   SET consumed_at = NOW()
                 WHERE state_hash = ?
                   AND organization_id = ?
                   AND idp_id = ?
                   AND consumed_at IS NULL
                   AND expires_at > NOW()
                """, stateHash, organizationId, idpId);
        if (consumed == 0) {
            return Optional.empty();
        }

        List<OidcAuthRequest> rows = jdbc.query("""
                SELECT state_hash, organization_id, idp_id, redirect_uri, nonce,
                       code_verifier_cipher, code_challenge, expires_at
                  FROM iam_oidc_auth_request
                 WHERE state_hash = ?
                """, (rs, rowNum) -> new OidcAuthRequest(
                rs.getString("state_hash"),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("idp_id", UUID.class),
                rs.getString("redirect_uri"),
                rs.getString("nonce"),
                decrypt(rs.getString("code_verifier_cipher")),
                rs.getString("code_challenge"),
                rs.getObject("expires_at", OffsetDateTime.class)
        ), stateHash);
        return rows.stream().findFirst();
    }

    private String decrypt(String cipher) {
        try {
            return secrets.decrypt(cipher);
        } catch (RuntimeException exception) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "OIDC 登录请求校验器损坏。");
        }
    }
}