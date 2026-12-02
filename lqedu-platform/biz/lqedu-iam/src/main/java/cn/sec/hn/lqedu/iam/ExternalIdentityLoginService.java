package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 外部身份登录落库：统一按 {@code (organization_id, idp_id, external_subject_id)} 查找和写入。
 *
 * <p>不再写 {@code feishu_identity}，旧表仅保留迁移期只读数据。账号仍落在全局
 * {@code app_user}，组织归属写 {@code iam_user_org}。</p>
 */
@Service
public class ExternalIdentityLoginService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern USERNAME_UNSAFE = Pattern.compile("[^a-z0-9_.-]+");

    private final IamRepository repository;
    private final IamService iamService;

    public ExternalIdentityLoginService(IamRepository repository, IamService iamService) {
        this.repository = repository;
        this.iamService = iamService;
    }

    @Transactional("iamUserTransactionManager")
    public IdentityResponse login(IdpContext idp, AuthenticatedIdentity identity) {
        String subject = requireText(identity.externalSubjectId(), "身份源未返回外部用户标识。");
        UserRecord user = repository.findUserByExternalIdentity(
                        idp.organizationId(), idp.idpId(), subject)
                .orElseGet(() -> repository.createUser(
                        username(idp, identity),
                        null,
                        null,
                        null,
                        identity.displayName(),
                        identity.displayNameEn(),
                        identity.avatarUrl(),
                        identity.mobile(),
                        identity.email(),
                        identity.departmentInfo()
                ));

        if ("FROZEN".equals(user.status())) {
            throw new ApiException(HttpStatus.LOCKED, "账号已被冻结，请联系管理员。");
        }
        if (!"ACTIVE".equals(user.status())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "账号状态不可用。");
        }

        user = repository.updateUserProfile(
                user.id(),
                identity.displayName(),
                identity.displayNameEn(),
                identity.avatarUrl(),
                identity.mobile(),
                identity.email(),
                identity.departmentInfo()
        );

        AuthRole role = identity.role() == null ? AuthRole.student : identity.role();
        repository.ensureRole(user.id(), role);
        repository.ensureUserOrg(user.id(), idp.organizationId(), identity.employeeNo());
        repository.ensureUserOrgRole(user.id(), idp.organizationId(), role);

        UUID externalIdentityId = repository.upsertExternalIdentity(
                user.id(),
                idp.organizationId(),
                idp.idpId(),
                requireText(identity.provider(), "身份源类型为空。").toLowerCase(),
                subject,
                identity.providerUserId(),
                identity.openId(),
                identity.unionId(),
                identity.tenantKey(),
                identity.employeeNo(),
                identity.displayLabel(),
                json(identity.rawProfile())
        );
        repository.upsertExternalIdentityProfile(
                user.id(),
                externalIdentityId,
                identity.identityNumber(),
                identity.schoolName(),
                identity.collegeName(),
                identity.majorName()
        );

        return iamService.toIdentity(user);
    }

    private String username(IdpContext idp, AuthenticatedIdentity identity) {
        String seed = firstText(identity.usernameSeed(), identity.employeeNo(),
                identity.providerUserId(), identity.externalSubjectId());
        String base = normalizeUsername(idp.organizationCode() + "_" + seed);
        if (repository.findUserByUsername(base).isEmpty()) {
            return base;
        }
        return normalizeUsername(base + "_" + UUID.randomUUID().toString().substring(0, 8));
    }

    private String normalizeUsername(String value) {
        String normalized = USERNAME_UNSAFE.matcher(
                        value == null ? "" : value.toLowerCase())
                .replaceAll("_");
        while (normalized.startsWith("_")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isBlank()) {
            normalized = "user";
        }
        if (normalized.length() > 100) {
            normalized = normalized.substring(0, 100);
        }
        return normalized;
    }

    private String json(java.util.Map<String, Object> rawProfile) {
        if (rawProfile == null) {
            return null;
        }
        try {
            return JSON.writeValueAsString(rawProfile);
        } catch (Exception exception) {
            return null;
        }
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return "external";
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return value.strip();
    }
}