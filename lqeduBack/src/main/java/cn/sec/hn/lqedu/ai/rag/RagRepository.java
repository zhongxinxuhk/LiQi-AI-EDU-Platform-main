package cn.sec.hn.lqedu.ai.rag;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class RagRepository {
    private static final String KB_SELECT = """
            SELECT kb.id, kb.name, kb.scope, kb.course_id, kb.owner_id, kb.status,
                   (SELECT COUNT(*) FROM rag_document d WHERE d.kb_id = kb.id AND d.status = 'ACTIVE') AS document_count,
                   (SELECT COUNT(*) FROM rag_chunk c WHERE c.kb_id = kb.id) AS chunk_count
              FROM rag_knowledge_base kb
            """;

    private final JdbcTemplate jdbcTemplate;

    public RagRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 学生可见知识库（单条 SQL 下推，替代「全表 + 逐条授权查询」）：
     * PUBLIC 全量；COURSE 且存在学生 ACTIVE 班级授权；其余 scope 仅创建者本人可见。
     * 可见性口径与 {@code RagService#canStudentAccess} 一致，排序保持 created_at DESC。
     */
    public List<KnowledgeBaseRecord> listKnowledgeBasesForStudent(UUID studentId) {
        return jdbcTemplate.query(KB_SELECT + """
                 WHERE kb.status = 'ACTIVE'
                   AND (
                         kb.scope = 'PUBLIC'
                      OR (kb.scope = 'COURSE'
                          AND kb.course_id IS NOT NULL
                          AND EXISTS (
                              SELECT 1
                                FROM edu_course_class cc
                                JOIN edu_class cl ON cl.id = cc.class_id AND cl.status = 'ACTIVE'
                                JOIN edu_class_student st ON st.class_id = cl.id
                               WHERE cc.course_id = kb.course_id
                                 AND cc.status = 'ACTIVE'
                                 AND st.student_id = ?
                                 AND st.status = 'ACTIVE'
                          ))
                      OR (kb.scope NOT IN ('PUBLIC', 'COURSE') AND kb.owner_id = ?)
                   )
                 ORDER BY kb.created_at DESC
                """, this::mapKnowledgeBase, studentId, studentId);
    }

    /**
     * 教师可用知识库（单条 SQL 下推，替代「全表 + 逐条 teacherOwnsCourse」）：
     * 本人创建的在前、其任教课程下的在后，两段内部均按 created_at DESC。
     */
    public List<KnowledgeBaseRecord> listKnowledgeBasesForTeacher(UUID teacherId) {
        return jdbcTemplate.query(KB_SELECT + """
                 WHERE kb.owner_id = ?
                    OR (kb.course_id IS NOT NULL
                        AND EXISTS (
                            SELECT 1
                              FROM edu_course_teacher ct
                             WHERE ct.course_id = kb.course_id
                               AND ct.teacher_id = ?
                               AND ct.status = 'ACTIVE'
                        ))
                 ORDER BY CASE WHEN kb.owner_id = ? THEN 0 ELSE 1 END, kb.created_at DESC
                """, this::mapKnowledgeBase, teacherId, teacherId, teacherId);
    }

    public Optional<KnowledgeBaseRecord> findKnowledgeBaseById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject(KB_SELECT + """
                     WHERE kb.id = ?
                    """, this::mapKnowledgeBase, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    private KnowledgeBaseRecord mapKnowledgeBase(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new KnowledgeBaseRecord(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("scope"),
                rs.getObject("course_id", UUID.class),
                rs.getObject("owner_id", UUID.class),
                rs.getString("status"),
                rs.getLong("document_count"),
                rs.getLong("chunk_count")
        );
    }

    public KnowledgeBaseRecord createKnowledgeBase(KnowledgeBaseUpsertRequest request, UUID ownerId) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO rag_knowledge_base (id, name, scope, course_id, owner_id)
                VALUES (?, ?, ?, ?, ?)
                """, id, request.name().trim(), normalizeScope(request.scope()), request.courseId(), ownerId);
        return findKnowledgeBaseById(id).orElseThrow();
    }

    public void addDocument(UUID id, UUID kbId, String title, String content, int chunkCount, UUID createdBy) {
        jdbcTemplate.update("""
                INSERT INTO rag_document (id, kb_id, title, content, chunk_count, created_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, kbId, title.trim(), content, chunkCount, createdBy);
    }

    public void addChunk(UUID id, UUID documentId, UUID kbId, int index, String content) {
        jdbcTemplate.update("""
                INSERT INTO rag_chunk (id, document_id, kb_id, chunk_index, content)
                VALUES (?, ?, ?, ?, ?)
                """, id, documentId, kbId, index, content);
    }

    /** Mock 检索：词法命中计分。embedding 语义检索接入后替换为向量召回。 */
    public List<RagHit> searchChunks(UUID kbId, List<String> keywords, int topK) {
        StringBuilder sql = new StringBuilder("""
                SELECT d.title, c.content
                  FROM rag_chunk c
                  JOIN rag_document d ON d.id = c.document_id
                 WHERE c.kb_id = ?
                """);
        ArrayList<Object> args = new ArrayList<>();
        args.add(kbId);
        for (String keyword : keywords) {
            sql.append(" AND lower(c.content) LIKE ?");
            args.add("%" + keyword + "%");
        }
        sql.append(" ORDER BY c.chunk_index ASC LIMIT ?");
        args.add(topK);
        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> new RagHit(
                rs.getString("title"),
                rs.getString("content"),
                1
        ), args.toArray());
    }

    public static String normalizeScope(String value) {
        if (value == null || value.isBlank()) {
            return "COURSE";
        }
        return value.trim();
    }
}