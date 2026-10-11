package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

/**
 * 头像上传 / 读取接口（BFF 用管理端凭据调用，userId 由前端 BFF 用会话身份填充）。
 *
 * <p>挂在 {@code /api/admin/iam/users/{id}/avatar} 下，与 two-factor 等既有用户子资源同构；
 * 前端侧对外的路径是 {@code /api/auth/avatar/**} —— 上传由 BFF 注入当前会话 userId、
 * 读取由 BFF 校验「本人或管理员」后转发，学生无法通过改 URL 读取他人头像。
 *
 * <p>multipart 尺寸上限在 application.properties（2MB 文件 / 3MB 请求）；
 * 直连后端超限由 {@link ApiExceptionHandler} 映射为 400，不会落成 500。
 */
@RestController
@RequestMapping("/api/admin/iam/users")
@RequireSelfOrAdmin("userId")
public class UserAvatarController {

    private final UserAvatarService service;

    public UserAvatarController(UserAvatarService service) {
        this.service = service;
    }

    @PostMapping(path = "/{userId}/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserAvatarResponse upload(
            @PathVariable UUID userId,
            @RequestParam(name = "avatar", required = false) MultipartFile avatar
    ) throws IOException {
        return service.upload(userId, avatar == null ? null : avatar.getBytes());
    }

    /**
     * 按用户读取头像字节。
     *
     * <p>{@code Cache-Control: no-store}：字节是用户上传内容，对外的缓存策略由 BFF 决定，
     * 后端这一跳不缓存；{@code nosniff} 由前端 BFF 的基线响应头统一补。
     */
    @GetMapping("/{userId}/avatar")
    public ResponseEntity<byte[]> fetch(@PathVariable UUID userId) {
        UserAvatarRecord avatar = service.find(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "该用户还没有上传头像。"));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(avatar.contentType()))
                .contentLength(avatar.content().length)
                .header("Cache-Control", "no-store")
                .body(avatar.content());
    }
}
