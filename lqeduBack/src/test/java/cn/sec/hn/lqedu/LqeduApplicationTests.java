package cn.sec.hn.lqedu;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "spring.flyway.enabled=false",
        // SecurityConfig.backendUserDetailsService 拒绝空账号；测试不携带真实凭据
        "spring.security.user.name=gate",
        "spring.security.user.password=gate"
})
class LqeduApplicationTests {

    @Test
    void contextLoads() {
    }

}
