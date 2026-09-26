package cn.sec.hn.lqedu.ai.agent;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AgentService {
    private final AgentRepository repository;
    private final CourseRepository courseRepository;
    private final CourseCurriculumRepository curriculumRepository;

    public AgentService(AgentRepository repository,
                        CourseRepository courseRepository,
                        CourseCurriculumRepository curriculumRepository) {
        this.repository = repository;
        this.courseRepository = courseRepository;
        this.curriculumRepository = curriculumRepository;
    }

    /* ── 教师维度：流程定义 ── */

    public List<AgentFlowRecord> listForTeacher(UUID teacherId) {
        requireTeacherId(teacherId);
        List<AgentFlowRecord> own = repository.listFlows(teacherId);
        List<AgentFlowRecord> courseFlows = repository.listFlows(null).stream()
                .filter(flow -> flow.courseId() != null && courseRepository.teacherOwnsCourse(flow.courseId(), teacherId))
                .toList();
        return java.util.stream.Stream.concat(own.stream(), courseFlows.stream())
                .distinct()
                .toList();
    }

    public AgentFlowRecord createFlow(UUID teacherId, AgentFlowUpsertRequest request) {
        requireTitle(request);
        if (request.courseId() != null && !courseRepository.teacherOwnsCourse(request.courseId(), teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能为本人课程创建流程。");
        }
        return repository.createFlow(request, teacherId);
    }

    public AgentFlowRecord publishFlow(UUID teacherId, UUID flowId) {
        AgentFlowRecord flow = ensureFlowPermission(teacherId, flowId);
        if (!"DRAFT".equals(flow.status())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "仅草稿状态可发布。");
        }
        return repository.updateFlowStatus(flowId, "PUBLISHED").orElse(flow);
    }

    public AgentFlowRecord archiveFlow(UUID teacherId, UUID flowId) {
        ensureFlowPermission(teacherId, flowId);
        return repository.updateFlowStatus(flowId, "ARCHIVED")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "流程不存在。"));
    }

    /* ── 学生维度：运行（Mock 编排） ── */

    public List<AgentFlowRecord> listForStudent(UUID studentId) {
        requireNotNull(studentId, "学生不能为空。");
        return repository.listFlows(null).stream()
                .filter(flow -> "PUBLISHED".equals(flow.status()))
                .filter(flow -> flow.courseId() == null
                        || curriculumRepository.studentAuthorizedForCourse(studentId, flow.courseId()))
                .toList();
    }

    /**
     * Mock 编排执行：按 definition 中的节点顺序串行“执行”并产出轨迹。
     * 真实环境接入 LangGraph/自研编排引擎后替换。
     */
    @Transactional
    public AgentRunResponse run(UUID studentId, AgentRunInput input) {
        requireNotNull(studentId, "学生不能为空。");
        if (input == null || input.flowId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "流程不能为空。");
        }
        AgentFlowRecord flow = repository.findFlowById(input.flowId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "流程不存在。"));
        if (!"PUBLISHED".equals(flow.status())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "该流程未发布。");
        }
        if (flow.courseId() != null && !curriculumRepository.studentAuthorizedForCourse(studentId, flow.courseId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "该课程未对您开放。");
        }
        UUID runId = UUID.randomUUID();
        repository.createRun(runId, flow.id(), studentId, input.input());
        try {
            String output = mockExecute(flow, input.input());
            return repository.finishRun(runId, "SUCCEEDED", output, null);
        } catch (Exception exception) {
            return repository.finishRun(runId, "FAILED", null, exception.getMessage());
        }
    }

    public AgentRunResponse getRun(UUID studentId, UUID runId) {
        AgentRunResponse run = repository.findRunById(runId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "运行记录不存在。"));
        if (!studentId.equals(run.userId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无权查看该运行记录。");
        }
        return run;
    }

    public List<AgentRunResponse> listRunsForStudent(UUID studentId) {
        requireNotNull(studentId, "学生不能为空。");
        return repository.listRunsByUser(studentId, 50);
    }

    private String mockExecute(AgentFlowRecord flow, String input) {
        List<String> nodes = parseNodes(flow.definition());
        StringBuilder output = new StringBuilder("（Mock 编排）流程「" + flow.name() + "」执行轨迹：\n");
        for (int i = 0; i < nodes.size(); i++) {
            output.append(i + 1).append(". 节点「").append(nodes.get(i)).append("」执行完成\n");
        }
        output.append("输入：").append(input == null || input.isBlank() ? "（空）" : input);
        output.append("\n接入自研编排引擎后将返回真实执行结果。");
        return output.toString();
    }

    private List<String> parseNodes(String definition) {
        if (definition == null || definition.isBlank()) {
            return List.of("开始", "结束");
        }
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            var json = mapper.readTree(definition);
            var nodes = json.get("nodes");
            if (nodes != null && nodes.isArray()) {
                List<String> names = new java.util.ArrayList<>();
                nodes.forEach(node -> names.add(node.asText()));
                if (!names.isEmpty()) {
                    return names;
                }
            }
        } catch (Exception ignored) {
            /* 非法 JSON 退回默认节点 */
        }
        return List.of("开始", "结束");
    }

    /* ── 校验辅助 ── */

    private AgentFlowRecord ensureFlowPermission(UUID teacherId, UUID flowId) {
        AgentFlowRecord flow = repository.findFlowById(flowId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "流程不存在。"));
        boolean owner = teacherId.equals(flow.createdBy());
        boolean courseTeacher = flow.courseId() != null && courseRepository.teacherOwnsCourse(flow.courseId(), teacherId);
        if (!owner && !courseTeacher) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无权管理该流程。");
        }
        return flow;
    }

    private static void requireTitle(AgentFlowUpsertRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "流程名称不能为空。");
        }
    }

    private static void requireTeacherId(UUID teacherId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师不能为空。");
        }
    }

    private static void requireNotNull(UUID value, String message) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }
}