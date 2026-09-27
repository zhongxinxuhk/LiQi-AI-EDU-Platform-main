package cn.sec.hn.lqedu.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 启动期凭据校验：缺失或明显过弱立即失败，避免带着空口令 / 默认口令上线。
 *
 * <p>可通过 {@code lqedu.security.credential-check.enabled=false} 关闭（仅测试使用）。
 */
@Component
@ConditionalOnProperty(
        name = "lqedu.security.credential-check.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class CredentialValidator {

    private static final Logger log = LoggerFactory.getLogger(CredentialValidator.class);

    private static final int MIN_SECRET_LENGTH = 16;
    private static final Set<String> WEAK_VALUES = Set.of(
            "admin", "password", "passwd", "changeme", "change-me", "changeit",
            "123456", "lqedu", "test", "secret", "root", "default"
    );
    /** 占位符形态的值一律拒绝，避免把 .env.example 直接搬进生产。 */
    private static final Pattern PLACEHOLDER_PATTERN =
            Pattern.compile("(?i)(replace[_-]?me|change[_-]?me|put[_-]|your[_-]|placeholder|example)");

    private final String backendAdminPassword;
    private final String databasePassword;
    private final String redisPassword;
    private final String rabbitmqPassword;

    public CredentialValidator(
            @Value("${spring.security.user.password:}") String backendAdminPassword,
            @Value("${spring.datasource.password:}") String databasePassword,
            @Value("${spring.data.redis.password:}") String redisPassword,
            @Value("${spring.rabbitmq.password:}") String rabbitmqPassword
    ) {
        this.backendAdminPassword = backendAdminPassword;
        this.databasePassword = databasePassword;
        this.redisPassword = redisPassword;
        this.rabbitmqPassword = rabbitmqPassword;
    }

    @PostConstruct
    void validate() {
        requireStrong("LQEDU_BACKEND_ADMIN_PASSWORD（spring.security.user.password）", backendAdminPassword);
        requireStrong("LQEDU_DB_PASSWORD（spring.datasource.password）", databasePassword);
        requireStrong("LQEDU_REDIS_PASSWORD（spring.data.redis.password）", redisPassword);
        requireStrong("LQEDU_RABBITMQ_PASSWORD（spring.rabbitmq.password）", rabbitmqPassword);
        log.info("Credential validation passed: all required secrets are provided and non-trivial.");
    }

    private static void requireStrong(String name, String rawValue) {
        String value = rawValue == null ? "" : rawValue.trim();
        if (value.isEmpty()) {
            throw new IllegalStateException("缺少必填凭据：" + name + "，请通过环境变量注入。");
        }
        // 先判弱值与占位符：它们的提示更具体，且弱值（admin / password 等）本身都很短，
        // 若先判长度会被长度校验抢先拦截，导致该分支永远不可达。
        if (WEAK_VALUES.contains(value.toLowerCase(Locale.ROOT))
                || PLACEHOLDER_PATTERN.matcher(value).find()) {
            throw new IllegalStateException(name + " 使用了可猜解的弱口令或占位值，请更换为随机值。");
        }
        if (value.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException(name + " 长度不足 " + MIN_SECRET_LENGTH + " 位，请使用足够强度的随机值。");
        }
    }
}
