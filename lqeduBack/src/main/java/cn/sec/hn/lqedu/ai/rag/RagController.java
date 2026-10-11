package cn.sec.hn.lqedu.ai.rag;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class RagController {
    private final RagService service;

    public RagController(RagService service) {
        this.service = service;
    }

    /* ── 教师维度 ── */

    @GetMapping("/teachers/{teacherId}/rag/bases")
    @RequireSelfOrAdmin("teacherId")
    public List<KnowledgeBaseRecord> listForTeacher(@PathVariable UUID teacherId) {
        return service.listForTeacher(teacherId);
    }

    @PostMapping("/teachers/{teacherId}/rag/bases")
    @RequireSelfOrAdmin("teacherId")
    public KnowledgeBaseRecord createKnowledgeBase(
            @PathVariable UUID teacherId, @RequestBody KnowledgeBaseUpsertRequest request) {
        return service.createKnowledgeBase(teacherId, request);
    }

    @PostMapping("/teachers/{teacherId}/rag/bases/{baseId}/documents")
    @RequireSelfOrAdmin("teacherId")
    public Map<String, Integer> addDocument(
            @PathVariable UUID teacherId,
            @PathVariable UUID baseId,
            @RequestBody DocumentUpsertRequest request
    ) {
        int chunks = service.addDocument(teacherId, baseId, request);
        return Map.of("chunkCount", chunks);
    }

    /* ── 学生维度 ── */

    @GetMapping("/students/{studentId}/rag/bases")
    @RequireSelfOrAdmin("studentId")
    public List<KnowledgeBaseRecord> listForStudent(@PathVariable UUID studentId) {
        return service.listForStudent(studentId);
    }

    @PostMapping("/students/{studentId}/rag/bases/{baseId}/query")
    @RequireSelfOrAdmin("studentId")
    public RagQueryResponse query(
            @PathVariable UUID studentId,
            @PathVariable UUID baseId,
            @RequestBody QueryRequest request
    ) {
        return service.query(studentId, baseId, request);
    }
}
