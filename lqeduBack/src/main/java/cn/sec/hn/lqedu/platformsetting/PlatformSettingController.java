package cn.sec.hn.lqedu.platformsetting;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台设置接口（管理端，第 5 期第 4 子束）。
 *
 * <p>鉴权沿用现有约定，由前端 BFF 层统一施加 {@code requireRole("admin")}。
 * 页面只有一个「保存设置」按钮，因此读写都以四组全量为单位。
 */
@RestController
@RequestMapping("/api/admin/platform-settings")
@RequireAnyRole("admin")
public class PlatformSettingController {
    private final PlatformSettingService service;

    public PlatformSettingController(PlatformSettingService service) {
        this.service = service;
    }

    @GetMapping
    public PlatformSettingsResponse get() {
        return service.get();
    }

    @PutMapping
    public PlatformSettingsResponse update(@RequestBody(required = false) PlatformSettingsRequest request) {
        return service.update(request);
    }
}
