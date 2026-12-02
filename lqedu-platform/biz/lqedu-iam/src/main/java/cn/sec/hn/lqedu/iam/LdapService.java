package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * LDAP 登录适配器（FORM 模式）。
 *
 * <p>授权阶段不跳转，只校验配置并返回空地址；登录页收集用户名/口令后调用
 * 回调接口。支持两种目录结构：</p>
 *
 * <ul>
 *   <li>直接绑定：配置 {@code userDnPattern}（如 {@code uid={username},ou=people,dc=example,dc=com}）；</li>
 *   <li>检索后绑定：配置 Bind DN（{@code clientId} 或 {@code config.bindDn}）、Bind 口令
 *       （{@code secret}）、{@code userBaseDn} 和 {@code userFilter}。</li>
 * </ul>
 *
 * <p>用户名在拼接 DN/过滤器前分别按 RFC 4514 / RFC 4515 转义；空口令直接拒绝，
 * 避免 LDAP 把 simple bind 当作匿名绑定。认证错误统一返回同一文案，不暴露账号是否存在。</p>
 */
@Service
public class LdapService implements IdpAuthenticator {

    private static final String PROVIDER = "ldap";
    private static final String DEFAULT_TEACHER_ROLES = "teacher,staff,faculty,instructor";
    private static final String DEFAULT_SUBJECT_ATTRIBUTES =
            "entryUUID,objectGUID,uid,sAMAccountName,employeeNumber";
    private static final String DEFAULT_USERNAME_ATTRIBUTES = "uid,sAMAccountName";
    private static final String DEFAULT_EMPLOYEE_ATTRIBUTES = "employeeNumber,employeeID";
    private static final String DEFAULT_DISPLAY_ATTRIBUTES = "displayName,cn";
    private static final String DEFAULT_EMAIL_ATTRIBUTES = "mail";
    private static final String DEFAULT_MOBILE_ATTRIBUTES = "mobile,telephoneNumber";
    private static final String DEFAULT_DEPARTMENT_ATTRIBUTES =
            "department,departmentNumber,ou";
    private static final String DEFAULT_ROLE_ATTRIBUTES =
            "memberOf,eduPersonAffiliation,title";
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 5000;
    private static final int DEFAULT_READ_TIMEOUT_MS = 10000;
    private static final int MAX_USERNAME_LENGTH = 256;
    private static final int MAX_PASSWORD_LENGTH = 4096;
    private static final Set<String> SENSITIVE_ATTRIBUTES = Set.of(
            "userpassword", "unicodepwd", "userpkcs12", "userparameters");

    private final LdapClient client;

    public LdapService(LdapClient client) {
        this.client = client;
    }

    @Override
    public String type() {
        return "LDAP";
    }

