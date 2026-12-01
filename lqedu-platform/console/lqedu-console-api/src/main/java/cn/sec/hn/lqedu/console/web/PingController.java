package cn.sec.hn.lqedu.console.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 底座自检端点：证明 SQLite 已建库、Liquibase 已执行。
 */
@RestController
@RequestMapping("/api/v1")
public class PingController {

    private final JdbcTemplate jdbcTemplate;
    private final String version;

    public PingController(JdbcTemplate jdbcTemplate,
                          @Value("${lqedu.console.version:dev}") String version) {
        this.jdbcTemplate = jdbcTemplate;
        this.version = version;
    }

    @GetMapping("/ping")
    public Map<String, Object> ping() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("service", "lqedu-console-api");
        body.put("version", version);
        body.put("storage", "sqlite");
        body.put("tables", jdbcTemplate.queryForObject(
                "select count(*) from sqlite_master where type='table' and name like 'sys_%'", Integer.class));
        body.put("schema", jdbcTemplate.queryForObject(
                "select value from sys_setting where key='schema.version'", String.class));
        return body;
    }
}
