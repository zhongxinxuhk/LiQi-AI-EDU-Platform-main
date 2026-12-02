import styles from "./license-attribution.module.css";

const REPO_URL = "https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main";
const LICENSE_URL = `${REPO_URL}/blob/main/LICENSE`;

type LicenseAttributionVariant = "shell" | "fixed" | "login" | "footer";

/**
 * 项目来源与许可证署名。
 *
 * 注意：本组件是 LICENSE 第 4 条要求的可见署名实现。
 * 禁止删除、隐藏、透明化、移出视口或以图片/Canvas 替代文本；
 * 修改本组件前请先阅读 LICENSE 与 README 的「许可证与署名」章节。
 */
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
      data-license-attribution="liqi-ai-edu-platform"
      aria-label="项目来源与许可证信息"
      className={className}
    >
      <div className={styles.inner}>
        <span className={styles.brand}>LiQi AI 实训平台 · 砺器</span>
        <span className={styles.sep} aria-hidden="true">
          ·
        </span>
        <span>开发者 XU ZHONGXIN</span>
        <span className={styles.sep} aria-hidden="true">
          ·
        </span>
        <a className={styles.link} href={REPO_URL} target="_blank" rel="noreferrer">
          原始仓库 github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main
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