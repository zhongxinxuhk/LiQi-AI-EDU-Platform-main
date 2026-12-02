package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 新登录编排：组织/身份源快照解析、协议适配器路由、账号落库。
 *
 * <p>新入口统一使用 {@code orgCode + idpId}；旧 feishu 入口只负责按 app_id 转发到同一个适配器。</p>
 */
@Service
public class OrganizationAuthService {

    private final JdbcTemplate jdbc;
    private final IdpResolver idpResolver;
    private final ExternalIdentityLoginService loginService;
    private final Map<String, IdpAuthenticator> adapters;

    public OrganizationAuthService(
            JdbcTemplate jdbc,
            IdpResolver idpResolver,
            ExternalIdentityLoginService loginService,
            List<IdpAuthenticator> authenticators
    ) {
        this.jdbc = jdbc;
        this.idpResolver = idpResolver;
        this.loginService = loginService;
        this.adapters = new LinkedHashMap<>();
        for (IdpAuthenticator authenticator : authenticators) {
            adapters.put(authenticator.type().toUpperCase(Locale.ROOT), authenticator);
        }
    }

    public List<OrganizationAuthView> listOrganizations() {
        List<Map<String, Object>> organizations = jdbc.queryForList("""
                SELECT id, code, name, short_name
                  FROM iam_organization
                 WHERE status = 'ACTIVE'
                 ORDER BY name, code
                """);
        Map<UUID, List<OrganizationAuthView.IdpOption>> idpsByOrganization = idpOptionsByOrganization();
        List<OrganizationAuthView> result = new ArrayList<>();
        for (Map<String, Object> organization : organizations) {
            UUID organizationId = (UUID) organization.get("id");
            result.add(new OrganizationAuthView(
                    organizationId,
                    String.valueOf(organization.get("code")),
                    String.valueOf(organization.get("name")),
                    organization.get("short_name") == null
                            ? null : String.valueOf(organization.get("short_name")),
                    idpsByOrganization.getOrDefault(organizationId, List.of())
            ));
        }
        return result;
    }

    public Optional<OrganizationAuthView> resolveByEmail(String email) {
        String domain = emailDomain(email);
        if (domain == null) {
            return Optional.empty();
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT o.id, o.code, o.name, o.short_name
                  FROM iam_organization o
                  JOIN iam_organization_domain d ON d.organization_id = o.id
                 WHERE o.status = 'ACTIVE'
                   AND d.domain = ?
                 LIMIT 1
                """, domain);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(view(rows.get(0)));
    }

    public IdpAuthorizationResponse authorize(IdpAuthorizeRequest request) {
        IdpContext idp = idpResolver.requireActive(request.orgCode(), request.idpId());
        IdpAuthenticator authenticator = authenticator(idp.type());
        String url = authenticator.authorizationUrl(idp, request.redirectUri(), request.state());
        return new IdpAuthorizationResponse(url, idp.mode());
    }

    public IdentityResponse callback(IdpCallbackRequest request) {
        IdpContext idp = idpResolver.requireActive(request.orgCode(), request.idpId());
        IdpAuthenticator authenticator = authenticator(idp.type());
        AuthenticatedIdentity identity = authenticator.authenticate(
                idp, request.code(), request.redirectUri(), request.state());
        return loginService.login(idp, identity);
    }

    private OrganizationAuthView view(Map<String, Object> row) {
        UUID organizationId = (UUID) row.get("id");
        return new OrganizationAuthView(
                organizationId,
                String.valueOf(row.get("code")),
                String.valueOf(row.get("name")),
                row.get("short_name") == null ? null : String.valueOf(row.get("short_name")),
                idpOptionsByOrganization().getOrDefault(organizationId, List.of())
        );
    }

    private Map<UUID, List<OrganizationAuthView.IdpOption>> idpOptionsByOrganization() {
        Map<UUID, List<OrganizationAuthView.IdpOption>> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT i.id, i.channel_id, i.organization_id, i.name, i.type, i.mode,
                       i.priority, i.is_default
                  FROM iam_org_idp i
                  JOIN iam_organization o ON o.id = i.organization_id
                 WHERE o.status = 'ACTIVE'
                   AND i.enabled = TRUE
                 ORDER BY i.is_default DESC, i.priority, i.id
                """, rs -> {
            UUID organizationId = rs.getObject("organization_id", UUID.class);
            result.computeIfAbsent(organizationId, ignored -> new ArrayList<>()).add(
                    new OrganizationAuthView.IdpOption(
                            rs.getObject("id", UUID.class),
                            rs.getString("channel_id"),
                            rs.getString("name"),
                            rs.getString("type"),
                            rs.getString("mode"),
                            rs.getInt("priority"),
                            rs.getBoolean("is_default")
                    ));
        });
        return result;
    }

    private IdpAuthenticator authenticator(String type) {
        IdpAuthenticator authenticator = type == null ? null : adapters.get(type.toUpperCase(Locale.ROOT));
        if (authenticator == null) {
            throw new ApiException(HttpStatus.NOT_IMPLEMENTED, "该身份源类型尚未接入登录适配器。");
        }
        return authenticator;
    }

    private String emailDomain(String email) {
        if (email == null) {
            return null;
        }
        String clean = email.strip().toLowerCase(Locale.ROOT);
        int at = clean.lastIndexOf('@');
        if (at < 1 || at == clean.length() - 1) {
            return null;
        }
        return clean.substring(at + 1);
    }
}