package cn.sec.hn.lqedu;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "lqedu.exams.auto-submit-enabled=false",
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false",
        "lqedu.auth.jwt-secret=lqedu-application-test-secret-0123456789"
})
class LqeduApplicationTests {

    @Test
    void contextLoads() {
    }

}
