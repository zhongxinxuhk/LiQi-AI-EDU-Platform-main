package cn.sec.hn.lqedu.iam;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

@Service
public class SmtpMailService {
    private static final int DEFAULT_PORT = 587;
    private static final int DEFAULT_TIMEOUT_MS = 5000;
    private static final String PURPOSE_REGISTER = "register";

    private final IamRepository repository;
    private final SmtpMailServerSelector selector;

    public SmtpMailService(IamRepository repository, SmtpMailServerSelector selector) {
        this.repository = repository;
        this.selector = selector;
    }

    public List<SmtpMailConfigResponse> getConfigs() {
        return repository.findAllSmtpMailConfigs().stream()
                .map(this::toResponse)
                .toList();
    }

    public List<SmtpMailConfigResponse> saveConfigs(List<SmtpMailConfigRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            repository.findAllSmtpMailConfigs().forEach(config -> repository.deleteSmtpMailConfig(config.id()));
            return List.of();
        }
        for (SmtpMailConfigRequest request : requests) {
            String password = clean(request.password());
            if (password == null || password.contains("*")) {
                if (request.id() != null) {
                    password = repository.findSmtpMailConfigById(request.id())
                            .map(SmtpMailConfigRecord::password)
                            .orElse(null);
                }
            }

            SmtpMailConfigRecord record = new SmtpMailConfigRecord(
                    request.id(),
                    Boolean.TRUE.equals(request.enabled()),
                    clean(request.host()),
                    normalizePort(request.port()),
                    clean(request.username()),
                    password,
                    clean(request.protocol()),
                    clean(request.fromAddress()),
                    clean(request.fromName()),
                    request.authEnabled() == null || Boolean.TRUE.equals(request.authEnabled()),
                    request.starttlsEnabled() == null || Boolean.TRUE.equals(request.starttlsEnabled()),
                    Boolean.TRUE.equals(request.sslEnabled()),
                    normalizeTimeout(request.connectionTimeoutMs()),
                    normalizeTimeout(request.readTimeoutMs()),
                    normalizeTimeout(request.writeTimeoutMs()),
                    clean(request.description()),
                    request.priority() != null ? request.priority() : 0,
                    0,
                    null,
                    request.maxDailySends() != null ? request.maxDailySends() : 400,
                    clean(request.imapHost()),
                    request.imapPort() != null ? request.imapPort() : 993,
                    request.imapSslEnabled() == null || Boolean.TRUE.equals(request.imapSslEnabled()),
                    clean(request.purposes())
            );
            validateConfig(record);
            repository.saveSmtpMailConfig(record);
        }
        return getConfigs();
    }

    public void sendVerificationCode(String email, String code, int expiresInMinutes) {
        send(email, "LiQi AI 实训平台注册验证码", buildText(code, expiresInMinutes), buildHtml(code, expiresInMinutes));
    }

    /**
     * 「该邮箱已注册」提醒（P1-3 防用户枚举）。
     *
     * <p>注册发码端点对已注册邮箱不再回 409，而是走与未注册邮箱相同的响应路径；
     * 邮件正文是两条路径唯一的差异。因此这里必须与 {@link #sendVerificationCode}
     * 共用同一投递实现（同一 SMTP 选路 / 每日计数 / 异常兜底）—— 否则「提醒模板」
     * 一旦独有失败模式（如仅它构造失败），就又成了可枚举的信号。
     */
    public void sendEmailAlreadyRegisteredNotice(String email) {
        send(email, "LiQi AI 实训平台注册提醒", buildRegisteredNoticeText(), buildRegisteredNoticeHtml());
    }

    private void send(String email, String subject, String text, String html) {
        SmtpMailConfigRecord config = requireAvailableServer(PURPOSE_REGISTER);
        JavaMailSenderImpl sender = buildSender(config);
        MimeMessage message = sender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setTo(email);
            helper.setSubject(subject);
            helper.setFrom(fromAddress(config));
            helper.setText(text, html);
            sender.send(message);
            repository.incrementSmtpDailySentCount(config.id(), LocalDate.now());
        } catch (MessagingException | UnsupportedEncodingException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "注册邮件构造失败，请检查发件人配置。");
        } catch (MailException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "注册邮件发送失败，请检查 SMTP 服务器配置。");
        }
    }

    public SmtpMailConfigResponse testSend(UUID serverId, String testEmail) {
        SmtpMailConfigRecord config = repository.findSmtpMailConfigById(serverId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SMTP 服务器配置不存在。"));
        JavaMailSenderImpl sender = buildSender(config);
        MimeMessage message = sender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setTo(testEmail);
            helper.setSubject("LiQi AI 实训平台 - SMTP 测试邮件");
            helper.setFrom(fromAddress(config));
            helper.setText("这是一封来自 LiQi AI 实训平台的测试邮件，如果您能收到此邮件，说明 SMTP 发件服务配置正确。", false);
            sender.send(message);
            return toResponse(config);
        } catch (MessagingException | UnsupportedEncodingException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "测试邮件构造失败：" + exception.getMessage());
        } catch (MailException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "测试邮件发送失败：" + exception.getMessage());
        }
    }

    private SmtpMailConfigRecord requireAvailableServer(String purpose) {
        List<SmtpMailConfigRecord> servers = repository.findAllSmtpMailConfigs();
        if (servers.stream().noneMatch(SmtpMailConfigRecord::enabled)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SMTP 发件服务尚未启用。");
        }
        SmtpMailConfigRecord config = selector.selectAvailable(servers, purpose);
        if (config == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "所有符合条件的发件服务器已达单日发送上限，请稍后再试。");
        }
        return config;
    }

    private JavaMailSenderImpl buildSender(SmtpMailConfigRecord config) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(config.host());
        sender.setPort(config.port());
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());

        if (config.sslEnabled()) {
            sender.setProtocol("smtps");
        } else {
            sender.setProtocol(firstText(config.protocol(), "smtp"));
        }

        if (config.authEnabled()) {
            sender.setUsername(config.username());
            sender.setPassword(config.password());
        }

        Properties properties = sender.getJavaMailProperties();
        properties.put("mail.smtp.auth", Boolean.toString(config.authEnabled()));
        if (!config.sslEnabled()) {
            properties.put("mail.smtp.starttls.enable", Boolean.toString(config.starttlsEnabled()));
        }
        properties.put("mail.smtp.ssl.enable", Boolean.toString(config.sslEnabled()));
        properties.put("mail.smtp.connectiontimeout", Integer.toString(config.connectionTimeoutMs()));
        properties.put("mail.smtp.timeout", Integer.toString(config.readTimeoutMs()));
        properties.put("mail.smtp.writetimeout", Integer.toString(config.writeTimeoutMs()));
        return sender;
    }

    private InternetAddress fromAddress(SmtpMailConfigRecord config) throws UnsupportedEncodingException {
        String fromName = firstText(config.fromName(), "LiQi AI 实训平台");
        return new InternetAddress(config.fromAddress(), fromName, StandardCharsets.UTF_8.name());
    }

    private void validateConfig(SmtpMailConfigRecord config) {
        if (config.port() < 1 || config.port() > 65535) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SMTP 端口必须在 1-65535 之间。");
        }
        if (config.enabled()) {
            if (config.host() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "启用 SMTP 前必须填写服务器地址。");
            }
            if (config.fromAddress() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "启用 SMTP 前必须填写发件邮箱。");
            }
            if (config.authEnabled() && (config.username() == null || config.password() == null)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "启用 SMTP 认证时必须填写用户名和密码。");
            }
        }
    }

    private SmtpMailConfigResponse toResponse(SmtpMailConfigRecord record) {
        return new SmtpMailConfigResponse(
                record.id(),
                record.enabled(),
                record.host(),
                record.port(),
                record.username(),
                maskSecret(record.password()),
                record.host() != null && record.fromAddress() != null && (!record.authEnabled() || record.password() != null),
                record.protocol(),
                record.fromAddress(),
                record.fromName(),
                record.authEnabled(),
                record.starttlsEnabled(),
                record.sslEnabled(),
                record.connectionTimeoutMs(),
                record.readTimeoutMs(),
                record.writeTimeoutMs(),
                record.description(),
                record.priority(),
                record.dailySentCount(),
                record.lastSentDate(),
                record.maxDailySends(),
                record.imapHost(),
                record.imapPort(),
                record.imapSslEnabled(),
                record.purposes()
        );
    }

    private static int normalizePort(Integer port) {
        return port == null ? DEFAULT_PORT : port;
    }

    private static int normalizeTimeout(Integer timeoutMs) {
        if (timeoutMs == null) {
            return DEFAULT_TIMEOUT_MS;
        }
        return Math.min(Math.max(timeoutMs, 1000), 60000);
    }

    private static String buildText(String code, int expiresInMinutes) {
        return """
                您正在注册 LiQi AI 实训平台账号。

                验证码：%s

                该验证码 %d 分钟内有效，请勿转发给他人。
                """.formatted(code, expiresInMinutes);
    }

    private static String buildHtml(String code, int expiresInMinutes) {
        return """
                <div style="font-family:Arial,'Microsoft YaHei',sans-serif;line-height:1.7;color:#111827">
                  <p>您正在注册 LiQi AI 实训平台账号。</p>
                  <p style="font-size:28px;font-weight:700;letter-spacing:6px;margin:16px 0">%s</p>
                  <p>该验证码 %d 分钟内有效，请勿转发给他人。</p>
                </div>
                """.formatted(code, expiresInMinutes);
    }

    private static String buildRegisteredNoticeText() {
        return """
                您尝试用此邮箱注册 LiQi AI 实训平台账号，但该邮箱已注册。

                如为本人操作：请直接登录平台；如忘记密码，请联系平台管理员重置。
                如非本人操作：请忽略本邮件，您的账号不受影响。
                """;
    }

    private static String buildRegisteredNoticeHtml() {
        return """
                <div style="font-family:Arial,'Microsoft YaHei',sans-serif;line-height:1.7;color:#111827">
                  <p>您尝试用此邮箱注册 LiQi AI 实训平台账号，但该邮箱已注册。</p>
                  <p>如为本人操作：请直接登录平台；如忘记密码，请联系平台管理员重置。</p>
                  <p>如非本人操作：请忽略本邮件，您的账号不受影响。</p>
                </div>
                """;
    }

    private static String maskSecret(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() <= 8) {
            return "****";
        }
        return value.substring(0, 4) + "*******" + value.substring(value.length() - 4);
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
