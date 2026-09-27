package cn.sec.hn.lqedu;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false"
})
class LqeduApplicationTests {

    @Test
    void contextLoads() {
    }

}
