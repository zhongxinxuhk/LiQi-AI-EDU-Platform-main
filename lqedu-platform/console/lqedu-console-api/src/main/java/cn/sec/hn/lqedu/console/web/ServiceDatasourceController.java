package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.console.service.ServiceDatasourceService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 服务项数据源分配。控制台维护注册信息，保存后异步推送目标服务建表自检。
 */
@RestController
@RequestMapping("/api/v1/services/{code}/datasources")
public class ServiceDatasourceController {

    private final ServiceDatasourceService service;

    public ServiceDatasourceController(ServiceDatasourceService service) {
        this.service = service;
    }

    @GetMapping
    public Map<String, Object> get(@PathVariable String code) {
        return service.get(code);
    }

    @PutMapping
    public Map<String, Object> save(@PathVariable String code,
                                    @RequestBody ServiceDatasourceService.AssignmentRequest request,
                                    HttpServletRequest http) {
        return service.save(code, request, http);
    }
}