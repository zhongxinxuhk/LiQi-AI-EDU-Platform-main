package cn.sec.hn.lqedu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 计算调度面 · 供给器
 *
 * <p>环境供给与工作区会话。TD §6.4。
 */
@SpringBootApplication(scanBasePackages = {
        "cn.sec.hn.lqedu.workspace",
        "cn.sec.hn.lqedu.provider",
        "cn.sec.hn.lqedu.provisioner",
        "cn.sec.hn.lqedu.common"
})
@EnableScheduling
public class LqeduProvisionerApplication {

    public static void main(String[] args) {
        SpringApplication.run(LqeduProvisionerApplication.class, args);
    }
}
