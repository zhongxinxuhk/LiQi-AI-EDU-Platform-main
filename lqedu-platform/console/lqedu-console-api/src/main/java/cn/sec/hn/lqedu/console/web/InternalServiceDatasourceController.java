package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.console.service.ServiceDatasourceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 服务间只读接口：IAM 启动时拉取当前运行期数据源分配。
 *
 * <p>该路径不属于控制台管理 API，由 {@code AuthFilter} 使用内部令牌单独校验。</p>
 */
@RestController
@RequestMapping("/api/internal/services")
public class InternalServiceDatasourceController {

    private final ServiceDatasourceService service;

    public InternalServiceDatasourceController(ServiceDatasourceService service) {
        this.service = service;
    }

    @GetMapping("/{code}/datasources")
    public Map<String, Object> runtimeAssignment(@PathVariable String code) {
        return service.runtimeAssignment(code);
    }
}