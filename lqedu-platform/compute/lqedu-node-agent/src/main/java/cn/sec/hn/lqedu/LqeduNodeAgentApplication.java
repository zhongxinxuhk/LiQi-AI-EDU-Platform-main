package cn.sec.hn.lqedu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 计算节点代理：资源采集与调度心跳。
 */
@SpringBootApplication
@EnableScheduling
public class LqeduNodeAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(LqeduNodeAgentApplication.class, args);
    }
}
