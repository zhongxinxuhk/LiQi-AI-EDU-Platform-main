package cn.sec.hn.lqedu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 计算调度面 · 调度器
 *
 * <p>作业放置、算力当量、预约借用抢占。TD §6。
 */
@SpringBootApplication
@EnableScheduling
public class LqeduSchedulerApplication {

    public static void main(String[] args) {
        SpringApplication.run(LqeduSchedulerApplication.class, args);
    }
}
