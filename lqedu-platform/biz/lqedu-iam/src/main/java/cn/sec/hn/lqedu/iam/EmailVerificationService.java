package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;

import org.bouncycastle.util.encoders.Hex;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Locale;

@Service
public class EmailVerificationService {
    private static final String PURPOSE_REGISTER = "register";
    private static final int CODE_TTL_MINUTES = 10;
    private static final int CODE_EXPIRES_IN_SECONDS = CODE_TTL_MINUTES * 60;
    private static final int SEND_COOLDOWN_SECONDS = 60;
    private static final int HOURLY_SEND_LIMIT = 5;
    private static final int MAX_ATTEMPTS = 5;

    private final SecureRandom secureRandom = new SecureRandom();
    private final IamRepository repository;
    private final SmtpMailService smtpMailService;

    public EmailVerificationService(IamRepository repository, SmtpMailService smtpMailService) {
        this.repository = repository;
        this.smtpMailService = smtpMailService;
    }

    public EmailVerificationCodeResponse sendRegistrationCode(EmailVerificationCodeRequest request) {
        String email = normalizeEmail(request.email());
        if (repository.findUserByEmail(email).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "该邮箱已注册。");
        }
        if (repository.existsRecentEmailVerification(email, PURPOSE_REGISTER, SEND_COOLDOWN_SECONDS)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "验证码发送过于频繁，请稍后再试。");
        }
        if (repository.countRecentEmailVerification(email, PURPOSE_REGISTER, 3600) >= HOURLY_SEND_LIMIT) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "该邮箱验证码发送次数过多，请 1 小时后再试。");
        }

        String code = generateCode();
        String salt = randomSalt();
        String hash = hash(email, code, salt);
        smtpMailService.sendVerificationCode(email, code, CODE_TTL_MINUTES);
        repository.createEmailVerificationCode(
                email,
                PURPOSE_REGISTER,
                hash,
                salt,
                OffsetDateTime.now().plusSeconds(CODE_EXPIRES_IN_SECONDS)
        );
        return new EmailVerificationCodeResponse(true, email, CODE_EXPIRES_IN_SECONDS, SEND_COOLDOWN_SECONDS);
    }

    public void verifyRegistrationCode(String emailValue, String codeValue) {
        String email = normalizeEmail(emailValue);
        String code = requireCode(codeValue);
        EmailVerificationRecord record = repository.findLatestUsableEmailVerification(email, PURPOSE_REGISTER)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "邮箱验证码无效或已过期。"));

        if (record.expiresAt().isBefore(OffsetDateTime.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "邮箱验证码无效或已过期。");
        }
        if (record.attempts() >= MAX_ATTEMPTS) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "验证码尝试次数过多，请重新获取。");
        }
        if (!MessageDigest.isEqual(
                hash(email, code, record.codeSalt()).getBytes(StandardCharsets.UTF_8),
                record.codeHash().getBytes(StandardCharsets.UTF_8)
        )) {
            repository.incrementEmailVerificationAttempts(record.id());
            throw new ApiException(HttpStatus.BAD_REQUEST, "邮箱验证码错误。");
        }
        repository.consumeEmailVerificationCode(record.id());
    }

    private String generateCode() {
        return "%06d".formatted(secureRandom.nextInt(1_000_000));
    }

    private String randomSalt() {
        byte[] bytes = new byte[16];
        secureRandom.nextBytes(bytes);
        return Hex.toHexString(bytes);
    }

    private static String hash(String email, String code, String salt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Hex.toHexString(digest.digest((email + ":" + code + ":" + salt).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static String normalizeEmail(String value) {
        String email = clean(value);
        if (email == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "邮箱不能为空。");
        }
        String normalized = email.toLowerCase(Locale.ROOT);
        if (!normalized.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "邮箱格式不正确。");
        }
        return normalized;
    }

    private static String requireCode(String value) {
        String code = clean(value);
        if (code == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "邮箱验证码不能为空。");
        }
        if (!code.matches("^\\d{6}$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "邮箱验证码格式不正确。");
        }
        return code;
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
