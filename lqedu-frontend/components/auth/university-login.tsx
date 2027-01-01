"use client";

import { useEffect, useMemo, useState } from "react";
import { Link, useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import { useSearchParams } from "next/navigation";
import { QRCode } from "antd";
import { ArrowLeft, Eye, EyeOff, Home, LoaderCircle, Monitor, QrCode, ShieldCheck, UserRound } from "lucide-react";
import { FeishuIcon, ChaoxingIcon, TodayCampusIcon } from "@/components/auth/provider-icons";
import { LicenseAttribution } from "@/components/legal/license-attribution";
import {
  createSecureLoginEnvelope,
  fetchAuthChallenge,
  submitSecureLogin,
  type LoginConflict,
} from "@/lib/auth/secure-login";
import styles from "./university-login.module.css";

type LoginView = "account" | "qrcode" | "feishu" | "today-campus";
type OAuthLoginMethodKey = "feishu" | "chaoxing" | "today-campus";
type LoginMethodKey = OAuthLoginMethodKey | "today-campus" | "account";

interface UniversityLoginProps {
  title: string;
  subtitle: string;
  accountPlaceholder: string;
}

interface FeishuApp {
  appId: string;
  organization: string;
}

const METHOD_ICON: Record<LoginMethodKey, React.ElementType> = {
  feishu: FeishuIcon,
  chaoxing: ChaoxingIcon,
  "today-campus": TodayCampusIcon,
  account: UserRound,
};

const METHOD_LABEL: Record<LoginMethodKey, string> = {
  feishu: "飞书",
  chaoxing: "超星学习通",
  "today-campus": "今日校园",
  account: "账号密码",
};

const LOGIN_METHODS: LoginMethodKey[] = ["feishu", "chaoxing", "today-campus", "account"];
const TODAY_CAMPUS_OAUTH_PATH = "/api/auth/oauth/today-campus?role=unified";

export function UniversityLogin({
  title,
  subtitle,
  accountPlaceholder,
}: UniversityLoginProps) {
  const router = useRouter();
  const searchParams = useSearchParams();
  const [view, setView] = useState<LoginView>("feishu");
  const [activeTab, setActiveTab] = useState<"account" | "email" | "sms">("account");
  const [account, setAccount] = useState("");
  const [password, setPassword] = useState("");
  const [remember, setRemember] = useState(true);
  const [agreed, setAgreed] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(searchParams.get("error") ?? "");
  const [conflict, setConflict] = useState<LoginConflict | null>(null);
  const [todayCampusLoginUrl] = useState(() =>
    typeof window === "undefined"
      ? TODAY_CAMPUS_OAUTH_PATH
      : new URL(TODAY_CAMPUS_OAUTH_PATH, window.location.origin).toString()
  );
  const [feishuApps, setFeishuApps] = useState<FeishuApp[]>([]);
  const [feishuAppId, setFeishuAppId] = useState("");
  const [feishuAppsLoading, setFeishuAppsLoading] = useState(true);
  const [feishuAppsError, setFeishuAppsError] = useState("");
  const returnFromRegister = searchParams.get("from") === "register";

  useEffect(() => {
    let cancelled = false;
    fetch("/api/auth/oauth/feishu/apps", { cache: "no-store" })
      .then(async (response) => {
        const body = await response.json();
        if (!response.ok) {
          throw new Error(body.message ?? "获取飞书组织应用失败。");
        }
        if (!Array.isArray(body)) {
          throw new Error("飞书组织应用返回格式异常。");
        }
        return body as FeishuApp[];
      })
      .then((apps) => {
        if (cancelled) return;
        setFeishuApps(apps);
        setFeishuAppId((current) => current || apps[0]?.appId || "");
      })
      .catch((error) => {
        if (!cancelled) {
          setFeishuAppsError(error instanceof Error ? error.message : "获取飞书组织应用失败。");
        }
      })
      .finally(() => {
        if (!cancelled) setFeishuAppsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const feishuOrganizationCounts = useMemo(() => {
    const counts = new Map<string, number>();
    for (const app of feishuApps) {
      counts.set(app.organization, (counts.get(app.organization) ?? 0) + 1);
    }
    return counts;
  }, [feishuApps]);

  const isQrView = view === "qrcode" || view === "today-campus";
  const cornerIcon = isQrView ? <Monitor size={34} /> : <QrCode size={36} />;
  const cornerLabel = isQrView ? "切换到账号密码登录" : "切换到扫码登录";

  const heading = useMemo(() => {
    if (view === "qrcode") return "扫码登录";
    if (view === "feishu") return "飞书快捷登录";
    if (view === "today-campus") return "今日校园扫码登录";
    return title;
  }, [title, view]);

  async function loginWithPassword(replaceExisting = false) {
    if (!agreed) {
      setError("请先阅读并同意用户协议和隐私政策。");
      return;
    }

    if (!account.trim() || !password) {
      setError("请输入账号和密码。");
      return;
    }

    setLoading(true);
    setError("");
    setConflict(null);

    try {
      const challenge = await fetchAuthChallenge("student");
      const envelope = await createSecureLoginEnvelope({
        username: account.trim(),
        password,
        role: "student",
        remember,
        challenge,
      });
      const result = await submitSecureLogin({ envelope, replaceExisting });

      if (!result.ok) {
        setConflict(result.conflict);
        return;
      }

      beginNavigationFeedback("login-success");
      router.push(result.data.redirectTo);
    } catch (err) {
      setError(err instanceof Error ? err.message : "登录失败，请稍后重试。");
    } finally {
      setLoading(false);
    }
  }

  function startProviderLogin(method: OAuthLoginMethodKey) {
    if (!agreed) {
      setError("请先阅读并同意用户协议和隐私政策。");
      return;
    }

    let target = `/api/auth/oauth/${method}?role=unified`;
    if (method === "feishu") {
      const appId = feishuAppId || feishuApps[0]?.appId;
      if (!appId) {
        setError(feishuAppsError || "飞书登录尚未配置，请联系管理员。");
        return;
      }
      target += `&app=${encodeURIComponent(appId)}`;
    }

    beginNavigationFeedback("oauth-login");
    // eslint-disable-next-line @next/next/no-location-assign-relative-destination -- OAuth 授权跳转需完整浏览器重定向以触发后端 302
    window.location.href = target;
  }

  function selectLoginMethod(method: LoginMethodKey) {
    setError("");
    setConflict(null);

    if (method === "account") {
      setView("account");
      return;
    }

    if (method === "feishu") {
      setView("feishu");
      return;
    }

    if (method === "today-campus") {
      setView("today-campus");
      return;
    }

    startProviderLogin(method);
  }

  return (
    <div className={styles.page}>
      <div className={styles.topActions}>
        <Link href="/" className={styles.homeLink}>
          <Home size={18} />
          <span>返回首页</span>
        </Link>
      </div>
      <section className={styles.brandPanel} aria-label="平台介绍">
        <div className={styles.brandFlow}>
          <p className={styles.eyebrow}>FORGE AI LAB</p>
          <h1>高校人工智能<br />教学与实验平台</h1>
          <p className={styles.brandText}>
            课程管理、在线实验、模型实训与算力调度，统一在同一套账号和权限体系中
          </p>
        </div>
        <div className={styles.securityLine}>
          <ShieldCheck size={16} />
          <span>SM2 + SM4 混合加密 / 单设备会话策略</span>
        </div>
      </section>

      <main className={styles.loginStage}>
        <section
          className={`${styles.card} ${returnFromRegister ? styles.cardReturnFromRegister : ""}`}
          aria-label={`${heading} · ${subtitle}`}
          data-loading={loading}
        >
          <Link href="/login/register" className={styles.cardRegisterLink}>
            <ArrowLeft size={18} />
            <span>前往注册</span>
          </Link>
          <button
            type="button"
            className={styles.cornerSwitch}
            aria-label={cornerLabel}
            onClick={() => {
              setView((current) => current === "today-campus" ? "account" : "today-campus");
              setError("");
              setConflict(null);
            }}
          >
            {cornerIcon}
          </button>

          {view === "account" && (
            <div className={styles.accountPanel}>
              <div className={styles.tabs}>
                {[
                  ["account", "账号密码"],
                  ["email", "邮件验证"],
                  ["sms", "短信验证"],
                ].map(([key, label]) => (
                  <button
                    key={key}
                    type="button"
                    data-active={activeTab === key}
                    onClick={() => setActiveTab(key as typeof activeTab)}
                  >
                    {label}
                  </button>
                ))}
              </div>

              {activeTab === "account" ? (
                <form
                  className={styles.form}
                  onSubmit={(event) => {
                    event.preventDefault();
                    void loginWithPassword();
                  }}
                >
                  <input
                    value={account}
                    onChange={(event) => setAccount(event.target.value)}
                    placeholder={accountPlaceholder}
                    autoComplete="username"
                  />
                  <div className={styles.passwordField}>
                    <input
                      value={password}
                      onChange={(event) => setPassword(event.target.value)}
                      type={showPassword ? "text" : "password"}
                      placeholder="请输入密码"
                      autoComplete="current-password"
                    />
                    <button type="button" onClick={() => setShowPassword((value) => !value)} aria-label="显示或隐藏密码">
                      {showPassword ? <Eye size={24} /> : <EyeOff size={24} />}
                    </button>
                  </div>

                  <div className={styles.rowBetween}>
                    <span>
                      首次使用请点击<Link href="/login/register">注册账号</Link>
                    </span>
                    <Link href="#">忘记密码</Link>
                  </div>

                  {error && <p className={styles.error} role="alert">{error}</p>}

                  {conflict && (
                    <div className={styles.conflict}>
                      <strong>检测到账号已在其他设备登录</strong>
                      <span>{conflict.deviceLabel ? `当前在线设备：${conflict.deviceLabel}` : conflict.message}</span>
                      <button type="button" onClick={() => void loginWithPassword(true)}>
                        替换原会话并登录
                      </button>
                    </div>
                  )}

                  <button className={styles.primaryButton} type="submit" disabled={loading}>
                    {loading ? (
                      <span className={styles.buttonBusy}>
                        <LoaderCircle size={20} />
                        正在校验身份
                      </span>
                    ) : "登 录"}
                  </button>
                </form>
              ) : (
                <div className={styles.placeholderPanel}>
                  <h2>{activeTab === "email" ? "邮件验证登录" : "短信验证登录"}</h2>
                  <p>{activeTab === "email" ? "请输入学校邮箱获取验证码。" : "请输入绑定手机号获取验证码。"}</p>
                  <input placeholder={activeTab === "email" ? "请输入邮箱" : "请输入手机号"} />
                  <button className={styles.primaryButton} type="button">获取验证码</button>
                </div>
              )}

              <Consent agreed={agreed} remember={remember} onAgreedChange={setAgreed} onRememberChange={setRemember} />
              <MoreMethods onSelect={selectLoginMethod} />
            </div>
          )}

          {view === "qrcode" && (
            <div className={styles.qrPanel}>
              <h2>扫码登录</h2>
              <div className={styles.qrCode} aria-label="登录二维码">
                <span />
              </div>
              <DividerText>支持以下扫码方式</DividerText>
              <div className={styles.scanMethods}>
                {(["feishu", "chaoxing", "today-campus"] as LoginMethodKey[]).map((method) => {
                  const Icon = METHOD_ICON[method];
                  return (
                    <button key={method} type="button" onClick={() => selectLoginMethod(method)} aria-label={`${METHOD_LABEL[method]}扫码`}>
                      <Icon />
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          {view === "today-campus" && (
            <div className={`${styles.qrPanel} ${styles.todayCampusPanel}`}>
              <div className={styles.bigProviderIcon}>
                <TodayCampusIcon />
              </div>
              <h2>今日校园扫码登录</h2>
              <div className={styles.realQrCode} aria-label="今日校园登录二维码">
                <QRCode
                  type="svg"
                  value={todayCampusLoginUrl}
                  icon="/today-campus-logo.png"
                  iconSize={54}
                  size={236}
                  errorLevel="H"
                  bordered={false}
                />
              </div>
              <p className={styles.qrDescription}>打开今日校园 App 扫码登录</p>
              {error && <p className={styles.error} role="alert">{error}</p>}
              <button className={styles.primaryButton} type="button" onClick={() => startProviderLogin("today-campus")}>
                今日校园账号登录
              </button>
              <Consent agreed={agreed} remember={remember} onAgreedChange={setAgreed} onRememberChange={setRemember} compact />
              <MoreMethods onSelect={selectLoginMethod} compact />
            </div>
          )}

          {view === "feishu" && (
            <div className={styles.feishuPanel}>
              <div className={styles.bigProviderIcon}>
                <FeishuIcon />
              </div>
              <h2>飞书快捷登录</h2>
              <p>
                {feishuAppsLoading
                  ? "正在读取组织应用…"
                  : feishuApps.length === 0
                    ? feishuAppsError
                      ? "暂时无法读取飞书组织应用"
                      : "飞书登录尚未配置，请联系管理员。"
                    : feishuApps.length > 1
                      ? "请选择所属组织后一键登录"
                      : "点击一键登录可快速授权登录统一身份认证平台"}
              </p>
              {feishuApps.length > 1 && (
                <label className={styles.feishuSelectWrap}>
                  <span>所属组织</span>
                  <select
                    value={feishuAppId}
                    onChange={(event) => setFeishuAppId(event.target.value)}
                    aria-label="选择飞书所属组织"
                  >
                    {feishuApps.map((app) => (
                      <option key={app.appId} value={app.appId}>
                        {(feishuOrganizationCounts.get(app.organization) ?? 0) > 1
                          ? `${app.organization} · ${app.appId}`
                          : app.organization}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              {!feishuAppsLoading && feishuApps.length === 1 && (
                <div className={styles.feishuOrgHint}>所属组织：{feishuApps[0].organization}</div>
              )}
              {!feishuAppsLoading && feishuApps.length === 0 && feishuAppsError && (
                <p className={styles.error} role="alert">{feishuAppsError}</p>
              )}
              {error && <p className={styles.error} role="alert">{error}</p>}
              <button
                className={styles.primaryButton}
                type="button"
                disabled={feishuAppsLoading || feishuApps.length === 0}
                onClick={() => startProviderLogin("feishu")}
              >
                一键登录
              </button>
              <Consent agreed={agreed} remember={remember} onAgreedChange={setAgreed} onRememberChange={setRemember} compact />
              <MoreMethods onSelect={selectLoginMethod} compact />
            </div>
          )}
        </section>
      </main>
      <LicenseAttribution variant="login" />
    </div>
  );
}

function Consent({
  agreed,
  remember,
  compact,
  onAgreedChange,
  onRememberChange,
}: {
  agreed: boolean;
  remember: boolean;
  compact?: boolean;
  onAgreedChange: (value: boolean) => void;
  onRememberChange: (value: boolean) => void;
}) {
  return (
    <div className={compact ? styles.compactConsent : styles.consent}>
      <label>
        <input type="checkbox" checked={agreed} onChange={(event) => onAgreedChange(event.target.checked)} />
        <span>
          我已阅读并同意 <Link href="#">用户协议</Link> 和 <Link href="#">隐私政策</Link>
        </span>
      </label>
      {!compact && (
        <label>
          <input type="checkbox" checked={remember} onChange={(event) => onRememberChange(event.target.checked)} />
          <span>记住我的登录账号</span>
        </label>
      )}
    </div>
  );
}

function MoreMethods({
  compact,
  onSelect,
}: {
  compact?: boolean;
  onSelect: (method: LoginMethodKey) => void;
}) {
  return (
    <div className={compact ? styles.compactMethods : styles.moreMethods}>
      <DividerText>更多登录方式</DividerText>
      <div className={styles.methodList}>
        {LOGIN_METHODS.map((method) => {
          const Icon = METHOD_ICON[method];
          return (
            <button key={method} type="button" onClick={() => onSelect(method)} title={METHOD_LABEL[method]}>
              <Icon />
            </button>
          );
        })}
      </div>
    </div>
  );
}

function DividerText({ children }: { children: React.ReactNode }) {
  return (
    <div className={styles.dividerText}>
      <span />
      <strong>{children}</strong>
      <span />
    </div>
  );
}
