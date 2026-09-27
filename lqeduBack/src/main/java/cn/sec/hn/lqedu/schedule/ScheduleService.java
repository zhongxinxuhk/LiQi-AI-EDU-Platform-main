package cn.sec.hn.lqedu.schedule;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * 学生课表服务。
 *
 * <p>归属校验与偏好模块一致：后端只信任路径里的 {@code studentId}，
 * 由前端 BFF 用会话身份填充，因此学生之间无法互看课表。
 */
@Service
public class ScheduleService {

    /** 教学周次合法区间。表结构限制 {@code period} 为 1 - 12，周次上限取常见学期长度。 */
    private static final int MIN_WEEK = 1;
    private static final int MAX_WEEK = 30;

    /**
     * 本模块尚未接入的能力。
     *
     * <p>关键一条是<b>教学周历</b>：库中没有「学期起止日期」，因此无法推算「当前是第几教学周」。
     * 与其用 {@code LocalDate} 的 ISO 周次冒充教学周（那就是编数据），
     * 不如让周次参数保持可空 —— 不传即「全部周次」，由前端显式提供周次选择器。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "教学周历（学期起止日期）：未维护，无法推算「当前教学周」，周次默认「全部周次」，需手动选择；学期日历纳入第 5 期",
            "排课维护入口（教师 / 教务处录入时段）：后端写入能力与维护页未开放，第 5 期落地；当前课表按已有排课数据只读展示",
            "调停课与教室冲突检测：未接入，第 5 期落地"
    );

    private final ScheduleRepository repository;
    private final IamRepository iamRepository;

    public ScheduleService(ScheduleRepository repository, IamRepository iamRepository) {
        this.repository = repository;
        this.iamRepository = iamRepository;
    }

    /**
     * 查询学生课表。
     *
     * @param week 教学周；为 null 表示不按周过滤
     */
    public StudentScheduleResponse studentSchedule(UUID studentId, Integer week) {
        requireStudent(studentId);
        if (week != null && (week < MIN_WEEK || week > MAX_WEEK)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "教学周次需在 " + MIN_WEEK + " - " + MAX_WEEK + " 之间。");
        }
        List<ScheduleSlotResponse> slots = repository.listForStudent(studentId, week).stream()
                .map(ScheduleService::toResponse)
                .toList();
        return new StudentScheduleResponse(studentId, week, slots, NOT_INTEGRATED);
    }

    private static ScheduleSlotResponse toResponse(ScheduleSlotRecord record) {
        return new ScheduleSlotResponse(
                record.id(),
                record.courseId(),
                record.courseCode(),
                record.courseName(),
                record.classId(),
                record.className(),
                record.teacherId(),
                record.teacherName(),
                record.weekday(),
                record.period(),
                record.room(),
                record.startWeek(),
                record.endWeek());
    }

    /** 归属校验：目标用户必须存在且确实持有学生角色。 */
    private void requireStudent(UUID studentId) {
        if (studentId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少学生 ID。");
        }
        iamRepository.findUserById(studentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        if (!iamRepository.findRoles(studentId).contains(AuthRole.student)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该用户不是学生，无法查看课表。");
        }
    }
}
