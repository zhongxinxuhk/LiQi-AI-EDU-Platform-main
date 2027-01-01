package cn.sec.hn.lqedu.academic;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 教务服务调用 IAM 内部身份真源校验客户端。
 *
 * <p>在教师邀请学生、学生接受邀请、班级码入班与教师审批通过前，
 * 强校验目标用户的机构域归属与单角色互斥合法性（禁止教职工/管理员入学生班）。</p>
 */
@Component
public class AcademicIamClient {

    public record EligibilityItem(
            UUID userId,
            boolean eligible,
            String currentRole,
            UUID currentOrgId,
            String reason
    ) {}

    private final boolean enabled;
    private final RestClient restClient;

    @Autowired
    public AcademicIamClient(
            @Value("${lqedu.iam.base-url:http://127.0.0.1:8081}") String iamBaseUrl,
            @Value("${lqedu.iam.enforce-student-check:true}") boolean enabled
    ) {
        this(RestClient.builder(), iamBaseUrl, enabled);
    }

    public AcademicIamClient(
            RestClient.Builder builder,
            String iamBaseUrl,
            boolean enabled
    ) {
        this.enabled = enabled;
        this.restClient = builder.baseUrl(iamBaseUrl).build();
    }

    public void assertStudentsEligible(UUID organizationId, List<UUID> userIds) {
        if (!enabled || organizationId == null || userIds == null || userIds.isEmpty()) {
            return;
        }
        try {
            List<EligibilityItem> items = restClient.post()
                    .uri("/internal/iam/members/verify-student-eligibility")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("organizationId", organizationId, "userIds", userIds))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (items == null) {
                return;
            }
            for (EligibilityItem item : items) {
                if (!item.eligible()) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            item.reason() != null && !item.reason().isBlank()
                                    ? item.reason()
                                    : "目标用户不符合本机构域学生入班资格（单角色互斥或跨机构拦截）。"
                    );
                }
            }
        } catch (ApiException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "IAM 学生入班资格核验失败：" + ex.getStatusCode());
        }
    }

    public void bindStudentIfUnassigned(UUID organizationId, UUID userId) {
        if (!enabled || organizationId == null || userId == null) {
            return;
        }
        try {
            restClient.post()
                    .uri("/internal/iam/members/bind-student-if-unassigned")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("organizationId", organizationId, "userId", userId))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 409) {
                throw new ApiException(HttpStatus.CONFLICT, "单角色互斥或跨机构冲突，无法绑定学生身份。");
            }
            throw new ApiException(HttpStatus.BAD_GATEWAY, "IAM 学生身份定型绑定失败：" + ex.getStatusCode());
        }
    }
}
