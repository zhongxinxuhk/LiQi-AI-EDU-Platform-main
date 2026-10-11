package cn.sec.hn.lqedu.compliance;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 等保合规接口（管理端，第 5 期，只读）。
 *
 * <p>鉴权沿用现有约定，由前端 BFF 层统一施加 {@code requireRole("admin")}。
 */
@RestController
@RequestMapping("/api/admin/compliance")
@RequireAnyRole("admin")
public class ComplianceController {
    private final ComplianceService service;

    public ComplianceController(ComplianceService service) {
        this.service = service;
    }

    @GetMapping("/items")
    public ComplianceListResponse items() {
        return service.list();
    }

    @GetMapping("/summary")
    public ComplianceSummaryResponse summary() {
        return service.summary();
    }
}
