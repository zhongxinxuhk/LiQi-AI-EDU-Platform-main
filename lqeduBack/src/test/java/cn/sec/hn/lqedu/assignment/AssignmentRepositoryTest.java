package cn.sec.hn.lqedu.assignment;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssignmentRepositoryTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @InjectMocks
    private AssignmentRepository repository;

    /**
     * edu_submission.id 是无默认值的主键，INSERT 未带 id 会导致提交接口 500。
     * 服务层测试使用 Mock 仓储，无法覆盖该问题，故在此对 SQL 与绑定参数做回归保护。
     */
    @Test
    void upsertSubmission_suppliesPrimaryKey() {
        UUID assignmentId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        SubmissionRecord saved = new SubmissionRecord(
                UUID.randomUUID(), assignmentId, studentId, "张三", "答案",
                null, "SUBMITTED", OffsetDateTime.now(), null, null, null, null);
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any(), any()))
                .thenReturn(saved);

        repository.upsertSubmission(
                assignmentId, studentId, new SubmissionUpsertRequest("答案", null), "SUBMITTED");

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> arguments = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(sql.capture(), arguments.capture());

        assertThat(sql.getValue().replaceAll("\\s+", " ").replace("( ", "("))
                .contains("INSERT INTO edu_submission (id, assignment_id, student_id");
        assertThat(arguments.getValue()[0]).isInstanceOf(UUID.class);
    }
}
