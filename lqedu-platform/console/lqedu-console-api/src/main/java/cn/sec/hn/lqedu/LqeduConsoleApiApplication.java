package cn.sec.hn.lqedu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 系统底座 · 控制台 API
 *
 * <p>配置、数据源、任务、注册与监控。唯一存储 SQLite sys.db。TD §5。
 */
@SpringBootApplication
@EnableScheduling
public class LqeduConsoleApiApplication {

    public static void main(String[] args) throws Exception {
        // SQLite 不会自建目录；启动前确保 data/ 存在，避免库文件落到 CWD
        Files.createDirectories(Path.of("data"));
        SpringApplication.run(LqeduConsoleApiApplication.class, args);
    }
}
