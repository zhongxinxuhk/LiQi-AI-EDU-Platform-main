/**
 * 头像图片魔数嗅探（P2 收口）。
 *
 * <p>判据只看字节本身：不读文件名、不读 `File.type` 声明 —— 两者都可伪造，
 * 而落库、以及之后回给浏览器的 Content-Type 必须与字节真实内容一致。
 * 与后端 `cn.sec.hn.lqedu.iam.ImageSignature` 保持同一套魔数与白名单
 * （两处独立实现、独立测试；后端是最终裁决，前端只为快速失败与中文提示）。
 */

export type AvatarContentType = "image/jpeg" | "image/png" | "image/webp" | "image/gif";

/** 头像允许的格式（与 i18n「头像仅支持 JPG、PNG、WebP 或 GIF」同口径）。 */
export const AVATAR_CONTENT_TYPES: readonly AvatarContentType[] = [
  "image/jpeg",
  "image/png",
  "image/webp",
  "image/gif",
];

const JPEG_SIGNATURE = [0xff, 0xd8, 0xff];
const PNG_SIGNATURE = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a];
const RIFF_SIGNATURE = [0x52, 0x49, 0x46, 0x46];
const WEBP_SIGNATURE = [0x57, 0x45, 0x42, 0x50];
const GIF87A_SIGNATURE = [0x47, 0x49, 0x46, 0x38, 0x37, 0x61];
const GIF89A_SIGNATURE = [0x47, 0x49, 0x46, 0x38, 0x39, 0x61];

function matchesAt(bytes: Uint8Array, offset: number, signature: number[]): boolean {
  if (bytes.length < offset + signature.length) {
    return false;
  }
  return signature.every((value, index) => bytes[offset + index] === value);
}

/** 嗅探图片类型：命中白名单返回规范 MIME，否则返回 null。 */
export function sniffAvatarContentType(bytes: Uint8Array): AvatarContentType | null {
  if (matchesAt(bytes, 0, JPEG_SIGNATURE)) {
    return "image/jpeg";
  }
  if (matchesAt(bytes, 0, PNG_SIGNATURE)) {
    return "image/png";
  }
  if (matchesAt(bytes, 0, GIF87A_SIGNATURE) || matchesAt(bytes, 0, GIF89A_SIGNATURE)) {
    return "image/gif";
  }
  // WebP = RIFF 容器 + 第 8..11 字节 "WEBP"（第 4..7 字节是容器长度，不参与判型）。
  if (matchesAt(bytes, 0, RIFF_SIGNATURE) && matchesAt(bytes, 8, WEBP_SIGNATURE)) {
    return "image/webp";
  }
  return null;
}