package cn.sec.hn.lqedu.competition;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * 竞赛服务（第 4 期子束 2）。
 *
 * <p>本期为<b>学生只读</b>：列表返回全部竞赛（校级活动，无班级维度），
 * 排序与字段见仓库层。规则依据《第 4 期业务规则确认单》（按推荐）：
 * 个人 + 团队、报名自动通过、作品表建表备用、单轮评审、评审执行链路未接入。
 */
@Service
public class CompetitionService {

    /**
     * 本模块尚未接入的能力。
     *
     * <p>由后端声明、前端原样呈现（与考试 / 课表 / 学业档案同构）：报名与作品
     * 没有执行入口，页面不能把「可报名」当成「已能报名」。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "报名（个人 / 团队）与「立即报名」入口：未接入（无报名表单与接口），按钮置灰；报名流程后续期次落地",
            "作品提交、详情页与「查看详情」入口：未接入；作品表先建备用（本期不开放提交），按钮置灰",
            "单轮评审（评委打分 / 排名 / 获奖）与教师端、管理端竞赛管理界面：未接入；评审执行链路整体后续期次落地"
    );

    private final CompetitionRepository repository;
    private final IamRepository iamRepository;

    public CompetitionService(CompetitionRepository repository, IamRepository iamRepository) {
        this.repository = repository;
        this.iamRepository = iamRepository;
    }

    /** 查询学生的竞赛列表。 */
    public StudentCompetitionsResponse studentCompetitions(UUID studentId) {
        requireStudent(studentId);
        List<CompetitionItemResponse> competitions = repository.listAll().stream()
                .map(CompetitionService::toResponse)
                .toList();
        return new StudentCompetitionsResponse(studentId, competitions, NOT_INTEGRATED);
    }

    private static CompetitionItemResponse toResponse(CompetitionRecord record) {
        return new CompetitionItemResponse(
                record.id(),
                record.title(),
                record.description(),
                record.status().name(),
                record.minTeamSize(),
                record.maxTeamSize(),
                record.registerDeadline());
    }

    /** 归属校验：目标用户必须存在且确实持有学生角色。 */
    private void requireStudent(UUID studentId) {
        if (studentId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少学生 ID。");
        }
        iamRepository.findUserById(studentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        if (!iamRepository.findRoles(studentId).contains(AuthRole.student)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该用户不是学生，无法查看竞赛。");
        }
    }
}
