package cn.sec.hn.lqedu.platformsetting;

import cn.sec.hn.lqedu.iam.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlatformSettingServiceTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final PlatformSettingsRequest.NotificationPayload NO_NOTIFICATIONS =
            new PlatformSettingsRequest.NotificationPayload(null, null, null);
    private static final PlatformSettingsRequest.SecurityPayload NO_SECURITY =
            new PlatformSettingsRequest.SecurityPayload(null, null, null);
    private static final PlatformSettingsRequest.AppearancePayload NO_APPEARANCE =
            new PlatformSettingsRequest.AppearancePayload(null, null);
    private static final PlatformSettingsRequest.BasicPayload NO_BASIC =
            new PlatformSettingsRequest.BasicPayload(null, null, null, null);

    @Mock
    private PlatformSettingRepository repository;

    @InjectMocks
    private PlatformSettingService service;

    /* ══════════════════════════════════════════════════════════════════
       读取
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void get_returnsUnconfiguredDefaultsWhenTableIsEmpty() {
        when(repository.findAll()).thenReturn(Map.of());

        PlatformSettingsResponse response = service.get();

        assertThat(response.configured()).isFalse();
        assertThat(response.basic().platformName()).isEmpty();
        assertThat(response.basic().platformUrl()).isEmpty();
        assertThat(response.basic().adminEmail()).isEmpty();
        assertThat(response.basic().icpNumber()).isEmpty();
        assertThat(response.notifications().emailEnabled()).isFalse();
        assertThat(response.notifications().smsEnabled()).isFalse();
        assertThat(response.notifications().systemEnabled()).isFalse();
        assertThat(response.security().sessionTimeoutMinutes()).isNull();
        assertThat(response.security().maxLoginAttempts()).isNull();
        assertThat(response.security().twoFactorEnabled()).isFalse();
        assertThat(response.appearance().defaultTheme()).isNull();
        assertThat(response.appearance().primaryColor()).isNull();
        assertThat(response.notIntegrated()).isNotEmpty();
    }

    @Test
    void get_mapsStoredValuesIntoGroupsAndFallsBackOnBadShapes() {
        Map<String, JsonNode> stored = new LinkedHashMap<>();
        stored.put("basic.platformName", node("\"立德启 AI 实训平台\""));
        stored.put("notification.systemEnabled", node("true"));
        stored.put("security.sessionTimeoutMinutes", node("45"));
        stored.put("appearance.defaultTheme", node("\"dark\""));
        stored.put("appearance.primaryColor", node("\"neon\""));   // 越界枚举回落 null
        stored.put("basic.platformUrl", node("12345"));            // 类型不符回落空串
        when(repository.findAll()).thenReturn(stored);

        PlatformSettingsResponse response = service.get();

        assertThat(response.configured()).isTrue();
        assertThat(response.basic().platformName()).isEqualTo("立德启 AI 实训平台");
        assertThat(response.basic().platformUrl()).isEmpty();
        assertThat(response.notifications().systemEnabled()).isTrue();
        assertThat(response.notifications().emailEnabled()).isFalse();
        assertThat(response.security().sessionTimeoutMinutes()).isEqualTo(45);
        assertThat(response.security().maxLoginAttempts()).isNull();
        assertThat(response.appearance().defaultTheme()).isEqualTo("dark");
        assertThat(response.appearance().primaryColor()).isNull();
    }

    /* ══════════════════════════════════════════════════════════════════
       保存
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void update_upsertsProvidedValuesAndDeletesClearedOnes() {
        service.update(new PlatformSettingsRequest(
                new PlatformSettingsRequest.BasicPayload(
                        "立德启 AI 实训平台", "https://edu.liqi.ai", "admin@liqi.ai", "湘ICP备00000000号"),
                new PlatformSettingsRequest.NotificationPayload(true, Boolean.FALSE, null),
                new PlatformSettingsRequest.SecurityPayload(30, 5, Boolean.FALSE),
                new PlatformSettingsRequest.AppearancePayload("light", "purple")));

        verify(repository).upsert("basic.platformName", "立德启 AI 实训平台");
        verify(repository).upsert("basic.platformUrl", "https://edu.liqi.ai");
        verify(repository).upsert("basic.adminEmail", "admin@liqi.ai");
        verify(repository).upsert("basic.icpNumber", "湘ICP备00000000号");
        verify(repository).upsert("notification.emailEnabled", true);
        verify(repository).upsert("notification.smsEnabled", false);
        verify(repository).delete("notification.systemEnabled");
        verify(repository).upsert("security.sessionTimeoutMinutes", 30);
        verify(repository).upsert("security.maxLoginAttempts", 5);
        verify(repository).upsert("security.twoFactorEnabled", false);
        verify(repository).upsert("appearance.defaultTheme", "light");
        verify(repository).upsert("appearance.primaryColor", "purple");
    }

    @Test
    void update_treatsBlankTextAsClear() {
        service.update(new PlatformSettingsRequest(
                new PlatformSettingsRequest.BasicPayload("  ", null, "", null),
                NO_NOTIFICATIONS,
                NO_SECURITY,
                new PlatformSettingsRequest.AppearancePayload(" ", null)));

        verify(repository).delete("basic.platformName");
        verify(repository).delete("basic.platformUrl");
        verify(repository).delete("basic.adminEmail");
        verify(repository).delete("basic.icpNumber");
        verify(repository).delete("appearance.defaultTheme");
        verify(repository, never()).upsert(anyString(), any());
    }

    /* ══════════════════════════════════════════════════════════════════
       校验：不合法直接 400，不做静默降级
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void update_rejectsUrlWithoutHttpScheme() {
        assertBadRequest(new PlatformSettingsRequest(
                        new PlatformSettingsRequest.BasicPayload(null, "ftp://edu.liqi.ai", null, null),
                        NO_NOTIFICATIONS, NO_SECURITY, NO_APPEARANCE),
                "平台地址");
    }

    @Test
    void update_rejectsInvalidEmail() {
        assertBadRequest(new PlatformSettingsRequest(
                        new PlatformSettingsRequest.BasicPayload(null, null, "not-an-email", null),
                        NO_NOTIFICATIONS, NO_SECURITY, NO_APPEARANCE),
                "管理员邮箱");
    }

    @Test
    void update_rejectsOutOfRangeSecurityValues() {
        assertBadRequest(new PlatformSettingsRequest(
                        NO_BASIC, NO_NOTIFICATIONS,
                        new PlatformSettingsRequest.SecurityPayload(0, 5, null), NO_APPEARANCE),
                "会话超时");
        assertBadRequest(new PlatformSettingsRequest(
                        NO_BASIC, NO_NOTIFICATIONS,
                        new PlatformSettingsRequest.SecurityPayload(null, 101, null), NO_APPEARANCE),
                "最大登录尝试次数");
    }

    @Test
    void update_rejectsUnknownThemeAndColor() {
        assertBadRequest(new PlatformSettingsRequest(
                        NO_BASIC, NO_NOTIFICATIONS, NO_SECURITY,
                        new PlatformSettingsRequest.AppearancePayload("neon", null)),
                "默认主题");
        assertBadRequest(new PlatformSettingsRequest(
                        NO_BASIC, NO_NOTIFICATIONS, NO_SECURITY,
                        new PlatformSettingsRequest.AppearancePayload(null, "cyan")),
                "主题色");
    }

    @Test
    void update_rejectsMissingGroup() {
        assertBadRequest(new PlatformSettingsRequest(
                        NO_BASIC, null, NO_SECURITY, NO_APPEARANCE),
                "通知设置");
    }

    @Test
    void update_rejectsNullBody() {
        assertBadRequest(null, "缺少请求体");
    }

    /* ══════════════════════════════════════════════════════════════════
       键元数据契约
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void enumKeysDeclareAllowedValuesAndOtherKindsDoNot() {
        for (PlatformSettingKey key : PlatformSettingKey.values()) {
            if (key.kind() == PlatformSettingKind.ENUM) {
                assertThat(key.allowedValues()).as(key.key() + " 应声明枚举取值").isNotEmpty();
            } else {
                assertThat(key.allowedValues()).as(key.key() + " 不应声明枚举取值").isEmpty();
            }
        }
    }

    private void assertBadRequest(PlatformSettingsRequest request, String messageFragment) {
        assertThatThrownBy(() -> service.update(request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining(messageFragment)
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.status()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private static JsonNode node(String json) {
        try {
            return JSON.readTree(json);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
