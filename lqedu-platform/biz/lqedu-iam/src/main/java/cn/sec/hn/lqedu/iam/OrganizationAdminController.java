package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.OrganizationSnapshot;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 控制台组织/身份源快照的管理入口 [TD-7.4.2]。
 *
 * <p>由 {@code SecurityConfig} 的 {@code /api/admin/**} 规则保护，使用 Basic
 * 认证；生产环境应叠加 HTTPS/mTLS。</p>
 */
@RestController
@RequestMapping("/api/admin/iam/organizations")
public class OrganizationAdminController {

    private final OrganizationSnapshotService organizationSnapshotService;

    public OrganizationAdminController(OrganizationSnapshotService organizationSnapshotService) {
        this.organizationSnapshotService = organizationSnapshotService;
    }

    @PutMapping
    public OrganizationSnapshotService.SyncResult replace(
            @RequestBody OrganizationSnapshot snapshot) {
        return organizationSnapshotService.replace(snapshot);
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return organizationSnapshotService.list();
    }
}