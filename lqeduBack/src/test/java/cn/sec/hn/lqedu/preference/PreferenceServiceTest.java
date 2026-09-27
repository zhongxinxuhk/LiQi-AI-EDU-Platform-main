package cn.sec.hn.lqedu.preference;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.iam.UserRecord;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PreferenceService} 单元测试。
 *
 * <p>覆盖四类契约：默认值补齐、白名单拒绝、类型 / 枚举校验、部分合并写入。
 * 以及一条脏数据兜底：库里存的类型与白名单不符时读取回落默认值，而不是整体 500。
 */
@ExtendWith(MockitoExtension.class)
class PreferenceServiceTest {

    @Mock
    private PreferenceRepository repository;

    @Mock
    private IamRepository iamRepository;

    @InjectMocks
    private PreferenceService service;

    private final UUID studentId = UUID.randomUUID();

    private static JsonNode bool(boolean value) {
        return BooleanNode.valueOf(value);
    }

    private static JsonNode text(String value) {
        return TextNode.valueOf(value);
    }

    private void stubStudent() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "stu01", null, null, null, null, "李同学", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.student));
    }

    /* ── 读取 ── */

    @Test
    void getPreferences_noStoredValue_returnsBackendDefaults() {
        stubStudent();
        when(repository.findAll(studentId)).thenReturn(Map.of());

        PreferenceResponse response = service.getPreferences(studentId);

        Map<String, Object> view = response.preferences();
        // 未设置过的键必须由后端补齐，前端不维护「初始状态」
        assertThat(view).hasSize(PreferenceKey.values().length);
        assertThat(view).containsEntry("notify.course", Boolean.TRUE);
        assertThat(view).containsEntry("notify.competition", Boolean.FALSE);
        assertThat(view).containsEntry("channel.inapp", Boolean.TRUE);
        assertThat(view).containsEntry("channel.email", Boolean.FALSE);
        assertThat(view).containsEntry("voice.enabled", Boolean.FALSE);
        assertThat(view).containsEntry("voice.dnd", Boolean.TRUE);
        assertThat(view).containsEntry("privacy.profileVisibility", "SCHOOL");
        // 顺序与枚举声明一致，前端可稳定渲染分组
        assertThat(view.keySet().iterator().next()).isEqualTo("notify.course");
    }

    @Test
    void getPreferences_marksNotIntegratedChannels() {
        stubStudent();
        when(repository.findAll(studentId)).thenReturn(Map.of());

        PreferenceResponse response = service.getPreferences(studentId);

        assertThat(response.notIntegrated()).isNotEmpty();
        assertThat(response.notIntegrated().toString()).contains("未接入");
    }

    @Test
    void getPreferences_storedValueOverridesDefault() {
        stubStudent();
        when(repository.findAll(studentId)).thenReturn(Map.of(
                "notify.course", bool(false),
                "privacy.profileVisibility", text("NONE")));

        Map<String, Object> view = service.getPreferences(studentId).preferences();

        assertThat(view).containsEntry("notify.course", Boolean.FALSE);
        assertThat(view).containsEntry("privacy.profileVisibility", "NONE");
        // 未涉及的键仍为默认值
        assertThat(view).containsEntry("notify.grade", Boolean.TRUE);
    }

    @Test
    void getPreferences_dirtyStoredValue_fallsBackToDefault() {
        stubStudent();
        when(repository.findAll(studentId)).thenReturn(Map.of(
                "notify.course", text("yes"),                    // 布尔键存了字符串
                "privacy.profileVisibility", text("EVERYONE"))); // 枚举越界

        Map<String, Object> view = service.getPreferences(studentId).preferences();

        assertThat(view).containsEntry("notify.course", Boolean.TRUE);
        assertThat(view).containsEntry("privacy.profileVisibility", "SCHOOL");
    }

    @Test
    void getPreferences_unknownUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getPreferences(studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void getPreferences_nonStudentUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "t01", null, null, null, null, "张老师", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.teacher));

        assertThatThrownBy(() -> service.getPreferences(studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void getPreferences_nullStudentId_throwsBadRequest() {
        assertThatThrownBy(() -> service.getPreferences(null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    /* ── 写入 ── */

    @Test
    void updatePreferences_rejectsUnknownKey() {
        stubStudent();

        assertThatThrownBy(() -> service.updatePreferences(studentId, Map.of("notify.unknown", Boolean.TRUE)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("未知的偏好项")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        verify(repository, never()).upsert(any(), anyString(), any());
    }

    @Test
    void updatePreferences_rejectsBooleanKeyWithStringValue() {
        stubStudent();

        assertThatThrownBy(() -> service.updatePreferences(studentId, Map.of("notify.course", "true")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("需要布尔值")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        verify(repository, never()).upsert(any(), anyString(), any());
    }

    @Test
    void updatePreferences_rejectsEnumKeyWithNonStringValue() {
        stubStudent();

        assertThatThrownBy(() -> service.updatePreferences(studentId, Map.of("privacy.profileVisibility", 1)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("需要字符串值")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        verify(repository, never()).upsert(any(), anyString(), any());
    }

    @Test
    void updatePreferences_rejectsIllegalEnumValue() {
        stubStudent();

        assertThatThrownBy(() -> service.updatePreferences(studentId, Map.of("privacy.profileVisibility", "EVERYONE")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("取值非法")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        verify(repository, never()).upsert(any(), anyString(), any());
    }

    @Test
    void updatePreferences_rejectsNullValue() {
        stubStudent();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("notify.course", null);

        assertThatThrownBy(() -> service.updatePreferences(studentId, payload))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void updatePreferences_emptyPayload_throwsBadRequest() {
        stubStudent();

        assertThatThrownBy(() -> service.updatePreferences(studentId, Map.of()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("没有需要保存")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void updatePreferences_partiallyMergesAndNormalizesEnumCase() {
        stubStudent();
        // 写库后重新读取：仅 notify.competition 落到 false，枚举按大写归一
        when(repository.findAll(studentId)).thenReturn(Map.of(
                "notify.competition", bool(false),
                "privacy.profileVisibility", text("ALL")));

        Map<String, Object> view = service.updatePreferences(studentId, Map.of(
                "notify.competition", Boolean.FALSE,
                "privacy.profileVisibility", "all")).preferences();

        // 写入的是归一化后的值，而不是用户原样传入
        verify(repository).upsert(studentId, "notify.competition", Boolean.FALSE);
        verify(repository).upsert(studentId, "privacy.profileVisibility", "ALL");
        // 只写了两个键，其余键保持默认
        verify(repository, never()).upsert(eq(studentId), eq("channel.email"), any());

        assertThat(view).containsEntry("notify.competition", Boolean.FALSE);
        assertThat(view).containsEntry("privacy.profileVisibility", "ALL");
        assertThat(view).containsEntry("notify.course", Boolean.TRUE);
    }
}
