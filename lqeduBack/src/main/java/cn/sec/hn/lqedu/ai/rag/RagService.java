package cn.sec.hn.lqedu.ai.rag;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class RagService {
    private static final int CHUNK_SIZE = 400;

    private final RagRepository repository;
    private final CourseRepository courseRepository;
    private final CourseCurriculumRepository curriculumRepository;

    public RagService(RagRepository repository,
                      CourseRepository courseRepository,
                      CourseCurriculumRepository curriculumRepository) {
        this.repository = repository;
        this.courseRepository = courseRepository;
        this.curriculumRepository = curriculumRepository;
    }

    /* ── 教师/管理维度 ── */

    public List<KnowledgeBaseRecord> listForTeacher(UUID teacherId) {
        requireNotNull(teacherId, "教师不能为空。");
        List<KnowledgeBaseRecord> own = repository.listKnowledgeBases(teacherId, null);
        List<KnowledgeBaseRecord> teacherCourses = new ArrayList<>();
        for (KnowledgeBaseRecord kb : repository.listKnowledgeBases(null, null)) {
            if (kb.courseId() != null && courseRepository.teacherOwnsCourse(kb.courseId(), teacherId)
                    && own.stream().noneMatch(item -> item.id().equals(kb.id()))) {
                teacherCourses.add(kb);
            }
        }
        own.addAll(teacherCourses);
        return own;
    }

    public KnowledgeBaseRecord createKnowledgeBase(
            UUID teacherId, KnowledgeBaseUpsertRequest request) {
        requireName(request);
        String scope = RagRepository.normalizeScope(request.scope());
        if ("COURSE".equals(scope) && request.courseId() != null
                && !courseRepository.teacherOwnsCourse(request.courseId(), teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能为本人课程创建知识库。");
        }
        return repository.createKnowledgeBase(request, teacherId);
    }

    @Transactional
    public int addDocument(UUID teacherId, UUID kbId, DocumentUpsertRequest request) {
        ensureOwnerOrTeacher(teacherId, kbId);
        if (request == null || request.content() == null || request.content().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "文档内容不能为空。");
        }
        String title = request.title() == null || request.title().isBlank() ? "未命名文档" : request.title();
        List<String> chunks = splitChunks(request.content());
        UUID documentId = UUID.randomUUID();
        repository.addDocument(documentId, kbId, title, request.content(), chunks.size(), teacherId);
        for (int i = 0; i < chunks.size(); i++) {
            // 向量化预留：真实环境在入库时调用 Embedding 服务生成向量并写入 embedding_ref
            repository.addChunk(UUID.randomUUID(), documentId, kbId, i, chunks.get(i));
        }
        return chunks.size();
    }

    /* ── 学生维度 ── */

    public List<KnowledgeBaseRecord> listForStudent(UUID studentId) {
        requireNotNull(studentId, "学生不能为空。");
        List<KnowledgeBaseRecord> visible = new ArrayList<>();
        for (KnowledgeBaseRecord kb : repository.listKnowledgeBases(null, null)) {
            if ("ACTIVE".equals(kb.status()) && canStudentAccess(studentId, kb)) {
                visible.add(kb);
            }
        }
        return visible;
    }

    public RagQueryResponse query(UUID studentId, UUID kbId, QueryRequest request) {
        requireNotNull(studentId, "学生不能为空。");
        KnowledgeBaseRecord kb = requireKnowledgeBase(kbId);
        if (!canStudentAccess(studentId, kb)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "该知识库未对您开放。");
        }
        String question = request == null || request.question() == null ? "" : request.question().trim();
        if (question.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "问题不能为空。");
        }
        int topK = Math.min(Math.max(request.topK() == null ? 3 : request.topK(), 1), 10);
        List<RagHit> hits = repository.searchChunks(kbId, extractKeywords(question), topK);
        String answer = hits.isEmpty()
                ? "（Mock 检索）未在知识库中找到相关内容。语义检索接入 Embedding 后召回效果会更好。"
                : "（Mock 检索）找到 " + hits.size() + " 条相关内容，摘要如下：\n"
                        + String.join("\n", hits.stream().map(hit -> "· " + hit.content()).toList());
        return new RagQueryResponse(answer, hits);
    }

    /* ── 权限与辅助 ── */

    private boolean canStudentAccess(UUID studentId, KnowledgeBaseRecord kb) {
        return switch (kb.scope()) {
            case "PUBLIC" -> true;
            case "COURSE" -> kb.courseId() != null
                    && curriculumRepository.studentAuthorizedForCourse(studentId, kb.courseId());
            default -> kb.ownerId() != null && kb.ownerId().equals(studentId);
        };
    }

    private void ensureOwnerOrTeacher(UUID teacherId, UUID kbId) {
        KnowledgeBaseRecord kb = requireKnowledgeBase(kbId);
        boolean owner = kb.ownerId() != null && kb.ownerId().equals(teacherId);
        boolean courseTeacher = kb.courseId() != null && courseRepository.teacherOwnsCourse(kb.courseId(), teacherId);
        if (!owner && !courseTeacher) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无权管理该知识库。");
        }
    }

    private KnowledgeBaseRecord requireKnowledgeBase(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "知识库不能为空。");
        }
        return repository.findKnowledgeBaseById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "知识库不存在。"));
    }

    /** Mock 关键词抽取；语义检索接入后由重排序模型处理。 */
    private List<String> extractKeywords(String question) {
        List<String> keywords = new ArrayList<>();
        for (String token : question.split("[\\s，。！？、,.!?]+")) {
            String word = token.trim();
            if (word.length() >= 2 && !word.isBlank()) {
                keywords.add(word.toLowerCase());
                if (keywords.size() >= 5) {
                    break;
                }
            }
        }
        return keywords.isEmpty() ? List.of(" ") : keywords;
    }

    static List<String> splitChunks(String content) {
        List<String> chunks = new ArrayList<>();
        String text = content.strip();
        if (text.isEmpty()) {
            return chunks;
        }
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + CHUNK_SIZE, text.length());
            chunks.add(text.substring(start, end));
            start = end;
        }
        return chunks;
    }

    private static void requireName(KnowledgeBaseUpsertRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "知识库名称不能为空。");
        }
    }

    private static void requireNotNull(UUID value, String message) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }
}