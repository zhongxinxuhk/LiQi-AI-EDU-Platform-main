import styles from "./license-attribution.module.css";

const REPO_URL = "https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main";
const LICENSE_URL = `${REPO_URL}/blob/main/LICENSE`;

type LicenseAttributionVariant = "shell" | "fixed" | "login" | "footer";

/** 项目来源与许可证信息。 */
export function LicenseAttribution({
  variant = "shell",
}: {
  variant?: LicenseAttributionVariant;
}) {
  const className = [
    styles.bar,
    variant === "fixed" ? styles.fixed : "",
    variant === "login" ? styles.login : "",
    variant === "footer" ? styles.footer : "",
  ]
    .filter(Boolean)
    .join(" ");

  return (
    <aside
      id="license-attribution"
      data-license-attribution="forge-ai-lab"
      aria-label="项目来源与许可证信息"
      className={className}
    >
      <div className={styles.inner}>
        <span className={styles.brand}>FORGE AI LAB 砺器 · 人工智能实验室</span>
        <span className={styles.sep} aria-hidden="true">
          ·
        </span>
        <span>开发者 XU ZHONGXIN、Lifan Yang</span>
        <span className={styles.sep} aria-hidden="true">
          ·
        </span>
        <a className={styles.link} href={REPO_URL} target="_blank" rel="noreferrer">
          GitHub 仓库
        </a>
        <span className={styles.sep} aria-hidden="true">
          ·
        </span>
        <span>© 2025-2026 海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究院</span>
        <span className={styles.sep} aria-hidden="true">
          ·
        </span>
        <a className={styles.link} href={LICENSE_URL} target="_blank" rel="noreferrer">
          Source-Available License 1.1
        </a>
        <span className={styles.sep} aria-hidden="true">
          ·
        </span>
        <a className={styles.link} href="mailto:mail@sec.hn.cn">
          mail@sec.hn.cn
        </a>
      </div>
    </aside>
  );
}