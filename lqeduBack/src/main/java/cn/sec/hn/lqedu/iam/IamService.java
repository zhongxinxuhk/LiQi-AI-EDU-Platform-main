package cn.sec.hn.lqedu.iam;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class IamService {
    private final IamRepository repository;
    private final PasswordHashService passwordHashService;

    public IamService(IamRepository repository, PasswordHashService passwordHashService) {
        this.repository = repository;
        this.passwordHashService = passwordHashService;
    }

    public IdentityResponse passwordLogin(PasswordLoginRequest request) {
        String username = requireText(request.username(), "账号不能为空。");
        String password = requireText(request.password(), "密码不能为空。");

        UserRecord user = repository.findUserByUsername(username)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "账号或密码错误。"));

        ensureActive(user);

        if (!passwordHashService.matches(password, user.passwordHash(), user.passwordSalt(), user.passwordAlgo(), user.passwordSubject())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "账号或密码错误。");
        }

        return toIdentity(user);
    }

    @Transactional
    public IdentityResponse register(RegisterRequest request) {
        String username = requireText(request.username(), "账号不能为空。");
        String password = requireText(request.password(), "密码不能为空。");

        if (password.length() < 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "密码长度不能少于 6 位。");
        }

        try {
            PasswordHashService.PasswordSecret secret = passwordHashService.hash(username, password);
            UserRecord user = repository.createUser(
                    username,
                    secret.hash(),
                    secret.salt(),
                    secret.algorithm(),
                    clean(request.displayNameZh()),
                    clean(request.displayNameEn()),
                    null,
                    clean(request.mobile()),
                    clean(request.email()),
                    null
            );
            repository.ensureRole(user.id(), AuthRole.student);
            return toIdentity(user);
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "账号已存在。");
        }
    }

    public List<IdentityResponse> listUsers() {
        return repository.listUsers().stream()
                .map(this::toIdentity)
                .toList();
    }

    public IdentityResponse getUser(UUID id) {
        UserRecord user = repository.findUserById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        return toIdentity(user);
    }

    public IdentityResponse freezeUser(UUID id) {
        UserRecord user = repository.updateUserStatus(id, "FROZEN")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        return toIdentity(user);
    }

    public IdentityResponse unfreezeUser(UUID id) {
        UserRecord user = repository.updateUserStatus(id, "ACTIVE")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        return toIdentity(user);
    }

    public IdentityResponse updateUser(UUID id, UpdateUserRequest request) {
        String username = requireText(request.username(), "账号不能为空。");
        try {
            UserRecord user = repository.updateUserAccount(
                    id,
                    username,
                    clean(request.displayNameZh()),
                    clean(request.displayNameEn()),
                    clean(request.avatarUrl()),
                    clean(request.mobile()),
                    clean(request.email()),
                    clean(request.departmentInfo())
            ).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
            return toIdentity(user);
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "账号已存在。");
        }
    }

    @Transactional
    public IdentityResponse updateUserProfile(UUID id, UserProfileUpdateRequest request) {
        repository.findUserById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        String activeIdentityId = clean(request.activeIdentityId());
        if (activeIdentityId == null) {
            activeIdentityId = "profile";
        }
        if (!"profile".equals(activeIdentityId)) {
            try {
                UUID identityId = UUID.fromString(activeIdentityId);
                if (!repository.externalIdentityBelongsToUser(id, identityId)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "当前展示身份不属于该用户。");
                }
            } catch (IllegalArgumentException exception) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "当前展示身份格式不正确。");
            }
        }

        UserRecord user = repository.updateUserProfile(
                id,
                clean(request.displayNameZh()),
                clean(request.displayNameEn()),
                clean(request.avatarUrl()),
                clean(request.mobile()),
                clean(request.email()),
                clean(request.departmentInfo())
        );
        repository.upsertUserProfile(
                id,
                clean(request.identityNumber()),
                clean(request.schoolName()),
                clean(request.collegeName()),
                clean(request.majorName()),
                activeIdentityId
        );
        return toIdentity(user);
    }

    public IdentityResponse unbindExternalIdentity(UUID userId, UUID identityId) {
        UserRecord user = repository.findUserById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        if (!repository.unbindExternalIdentity(userId, identityId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "绑定关系不存在。");
        }
        return toIdentity(user);
    }

    public IdentityResponse toIdentity(UserRecord user) {
        List<AuthRole> roles = repository.findRoles(user.id());
        UserProfileRecord profile = repository.findUserProfile(user.id()).orElse(null);
        Map<UUID, ExternalIdentityProfileRecord> externalProfiles = repository.findExternalIdentityProfiles(user.id()).stream()
                .collect(Collectors.toMap(ExternalIdentityProfileRecord::identityId, Function.identity()));
        List<ExternalIdentityResponse> externalIdentities = repository.findExternalIdentities(user.id()).stream()
                .filter(identity -> !"UNBOUND".equals(identity.status()))
                .map(identity -> toExternalIdentity(identity, externalProfiles.get(identity.id())))
                .toList();
        String configuredActiveIdentityId = profile != null ? clean(profile.activeIdentityId()) : null;
        String activeIdentityId = configuredActiveIdentityId;
        if (configuredActiveIdentityId == null || (!"profile".equals(configuredActiveIdentityId) && externalIdentities.stream()
                .noneMatch(identity -> identity.id().toString().equals(configuredActiveIdentityId)))) {
            activeIdentityId = "profile";
        }
        String identityNumber = profile != null ? profile.identityNumber() : null;
        String schoolName = profile != null ? profile.schoolName() : null;
        String collegeName = profile != null ? profile.collegeName() : null;
        String majorName = profile != null ? profile.majorName() : null;

        return new IdentityResponse(
                user.id(),
                user.username(),
                roles,
                externalIdentities,
                new UserProfileResponse(
                        user.displayNameZh(),
                        user.displayNameEn(),
                        user.avatarUrl(),
                        user.mobile(),
                        user.email(),
                        user.departmentInfo(),
                        identityNumber,
                        schoolName,
                        collegeName,
                        majorName,
                        activeIdentityId
                ),
                user.status()
        );
    }

    private ExternalIdentityResponse toExternalIdentity(
            ExternalIdentityRecord identity,
            ExternalIdentityProfileRecord profile
    ) {
        return new ExternalIdentityResponse(
                identity.id(),
                identity.provider(),
                identity.externalSubjectId(),
                identity.providerUserId(),
                identity.openId(),
                identity.unionId(),
                identity.tenantKey(),
                identity.employeeNo(),
                identity.displayLabel(),
                profile != null ? profile.identityNumber() : null,
                profile != null ? profile.schoolName() : null,
                profile != null ? profile.collegeName() : null,
                profile != null ? profile.majorName() : null,
                identity.status()
        );
    }

    private ExternalIdentityResponse toExternalIdentity(ExternalIdentityRecord identity) {
        return toExternalIdentity(identity, null);
    }

    private void ensureActive(UserRecord user) {
        if ("FROZEN".equals(user.status())) {
            throw new ApiException(HttpStatus.LOCKED, "账号已被冻结，请联系管理员。");
        }
        if (!"ACTIVE".equals(user.status())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "账号状态不可用。");
        }
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return value.trim();
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
