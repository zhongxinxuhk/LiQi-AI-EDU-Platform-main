import { SYSTEM_INFO, LICENSE_URL } from '@/constants/system';

type Props = {
  /** bar：登录页固定署名条；panel：系统信息页完整标识面板 */
  variant?: 'bar' | 'panel';
};

/**
 * LICENSE 第 4 条要求的项目来源与许可证标识。
 * 系统信息页使用 panel 变体；登录页使用 bar 变体。
 * 禁止删除、隐藏、透明化、移出视口或以图片/Canvas 替代文本。
 */
export default function LicenseAttribution({ variant = 'bar' }: Props) {
  if (variant === 'panel') {
    return (
      <section
        id="license-attribution"
        data-license-attribution="liqi-ai-edu-platform"
        aria-label="项目来源、版本与许可证信息"
        className="lqedu-license-panel"
      >
        <div className="lqedu-license-panel-head">
          <div>
            <div className="lqedu-license-brand">LiQi AI 实训平台 · 砺器</div>
            <div className="lqedu-license-subtitle">
              {SYSTEM_INFO.consoleName} · 控制台 v{SYSTEM_INFO.consoleVersion}
            </div>
          </div>
          <span className="lqedu-license-panel-tag">{SYSTEM_INFO.licenseShortName}</span>
        </div>

        <div className="lqedu-license-grid">
          <div className="lqedu-license-field">
            <span className="lqedu-license-label">开发者 / 维护者</span>
            <span className="lqedu-license-value">{SYSTEM_INFO.developer}</span>
          </div>
          <div className="lqedu-license-field">
            <span className="lqedu-license-label">版权人</span>
            <span className="lqedu-license-value">{SYSTEM_INFO.copyright}</span>
          </div>
          <div className="lqedu-license-field">
            <span className="lqedu-license-label">原始仓库</span>
            <a href={SYSTEM_INFO.repoUrl} target="_blank" rel="noreferrer">
              {SYSTEM_INFO.repoUrl}
            </a>
          </div>
          <div className="lqedu-license-field">
            <span className="lqedu-license-label">许可证</span>
            <a href={LICENSE_URL} target="_blank" rel="noreferrer">
              {SYSTEM_INFO.licenseName}
            </a>
          </div>
          <div className="lqedu-license-field">
            <span className="lqedu-license-label">联系方式</span>
            <a href={`mailto:${SYSTEM_INFO.contact}`}>{SYSTEM_INFO.contact}</a>
          </div>
          <div className="lqedu-license-field">
            <span className="lqedu-license-label">许可性质</span>
            <span className="lqedu-license-value">
              源码公开（source-available），非 OSI 开源；禁止商业使用、对外服务、再分发与换皮套用。
            </span>
          </div>
        </div>

        <p className="lqedu-license-note">
          任何部署都必须保留本页信息，不得删除、隐藏、透明化、移出视口，或以图片、Canvas
          替代文本。高校等教育机构仅可在机构内部用于非盈利教学、实验与科研，并保留完整署名。
        </p>
      </section>
    );
  }

  return (
    <aside
      id="license-attribution"
      data-license-attribution="liqi-ai-edu-platform"
      aria-label="项目来源与许可证信息"
      className="lqedu-license-attribution"
    >
      <span className="lqedu-license-brand">LiQi AI 实训平台 · 砺器</span>
      <span className="lqedu-license-sep">·</span>
      <span>开发者 {SYSTEM_INFO.developer}</span>
      <span className="lqedu-license-sep">·</span>
      <a href={SYSTEM_INFO.repoUrl} target="_blank" rel="noreferrer">
        原始仓库 github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main
      </a>
      <span className="lqedu-license-sep">·</span>
      <span>{SYSTEM_INFO.copyright}</span>
      <span className="lqedu-license-sep">·</span>
      <a href={LICENSE_URL} target="_blank" rel="noreferrer">
        {SYSTEM_INFO.licenseShortName}
      </a>
      <span className="lqedu-license-sep">·</span>
      <a href={`mailto:${SYSTEM_INFO.contact}`}>{SYSTEM_INFO.contact}</a>
    </aside>
  );
}