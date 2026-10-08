package cn.sec.hn.lqedu.iam;

/**
 * 图片魔数嗅探（P2 头像上传收口）。
 *
 * <p>为什么不能信客户端声明的 MIME：{@code Content-Type} 与文件后缀都由调用方提供，
 * 改一个字就能把可执行内容贴上 {@code image/png} 的标签；一旦这种声明被原样落库，
 * 之后还会被原样回给浏览器。这里只看字节本身，命中的类型才允许入库。
 *
 * <p>与前端 {@code lib/image-signature.ts} 保持同一套魔数与白名单，两处独立实现、
 * 独立测试（后端是最终裁决，前端只为快速失败与中文提示）。
 */
public final class ImageSignature {

    /** 头像允许的四种规范 MIME（与前端 i18n「头像仅支持 JPG、PNG、WebP 或 GIF」同口径）。 */
    public static final String JPEG = "image/jpeg";
    public static final String PNG = "image/png";
    public static final String WEBP = "image/webp";
    public static final String GIF = "image/gif";

    private static final byte[] PNG_SIGNATURE =
            {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] RIFF_SIGNATURE = {0x52, 0x49, 0x46, 0x46};
    private static final byte[] WEBP_SIGNATURE = {0x57, 0x45, 0x42, 0x50};
    private static final byte[] GIF87A_SIGNATURE = {0x47, 0x49, 0x46, 0x38, 0x37, 0x61};
    private static final byte[] GIF89A_SIGNATURE = {0x47, 0x49, 0x46, 0x38, 0x39, 0x61};

    private ImageSignature() {
    }

    /**
     * 嗅探图片类型：命中白名单返回规范 MIME（{@link #JPEG} 等），否则返回 {@code null}。
     *
     * <p>不读文件名、不读请求头，只认字节前缀 —— 因此「扩展名是 .png、内容是文本」
     * 与「扩展名是 .jpg、内容是 PNG」两类输入都会得到与字节一致的结果。
     */
    public static String sniffContentType(byte[] content) {
        if (content == null) {
            return null;
        }
        if (startsWith(content, (byte) 0xFF, (byte) 0xD8, (byte) 0xFF)) {
            return JPEG;
        }
        if (startsWith(content, PNG_SIGNATURE)) {
            return PNG;
        }
        if (startsWith(content, GIF87A_SIGNATURE) || startsWith(content, GIF89A_SIGNATURE)) {
            return GIF;
        }
        // WebP = RIFF 容器 + 第 8..11 字节 "WEBP"（第 4..7 字节是容器长度，不参与判型）。
        if (startsWith(content, RIFF_SIGNATURE) && matchesAt(content, 8, WEBP_SIGNATURE)) {
            return WEBP;
        }
        return null;
    }

    private static boolean startsWith(byte[] content, byte... signature) {
        return matchesAt(content, 0, signature);
    }

    private static boolean matchesAt(byte[] content, int offset, byte... signature) {
        if (content.length < offset + signature.length) {
            return false;
        }
        for (int index = 0; index < signature.length; index++) {
            if (content[offset + index] != signature[index]) {
                return false;
            }
        }
        return true;
    }
}