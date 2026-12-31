package cn.sec.hn.lqedu.iam;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 组织机构注册与组织级身份源应用凭据维护入口。
 *
 * <p>控制台只维护渠道默认 URL；组织通过本接口注册并填写自己的应用凭据。
 * 当前由 {@code /api/admin/**} 的后台管理员 Basic 认证保护，后续可替换为组织级令牌。</p>
 */
@RestController
@RequestMapping("/api/admin/iam/organizations")
public class OrganizationRegistrationController {

    private final OrganizationRegistrationService registrationService;

    public OrganizationRegistrationController(OrganizationRegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> register(
            @RequestBody OrganizationRegistrationService.OrganizationRequest request) {
        return registrationService.register(request);
    }

    @GetMapping("/{organization}/idps")
    public List<Map<String, Object>> idps(@PathVariable String organization) {
        return registrationService.listIdps(organization);
    }

    @PutMapping("/{organization}/idps/{type}")
    public Map<String, Object> upsertIdp(
            @PathVariable String organization,
            @PathVariable String type,
            @RequestBody OrganizationRegistrationService.IdpCredentialRequest request) {
        return registrationService.upsertIdp(organization, type, request);
    }

    @PostMapping("/{organization}/idps/CHAOXING/access-token")
    public Map<String, Object> fetchChaoxingAccessToken(@PathVariable String organization) {
        return registrationService.fetchChaoxingAccessToken(organization);
    }
}
