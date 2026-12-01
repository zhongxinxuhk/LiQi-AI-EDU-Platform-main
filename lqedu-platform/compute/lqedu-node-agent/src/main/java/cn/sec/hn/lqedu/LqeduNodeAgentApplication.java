package cn.sec.hn.lqedu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 计算调度面 · 节点代理
 *
 * <p>节点资源上报与执行。TD §4.1。
 */
@SpringBootApplication
public class LqeduNodeAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(LqeduNodeAgentApplication.class, args);
    }
}
