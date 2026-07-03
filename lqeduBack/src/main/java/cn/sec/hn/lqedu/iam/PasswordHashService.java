package cn.sec.hn.lqedu.iam;

import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.util.encoders.Hex;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

@Service
public class PasswordHashService {
    public static final String ALGORITHM = "SM3-HARDENED-BCRYPT-V2";
    public static final String LEGACY_ALGORITHM = "SM3-HARDENED-BCRYPT-V1";
    private static final int SM3_ROUNDS = 120_000;
    private static final int SALT_BYTES = 32;

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);
    private final SecureRandom secureRandom = new SecureRandom();

    public PasswordSecret hash(String username, String password) {
        String salt = newSalt();
        return new PasswordSecret(
                bcrypt.encode(derive(password, salt)),
                salt,
                ALGORITHM
        );
    }

    public boolean matches(String password, String expectedHash, String salt, String algorithm, String passwordSubject) {
        if (expectedHash == null || salt == null) {
            return false;
        }
        if (ALGORITHM.equals(algorithm)) {
            return bcrypt.matches(derive(password, salt), expectedHash);
        }
        if (LEGACY_ALGORITHM.equals(algorithm)) {
            return bcrypt.matches(deriveLegacy(passwordSubject, password, salt), expectedHash);
        }
        return false;
    }

    private String newSalt() {
        byte[] bytes = new byte[SALT_BYTES];
        secureRandom.nextBytes(bytes);
        return Hex.toHexString(bytes);
    }

    private String derive(String password, String salt) {
        byte[] state = (salt + ":" + password).getBytes(StandardCharsets.UTF_8);
        return harden(state, salt);
    }

    private String deriveLegacy(String username, String password, String salt) {
        byte[] state = (normalize(username) + ":" + salt + ":" + password).getBytes(StandardCharsets.UTF_8);
        return harden(state, salt);
    }

    private String harden(byte[] state, String salt) {
        byte[] saltBytes = salt.getBytes(StandardCharsets.UTF_8);

        for (int round = 0; round < SM3_ROUNDS; round++) {
            SM3Digest digest = new SM3Digest();
            digest.update(state, 0, state.length);
            digest.update(saltBytes, 0, saltBytes.length);
            byte[] counter = Integer.toString(round).getBytes(StandardCharsets.UTF_8);
            digest.update(counter, 0, counter.length);
            state = new byte[digest.getDigestSize()];
            digest.doFinal(state, 0);
        }

        return Hex.toHexString(state);
    }

    private static String normalize(String username) {
        return username == null ? "" : username.trim().toLowerCase();
    }

    public record PasswordSecret(String hash, String salt, String algorithm) {
    }
}
