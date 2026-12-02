package cn.sec.hn.lqedu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 业务控制面 · 审计
 *
 * <p>审计写入与查询。TD §7.1。
 */
@SpringBootApplication
public class LqeduAuditApplication {

    public static void main(String[] args) {
        SpringApplication.run(LqeduAuditApplication.class, args);
    }
}
