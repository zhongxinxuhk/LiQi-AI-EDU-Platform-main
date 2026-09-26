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
    private final JdbcTemplate jdbcTemplate;

    public RagRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<KnowledgeBaseRecord> listKnowledgeBases(UUID ownerId, UUID courseId) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        if (ownerId != null) {
            clauses.add("kb.owner_id = ?");
            args.add(ownerId);
        }
        if (courseId != null) {
            clauses.add("kb.course_id = ?");
            args.add(courseId);
        }
        String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
        return jdbcTemplate.query("""
                SELECT kb.id, kb.name, kb.scope, kb.course_id, kb.owner_id, kb.status,
                       (SELECT COUNT(*) FROM rag_document d WHERE d.kb_id = kb.id AND d.status = 'ACTIVE') AS document_count,
                       (SELECT COUNT(*) FROM rag_chunk c WHERE c.kb_id = kb.id) AS chunk_count
                  FROM rag_knowledge_base kb
                """ + where + """
                 ORDER BY kb.created_at DESC
                """, (rs, rowNum) -> new KnowledgeBaseRecord(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("scope"),
                rs.getObject("course_id", UUID.class),
                rs.getObject("owner_id", UUID.class),
                rs.getString("status"),
                rs.getLong("document_count"),
                rs.getLong("chunk_count")
        ), args.toArray());
    }

    public Optional<KnowledgeBaseRecord> findKnowledgeBaseById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT kb.id, kb.name, kb.scope, kb.course_id, kb.owner_id, kb.status,
                           (SELECT COUNT(*) FROM rag_document d WHERE d.kb_id = kb.id AND d.status = 'ACTIVE') AS document_count,
                           (SELECT COUNT(*) FROM rag_chunk c WHERE c.kb_id = kb.id) AS chunk_count
                      FROM rag_knowledge_base kb
                     WHERE kb.id = ?
                    """, (rs, rowNum) -> new KnowledgeBaseRecord(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getString("scope"),
                    rs.getObject("course_id", UUID.class),
                    rs.getObject("owner_id", UUID.class),
                    rs.getString("status"),
                    rs.getLong("document_count"),
                    rs.getLong("chunk_count")
            ), id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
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