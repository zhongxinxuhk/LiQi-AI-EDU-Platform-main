package cn.sec.hn.lqedu.iam;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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
    private final IamUserDataSource userDataSource;

    public IamDatasourceAdminController(IamDatasourceProvisioner provisioner,
                                        IamUserDataSource userDataSource) {
        this.provisioner = provisioner;
        this.userDataSource = userDataSource;
    }

    @PutMapping
    public Map<String, Object> register(@RequestBody IamDatasourceProvisioner.Assignment assignment) {
        try {
            return provisioner.provision(assignment);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @GetMapping("/runtime")
    public Map<String, Object> runtime() {
        return userDataSource.status();
    }

    @PostMapping("/self-check")
    public Map<String, Object> selfCheck() {
        return userDataSource.selfCheck();
    }

    @DeleteMapping
    public Map<String, Object> reset() {
        userDataSource.resetToDefault();
        return userDataSource.status();
    }
}