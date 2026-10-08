package cn.sec.hn.lqedu.iam;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * 头像服务（P2 收口）：上传校验（尺寸 + 魔数嗅探）与读取。
 *
 * <p>为什么把头像从「前端写 public/uploads」挪到后端库：
 * <ul>
 *   <li>Serverless / 容器重建即丢文件、多实例不共享 —— 头像与账号资料一样属于持久数据；</li>
 *   <li>旧实现只校验客户端声明的 MIME（可伪造），现在以字节魔数为准并落库真实类型；</li>
 *   <li>BFF 侧保留同口径校验（快速失败 + 中文提示），但后端不假定调用方已校验 ——
 *       BFF 只是本仓库的调用方，直连管理端凭据的调用同样要守住约束。</li>
 * </ul>
 *
 * <p>上传是「整体覆盖」的单行 upsert，天然幂等；响应里的写入时间即缓存版号来源。
 */
@Service
public class UserAvatarService {

    /** 与前端 BFF / i18n「头像文件不能超过 2MB」同口径。 */
    public static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;

    private final UserAvatarRepository repository;
    private final IamRepository iamRepository;

    public UserAvatarService(UserAvatarRepository repository, IamRepository iamRepository) {
        this.repository = repository;
        this.iamRepository = iamRepository;
    }

    /** 上传（或替换）头像：校验通过后整体覆盖，返回元数据。 */
    @Transactional
    public UserAvatarResponse upload(UUID userId, byte[] content) {
        requireUser(userId);
        if (content == null || content.length == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请选择要上传的头像文件。");
        }
        if (content.length > MAX_AVATAR_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "头像文件不能超过 2MB。");
        }
        String contentType = ImageSignature.sniffContentType(content);
        if (contentType == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "头像仅支持 JPG、PNG、WebP 或 GIF。");
        }
        OffsetDateTime updatedAt = repository.upsert(userId, contentType, content);
        return new UserAvatarResponse(contentType, content.length, updatedAt.toInstant().toEpochMilli());
    }

    /** 读取头像；从未上传过时为空（由控制器映射 404）。 */
    public Optional<UserAvatarRecord> find(UUID userId) {
        return repository.find(userId);
    }

    private void requireUser(UUID userId) {
        if (userId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少用户 ID。");
        }
        iamRepository.findUserById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
    }
}