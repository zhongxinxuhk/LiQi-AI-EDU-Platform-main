import { describe, expect, it } from "vitest";
import { AVATAR_CONTENT_TYPES, sniffAvatarContentType } from "@/lib/image-signature";

/**
 * 头像魔数嗅探单测（P2）。
 *
 * <p>正例覆盖白名单四种格式；负例刻意包含「前缀相似但不同」的输入
 * （GIF88a / RIFX / RIFF+WAVE / 截断签名），确保判据是「前缀逐字节相等」，
 * 而不是「包含某段字节」。
 */

function bytes(...values: number[]): Uint8Array {
  return new Uint8Array(values);
}

function text(prefix: string, paddedLength = prefix.length): Uint8Array {
  const result = new Uint8Array(paddedLength);
  for (let index = 0; index < prefix.length; index += 1) {
    result[index] = prefix.charCodeAt(index);
  }
  return result;
}

describe("sniffAvatarContentType", () => {
  it("命中白名单四种格式", () => {
    expect(sniffAvatarContentType(bytes(0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10))).toBe("image/jpeg");
    expect(sniffAvatarContentType(bytes(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))).toBe("image/png");
    expect(sniffAvatarContentType(text("GIF87a", 8))).toBe("image/gif");
    expect(sniffAvatarContentType(text("GIF89a", 8))).toBe("image/gif");

    const webp = new Uint8Array(16);
    webp.set(text("RIFF"), 0);
    webp.set(text("WEBP"), 8);
    expect(sniffAvatarContentType(webp)).toBe("image/webp");
  });

  it("拒绝截断签名与空输入", () => {
    expect(sniffAvatarContentType(bytes(0xff, 0xd8))).toBeNull();
    expect(sniffAvatarContentType(bytes(0x89, 0x50, 0x4e, 0x47))).toBeNull();
    expect(sniffAvatarContentType(text("GIF8", 4))).toBeNull();
    expect(sniffAvatarContentType(text("RIFF", 11))).toBeNull();
    expect(sniffAvatarContentType(new Uint8Array(0))).toBeNull();
  });

  it("拒绝形似而非的容器与版本", () => {
    expect(sniffAvatarContentType(text("GIF88a", 6))).toBeNull();

    const wav = new Uint8Array(16);
    wav.set(text("RIFF"), 0);
    wav.set(text("WAVE"), 8);
    expect(sniffAvatarContentType(wav)).toBeNull();
    expect(sniffAvatarContentType(text("RIFX", 16))).toBeNull();
  });

  it("拒绝文本字节，且白名单常量与函数返回值同口径", () => {
    expect(sniffAvatarContentType(new TextEncoder().encode("hello avatar"))).toBeNull();
    expect(AVATAR_CONTENT_TYPES).toEqual(["image/jpeg", "image/png", "image/webp", "image/gif"]);
  });
});