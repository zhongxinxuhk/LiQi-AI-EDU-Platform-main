package cn.sec.hn.lqedu.preference;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 学生偏好接口。
 *
 * <p>路径遵循仓库既有约定：管理端统一挂 {@code /api/admin}，
 * 学生维度用 {@code students/{studentId}} 前缀（与
 * {@code /api/admin/students/{studentId}/courses}、{@code .../notifications} 一致），
 * 由前端 BFF 用会话身份填充 {@code studentId}。
 */
@RestController
@RequestMapping("/api/admin")
@RequireSelfOrAdmin("studentId")
public class PreferenceController {

    private final PreferenceService service;

    public PreferenceController(PreferenceService service) {
        this.service = service;
    }

    @GetMapping("/students/{studentId}/preferences")
    public PreferenceResponse getPreferences(@PathVariable UUID studentId) {
        return service.getPreferences(studentId);
    }

    @PutMapping("/students/{studentId}/preferences")
    public PreferenceResponse updatePreferences(
            @PathVariable UUID studentId,
            @RequestBody(required = false) PreferenceUpdateRequest request) {
        return service.updatePreferences(studentId, request == null ? null : request.preferences());
    }
}
