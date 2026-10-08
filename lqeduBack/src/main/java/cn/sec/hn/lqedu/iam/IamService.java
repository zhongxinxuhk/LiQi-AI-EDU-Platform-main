package cn.sec.hn.lqedu.iam;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class IamService {
    private static final UUID ROOT_ADMIN_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String ROOT_ADMIN_USERNAME = "admin";
    /** {@link PasswordLoginRequest#purpose()} 的步进校验取值：只验密码，不做两步验证拦截。 */
    private static final String PURPOSE_VERIFY_PASSWORD = "verify-password";

    private final IamRepository repository;
    private final PasswordHashService passwordHashService;
    private final EmailVerificationService emailVerificationService;
    private final TwoFactorService twoFactorService;

    public IamService(
            IamRepository repository,
            PasswordHashService passwordHashService,
            EmailVerificationService emailVerificationService,
            TwoFactorService twoFactorService
    ) {
        this.repository = repository;
        this.passwordHashService = passwordHashService;
        this.emailVerificationService = emailVerificationService;
        this.twoFactorService = twoFactorService;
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

        // 两步验证（P1-20）：默认按「登录」处理（缺省即最严），已开启则校验验证码；
        // verify-password 只验密码、不重复要码（改密步进校验；以及登录路由在「替换会话」
        // 重试时凭短时票据走这里 —— 该票据担保两步验证刚已通过）。
        if (!PURPOSE_VERIFY_PASSWORD.equalsIgnoreCase(clean(request.purpose()))) {
            twoFactorService.enforceLogin(user.id(), request.totpCode());
        }

        return toIdentity(user);
    }

    @Transactional
    public IdentityResponse register(RegisterRequest request) {
        String email = requireText(request.email(), "邮箱不能为空。");
        String username = clean(request.username());
        if (username == null) {
            username = email;
        }
        String password = clean(request.password());
        AuthRole role = normalizeRegisterRole(request.role());

        if (password != null && password.length() < 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "密码长度不能少于 6 位。");
        }
        String schoolName = clean(request.schoolName());
        String collegeName = clean(request.collegeName());
        String majorName = clean(request.majorName());
        Optional<UserRecord> existingByEmail = repository.findUserByEmail(email);
        if (existingByEmail.isPresent()) {
            emailVerificationService.verifyRegistrationCode(email, request.emailCode());
            return registerAdditionalRole(existingByEmail.get(), role);
        }
        // P1-3 同类收口：用户名占位检查移到验证码校验之后 —— 修复前「无码即可 409」，
        // 未认证调用方可用它探测任意用户名是否存在；现在必须先持有发往该邮箱的
        // 有效验证码才会看到 409（代价：冲突时验证码已被消费，与并发下
        // DuplicateKeyException 的既有口径一致）。
        emailVerificationService.verifyRegistrationCode(email, request.emailCode());
        if (repository.findUserByUsername(username).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "账号已存在。");
        }

        try {
            PasswordHashService.PasswordSecret secret = password == null ? null : passwordHashService.hash(username, password);
            UserRecord user = repository.createUser(
                    username,
                    secret == null ? null : secret.hash(),
                    secret == null ? null : secret.salt(),
                    secret == null ? null : secret.algorithm(),
                    clean(request.displayNameZh()),
                    clean(request.displayNameEn()),
                    null,
                    clean(request.mobile()),
                    clean(email),
                    joinNonBlank(" / ", schoolName, collegeName, majorName)
            );
            repository.ensureRole(user.id(), role);
            repository.upsertUserProfile(
                    user.id(),
                    null,
                    schoolName,
                    collegeName,
                    majorName,
                    "profile"
            );
            return toIdentity(user);
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "账号已存在。");
        }
    }

    private IdentityResponse registerAdditionalRole(UserRecord user, AuthRole requestedRole) {
        List<AuthRole> currentRoles = repository.findRoles(user.id());
        if (requestedRole == AuthRole.student) {
            if (currentRoles.contains(AuthRole.teacher)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "教师账号不能再注册为学生身份。");
            }
            return toIdentity(user);
        }
        if (requestedRole == AuthRole.teacher) {
            repository.ensureRole(user.id(), AuthRole.teacher);
            return toIdentity(user);
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "注册角色只能选择学生或教师。");
    }

    public UserPageResponse listUsers(
            String query,
            String queryType,
            AuthRole role,
            String status,
            String unit,
            String collegeName,
            String majorName,
            int page,
            int pageSize
    ) {
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 15), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        String normalizedStatus = clean(status);
        List<IdentityResponse> items = repository.listUsers(
                        clean(query),
                        clean(queryType),
                        role,
                        normalizedStatus,
                        clean(unit),
                        clean(collegeName),
                        clean(majorName),
                        normalizedPageSize,
                        offset
                ).stream()
                .map(this::toIdentity)
                .toList();
        long total = repository.countUsers(
                clean(query),
                clean(queryType),
                role,
                normalizedStatus,
                clean(unit),
                clean(collegeName),
                clean(majorName)
        );
        return new UserPageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    @Transactional
    public IdentityResponse createUser(AdminCreateUserRequest request) {
        String username = requireText(request.username(), "账号不能为空。");
        String password = requirePassword(request.password());
        List<AuthRole> roles = normalizeRoles(request.roles());

        try {
            PasswordHashService.PasswordSecret secret = passwordHashService.hash(username, password);
            UserRecord user = repository.createUser(
                    username,
                    secret.hash(),
                    secret.salt(),
                    secret.algorithm(),
                    clean(request.displayNameZh()),
                    clean(request.displayNameEn()),
                    clean(request.avatarUrl()),
                    clean(request.mobile()),
                    clean(request.email()),
                    clean(request.departmentInfo())
            );
            repository.replaceRoles(user.id(), roles);
            if (hasProfileFields(
                    request.identityNumber(),
                    request.schoolName(),
                    request.collegeName(),
                    request.majorName()
            )) {
                repository.upsertUserProfile(
                        user.id(),
                        clean(request.identityNumber()),
                        clean(request.schoolName()),
                        clean(request.collegeName()),
                        clean(request.majorName()),
                        "profile"
                );
            }
            return toIdentity(user);
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "账号已存在。");
        }
    }

    public IdentityResponse getUser(UUID id) {
        UserRecord user = repository.findUserById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        return toIdentity(user);
    }

    public IdentityResponse freezeUser(UUID id, UUID actorUserId) {
        UserRecord target = repository.findUserById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        ensureUserCanChangeStatus(target, actorUserId, "不能禁用自己的账户。");
        return toIdentity(repository.updateUserStatus(id, "FROZEN")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。")));
    }

    public IdentityResponse unfreezeUser(UUID id, UUID actorUserId) {
        UserRecord target = repository.findUserById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        ensureUserCanChangeStatus(target, actorUserId, "不能启用自己的账户。");
        return toIdentity(repository.updateUserStatus(id, "ACTIVE")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。")));
    }

    @Transactional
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
            repository.upsertUserProfile(
                    id,
                    clean(request.identityNumber()),
                    clean(request.schoolName()),
                    clean(request.collegeName()),
                    clean(request.majorName()),
                    "profile"
            );
            return toIdentity(user);
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "账号已存在。");
        }
    }

    @Transactional
    public IdentityResponse updateUserRoles(UUID id, UserRolesUpdateRequest request) {
        UserRecord user = repository.findUserById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        List<AuthRole> roles = normalizeRoles(request.roles());
        ensureAdminRoleNotRemoved(id, roles);
        ensureRootAdminRoleNotRemoved(id, roles);
        ensureTeacherCannotAddStudent(id, roles);
        repository.replaceRoles(id, roles);
        return toIdentity(user);
    }

    public IdentityResponse resetUserPassword(UUID id, ResetPasswordRequest request, UUID actorUserId) {
        UserRecord user = repository.findUserById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        ensureRootAdminPasswordCanBeReset(user, actorUserId);
        String password = requirePassword(request.password());
        PasswordHashService.PasswordSecret secret = passwordHashService.hash(user.username(), password);
        repository.updatePassword(id, secret.hash(), secret.salt(), secret.algorithm(), user.username());
        return toIdentity(user);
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

    @Transactional
    public void deleteUser(UUID id, UUID actorUserId) {
        UserRecord user = repository.findUserById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        ensureUserCanBeDeleted(user, actorUserId);
        repository.deleteUser(id);
    }

    @Transactional
    public void deleteUsers(BulkDeleteUsersRequest request, UUID actorUserId) {
        if (request.userIds() == null || request.userIds().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请选择要删除的用户。");
        }
        for (UUID userId : request.userIds()) {
            deleteUser(userId, actorUserId);
        }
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
                user.status(),
                isRootAdmin(user),
                user.passwordHash() != null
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

    private static String requirePassword(String password) {
        String cleanPassword = requireText(password, "密码不能为空。");
        if (cleanPassword.length() < 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "密码长度不能少于 6 位。");
        }
        return cleanPassword;
    }

    private List<AuthRole> normalizeRoles(List<AuthRole> roles) {
        if (roles == null || roles.isEmpty()) {
            return List.of(AuthRole.student);
        }
        LinkedHashSet<AuthRole> normalized = new LinkedHashSet<>();
        for (AuthRole role : roles) {
            if (role != null) {
                normalized.add(role);
            }
        }
        if (normalized.isEmpty()) {
            normalized.add(AuthRole.student);
        }
        return List.copyOf(normalized);
    }

    private AuthRole normalizeRegisterRole(AuthRole role) {
        if (role == null) {
            return AuthRole.student;
        }
        if (role != AuthRole.student && role != AuthRole.teacher) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "注册角色只能选择学生或教师。");
        }
        return role;
    }

    private void ensureAdminRoleNotRemoved(UUID userId, List<AuthRole> newRoles) {
        List<AuthRole> currentRoles = repository.findRoles(userId);
        if (currentRoles.contains(AuthRole.admin)
                && !newRoles.contains(AuthRole.admin)
                && repository.countAdmins() <= 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不能移除最后一个管理员角色。");
        }
    }

    private void ensureUserCanChangeStatus(UserRecord user, UUID actorUserId, String selfActionMessage) {
        if (user.id().equals(actorUserId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, selfActionMessage);
        }
        // P1-17 口径统一：与删除路径（ensureUserCanBeDeleted）及前端 isRootAdmin 一致 ——
        // 根管理员 = 固定 UUID 或用户名 admin；此前此路径只按 UUID 判定，
        // 非固定 UUID 的同名根管理员可被冻结但不可被删除，属两处口径不一致。
        if (isRootAdmin(user)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不能启用或禁用根管理员账户。");
        }
    }

    private void ensureRootAdminRoleNotRemoved(UUID userId, List<AuthRole> newRoles) {
        if (isRootAdmin(userId) && !newRoles.contains(AuthRole.admin)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不能移除根管理员的管理员角色。");
        }
    }

    private void ensureTeacherCannotAddStudent(UUID userId, List<AuthRole> newRoles) {
        List<AuthRole> currentRoles = repository.findRoles(userId);
        if (currentRoles.contains(AuthRole.teacher)
                && !currentRoles.contains(AuthRole.student)
                && newRoles.contains(AuthRole.student)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师账号不能再增加学生身份。");
        }
    }

    private void ensureRootAdminPasswordCanBeReset(UserRecord user, UUID actorUserId) {
        if (isRootAdmin(user) && !user.id().equals(actorUserId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不能重置根管理员密码，请由根管理员登录后自行修改。");
        }
    }

    private void ensureUserCanBeDeleted(UserRecord user, UUID actorUserId) {
        if (user.id().equals(actorUserId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不能删除自己的账户。");
        }
        if (isRootAdmin(user)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不能删除根管理员账户。");
        }
        List<AuthRole> roles = repository.findRoles(user.id());
        if (roles.contains(AuthRole.admin) && repository.countAdmins() <= 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不能删除最后一个管理员。");
        }
    }

    private boolean isRootAdmin(UUID userId) {
        return ROOT_ADMIN_USER_ID.equals(userId);
    }

    private boolean isRootAdmin(UserRecord user) {
        return ROOT_ADMIN_USER_ID.equals(user.id()) || ROOT_ADMIN_USERNAME.equalsIgnoreCase(user.username());
    }

    private static boolean hasProfileFields(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return true;
            }
        }
        return false;
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String joinNonBlank(String delimiter, String... values) {
        ArrayList<String> parts = new ArrayList<>();
        for (String value : values) {
            String cleanValue = clean(value);
            if (cleanValue != null) {
                parts.add(cleanValue);
            }
        }
        return parts.isEmpty() ? null : String.join(delimiter, parts);
    }
}
