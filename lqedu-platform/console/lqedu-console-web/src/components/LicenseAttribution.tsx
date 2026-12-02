const REPO_URL = 'https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main';
const LICENSE_URL = `${REPO_URL}/blob/main/LICENSE`;

/**
 * LICENSE 第 4 条要求的控制台署名条。
 * 禁止删除、隐藏、透明化、移出视口或以图片/Canvas 替代文本。
 */
export default function LicenseAttribution() {
  return (
    <aside
      id="license-attribution"
      data-license-attribution="liqi-ai-edu-platform"
      aria-label="项目来源与许可证信息"
      className="lqedu-license-attribution"
    >
      <span className="lqedu-license-brand">LiQi AI 实训平台 · 砺器</span>
      <span className="lqedu-license-sep">·</span>
      <span>开发者 XU ZHONGXIN</span>
      <span className="lqedu-license-sep">·</span>
      <a href={REPO_URL} target="_blank" rel="noreferrer">
        原始仓库 github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main
      </a>
      <span className="lqedu-license-sep">·</span>
      <span>© 2025-2026 海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究院</span>
      <span className="lqedu-license-sep">·</span>
      <a href={LICENSE_URL} target="_blank" rel="noreferrer">
        Source-Available License 1.1
      </a>
      <span className="lqedu-license-sep">·</span>
      <a href="mailto:mail@sec.hn.cn">mail@sec.hn.cn</a>
    </aside>
  );
}