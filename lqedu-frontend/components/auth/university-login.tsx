"use client";

import { useMemo, useState } from "react";
import { Link, useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import { useSearchParams } from "next/navigation";
import { QRCode } from "antd";
import { ArrowLeft, Eye, EyeOff, Home, LoaderCircle, Monitor, QrCode, ShieldCheck, UserRound } from "lucide-react";
import { FeishuIcon, ChaoxingIcon, TodayCampusIcon } from "@/components/auth/provider-icons";
import { getTranslations } from "@/lib/static-translations";
import {
  createSecureLoginEnvelope,
  fetchAuthChallenge,
  submitSecureLogin,
  type LoginConflict,
} from "@/lib/auth/secure-login";
import styles from "./university-login.module.css";

type LoginView = "account" | "feishu" | "today-campus";
type OAuthLoginMethodKey = "feishu" | "chaoxing" | "today-campus";
type LoginMethodKey = OAuthLoginMethodKey | "today-campus" | "account";

interface UniversityLoginProps {
  title: string;
  subtitle: string;
  accountPlaceholder: string;
}

const METHOD_ICON: Record<LoginMethodKey, React.ElementType> = {
  feishu: FeishuIcon,
  chaoxing: ChaoxingIcon,
  "today-campus": TodayCampusIcon,
  account: UserRound,
};

const METHOD_LABEL_KEYS: Record<LoginMethodKey, string> = {
  feishu: "methodFeishu",
  chaoxing: "methodChaoxing",
  "today-campus": "methodTodayCampus",
  account: "methodAccount",
};

const LOGIN_METHODS: LoginMethodKey[] = ["feishu", "chaoxing", "today-campus", "account"];
const TODAY_CAMPUS_OAUTH_PATH = "/api/auth/oauth/today-campus?role=unified";

export function UniversityLogin({
  title,
  subtitle,
  accountPlaceholder,
}: UniversityLoginProps) {
  const t = getTranslations("Login.university");
  const router = useRouter();
  const searchParams = useSearchParams();
  const [view, setView] = useState<LoginView>("feishu");
  const [account, setAccount] = useState("");
  const [password, setPassword] = useState("");
  const [remember, setRemember] = useState(true);
  const [agreed, setAgreed] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(searchParams.get("error") ?? "");
  const [conflict, setConflict] = useState<LoginConflict | null>(null);
  // 两步验证（P1-20）：第一步（密码）通过后后端回 requiresTwoFactor，
  // 界面切到第二步收集验证码；换账号 / 换登录方式时整体复位。
  const [twoFactorRequired, setTwoFactorRequired] = useState(false);
  const [totpCode, setTotpCode] = useState("");
  const [todayCampusLoginUrl] = useState(() =>
    typeof window === "undefined"
      ? TODAY_CAMPUS_OAUTH_PATH
      : new URL(TODAY_CAMPUS_OAUTH_PATH, window.location.origin).toString()
  );
  const returnFromRegister = searchParams.get("from") === "register";

  const isQrView = view === "today-campus";
  const cornerIcon = isQrView ? <Monitor size={34} /> : <QrCode size={36} />;
  const cornerLabel = isQrView ? t("switchToAccount") : t("switchToQr");

  const heading = useMemo(() => {
    if (view === "feishu") return t("headingFeishu");
    if (view === "today-campus") return t("headingTodayCampus");
    return title;
  }, [t, title, view]);

  async function loginWithPassword(replaceExisting = false) {
    // 「替换会话」重试：把 409 响应的短时票据原样带回（两步验证刚已通过，免二次要码）。
    const twoFactorTicket = replaceExisting ? conflict?.twoFactorTicket : undefined;
    if (!agreed) {
      setError(t("errAgreement"));
      return;
    }

    if (!account.trim() || !password) {
      setError(t("errMissingAccount"));
      return;
    }

    if (twoFactorRequired && !totpCode.trim()) {
      setError(t("errTotpRequired"));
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
        totpCode: twoFactorRequired ? totpCode.trim() : undefined,
      });
      const result = await submitSecureLogin({ envelope, replaceExisting, twoFactorTicket });

      if (!result.ok) {
        setConflict(result.conflict);
        return;
      }

      if (result.data.requiresTwoFactor) {
        // 第二步：不跳转、不报错，只把验证码输入框亮出来（密码仍在内存中，重提交时随信封再加密一次）
        setTwoFactorRequired(true);
        return;
      }

      beginNavigationFeedback("login-success");
      router.push(result.data.redirectTo);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("errLoginFailed"));
    } finally {
      setLoading(false);
    }
  }

  function startProviderLogin(method: OAuthLoginMethodKey) {
    if (!agreed) {
      setError(t("errAgreement"));
      return;
    }

    beginNavigationFeedback("oauth-login");
    window.location.href = `/api/auth/oauth/${method}?role=unified`;
  }

  function selectLoginMethod(method: LoginMethodKey) {
    setError("");
    setConflict(null);
    setTwoFactorRequired(false);
    setTotpCode("");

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
          <span>{t("backHome")}</span>
        </Link>
      </div>
      <section className={styles.brandPanel} aria-label={t("brandAria")}>
        <div className={styles.brandFlow}>
          <p className={styles.eyebrow}>AI Education Platform</p>
          <h1>{t("brandTitle")}</h1>
          <p className={styles.brandText}>
            {t("brandText")}
          </p>
        </div>
        <div className={styles.securityLine}>
          <ShieldCheck size={16} />
          <span>{t("securityLine")}</span>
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
            <span>{t("goRegister")}</span>
          </Link>
          <button
            type="button"
            className={styles.cornerSwitch}
            aria-label={cornerLabel}
            onClick={() => {
              setView((current) => current === "today-campus" ? "account" : "today-campus");
              setError("");
              setConflict(null);
              setTwoFactorRequired(false);
              setTotpCode("");
            }}
          >
            {cornerIcon}
          </button>

          {view === "account" && (
            <div className={styles.accountPanel}>
              <div className={styles.tabs}>
                <span data-active="true">{t("tabAccount")}</span>
              </div>

              <form
                className={styles.form}
                onSubmit={(event) => {
                  event.preventDefault();
                  void loginWithPassword();
                }}
              >
                <input
                  value={account}
                  onChange={(event) => {
                    setAccount(event.target.value);
                    // 换账号即第一步重新来过：沿用上一步的验证码会打到别的账号上
                    if (twoFactorRequired) {
                      setTwoFactorRequired(false);
                      setTotpCode("");
                    }
                  }}
                  placeholder={accountPlaceholder}
                  autoComplete="username"
                />
                <div className={styles.passwordField}>
                  <input
                    value={password}
                    onChange={(event) => setPassword(event.target.value)}
                    type={showPassword ? "text" : "password"}
                    placeholder={t("passwordPlaceholder")}
                    autoComplete="current-password"
                  />
                  <button type="button" onClick={() => setShowPassword((value) => !value)} aria-label={t("togglePasswordAria")}>
                    {showPassword ? <Eye size={24} /> : <EyeOff size={24} />}
                  </button>
                </div>

                {twoFactorRequired && (
                  <div className={styles.twoFactorField}>
                    <input
                      value={totpCode}
                      onChange={(event) => setTotpCode(event.target.value)}
                      placeholder={t("twoFactorPlaceholder")}
                      autoComplete="one-time-code"
                      maxLength={12}
                      aria-label={t("twoFactorLabel")}
                    />
                    <p className={styles.twoFactorHint}>{t("twoFactorHint")}</p>
                  </div>
                )}

                <div className={styles.rowBetween}>
                  <span>
                    {t("firstUsePrefix")}<Link href="/login/register">{t("registerAccount")}</Link>
                  </span>
                  <Link href="#">{t("forgotPassword")}</Link>
                </div>

                {error && <p className={styles.error} role="alert">{error}</p>}

                {conflict && (
                  <div className={styles.conflict}>
                    <strong>{t("conflictTitle")}</strong>
                    <span>{conflict.deviceLabel ? t("conflictDevice", { device: conflict.deviceLabel }) : conflict.message}</span>
                    <button type="button" onClick={() => void loginWithPassword(true)}>
                      {t("conflictReplace")}
                    </button>
                  </div>
                )}

                <button className={styles.primaryButton} type="submit" disabled={loading}>
                  {loading ? (
                    <span className={styles.buttonBusy}>
                      <LoaderCircle size={20} />
                      {t("verifying")}
                    </span>
                  ) : twoFactorRequired ? (
                    t("verifyAndLogin")
                  ) : (
                    t("login")
                  )}
                </button>
              </form>

              <Consent agreed={agreed} remember={remember} onAgreedChange={setAgreed} onRememberChange={setRemember} />
              <MoreMethods onSelect={selectLoginMethod} />
            </div>
          )}

          {view === "today-campus" && (
            <div className={`${styles.qrPanel} ${styles.todayCampusPanel}`}>
              <div className={styles.bigProviderIcon}>
                <TodayCampusIcon />
              </div>
              <h2>{t("headingTodayCampus")}</h2>
              <div className={styles.realQrCode} aria-label={t("todayCampusQrAria")}>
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
              <p className={styles.qrDescription}>{t("todayCampusOpenApp")}</p>
              {error && <p className={styles.error} role="alert">{error}</p>}
              <button className={styles.primaryButton} type="button" onClick={() => startProviderLogin("today-campus")}>
                {t("todayCampusAccountLogin")}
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
              <h2>{t("headingFeishu")}</h2>
              <p>{t("feishuDesc")}</p>
              {error && <p className={styles.error} role="alert">{error}</p>}
              <button className={styles.primaryButton} type="button" onClick={() => startProviderLogin("feishu")}>
                {t("oneClickLogin")}
              </button>
              <Consent agreed={agreed} remember={remember} onAgreedChange={setAgreed} onRememberChange={setRemember} compact />
              <MoreMethods onSelect={selectLoginMethod} compact />
            </div>
          )}
        </section>
      </main>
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
  const t = getTranslations("Login.university");
  return (
    <div className={compact ? styles.compactConsent : styles.consent}>
      <label>
        <input type="checkbox" checked={agreed} onChange={(event) => onAgreedChange(event.target.checked)} />
        <span>
          {t("agreePrefix")} <Link href="#">{t("userAgreement")}</Link> {t("and")} <Link href="#">{t("privacyPolicy")}</Link>
        </span>
      </label>
      {!compact && (
        <label>
          <input type="checkbox" checked={remember} onChange={(event) => onRememberChange(event.target.checked)} />
          <span>{t("rememberAccount")}</span>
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
  const t = getTranslations("Login.university");
  return (
    <div className={compact ? styles.compactMethods : styles.moreMethods}>
      <DividerText>{t("moreMethods")}</DividerText>
      <div className={styles.methodList}>
        {LOGIN_METHODS.map((method) => {
          const Icon = METHOD_ICON[method];
          return (
            <button key={method} type="button" onClick={() => onSelect(method)} title={METHOD_LABEL_KEYS[method] ? t(METHOD_LABEL_KEYS[method]) : method}>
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