    @Override
    public String authorizationUrl(IdpContext idp, String redirectUri, String state) {
        requireForm(idp);
        settings(idp);
        return null;
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "LDAP 登录需要提交用户名和密码。");
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, IdpCallbackRequest request) {
        requireForm(idp);
        String username = request.username() == null ? null : request.username().strip();
        String password = request.password();
        if (username == null || username.isEmpty()
                || password == null || password.isEmpty()
                || username.length() > MAX_USERNAME_LENGTH
                || password.length() > MAX_PASSWORD_LENGTH) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误。");
        }

        LdapClient.LdapSettings settings = settings(idp);
        LdapClient.LdapUser user;
        try {
            user = client.authenticate(settings, username, password.toCharArray());
        } catch (LdapClient.LdapAuthenticationException exception) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误。");
        } catch (LdapClient.LdapConfigurationException exception) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "LDAP 身份源配置不完整。");
        } catch (LdapClient.LdapUnavailableException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "LDAP 服务暂时不可用，请稍后重试。");
        } catch (RuntimeException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "LDAP 服务暂时不可用，请稍后重试。");
        }

        return identity(idp, user, username);
    }

    private AuthenticatedIdentity identity(
            IdpContext idp, LdapClient.LdapUser user, String loginName) {
        Map<String, List<String>> attributes = user.attributes();
        String subject = firstAttribute(attributes,
                names(idp, "subjectAttribute", DEFAULT_SUBJECT_ATTRIBUTES), loginName);
        String usernameSeed = firstAttribute(attributes,
                names(idp, "usernameAttribute", DEFAULT_USERNAME_ATTRIBUTES), loginName);
        String employeeNo = firstAttribute(attributes,
                names(idp, "employeeNoAttribute", DEFAULT_EMPLOYEE_ATTRIBUTES), null);
        String displayName = firstAttribute(attributes,
                names(idp, "displayNameAttribute", DEFAULT_DISPLAY_ATTRIBUTES), loginName);
        String displayNameEn = firstAttribute(attributes,
                names(idp, "displayNameEnAttribute", null), null);
        String mobile = firstAttribute(attributes,
                names(idp, "mobileAttribute", DEFAULT_MOBILE_ATTRIBUTES), null);
        String email = firstAttribute(attributes,
                names(idp, "emailAttribute", DEFAULT_EMAIL_ATTRIBUTES), null);
        String department = firstAttribute(attributes,
                names(idp, "departmentAttribute", DEFAULT_DEPARTMENT_ATTRIBUTES), null);
        String identityNumber = firstAttribute(attributes,
                names(idp, "identityNumberAttribute", null), null);
        String schoolName = firstAttribute(attributes,
                names(idp, "schoolNameAttribute", null), null);
        String collegeName = firstAttribute(attributes,
                names(idp, "collegeNameAttribute", null), null);
        String majorName = firstAttribute(attributes,
                names(idp, "majorNameAttribute", null), null);
        String displayLabel = firstText(idp.configText("displayLabel"), "LDAP");

        Map<String, Object> rawProfile = new LinkedHashMap<>();
        rawProfile.put("dn", user.dn());
        attributes.forEach((key, values) -> rawProfile.put(
                key, values.size() == 1 ? values.get(0) : List.copyOf(values)));

        return new AuthenticatedIdentity(
                PROVIDER,
                firstText(subject, loginName),
                firstText(subject, loginName),
                null,
                null,
                idp.organizationCode(),
                employeeNo,
                firstText(usernameSeed, employeeNo, loginName),
                firstText(displayName, loginName),
                displayNameEn,
                null,
                mobile,
                email,
                department,
                identityNumber,
                schoolName,
                collegeName,
                majorName,
                role(idp, attributes),
                displayLabel,
                rawProfile
        );
    }

    private AuthRole role(IdpContext idp, Map<String, List<String>> attributes) {
        List<String> values = mappedValues(attributes,
                names(idp, "roleAttribute", DEFAULT_ROLE_ATTRIBUTES));
        if (values.stream().anyMatch(value ->
                matches(value, idp.configText("adminRoleValues")))) {
            return AuthRole.admin;
        }
        if (values.stream().anyMatch(value -> matches(value,
                firstText(idp.configText("teacherRoleValues"), DEFAULT_TEACHER_ROLES)))) {
            return AuthRole.teacher;
        }
        return AuthRole.student;
    }

    private List<String> mappedValues(
            Map<String, List<String>> attributes, List<String> names) {
        List<String> values = new ArrayList<>();
        for (String name : names) {
            values.addAll(attributeValues(attributes, name));
        }
        return values;
    }

    private String firstAttribute(
            Map<String, List<String>> attributes, List<String> names, String fallback) {
        for (String name : names) {
            for (String value : attributeValues(attributes, name)) {
                String clean = clean(value);
                if (clean != null) {
                    return clean;
                }
            }
        }
        return fallback;
    }

    private List<String> attributeValues(
            Map<String, List<String>> attributes, String name) {
        List<String> exact = attributes.get(name);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, List<String>> entry : attributes.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return List.of();
    }

    private boolean matches(String value, String configured) {
        if (value == null || configured == null) {
            return false;
        }
        String normalized = value.toLowerCase(Locale.ROOT);
        for (String candidate : configured.split(",")) {
            String token = candidate.strip().toLowerCase(Locale.ROOT);
            if (!token.isEmpty() && normalized.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private LdapClient.LdapSettings settings(IdpContext idp) {
        URI endpoint = endpoint(idp.endpoint());
        boolean ldaps = "ldaps".equalsIgnoreCase(endpoint.getScheme());
        boolean startTls = booleanConfig(idp, "startTls");
        if (ldaps && startTls) {
            throw configuration("LDAP 使用 ldaps:// 时不能再启用 StartTLS。");
        }

        String bindDn = firstText(idp.configText("bindDn"), idp.clientId());
        String bindPassword = idp.secret();
        String userDnPattern = idp.configText("userDnPattern");
        String userBaseDn = firstText(
                idp.configText("userBaseDn"), idp.configText("baseDn"));
        String userFilter = firstText(
                idp.configText("userFilter"), "(uid={username})");

        if (userDnPattern == null) {
            if (bindDn == null) {
                throw configuration("LDAP 未配置 Bind DN 或 userDnPattern。");
            }
            if (bindPassword == null || bindPassword.isBlank()) {
                throw configuration("LDAP 未配置 Bind DN 口令。");
            }
            if (userBaseDn == null) {
                throw configuration("LDAP 未配置 userBaseDn。");
            }
            if (!userFilter.contains("{username}")) {
                throw configuration("LDAP userFilter 必须包含 {username} 占位符。");
            }
        } else if (!userDnPattern.contains("{username}")) {
            throw configuration("LDAP userDnPattern 必须包含 {username} 占位符。");
        }

        if (userFilter.length() > 2000 || userDnPattern != null && userDnPattern.length() > 2000) {
            throw configuration("LDAP 用户检索配置过长。");
        }

        List<String> returningAttributes = returningAttributes(idp);
        return new LdapClient.LdapSettings(
                endpoint,
                startTls,
                timeout(idp, "connectTimeoutMs", DEFAULT_CONNECT_TIMEOUT_MS),
                timeout(idp, "readTimeoutMs", DEFAULT_READ_TIMEOUT_MS),
                bindDn,
                bindPassword,
                userBaseDn,
                userFilter,
                userDnPattern,
                returningAttributes
        );
    }

    private URI endpoint(String value) {
        if (value == null || value.isBlank()) {
            throw configuration("LDAP 身份源未配置服务地址。");
        }
        try {
            URI uri = new URI(value.strip());
            String scheme = uri.getScheme() == null
                    ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!"ldap".equals(scheme) && !"ldaps".equals(scheme)) {
                throw configuration("LDAP 服务地址必须使用 ldap:// 或 ldaps://。");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw configuration("LDAP 服务地址缺少主机名。");
            }
            if (uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                    || uri.getPath() != null && !uri.getPath().isEmpty()
                    && !"/".equals(uri.getPath())) {
                throw configuration("LDAP 服务地址不能包含用户信息、路径或查询参数。");
            }
            return uri;
        } catch (URISyntaxException exception) {
            throw configuration("LDAP 服务地址格式不正确。");
        }
    }

    private int timeout(IdpContext idp, String key, int fallback) {
        String configured = idp.configText(key);
        if (configured == null) {
            return fallback;
        }
        try {
            int value = Integer.parseInt(configured);
            if (value < 500 || value > 60000) {
                throw configuration("LDAP " + key + " 必须在 500-60000 毫秒之间。");
            }
            return value;
        } catch (NumberFormatException exception) {
            throw configuration("LDAP " + key + " 必须是整数。");
        }
    }

    private boolean booleanConfig(IdpContext idp, String key) {
        String value = idp.configText(key);
        if (value == null) {
            return false;
        }
        if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
            throw configuration("LDAP " + key + " 必须是 true 或 false。");
        }
        return Boolean.parseBoolean(value);
    }

    private List<String> returningAttributes(IdpContext idp) {
        Set<String> attributes = new LinkedHashSet<>();
        addAttributes(attributes, idp.configText("subjectAttribute"),
                DEFAULT_SUBJECT_ATTRIBUTES);
        addAttributes(attributes, idp.configText("usernameAttribute"),
                DEFAULT_USERNAME_ATTRIBUTES);
        addAttributes(attributes, idp.configText("employeeNoAttribute"),
                DEFAULT_EMPLOYEE_ATTRIBUTES);
        addAttributes(attributes, idp.configText("displayNameAttribute"),
                DEFAULT_DISPLAY_ATTRIBUTES);
        addAttributes(attributes, idp.configText("displayNameEnAttribute"), null);
        addAttributes(attributes, idp.configText("emailAttribute"),
                DEFAULT_EMAIL_ATTRIBUTES);
        addAttributes(attributes, idp.configText("mobileAttribute"),
                DEFAULT_MOBILE_ATTRIBUTES);
        addAttributes(attributes, idp.configText("departmentAttribute"),
                DEFAULT_DEPARTMENT_ATTRIBUTES);
        addAttributes(attributes, idp.configText("roleAttribute"),
                DEFAULT_ROLE_ATTRIBUTES);
        addAttributes(attributes, idp.configText("identityNumberAttribute"), null);
        addAttributes(attributes, idp.configText("schoolNameAttribute"), null);
        addAttributes(attributes, idp.configText("collegeNameAttribute"), null);
        addAttributes(attributes, idp.configText("majorNameAttribute"), null);
        if (attributes.isEmpty()) {
            throw configuration("LDAP 未配置需要读取的用户属性。");
        }
        if (attributes.size() > 64) {
            throw configuration("LDAP 读取属性过多。");
        }
        return List.copyOf(attributes);
    }

    private void addAttributes(
            Set<String> target, String configured, String defaults) {
        String value = firstText(configured, defaults);
        if (value == null) {
            return;
        }
        for (String item : value.split(",")) {
            String attribute = item.strip();
            if (attribute.isEmpty()) {
                continue;
            }
            if (!attribute.matches("[A-Za-z0-9._;-]{1,128}")) {
                throw configuration("LDAP 属性名不合法：" + attribute);
            }
            if (!SENSITIVE_ATTRIBUTES.contains(attribute.toLowerCase(Locale.ROOT))) {
                target.add(attribute);
            }
        }
    }

    private List<String> names(IdpContext idp, String key, String defaults) {
        String configured = firstText(idp.configText(key), defaults);
        if (configured == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (String item : configured.split(",")) {
            String name = item.strip();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return names;
    }

    private void requireForm(IdpContext idp) {
        if (idp.mode() == null || !"FORM".equalsIgnoreCase(idp.mode())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LDAP 身份源必须使用 FORM 模式。");
        }
    }

    private ApiException configuration(String message) {
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, message);
    }

    private static String firstText(String... values) {
        for (String value : values) {
            String clean = clean(value);
            if (clean != null) {
                return clean;
            }
        }
        return null;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        return text.isEmpty() ? null : text;
    }
}