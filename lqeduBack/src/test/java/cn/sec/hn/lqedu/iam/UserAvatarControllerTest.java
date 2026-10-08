package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 头像接口 HTTP 层契约测试（P2）。
 *
 * <p>BFF 依赖的契约在这里钉住：① 上传 multipart 的字段名（avatar）与 POST 语义；
 * ② 缺 part 时不落成框架 5xx，而是拿到服务的 400 业务文案；③ 读取返回字节 +
 * 嗅探类型 Content-Type + no-store；④ 未上传 404；⑤ 非法 UUID 400。
 */
class UserAvatarControllerTest {

    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private final UserAvatarService service = mock(UserAvatarService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new UserAvatarController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    /* ══════════════════════ 上传 ══════════════════════ */

    @Test
    void upload_multipartPutBindsAvatarPartAndReturnsMetadata() throws Exception {
        byte[] png = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        when(service.upload(eq(USER_ID), any()))
                .thenReturn(new UserAvatarResponse(ImageSignature.PNG, png.length, 1759900000000L));

        mockMvc.perform(multipart("/api/admin/iam/users/{id}/avatar", USER_ID)
                        .file(new MockMultipartFile("avatar", "avatar.png", "image/png", png)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contentType").value("image/png"))
                .andExpect(jsonPath("$.byteSize").value(png.length))
                .andExpect(jsonPath("$.updatedAtEpochMillis").value(1759900000000L));

        ArgumentCaptor<byte[]> captured = ArgumentCaptor.forClass(byte[].class);
        verify(service).upload(eq(USER_ID), captured.capture());
        assertThat(captured.getValue()).isEqualTo(png);
    }

    @Test
    void upload_missingPartYieldsBusiness400InsteadOfFrameworkError() throws Exception {
        when(service.upload(eq(USER_ID), isNull()))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "请选择要上传的头像文件。"));

        mockMvc.perform(multipart("/api/admin/iam/users/{id}/avatar", USER_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请选择要上传的头像文件。"));
    }

    /* ══════════════════════ 读取 ══════════════════════ */

    @Test
    void fetch_returnsBytesWithSniffedContentType() throws Exception {
        byte[] gif = "GIF89a".getBytes();
        when(service.find(USER_ID)).thenReturn(Optional.of(new UserAvatarRecord(
                ImageSignature.GIF, gif.length, gif, OffsetDateTime.parse("2026-10-08T10:00:00Z"))));

        mockMvc.perform(get("/api/admin/iam/users/{id}/avatar", USER_ID))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/gif"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(gif));
    }

    @Test
    void fetch_missingAvatarReturns404WithMessage() throws Exception {
        when(service.find(USER_ID)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/admin/iam/users/{id}/avatar", USER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("该用户还没有上传头像。"));
    }

    @Test
    void fetch_invalidUuidReturns400() throws Exception {
        mockMvc.perform(get("/api/admin/iam/users/{id}/avatar", "not-a-uuid"))
                .andExpect(status().isBadRequest());
    }
}