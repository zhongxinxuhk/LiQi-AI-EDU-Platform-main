package cn.sec.hn.lqedu.iam;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * 用户头像持久层（{@code sys_user_avatar}，V27）。
 *
 * <p>一行 = 一个用户「当前」头像：上传即整体覆盖（{@code ON CONFLICT DO UPDATE}），
 * 不做历史版本 —— 头像不是审计对象，留旧版本只会堆不可达字节；
 * 用户删除时随 {@code app_user} 级联清理（V27 外键）。
 */
@Repository
public class UserAvatarRepository {

    private final JdbcTemplate jdbcTemplate;

    public UserAvatarRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 读取头像字节与元数据；从未上传过时为空。 */
    public Optional<UserAvatarRecord> find(UUID userId) {
        return jdbcTemplate.query("""
                SELECT content_type, byte_size, content, updated_at
                  FROM sys_user_avatar
                 WHERE user_id = ?
                """, (resultSet, rowNumber) -> new UserAvatarRecord(
                resultSet.getString("content_type"),
                resultSet.getInt("byte_size"),
                resultSet.getBytes("content"),
                resultSet.getObject("updated_at", OffsetDateTime.class)
        ), userId).stream().findFirst();
    }

    /**
     * 写入（或覆盖）头像，返回本次写入的库时间。
     *
     * <p>时间取 SQL {@code NOW()} 而不是应用时钟：与约束、行数据同源；
     * 覆盖路径刻意不刷新 {@code created_at}，保留「首次上传时间」语义。
     */
    public OffsetDateTime upsert(UUID userId, String contentType, byte[] content) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO sys_user_avatar (user_id, content_type, byte_size, content, created_at, updated_at)
                VALUES (?, ?, ?, ?, NOW(), NOW())
                ON CONFLICT (user_id) DO UPDATE
                   SET content_type = EXCLUDED.content_type,
                       byte_size = EXCLUDED.byte_size,
                       content = EXCLUDED.content,
                       updated_at = NOW()
                RETURNING updated_at
                """, OffsetDateTime.class, userId, contentType, content.length, content);
    }
}