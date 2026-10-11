package cn.sec.hn.lqedu.resource;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 存储接口（管理端，只读，第 7 期子束 1）。
 *
 * <p>鉴权沿用现有约定，由前端 BFF 层统一施加 {@code requireRole("admin")}。
 */
@RestController
@RequestMapping("/api/admin/resources/storage")
@RequireAnyRole("admin")
public class StorageController {

    private final StorageService service;

    public StorageController(StorageService service) {
        this.service = service;
    }

    @GetMapping
    public StorageOverviewResponse overview() {
        return service.overview();
    }
}
