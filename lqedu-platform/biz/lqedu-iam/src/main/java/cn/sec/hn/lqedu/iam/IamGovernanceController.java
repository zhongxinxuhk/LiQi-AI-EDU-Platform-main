package cn.sec.hn.lqedu.iam;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/iam")
public class IamGovernanceController {

    private final IamGovernanceService governanceService;

    public IamGovernanceController(IamGovernanceService governanceService) {
        this.governanceService = governanceService;
    }

    @GetMapping("/roles")
    public List<IamGovernanceService.RoleSummaryResponse> listRoles() {
        return governanceService.listRoleSummaries();
    }

    @PostMapping("/users/batch-import")
    public IamGovernanceService.BatchImportUsersResponse batchImportUsers(
            @RequestBody IamGovernanceService.BatchImportUsersRequest request
    ) {
        return governanceService.batchImportUsers(request);
    }

    @GetMapping("/security-policy")
    public IamGovernanceService.SecurityPolicyResponse getSecurityPolicy() {
        return governanceService.getSecurityPolicy();
    }

    @PutMapping("/security-policy")
    public IamGovernanceService.SecurityPolicyResponse updateSecurityPolicy(
            @RequestBody IamGovernanceService.SecurityPolicyRequest request
    ) {
        return governanceService.updateSecurityPolicy(request);
    }

    @GetMapping("/lockouts")
    public List<IamGovernanceService.LockoutItemResponse> listLockouts() {
        return governanceService.listLockouts();
    }

    @PostMapping("/lockouts/{username}/unlock")
    public ResponseEntity<Map<String, Object>> unlockAccount(@PathVariable String username) {
        governanceService.unlockAccount(username);
        return ResponseEntity.ok(Map.of("unlocked", true, "username", username));
    }
}
