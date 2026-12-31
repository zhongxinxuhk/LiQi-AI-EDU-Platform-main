package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

/**
 * 实训服务调用教务服务核验学生选课/入班归属客户端。
 */
@Component
public class LabAcademicClient {

    private final boolean enforceEnrollment;
    private final RestClient restClient;

    public LabAcademicClient(
            @Value("${lqedu.lab.academic-url:${LQEDU_ACADEMIC_BASE_URL:http://127.0.0.1:8082}}") String academicBaseUrl,
            @Value("${lqedu.lab.enforce-enrollment:false}") boolean enforceEnrollment
    ) {
        this.enforceEnrollment = enforceEnrollment;
        this.restClient = RestClient.builder().baseUrl(academicBaseUrl).build();
    }

    public void assertStudentCanAccessCourse(UUID userId, String courseCode) {
        if (!enforceEnrollment || userId == null || courseCode == null || courseCode.isBlank()) {
            return;
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> resp = restClient.get()
                    .uri("/api/admin/academic/students/{studentId}/can-access-course?courseCode={code}", userId, courseCode)
                    .retrieve()
                    .body(Map.class);
            boolean authorized = resp != null && Boolean.TRUE.equals(resp.get("authorized"));
            if (!authorized) {
                throw new ApiException(HttpStatus.FORBIDDEN,
                        "您尚未加入课程「" + courseCode + "」对应的教学班级，无法启动该实训环境。");
            }
        } catch (ApiException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "教务选课资格核验失败：" + ex.getMessage());
        }
    }
}
