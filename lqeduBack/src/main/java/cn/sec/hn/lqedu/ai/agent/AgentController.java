package cn.sec.hn.lqedu.ai.agent;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class AgentController {
    private final AgentService service;

    public AgentController(AgentService service) {
        this.service = service;
    }

    /* ── 教师维度 ── */

    @GetMapping("/teachers/{teacherId}/agent/flows")
    public List<AgentFlowRecord> listForTeacher(@PathVariable UUID teacherId) {
        return service.listForTeacher(teacherId);
    }

    @PostMapping("/teachers/{teacherId}/agent/flows")
    public AgentFlowRecord createFlow(
            @PathVariable UUID teacherId, @RequestBody AgentFlowUpsertRequest request) {
        return service.createFlow(teacherId, request);
    }

    @PostMapping("/teachers/{teacherId}/agent/flows/{flowId}/publish")
    public AgentFlowRecord publishFlow(@PathVariable UUID teacherId, @PathVariable UUID flowId) {
        return service.publishFlow(teacherId, flowId);
    }

    @PostMapping("/teachers/{teacherId}/agent/flows/{flowId}/archive")
    public AgentFlowRecord archiveFlow(@PathVariable UUID teacherId, @PathVariable UUID flowId) {
        return service.archiveFlow(teacherId, flowId);
    }

    /* ── 学生维度 ── */

    @GetMapping("/students/{studentId}/agent/flows")
    public List<AgentFlowRecord> listForStudent(@PathVariable UUID studentId) {
        return service.listForStudent(studentId);
    }

    @PostMapping("/students/{studentId}/agent/runs")
    public AgentRunResponse run(@PathVariable UUID studentId, @RequestBody AgentRunInput input) {
        return service.run(studentId, input);
    }

    @GetMapping("/students/{studentId}/agent/runs")
    public List<AgentRunResponse> listRuns(@PathVariable UUID studentId) {
        return service.listRunsForStudent(studentId);
    }

    @GetMapping("/students/{studentId}/agent/runs/{runId}")
    public AgentRunResponse getRun(@PathVariable UUID studentId, @PathVariable UUID runId) {
        return service.getRun(studentId, runId);
    }
}