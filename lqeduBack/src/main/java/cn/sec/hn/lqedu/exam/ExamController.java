package cn.sec.hn.lqedu.exam;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 学生考试接口（第 4 期子束 1）。
 *
 * <p>路径与仓库其它学生维度接口一致（{@code /api/admin/students/{studentId}/...}），
 * 由前端 BFF 用会话身份填充 {@code studentId}，学生之间无法互看考试。
 */
@RestController
@RequestMapping("/api/admin")
@RequireSelfOrAdmin("studentId")
public class ExamController {

    private final ExamService service;

    public ExamController(ExamService service) {
        this.service = service;
    }

    @GetMapping("/students/{studentId}/exams")
    public StudentExamsResponse studentExams(@PathVariable UUID studentId) {
        return service.studentExams(studentId);
    }
}
