package cn.sec.hn.lqedu.iam;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * 底座控制台下发的 IAM 数据源注册入口。受 /api/admin/** Basic 认证保护。
 */
@RestController
@RequestMapping("/api/admin/iam/datasources")
public class IamDatasourceAdminController {

    private final IamDatasourceProvisioner provisioner;

    public IamDatasourceAdminController(IamDatasourceProvisioner provisioner) {
        this.provisioner = provisioner;
    }

    @PutMapping
    public Map<String, Object> register(@RequestBody IamDatasourceProvisioner.Assignment assignment) {
        try {
            return provisioner.provision(assignment);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}