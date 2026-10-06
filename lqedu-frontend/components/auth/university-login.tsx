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

type LoginView = "account" | "qrcode" | "feishu" | "today-campus";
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
  const returnFromRegister = searchParams.get("from") === "register";

  const isQrView = view === "qrcode" || view === "today-campus";
  const cornerIcon = isQrView ? <Monitor size={34} /> : <QrCode size={36} />;
  const cornerLabel = isQrView ? t("switchToAccount") : t("switchToQr");

  const heading = useMemo(() => {
    if (view === "qrcode") return t("headingQr");
    if (view === "feishu") return t("headingFeishu");
    if (view === "today-campus") return t("headingTodayCampus");
    return title;
  }, [t, title, view]);

  async function loginWithPassword(replaceExisting = false) {
    if (!agreed) {
      setError(t("errAgreement"));
      return;
    }

    if (!account.trim() || !password) {
      setError(t("errMissingAccount"));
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
            }}
          >
            {cornerIcon}
          </button>

          {view === "account" && (
            <div className={styles.accountPanel}>
              <div className={styles.tabs}>
                {[
                  ["account", t("tabAccount")],
                  ["email", t("tabEmail")],
                  ["sms", t("tabSms")],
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
                      placeholder={t("passwordPlaceholder")}
                      autoComplete="current-password"
                    />
                    <button type="button" onClick={() => setShowPassword((value) => !value)} aria-label={t("togglePasswordAria")}>
                      {showPassword ? <Eye size={24} /> : <EyeOff size={24} />}
                    </button>
                  </div>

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
                    ) : t("login")}
                  </button>
                </form>
              ) : (
                <div className={styles.placeholderPanel}>
                  <h2>{activeTab === "email" ? t("emailTitle") : t("smsTitle")}</h2>
                  <p>{activeTab === "email" ? t("emailDesc") : t("smsDesc")}</p>
                  <input placeholder={activeTab === "email" ? t("emailPlaceholder") : t("smsPlaceholder")} />
                  <button className={styles.primaryButton} type="button">{t("sendCode")}</button>
                </div>
              )}

              <Consent agreed={agreed} remember={remember} onAgreedChange={setAgreed} onRememberChange={setRemember} />
              <MoreMethods onSelect={selectLoginMethod} />
            </div>
          )}

          {view === "qrcode" && (
            <div className={styles.qrPanel}>
              <h2>{t("headingQr")}</h2>
              <div className={styles.qrCode} aria-label={t("qrAria")}>
                <span />
              </div>
              <DividerText>{t("qrSupportMethods")}</DividerText>
              <div className={styles.scanMethods}>
                {(["feishu", "chaoxing", "today-campus"] as LoginMethodKey[]).map((method) => {
                  const Icon = METHOD_ICON[method];
                  return (
                    <button key={method} type="button" onClick={() => selectLoginMethod(method)} aria-label={t("scanAria", { method: METHOD_LABEL_KEYS[method] ? t(METHOD_LABEL_KEYS[method]) : method })}>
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
