package cn.sec.hn.lqedu.audit;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * P1-8：actor 角色头白名单归一化（{@link AuditLogService#normalizeActorRole}）。
 *
 * <p>锁定的契约：已知角色（student / teacher / admin，含首尾空白清理）原样通过；
 * 其余一律 null —— 请求头来源的外部字符串不得以原文进入审计。
 * 并以 Mockito 验证两个落库入口确实经过归一化（收口在服务层，覆盖全部调用方）。
 */
class AuditLogServiceActorRoleTest {

    @Test
    void knownRolesPassThrough() {
        assertEquals("student", AuditLogService.normalizeActorRole("student"));
        assertEquals("teacher", AuditLogService.normalizeActorRole("  teacher "));
        assertEquals("admin", AuditLogService.normalizeActorRole("admin"));
    }

    @Test
    void unknownOrMalformedRolesBecomeNull() {
        assertNull(AuditLogService.normalizeActorRole(null));
        assertNull(AuditLogService.normalizeActorRole(""));
        assertNull(AuditLogService.normalizeActorRole("   "));
        assertNull(AuditLogService.normalizeActorRole("root"));
        assertNull(AuditLogService.normalizeActorRole("ADMIN"));
        assertNull(AuditLogService.normalizeActorRole("admin<script>"));
        assertNull(AuditLogService.normalizeActorRole("a".repeat(5000)));
    }

    @Test
    void recordOperationPersistsNormalizedRole() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        AuditLogService service = new AuditLogService(repository);

        service.recordOperation(UUID.randomUUID(), "forged-role", "查看", "/api/x", "GET", "/api/x", 200, null, null, null);

        assertNull(captureInsertedRole(repository));
    }

    @Test
    void recordManualEventPersistsNormalizedRole() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        AuditLogService service = new AuditLogService(repository);
        HttpServletRequest request = mock(HttpServletRequest.class);

        service.recordManualEvent(AuditEventType.OPERATION, UUID.randomUUID(), "teacher", "提交", "/api/y", 200, true, "ok", request);

        assertEquals("teacher", captureInsertedRole(repository));
    }

    private static String captureInsertedRole(AuditLogRepository repository) {
        ArgumentCaptor<String> role = ArgumentCaptor.forClass(String.class);
        verify(repository).insert(
                any(AuditEventType.class), any(), role.capture(), any(), any(), any(), any(), any(),
                any(), anyBoolean(), any(), any(), any());
        return role.getValue();
    }
}
