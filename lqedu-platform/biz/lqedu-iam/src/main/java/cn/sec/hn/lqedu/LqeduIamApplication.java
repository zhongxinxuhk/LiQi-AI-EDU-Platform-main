package cn.sec.hn.lqedu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 业务控制面 · 认证
 *
 * <p>登录、注册、会话、角色、身份源。TD §7.1。
 */
@SpringBootApplication
public class LqeduIamApplication {

    public static void main(String[] args) {
        SpringApplication.run(LqeduIamApplication.class, args);
    }
}
