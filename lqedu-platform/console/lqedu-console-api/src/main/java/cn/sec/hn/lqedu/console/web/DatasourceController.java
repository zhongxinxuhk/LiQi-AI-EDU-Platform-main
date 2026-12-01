package cn.sec.hn.lqedu.console.web;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 数据源只读清单（P1）：写操作按 TD §6 走变更工单，后续里程碑补齐。
 */
@RestController
@RequestMapping("/api/v1/datasources")
public class DatasourceController {

    private final JdbcTemplate jdbc;

    public DatasourceController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id, name, role, engine, state, locked, default_schema,
                       pool_min, pool_max, last_tested_at, last_test_ok, updated_at
                FROM sys_datasource
                ORDER BY name
                """);
    }
}