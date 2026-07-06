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
import java.util.Properties;

@Service
public class SmtpMailService {
    private static final int DEFAULT_PORT = 587;
    private static final int DEFAULT_TIMEOUT_MS = 5000;

    private final IamRepository repository;

    public SmtpMailService(IamRepository repository) {
        this.repository = repository;
    }

    public SmtpMailConfigResponse getConfig() {
        return repository.findSmtpMailConfig()
                .map(this::toResponse)
                .orElse(toResponse(defaultConfig()));
    }

    public SmtpMailConfigResponse saveConfig(SmtpMailConfigRequest request) {
        String password = clean(request.password());
        if (password == null || password.contains("*")) {
            password = repository.findSmtpMailConfig()
                    .map(SmtpMailConfigRecord::password)
                    .orElse(null);
        }

        SmtpMailConfigRecord record = new SmtpMailConfigRecord(
                Boolean.TRUE.equals(request.enabled()),
                clean(request.host()),
                normalizePort(request.port()),
                clean(request.username()),
                password,
                firstText(clean(request.protocol()), "smtp"),
                clean(request.fromAddress()),
                clean(request.fromName()),
                request.authEnabled() == null || Boolean.TRUE.equals(request.authEnabled()),
                request.starttlsEnabled() == null || Boolean.TRUE.equals(request.starttlsEnabled()),
                Boolean.TRUE.equals(request.sslEnabled()),
                normalizeTimeout(request.connectionTimeoutMs()),
                normalizeTimeout(request.readTimeoutMs()),
                normalizeTimeout(request.writeTimeoutMs())
        );
        validateConfig(record);
        return toResponse(repository.saveSmtpMailConfig(record));
    }

    public void sendVerificationCode(String email, String code, int expiresInMinutes) {
        SmtpMailConfigRecord config = requireEnabledConfig();
        JavaMailSenderImpl sender = buildSender(config);
        MimeMessage message = sender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setTo(email);
            helper.setSubject("LiQi AI 实训平台注册验证码");
            helper.setFrom(fromAddress(config));
            helper.setText(buildText(code, expiresInMinutes), buildHtml(code, expiresInMinutes));
            sender.send(message);
        } catch (MessagingException | UnsupportedEncodingException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "验证码邮件构造失败，请检查发件人配置。");
        } catch (MailException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "验证码邮件发送失败，请检查 SMTP 服务器配置。");
        }
    }

    private SmtpMailConfigRecord requireEnabledConfig() {
        SmtpMailConfigRecord config = repository.findSmtpMailConfig()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "SMTP 发件服务尚未配置。"));
        validateConfig(config);
        if (!config.enabled()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SMTP 发件服务尚未启用。");
        }
        return config;
    }

    private JavaMailSenderImpl buildSender(SmtpMailConfigRecord config) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(config.host());
        sender.setPort(config.port());
        sender.setProtocol(firstText(config.protocol(), "smtp"));
        if (config.authEnabled()) {
            sender.setUsername(config.username());
            sender.setPassword(config.password());
        }
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());

        Properties properties = sender.getJavaMailProperties();
        properties.put("mail.smtp.auth", Boolean.toString(config.authEnabled()));
        properties.put("mail.smtp.starttls.enable", Boolean.toString(config.starttlsEnabled()));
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
                record.writeTimeoutMs()
        );
    }

    private SmtpMailConfigRecord defaultConfig() {
        return new SmtpMailConfigRecord(false, null, DEFAULT_PORT, null, null, "smtp", null, "LiQi AI 实训平台",
                true, true, false, DEFAULT_TIMEOUT_MS, DEFAULT_TIMEOUT_MS, DEFAULT_TIMEOUT_MS);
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
