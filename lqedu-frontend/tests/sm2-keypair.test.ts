import { describe, expect, it } from "vitest";
import { sm2 } from "sm-crypto";
import { deriveSm2Keypair, SM2_KEYPAIR_DERIVATION_LABEL } from "@/lib/auth/sm2-keypair";

/** SM2 推荐曲线阶 n（GB/T 32918，64 位十六进制小写）。 */
const SM2_ORDER = "fffffffeffffffffffffffffffffffff7203df6b21c6052b53bbf40939d54123";
/** 私钥上界 n - 1：阶的末位为 3，3 → 2 即减一（无借位）；与私钥同为 64 位，字典序比较即数值比较。 */
const SM2_ORDER_MINUS_ONE = SM2_ORDER.slice(0, -1) + "2";

describe("deriveSm2Keypair（P1-12：SM2 密钥对确定性派生）", () => {
  it("升级后保留 0.4.x 的部署密钥派生结果，并可解密旧版密文", () => {
    // 升级前用公开的单测种子生成；不是部署凭据。
    const pair = deriveSm2Keypair("unit-test-seed-0123456789abcdef");
    expect(pair.publicKey).toBe("0445f57e5078913f3e70897a2a8ec0fd6804422c54fcca0d6390a91156251b45bb1e75cc87c3325c6031048c286e6994308c27cdbf37c01c6c2217369ef6dae4c9");
    const legacyCipher = "7eb6ffbfab0a761592ffae4ca6fdb68b2ae116f55f6a3c0b8a496ab572aab4e93c979ef8eb619babf887f3ccca07658a38ca38e07c5faf33e0dcba9562986d8184bc4a4160fd1bc9fbd2b406f52260dc57acd8e0ef309cc2160ed32be23b5023d65efb5315ac96323edac758b61606f6ecd37e63c23f52e18a";
    expect(sm2.doDecrypt(legacyCipher, pair.privateKey, 1)).toBe("legacy-login-key-material");
  });

  it("同一明文的加密使用不同临时密钥且均可恢复", () => {
    const pair = deriveSm2Keypair("unit-test-seed-0123456789abcdef");
    const first = sm2.doEncrypt("登录加密往返", pair.publicKey, 1);
    const second = sm2.doEncrypt("登录加密往返", pair.publicKey, 1);
    expect(first).not.toBe(second);
    expect(sm2.doDecrypt(first, pair.privateKey, 1)).toBe("登录加密往返");
    expect(sm2.doDecrypt(second, pair.privateKey, 1)).toBe("登录加密往返");
  });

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
      expect(privateKey, seed).not.toBe("0".repeat(64));
      expect(privateKey <= SM2_ORDER_MINUS_ONE, seed).toBe(true);
    }
  });

  it("常量自检：阶为 64 位十六进制且首尾与 SM2 推荐参数一致（防再次抄错长度）", () => {
    expect(SM2_ORDER).toHaveLength(64);
    expect(SM2_ORDER).toMatch(/^fffffffe[0-9a-f]{48}39d54123$/);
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
