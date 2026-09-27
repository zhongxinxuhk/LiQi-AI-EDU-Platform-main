package cn.sec.hn.lqedu.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 启动期凭据校验的单元测试。
 *
 * <p>{@code LqeduApplicationTests} 里关掉了该校验（避免测试环境强依赖真实密钥），
 * 因此这条「缺失/弱口令即启动失败」的防线必须由本测试单独锁住。
 */
class CredentialValidatorTest {

    private static final String STRONG_ADMIN = "adm-9f3Kq2Lp7Rt4Xw8";
    private static final String STRONG_DB = "db-7vQ1mZ5nB3cH6jL0";
    private static final String STRONG_REDIS = "rd-2pY8wT4kS6dN1gF9";
    private static final String STRONG_RABBIT = "mq-5bJ0rX7zV3qC9tM2";

    @Test
    void acceptsStrongSecrets() {
        assertThatCode(() -> validator(STRONG_ADMIN, STRONG_DB, STRONG_REDIS, STRONG_RABBIT).validate())
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsBlankAdminPassword() {
        assertThatThrownBy(() -> validator("", STRONG_DB, STRONG_REDIS, STRONG_RABBIT).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LQEDU_BACKEND_ADMIN_PASSWORD");
    }

    @Test
    void rejectsNullDatabasePassword() {
        assertThatThrownBy(() -> validator(STRONG_ADMIN, null, STRONG_REDIS, STRONG_RABBIT).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LQEDU_DB_PASSWORD");
    }

    @Test
    void rejectsWeakRedisPassword() {
        // "admin" 属于 WEAK_VALUES：即使长度不足，也应命中「弱口令」分支
        assertThatThrownBy(() -> validator(STRONG_ADMIN, STRONG_DB, "admin", STRONG_RABBIT).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LQEDU_REDIS_PASSWORD")
                .hasMessageContaining("弱口令或占位值");
    }

    @Test
    void rejectsPlaceholderRabbitMqPassword() {
        // 与 .env.example / docker/.env.explame 中的占位值保持一致，防止把示例值直接搬进环境
        assertThatThrownBy(() -> validator(
                STRONG_ADMIN, STRONG_DB, STRONG_REDIS, "REPLACE_ME_WITH_STRONG_RANDOM_PASSWORD").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LQEDU_RABBITMQ_PASSWORD")
                .hasMessageContaining("弱口令或占位值");
    }

    @Test
    void rejectsTooShortPassword() {
        assertThatThrownBy(() -> validator(STRONG_ADMIN, STRONG_DB, STRONG_REDIS, "Sh0rt-Pass").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LQEDU_RABBITMQ_PASSWORD")
                .hasMessageContaining("长度不足");
    }

    private static CredentialValidator validator(String admin, String db, String redis, String rabbitmq) {
        return new CredentialValidator(admin, db, redis, rabbitmq);
    }
}
