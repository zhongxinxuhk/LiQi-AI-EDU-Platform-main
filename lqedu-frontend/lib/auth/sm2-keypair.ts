import { createHash } from "node:crypto";
import { sm2 } from "sm-crypto";

/**
 * SM2 登录加密密钥对的确定性派生（P1-12）。
 *
 * <p><b>为什么不用 `sm2.generateKeyPairHex(seed)` 直接传种子</b>：那不是「以 seed 为种子」，
 * 而是把 seed 字符串塞进 jsbn 的 `BigInteger` 构造器 —— 只有 ASCII 数字被保留，
 * 字母被当作 a=10…z=35 的「数字」再按 10 进制累加。后果（2026-10-07 实测）：
 * 种子 `"a"` → 私钥 d = 11；16 个字母的种子 → 私钥约 2^53（实测 0x27797f26d671c7）—— 公钥是随挑战
 * 公开下发的，攻击者可离线穷举私钥并解开传输中的凭据信封。这里改为
 * `SHA-256(域标签 ‖ seed)` 取 256 位十六进制，再交给库内 `d = digest mod (n-1) + 1`
 * 的规约 —— 私钥恒定落在 [`1`, `n-1`]，强度只取决于 seed 自身的熵。
 *
 * <p>确定性派生的收益：多实例 / 重启后同一 seed 得到同一密钥对，
 * 挑战（已存入共享存储）在任何实例上都可解密。部署换 seed 即轮换密钥对，
 * 在途挑战（TTL 2 分钟）失效属预期。
 */
export interface Sm2Keypair {
  privateKey: string;
  publicKey: string;
}

/** 域标签：参与哈希，避免同一 seed 在其他用途中派生出同一把密钥。 */
export const SM2_KEYPAIR_DERIVATION_LABEL = "lqedu-sm2-keypair-v1";

/**
 * sm-crypto 的类型声明只声明了单参数版本；运行时（`src/sm2/utils.js`）的
 * `generateKeyPairHex(a, b, c)` 会把 `(value, radix)` 原样交给 jsbn 的 `BigInteger`。
 * 这里需要「以十六进制字符串为标的」的确定性派生，故做一次收窄转换；
 * 升级 sm-crypto 时需重新核对这一契约（下方单测会因行为变化而失败）。
 */
const generateKeyPairFromHexSeed = sm2.generateKeyPairHex as unknown as (
  seed: string,
  radix: number,
) => { privateKey: string; publicKey: string };

/** 由部署密钥派生密钥对：seed → SHA-256 → 标量 ∈ [1, n-1] → 公钥 dG。 */
export function deriveSm2Keypair(seed: string): Sm2Keypair {
  const digest = createHash("sha256")
    .update(`${SM2_KEYPAIR_DERIVATION_LABEL}:${seed}`)
    .digest("hex");
  return generateKeyPairFromHexSeed(digest, 16);
}