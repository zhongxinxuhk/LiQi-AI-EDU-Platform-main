package cn.sec.hn.lqedu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 接入网关
 *
 * <p>路由、JWT 校验、限流。TD §4.1。
 */
@SpringBootApplication(scanBasePackages = "cn.sec.hn.lqedu.gateway")
public class LqeduGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(LqeduGatewayApplication.class, args);
    }
}
