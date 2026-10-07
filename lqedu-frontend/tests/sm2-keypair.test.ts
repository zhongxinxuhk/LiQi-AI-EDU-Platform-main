import { describe, expect, it } from "vitest";
import { sm2 } from "sm-crypto";
import { deriveSm2Keypair, SM2_KEYPAIR_DERIVATION_LABEL } from "@/lib/auth/sm2-keypair";

/** n - 1（SM2 曲线阶 - 1，64 位十六进制小写）：与私钥同为 64 位，字典序比较即数值比较。 */
const SM2_ORDER_MINUS_ONE = "fffffffefefefefefefefefefefefefef7203df6b21c6052b53bbf40939d54122";

describe("deriveSm2Keypair（P1-12：SM2 密钥对确定性派生）", () => {
  it("同一种子恒定派生出同一密钥对（多实例 / 重启一致）", () => {
    expect(deriveSm2Keypair("unit-test-seed-0123456789abcdef"))
      .toEqual(deriveSm2Keypair("unit-test-seed-0123456789abcdef"));
  });

  it("不同种子派生出不同密钥对", () => {
    const a = deriveSm2Keypair("unit-test-seed-0123456789abcdef");
    const b = deriveSm2Keypair("unit-test-seed-fedcba9876543210");
    expect(a.privateKey).not.toBe(b.privateKey);
    expect(a.publicKey).not.toBe(b.publicKey);
  });

  it("私钥为 64 位十六进制且落在 [1, n-1]", () => {
    for (const seed of ["a", "seed-with-letters-only", "0123456789", SM2_KEYPAIR_DERIVATION_LABEL]) {
      const { privateKey } = deriveSm2Keypair(seed);
      expect(privateKey, seed).toMatch(/^[0-9a-f]{64}$/);
      expect(privateKey > "0".repeat(64), seed).toBe(true);
      expect(privateKey <= SM2_ORDER_MINUS_ONE, seed).toBe(true);
    }
  });

  it("公钥为 130 位未压缩格式且通过 sm-crypto 校验", () => {
    const { publicKey } = deriveSm2Keypair("unit-test-seed-0123456789abcdef");
    expect(publicKey).toMatch(/^04[0-9a-f]{128}$/);
    expect(sm2.verifyPublicKey(publicKey)).toBe(true);
  });

  it("回归：字母种子不再产生小私钥（旧实现 `sm2.generateKeyPairHex(\"a\")` → d=11）", () => {
    // 旧实现把种子当十进制数字解析：字母按 a=10…z=35 累加 → 纯字母种子得到极小私钥。
    // 新实现走 SHA-256：私钥应接近满 256 位（「高 128 位不全为 0」是宽松但足以拦住回归的下界）。
    for (const seed of ["a", "abcdef", "a".repeat(16)]) {
      const { privateKey } = deriveSm2Keypair(seed);
      expect(privateKey.slice(0, 32), seed).not.toBe("0".repeat(32));
    }
  });
});