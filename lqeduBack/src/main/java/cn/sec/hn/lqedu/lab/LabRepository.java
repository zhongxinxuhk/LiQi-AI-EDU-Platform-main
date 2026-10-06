package cn.sec.hn.lqedu.lab;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class LabRepository {
    private final JdbcTemplate jdbcTemplate;

    public LabRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /* ── 镜像 ── */

    public List<LabImageRecord> listImages() {
        return jdbcTemplate.query("""
                SELECT id, name, tag, framework, docker_ref, description, status, created_by, created_at, updated_at
                  FROM edu_lab_image
                 ORDER BY updated_at DESC
                """, this::mapImage);
    }

    public Optional<LabImageRecord> findImageById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT id, name, tag, framework, docker_ref, description, status, created_by, created_at, updated_at
                      FROM edu_lab_image
                     WHERE id = ?
                    """, this::mapImage, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public LabImageRecord createImage(LabImageUpsertRequest request, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO edu_lab_image (id, name, tag, framework, docker_ref, description, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, request.name().trim(), normalizeTag(request.tag()),
                blankToNull(request.framework()), blankToNull(request.dockerRef()),
                blankToNull(request.description()), createdBy);
        return findImageById(id).orElseThrow();
    }

    public Optional<LabImageRecord> updateImageStatus(UUID id, String status) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_lab_image
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return updated > 0 ? findImageById(id) : Optional.empty();
    }

    /* ── 数据集 ── */

    public List<DatasetRecord> listDatasets(UUID courseId) {
        ArrayList<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT id, name, scope, course_id, version, bucket_ref, description, owner_id, status, created_at, updated_at
                  FROM edu_dataset
                 WHERE status = 'ACTIVE'
                """);
        if (courseId != null) {
            sql.append(" AND (course_id = ? OR scope = 'PUBLIC')");
            args.add(courseId);
        }
        sql.append(" ORDER BY updated_at DESC");
        return jdbcTemplate.query(sql.toString(), this::mapDataset, args.toArray());
    }

    public Optional<DatasetRecord> findDatasetById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT id, name, scope, course_id, version, bucket_ref, description, owner_id, status, created_at, updated_at
                      FROM edu_dataset
                     WHERE id = ?
                    """, this::mapDataset, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public DatasetRecord createDataset(DatasetUpsertRequest request, UUID ownerId) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO edu_dataset (id, name, scope, course_id, bucket_ref, description, owner_id)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, request.name().trim(), normalizeScope(request.scope()),
                request.courseId(), blankToNull(request.bucketRef()), blankToNull(request.description()), ownerId);
        return findDatasetById(id).orElseThrow();
    }

    /* ── 实验模板 ── */

    public List<ExperimentTemplateRecord> listTemplates(UUID courseId, String status, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        if (courseId != null) {
            clauses.add("t.course_id = ?");
            args.add(courseId);
        }
        if (status != null && !status.isBlank()) {
            clauses.add("t.status = ?");
            args.add(status.trim());
        }
        args.add(limit);
        args.add(offset);
        String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
        return jdbcTemplate.query("""
                SELECT t.id, t.course_id, t.chapter_id, t.title, t.type, t.image_id, t.dataset_id,
                       t.cpu_milli, t.memory_mb, t.gpu, t.instructions, t.status, t.created_by, t.created_at, t.updated_at,
                       img.name AS image_name,
                       ds.name AS dataset_name
                  FROM edu_experiment_template t
                  LEFT JOIN edu_lab_image img ON img.id = t.image_id
                  LEFT JOIN edu_dataset ds ON ds.id = t.dataset_id
                """ + where + """
                 ORDER BY t.updated_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapTemplate, args.toArray());
    }

    public long countTemplates(UUID courseId, String status) {
        ArrayList<Object> args = new ArrayList<>();
        List<String> clauses = new ArrayList<>();
        if (courseId != null) {
            clauses.add("course_id = ?");
            args.add(courseId);
        }
        if (status != null && !status.isBlank()) {
            clauses.add("status = ?");
            args.add(status.trim());
        }
        String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_experiment_template" + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    public Optional<ExperimentTemplateRecord> findTemplateById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT t.id, t.course_id, t.chapter_id, t.title, t.type, t.image_id, t.dataset_id,
                           t.cpu_milli, t.memory_mb, t.gpu, t.instructions, t.status, t.created_by, t.created_at, t.updated_at,
                           img.name AS image_name,
                           ds.name AS dataset_name
                      FROM edu_experiment_template t
                      LEFT JOIN edu_lab_image img ON img.id = t.image_id
                      LEFT JOIN edu_dataset ds ON ds.id = t.dataset_id
                     WHERE t.id = ?
                    """, this::mapTemplate, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public ExperimentTemplateRecord createTemplate(ExperimentTemplateUpsertRequest request, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO edu_experiment_template (
                    id, course_id, chapter_id, title, type, image_id, dataset_id,
                    cpu_milli, memory_mb, gpu, instructions, created_by
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, request.courseId(), request.chapterId(), request.title().trim(),
                normalizeType(request.type()), request.imageId(), request.datasetId(),
                normalizeCpu(request.cpuMilli()), normalizeMemory(request.memoryMb()),
                normalizeGpu(request.gpu()), blankToNull(request.instructions()), createdBy);
        return findTemplateById(id).orElseThrow();
    }

    public Optional<ExperimentTemplateRecord> updateTemplateStatus(UUID id, String status) {
        int updated = jdbcTemplate.update("""
                UPDATE edu_experiment_template
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return updated > 0 ? findTemplateById(id) : Optional.empty();
    }

    /* ── 学生维度：跨课程实验目录 ──
       可见性 = 「模板已发布」∩「学生通过在读班级被授权访问该课程」。
       与 CourseCurriculumRepository#studentAuthorizedForCourse 的授权口径保持一致
       （班级 ACTIVE、选课关系 ACTIVE、学生关系 ACTIVE）。 */

    private static final String STUDENT_LAB_SELECT = """
            SELECT t.id, t.course_id, c.name AS course_name, t.title, t.type,
                   img.name AS image_name, ds.name AS dataset_name,
                   t.cpu_milli, t.memory_mb, t.gpu, t.instructions, t.updated_at
              FROM edu_experiment_template t
              JOIN edu_course c ON c.id = t.course_id
              LEFT JOIN edu_lab_image img ON img.id = t.image_id
              LEFT JOIN edu_dataset ds ON ds.id = t.dataset_id
             WHERE t.status = 'PUBLISHED'
               AND EXISTS (
                   SELECT 1
                     FROM edu_course_class cc
                     JOIN edu_class cl ON cl.id = cc.class_id AND cl.status = 'ACTIVE'
                     JOIN edu_class_student st ON st.class_id = cl.id
                    WHERE cc.course_id = t.course_id
                      AND cc.status = 'ACTIVE'
                      AND st.student_id = ?
                      AND st.status = 'ACTIVE'
               )
            """;

    public List<StudentLabRecord> listStudentLabs(UUID studentId, String type, String q) {
        ArrayList<Object> args = new ArrayList<>();
        args.add(studentId);
        StringBuilder sql = new StringBuilder(STUDENT_LAB_SELECT);
        if (type != null && !type.isBlank()) {
            sql.append(" AND t.type = ?");
            args.add(type.trim());
        }
        if (q != null && !q.isBlank()) {
            sql.append(" AND (t.title ILIKE ? OR c.name ILIKE ? OR COALESCE(t.instructions, '') ILIKE ?)");
            String pattern = "%" + q.trim() + "%";
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
        }
        // 并列 updated_at 时以 id 为稳定次序，避免测试与分页出现随机顺序。
        sql.append(" ORDER BY t.updated_at DESC, t.id LIMIT 100");
        return jdbcTemplate.query(sql.toString(), this::mapStudentLab, args.toArray());
    }

    public Optional<StudentLabRecord> findStudentLab(UUID studentId, UUID labId) {
        return jdbcTemplate.query(
                STUDENT_LAB_SELECT + " AND t.id = ?",
                this::mapStudentLab, studentId, labId).stream().findFirst();
    }

    /* ── 映射与规整 ── */

    private StudentLabRecord mapStudentLab(ResultSet rs, int rowNum) throws SQLException {
        return new StudentLabRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getString("course_name"),
                rs.getString("title"),
                rs.getString("type"),
                rs.getString("image_name"),
                rs.getString("dataset_name"),
                rs.getInt("cpu_milli"),
                rs.getInt("memory_mb"),
                rs.getInt("gpu"),
                rs.getString("instructions"),
                rs.getObject("updated_at", java.time.OffsetDateTime.class)
        );
    }

    private LabImageRecord mapImage(ResultSet rs, int rowNum) throws SQLException {
        return new LabImageRecord(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("tag"),
                rs.getString("framework"),
                rs.getString("docker_ref"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class)
        );
    }

    private DatasetRecord mapDataset(ResultSet rs, int rowNum) throws SQLException {
        return new DatasetRecord(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("scope"),
                rs.getObject("course_id", UUID.class),
                rs.getInt("version"),
                rs.getString("bucket_ref"),
                rs.getString("description"),
                rs.getObject("owner_id", UUID.class),
                rs.getString("status"),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class)
        );
    }

    private ExperimentTemplateRecord mapTemplate(ResultSet rs, int rowNum) throws SQLException {
        return new ExperimentTemplateRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("course_id", UUID.class),
                rs.getObject("chapter_id", UUID.class),
                rs.getString("title"),
                rs.getString("type"),
                rs.getObject("image_id", UUID.class),
                rs.getString("image_name"),
                rs.getObject("dataset_id", UUID.class),
                rs.getString("dataset_name"),
                rs.getInt("cpu_milli"),
                rs.getInt("memory_mb"),
                rs.getInt("gpu"),
                rs.getString("instructions"),
                rs.getString("status"),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class)
        );
    }

    private static String normalizeTag(String value) {
        if (value == null || value.isBlank()) {
            return "latest";
        }
        return value.trim();
    }

    private static String normalizeScope(String value) {
        if (value == null || value.isBlank()) {
            return "COURSE";
        }
        return value.trim();
    }

    private static String normalizeType(String value) {
        if (value == null || value.isBlank()) {
            return "CODING";
        }
        return value.trim();
    }

    private static int normalizeCpu(Integer value) {
        return value == null || value < 0 ? 1000 : value;
    }

    private static int normalizeMemory(Integer value) {
        return value == null || value < 0 ? 2048 : value;
    }

    private static int normalizeGpu(Integer value) {
        return value == null || value < 0 ? 0 : value;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
