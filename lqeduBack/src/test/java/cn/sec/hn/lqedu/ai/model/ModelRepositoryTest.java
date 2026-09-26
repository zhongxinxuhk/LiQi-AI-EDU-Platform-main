package cn.sec.hn.lqedu.ai.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ModelRepositoryTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @InjectMocks
    private ModelRepository repository;

    /**
     * ai_model_call_log.id 是无默认值的主键，INSERT 未带 id 会导致模型对话接口 500。
     * 服务层测试使用 Mock 仓储，无法覆盖该问题，故在此对 SQL 与绑定参数做回归保护。
     */
    @Test
    void insertCallLog_suppliesPrimaryKey() {
        repository.insertCallLog(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                "什么是机器学习", 10, 20, "SUCCEEDED", null, 5);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> arguments = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(sql.capture(), arguments.capture());

        assertThat(sql.getValue().replaceAll("\\s+", " ").replace("( ", "("))
                .contains("INSERT INTO ai_model_call_log (id, user_id, provider_id");
        assertThat(arguments.getValue()[0]).isInstanceOf(UUID.class);
    }
}
