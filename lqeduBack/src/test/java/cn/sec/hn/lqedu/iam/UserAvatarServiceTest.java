package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 头像服务单元测试（P2）。
 *
 * <p>真实 SQL / 约束语义由 {@link UserAvatarDbIT} 用嵌入式 PG 覆盖；这里测服务层分支：
 * 用户存在性、空文件 / 超限 / 非图片三类拒绝、嗅探结果落库（与客户端声明无关，
 * 因为服务签名里根本没有「声明类型」这个输入）、以及响应元数据。
 */
@ExtendWith(MockitoExtension.class)
class UserAvatarServiceTest {

    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Mock
    private UserAvatarRepository repository;

    @Mock
    private IamRepository iamRepository;

    @InjectMocks
    private UserAvatarService service;

    /* ══════════════════════ 校验拒绝 ══════════════════════ */

    @Test
    void upload_rejectsUnknownUserBeforeTouchingBytes() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.empty());

        ApiException exception = catchThrowableOfType(
                () -> service.upload(USER_ID, jpegBytes()), ApiException.class);

        assertThat(exception.status()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exception.getMessage()).isEqualTo("用户不存在。");
        verify(repository, never()).upsert(any(), any(), any());
    }

    @Test
    void upload_rejectsNullAndEmptyContent() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));

        ApiException nullContent = catchThrowableOfType(
                () -> service.upload(USER_ID, null), ApiException.class);
        ApiException emptyContent = catchThrowableOfType(
                () -> service.upload(USER_ID, new byte[0]), ApiException.class);

        assertThat(nullContent.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(nullContent.getMessage()).isEqualTo("请选择要上传的头像文件。");
        assertThat(emptyContent.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).upsert(any(), any(), any());
    }

    @Test
    void upload_rejectsOversizedContent() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        byte[] oversized = new byte[UserAvatarService.MAX_AVATAR_BYTES + 1];
        System.arraycopy(jpegBytes(), 0, oversized, 0, 3);

        ApiException exception = catchThrowableOfType(
                () -> service.upload(USER_ID, oversized), ApiException.class);

        assertThat(exception.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getMessage()).isEqualTo("头像文件不能超过 2MB。");
        verify(repository, never()).upsert(any(), any(), any());
    }

    @Test
    void upload_rejectsNonImageBytes() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));

        ApiException exception = catchThrowableOfType(
                () -> service.upload(USER_ID, "not an image".getBytes()), ApiException.class);

        assertThat(exception.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getMessage()).isEqualTo("头像仅支持 JPG、PNG、WebP 或 GIF。");
        verify(repository, never()).upsert(any(), any(), any());
    }

    /* ══════════════════════ 成功路径 ══════════════════════ */

    @Test
    void upload_storesSniffedTypeAndReturnsMetadata() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        OffsetDateTime updatedAt = OffsetDateTime.parse("2026-10-08T10:00:00Z");
        when(repository.upsert(eq(USER_ID), eq(ImageSignature.PNG), any())).thenReturn(updatedAt);
        byte[] png = pngBytes();

        UserAvatarResponse response = service.upload(USER_ID, png);

        assertThat(response.contentType()).isEqualTo(ImageSignature.PNG);
        assertThat(response.byteSize()).isEqualTo(png.length);
        assertThat(response.updatedAtEpochMillis()).isEqualTo(updatedAt.toInstant().toEpochMilli());

        ArgumentCaptor<byte[]> stored = ArgumentCaptor.forClass(byte[].class);
        verify(repository).upsert(eq(USER_ID), eq(ImageSignature.PNG), stored.capture());
        assertThat(stored.getValue()).isEqualTo(png);
    }

    @Test
    void find_readsSnapshotWithoutUserLookup() {
        UserAvatarRecord record = new UserAvatarRecord(ImageSignature.GIF, 3, gifBytes(), OffsetDateTime.now());
        when(repository.find(USER_ID)).thenReturn(Optional.of(record));

        Optional<UserAvatarRecord> found = service.find(USER_ID);

        assertThat(found).contains(record);
        verify(iamRepository, never()).findUserById(any());
    }

    @Test
    void upload_rejectsNullUserId() {
        ApiException exception = catchThrowableOfType(
                () -> service.upload(null, jpegBytes()), ApiException.class);

        assertThat(exception.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getMessage()).isEqualTo("缺少用户 ID。");
        verify(repository, never()).upsert(any(), any(), isNull());
    }

    /* ══════════════════════ 工具 ══════════════════════ */

    private static UserRecord user() {
        return new UserRecord(USER_ID, "stu-avatar", null, null, null, null,
                null, null, null, null, null, null, "ACTIVE");
    }

    private static byte[] jpegBytes() {
        return new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00};
    }

    private static byte[] pngBytes() {
        return new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01};
    }

    private static byte[] gifBytes() {
        return "GIF89a".getBytes();
    }
}