package cn.sec.hn.lqedu.ai.agent;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AgentRepository {
    private final JdbcTemplate jdbcTemplate;

    public AgentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<AgentFlowRecord> listFlows(UUID createdBy) {
        String sql = """
                SELECT f.id, f.name, f.description, f.definition, f.status, f.course_id, f.created_by,
                       (SELECT COUNT(*) FROM ai_agent_run r WHERE r.flow_id = f.id) AS run_count
                  FROM ai_agent_flow f
                """;
        if (createdBy != null) {
            sql += " WHERE f.created_by = ?";
            return jdbcTemplate.query(sql + " ORDER BY f.updated_at DESC", this::mapFlow, createdBy);
        }
        return jdbcTemplate.query(sql + " ORDER BY f.updated_at DESC", this::mapFlow);
    }

    public Optional<AgentFlowRecord> findFlowById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT f.id, f.name, f.description, f.definition, f.status, f.course_id, f.created_by,
                           (SELECT COUNT(*) FROM ai_agent_run r WHERE r.flow_id = f.id) AS run_count
                      FROM ai_agent_flow f
                     WHERE f.id = ?
                    """, this::mapFlow, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public AgentFlowRecord createFlow(AgentFlowUpsertRequest request, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO ai_agent_flow (id, name, description, definition, course_id, created_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, request.name().trim(), request.description(), request.definition(),
                request.courseId(), createdBy);
        return findFlowById(id).orElseThrow();
    }

    public Optional<AgentFlowRecord> updateFlowStatus(UUID id, String status) {
        jdbcTemplate.update("""
                UPDATE ai_agent_flow
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return findFlowById(id);
    }

    public AgentRunResponse createRun(UUID runId, UUID flowId, UUID userId, String input) {
        jdbcTemplate.update("""
                INSERT INTO ai_agent_run (id, flow_id, user_id, input, status, started_at)
                VALUES (?, ?, ?, ?, 'RUNNING', NOW())
                """, runId, flowId, userId, input);
        return findRunById(runId).orElseThrow();
    }

    public Optional<AgentRunResponse> findRunById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT r.id, r.flow_id, f.name AS flow_name, r.user_id, r.input, r.status,
                           r.output, r.error, r.started_at, r.finished_at, r.created_at
                      FROM ai_agent_run r
                      JOIN ai_agent_flow f ON f.id = r.flow_id
                     WHERE r.id = ?
                    """, this::mapRun, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public AgentRunResponse finishRun(UUID runId, String status, String output, String error) {
        jdbcTemplate.update("""
                UPDATE ai_agent_run
                   SET status = ?,
                       output = ?,
                       error = ?,
                       finished_at = NOW()
                 WHERE id = ?
                """, status, output, error, runId);
        return findRunById(runId).orElseThrow();
    }

    public List<AgentRunResponse> listRunsByUser(UUID userId, int limit) {
        return jdbcTemplate.query("""
                SELECT r.id, r.flow_id, f.name AS flow_name, r.user_id, r.input, r.status,
                       r.output, r.error, r.started_at, r.finished_at, r.created_at
                  FROM ai_agent_run r
                  JOIN ai_agent_flow f ON f.id = r.flow_id
                 WHERE r.user_id = ?
                 ORDER BY r.created_at DESC
                 LIMIT ?
                """, this::mapRun, userId, Math.min(Math.max(limit, 1), 100));
    }

    private AgentFlowRecord mapFlow(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new AgentFlowRecord(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("definition"),
                rs.getString("status"),
                rs.getObject("course_id", UUID.class),
                rs.getObject("created_by", UUID.class),
                rs.getLong("run_count")
        );
    }

    private AgentRunResponse mapRun(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new AgentRunResponse(
                rs.getObject("id", UUID.class),
                rs.getObject("flow_id", UUID.class),
                rs.getString("flow_name"),
                rs.getObject("user_id", UUID.class),
                rs.getString("input"),
                rs.getString("status"),
                rs.getString("output"),
                rs.getString("error"),
                rs.getObject("started_at", java.time.OffsetDateTime.class),
                rs.getObject("finished_at", java.time.OffsetDateTime.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class)
        );
    }
}