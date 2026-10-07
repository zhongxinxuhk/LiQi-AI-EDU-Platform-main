package cn.sec.hn.lqedu.iam;

import java.io.ByteArrayOutputStream;

/**
 * Base32 编解码（RFC 4648 §6，字母表 A-Z2-7，编码输出无填充）。
 *
 * <p>为什么自实现而不引依赖：TOTP 标准（RFC 6238）要求密钥以 Base32 呈现
 * （{@code otpauth://} 链接与每个认证器 App 的录入格式），而 JDK 没有现成实现；
 * 仓库约定「不为单一功能新引第三方依赖」，且算法本身只有 30 行，反而比多一个
 * 供应链面更可控。
 *
 * <p>解码比编码宽松一档：容忍 {@code =} 填充、空白与大小写；但拒绝非法字符，
 * 并校验尾部零散位必须全为 0（否则说明文本被截断或篡改，宁可报错也不静默产出
 * 一把「看起来对」的密钥）。
 */
public final class Base32Codec {

    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int[] LOOKUP = new int[128];

    static {
        java.util.Arrays.fill(LOOKUP, -1);
        for (int index = 0; index < ALPHABET.length(); index++) {
            char upper = ALPHABET.charAt(index);
            LOOKUP[upper] = index;
            LOOKUP[Character.toLowerCase(upper)] = index;
        }
    }

    private Base32Codec() {
    }

    public static String encode(byte[] data) {
        if (data == null) {
            throw new IllegalArgumentException("待编码数据不能为空。");
        }
        StringBuilder result = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte value : data) {
            buffer = (buffer << 8) | (value & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                result.append(ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            result.append(ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return result.toString();
    }

    public static byte[] decode(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Base32 文本不能为空。");
        }
        ByteArrayOutputStream result = new ByteArrayOutputStream(text.length() * 5 / 8 + 1);
        int buffer = 0;
        int bitsLeft = 0;
        for (int position = 0; position < text.length(); position++) {
            char character = text.charAt(position);
            if (character == '=' || character == ' ' || character == '\t'
                    || character == '\n' || character == '\r') {
                continue;
            }
            int value = character < LOOKUP.length ? LOOKUP[character] : -1;
            if (value < 0) {
                throw new IllegalArgumentException("Base32 文本包含非法字符。");
            }
            buffer = (buffer << 5) | value;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                result.write((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        if (bitsLeft > 0 && (buffer & ((1 << bitsLeft) - 1)) != 0) {
            throw new IllegalArgumentException("Base32 文本尾部存在非零填充位。");
        }
        return result.toByteArray();
    }
}