package cn.sec.hn.lqedu.console.security;

import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.engines.SM2Engine;
import org.bouncycastle.crypto.generators.ECKeyPairGenerator;
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECKeyGenerationParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.util.encoders.Hex;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 底座认证的国密原语：SM2 传输解密、SM3-PBKDF2 口令散列。
 */
@Component
public class CryptoSupport {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int PBKDF2_ITERATIONS = 120_000;

    private final ECPublicKeyParameters publicKey;
    private final ECPrivateKeyParameters privateKey;

    public CryptoSupport() {
        X9ECParameters curve = GMNamedCurves.getByName("sm2p256v1");
        ECDomainParameters domain = new ECDomainParameters(
                curve.getCurve(), curve.getG(), curve.getN(), curve.getH());
        ECKeyPairGenerator generator = new ECKeyPairGenerator();
        generator.init(new ECKeyGenerationParameters(domain, RANDOM));
        AsymmetricCipherKeyPair pair = generator.generateKeyPair();
        this.publicKey = (ECPublicKeyParameters) pair.getPublic();
        this.privateKey = (ECPrivateKeyParameters) pair.getPrivate();
    }

    /** 未压缩点 04||X||Y，供前端 sm-crypto 使用。 */
    public String publicKeyHex() {
        return Hex.toHexString(publicKey.getQ().getEncoded(false));
    }

    public String decryptPassword(String cipherHex) {
        byte[] input = Hex.decode(cipherHex);
        if (input.length <= 97 || (input[0] & 0xFF) != 0x04) {
            throw new IllegalArgumentException("SM2 密文格式不正确：需 04||C1||C3||C2");
        }
        SM2Engine engine = new SM2Engine(SM2Engine.Mode.C1C3C2);
        engine.init(false, privateKey);
        try {
            return new String(engine.processBlock(input, 0, input.length), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalArgumentException("SM2 解密失败", e);
        }
    }

    public String hashPassword(String raw) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] derived = pbkdf2(raw, salt, PBKDF2_ITERATIONS);
        return "pbkdf2-sm3$" + PBKDF2_ITERATIONS + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(derived);
    }

    public boolean verifyPassword(String raw, String stored) {
        String[] parts = stored == null ? new String[0] : stored.split("\\$");
        if (parts.length != 4) {
            return false;
        }
        byte[] salt = Base64.getDecoder().decode(parts[2]);
        byte[] expected = Base64.getDecoder().decode(parts[3]);
        return MessageDigest.isEqual(pbkdf2(raw, salt, Integer.parseInt(parts[1])), expected);
    }

    private byte[] pbkdf2(String raw, byte[] salt, int iterations) {
        PKCS5S2ParametersGenerator generator = new PKCS5S2ParametersGenerator(new SM3Digest());
        generator.init(raw.getBytes(StandardCharsets.UTF_8), salt, iterations);
        return ((KeyParameter) generator.generateDerivedParameters(256)).getKey();
    }
}