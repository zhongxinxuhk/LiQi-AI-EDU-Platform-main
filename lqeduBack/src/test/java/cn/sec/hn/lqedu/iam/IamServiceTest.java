package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P1-17：用户禁删 / 禁冻的<b>服务端</b>校验（不再只靠前端 disabled / window.confirm）。
 *
 * <p>锁定三条不变式：① 不能对自己做冻结 / 解冻 / 删除；② 不能动根管理员
 * （固定 UUID 或用户名 admin —— 与删除路径及前端 isRootAdmin 同口径）；
 * ③ 不能删除最后一个管理员（角色移除路径另有 ensureAdminRoleNotRemoved）。
 */
@ExtendWith(MockitoExtension.class)
class IamServiceTest {

    private static final UUID ROOT_ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Mock
    private IamRepository repository;

    @Mock
    private PasswordHashService passwordHashService;

    @Mock
    private EmailVerificationService emailVerificationService;

    @Mock
    private TwoFactorService twoFactorService;

    @InjectMocks
    private IamService service;

    /* ── 冻结 / 解冻 ── */

    @Test
    void freezeSelf_isRejected() {
        UUID selfId = UUID.randomUUID();
        when(repository.findUserById(selfId)).thenReturn(Optional.of(user(selfId, "zhangsan", "ACTIVE")));

        assertThatThrownBy(() -> service.freezeUser(selfId, selfId))
                .isInstanceOf(ApiException.class)
                .hasMessage("不能禁用自己的账户。")
                .extracting((e) -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).updateUserStatus(selfId, "FROZEN");
    }

    @Test
    void unfreezeSelf_isRejected() {
        UUID selfId = UUID.randomUUID();
        when(repository.findUserById(selfId)).thenReturn(Optional.of(user(selfId, "zhangsan", "FROZEN")));

        assertThatThrownBy(() -> service.unfreezeUser(selfId, selfId))
                .isInstanceOf(ApiException.class)
                .hasMessage("不能启用自己的账户。");
        verify(repository, never()).updateUserStatus(selfId, "ACTIVE");
    }

    @Test
    void freezeRootAdminByFixedId_isRejected() {
        when(repository.findUserById(ROOT_ADMIN_ID))
                .thenReturn(Optional.of(user(ROOT_ADMIN_ID, "renamed-root", "ACTIVE")));

        assertThatThrownBy(() -> service.freezeUser(ROOT_ADMIN_ID, UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .hasMessage("不能启用或禁用根管理员账户。");
        verify(repository, never()).updateUserStatus(ROOT_ADMIN_ID, "FROZEN");
    }

    @Test
    void freezeRootAdminByUsername_isRejected() {
        // 非固定 UUID、但用户名为 admin：旧实现（仅按 UUID 判定）会放行，本次口径统一后必须拒绝。
        UUID renamedRootId = UUID.randomUUID();
        when(repository.findUserById(renamedRootId))
                .thenReturn(Optional.of(user(renamedRootId, "Admin", "ACTIVE")));

        assertThatThrownBy(() -> service.freezeUser(renamedRootId, UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .hasMessage("不能启用或禁用根管理员账户。");
        verify(repository, never()).updateUserStatus(renamedRootId, "FROZEN");
    }

    @Test
    void freezeRegularUser_setsFrozenStatus() {
        UUID targetId = UUID.randomUUID();
        when(repository.findUserById(targetId)).thenReturn(Optional.of(user(targetId, "lisi", "ACTIVE")));
        when(repository.updateUserStatus(targetId, "FROZEN"))
                .thenReturn(Optional.of(user(targetId, "lisi", "FROZEN")));

        IdentityResponse response = service.freezeUser(targetId, UUID.randomUUID());

        assertThat(response.status()).isEqualTo("FROZEN");
        verify(repository).updateUserStatus(targetId, "FROZEN");
    }

    /* ── 删除 ── */

    @Test
    void deleteSelf_isRejected() {
        UUID selfId = UUID.randomUUID();
        when(repository.findUserById(selfId)).thenReturn(Optional.of(user(selfId, "zhangsan", "ACTIVE")));

        assertThatThrownBy(() -> service.deleteUser(selfId, selfId))
                .isInstanceOf(ApiException.class)
                .hasMessage("不能删除自己的账户。");
        verify(repository, never()).deleteUser(selfId);
    }

    @Test
    void deleteRootAdmin_isRejected() {
        when(repository.findUserById(ROOT_ADMIN_ID))
                .thenReturn(Optional.of(user(ROOT_ADMIN_ID, "admin", "ACTIVE")));

        assertThatThrownBy(() -> service.deleteUser(ROOT_ADMIN_ID, UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .hasMessage("不能删除根管理员账户。");
        verify(repository, never()).deleteUser(ROOT_ADMIN_ID);
    }

    @Test
    void deleteLastAdmin_isRejected() {
        UUID targetId = UUID.randomUUID();
        when(repository.findUserById(targetId)).thenReturn(Optional.of(user(targetId, "lonely-admin", "ACTIVE")));
        when(repository.findRoles(targetId)).thenReturn(List.of(AuthRole.admin));
        when(repository.countAdmins()).thenReturn(1L);

        assertThatThrownBy(() -> service.deleteUser(targetId, UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .hasMessage("不能删除最后一个管理员。");
        verify(repository, never()).deleteUser(targetId);
    }

    @Test
    void deleteAdminWithAnotherAdminPresent_isAllowed() {
        UUID targetId = UUID.randomUUID();
        when(repository.findUserById(targetId)).thenReturn(Optional.of(user(targetId, "admin-b", "ACTIVE")));
        when(repository.findRoles(targetId)).thenReturn(List.of(AuthRole.admin));
        when(repository.countAdmins()).thenReturn(2L);

        service.deleteUser(targetId, UUID.randomUUID());

        verify(repository).deleteUser(targetId);
    }

    @Test
    void deleteRegularUser_isAllowed() {
        UUID targetId = UUID.randomUUID();
        when(repository.findUserById(targetId)).thenReturn(Optional.of(user(targetId, "lisi", "ACTIVE")));
        when(repository.findRoles(targetId)).thenReturn(List.of(AuthRole.student));

        service.deleteUser(targetId, UUID.randomUUID());

        verify(repository).deleteUser(targetId);
    }

    @Test
    void bulkDelete_checksEachTarget() {
        UUID rootId = ROOT_ADMIN_ID;
        when(repository.findUserById(rootId))
                .thenReturn(Optional.of(user(rootId, "admin", "ACTIVE")));

        assertThatThrownBy(() -> service.deleteUsers(
                new BulkDeleteUsersRequest(List.of(rootId)), UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .hasMessage("不能删除根管理员账户。");
        verify(repository, never()).deleteUser(rootId);
    }

    private static UserRecord user(UUID id, String username, String status) {
        return new UserRecord(id, username, null, null, null, null, username, null, null, null, null, null, status);
    }
}
