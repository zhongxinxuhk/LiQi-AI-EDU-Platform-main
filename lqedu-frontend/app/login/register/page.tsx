"use client";

import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Link, useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import {
  ArrowRight,
  CheckCircle2,
  GraduationCap,
  Home,
  LoaderCircle,
  Mail,
  MailCheck,
  ShieldCheck,
  UserRound,
  UserPlus,
} from "lucide-react";
import { getTranslations } from "@/lib/static-translations";
import styles from "./register.module.css";

type RegisterRole = "student" | "teacher";

export default function RegisterPage() {
  const t = getTranslations("Login.register");
  const router = useRouter();
  const [role, setRole] = useState<RegisterRole>("student");
  const [form, setForm] = useState({
    email: "",
    emailCode: "",
  });
  const [loading, setLoading] = useState(false);
  const [sendingCode, setSendingCode] = useState(false);
  const [cooldown, setCooldown] = useState(0);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [agreed, setAgreed] = useState(false);

  useEffect(() => {
    if (cooldown <= 0) {
      return;
    }
    const timer = window.setTimeout(() => {
      setCooldown((current) => Math.max(current - 1, 0));
    }, 1000);
    return () => window.clearTimeout(timer);
  }, [cooldown]);

  function selectRole(nextRole: RegisterRole) {
    setRole(nextRole);
    setError("");
  }

  async function sendEmailCode() {
    if (!form.email.trim()) {
      setError(t("errEmailRequired"));
      return;
    }

    setSendingCode(true);
    setMessage("");
    setError("");

    try {
      const response = await fetch("/api/auth/register/email-code", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({ email: form.email }),
      });
      const body = await response.json().catch(() => ({ message: t("errCodeSendFailed") }));

      if (!response.ok) {
        throw new Error(body.message ?? t("errCodeSendFailed"));
      }

      setCooldown(Number(body.cooldownSeconds ?? 60));
      setMessage(t("codeSent"));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("errCodeSendFailed"));
    } finally {
      setSendingCode(false);
    }
  }

  async function submit(event: FormEvent) {
    event.preventDefault();

    if (!agreed) {
      setError(t("errAgreement"));
      return;
    }
    if (!form.email.trim() || !form.emailCode.trim()) {
      setError(t("errEmailCodeRequired"));
      return;
    }

    setLoading(true);
    setMessage("");
    setError("");

    try {
      const response = await fetch("/api/auth/register", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({
          role,
          email: form.email.trim(),
          emailCode: form.emailCode.trim(),
        }),
      });
      const body = await response.json().catch(() => ({ message: t("errRegisterFailed") }));

      if (!response.ok) {
        throw new Error(body.message ?? t("errRegisterFailed"));
      }

      beginNavigationFeedback("register-success");
      router.replace(body.redirectTo);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("errRegisterFailed"));
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className={styles.page}>
      <Link href="/" className={styles.homeLink}>
        <Home size={18} />
        <span>{t("backHome")}</span>
      </Link>

      <main className={styles.registerStage}>
        <section className={styles.card} aria-label={role === "teacher" ? t("cardAriaTeacher") : t("cardAriaStudent")} data-loading={loading}>
          <div className={styles.cardActions}>
            <Link href="/login?from=register" className={styles.backLink}>
              <span>{t("goLogin")}</span>
              <ArrowRight size={18} />
            </Link>
          </div>

          <div className={styles.cardHeader}>
            <span className={styles.logoMark}>
              <UserPlus size={28} />
            </span>
            <div>
              <p className={styles.eyebrow}>{role === "teacher" ? "Teacher Account" : "Student Account"}</p>
              <h1>{role === "teacher" ? t("titleTeacher") : t("titleStudent")}</h1>
              <p>{t("intro")}</p>
            </div>
          </div>

          <form className={styles.form} onSubmit={submit}>
            <div className={styles.roleSwitch} aria-label={t("roleSwitchAria")}>
              <button type="button" data-active={role === "student"} onClick={() => selectRole("student")}>
                <UserRound size={18} />
                <span>{t("roleStudent")}</span>
              </button>
              <button type="button" data-active={role === "teacher"} onClick={() => selectRole("teacher")}>
                <GraduationCap size={18} />
                <span>{t("roleTeacher")}</span>
              </button>
            </div>

            <div className={styles.fieldGrid}>
              <Field icon={<Mail size={18} />} label={t("fieldEmail")} required>
                <div className={styles.codeField}>
                  <input
                    type="email"
                    value={form.email}
                    onChange={(event) => setForm({ ...form, email: event.target.value })}
                    placeholder={t("emailPlaceholder")}
                    autoComplete="email"
                    required
                  />
                  <button
                    type="button"
                    onClick={() => void sendEmailCode()}
                    disabled={sendingCode || cooldown > 0 || !form.email.trim()}
                  >
                    {cooldown > 0 ? `${cooldown}s` : sendingCode ? t("sendCodeSending") : t("sendCodeLabel")}
                  </button>
                </div>
              </Field>
              <Field icon={<MailCheck size={18} />} label={t("fieldEmailCode")} required>
                <input
                  inputMode="numeric"
                  maxLength={6}
                  value={form.emailCode}
                  onChange={(event) => setForm({ ...form, emailCode: event.target.value.replace(/\D/g, "").slice(0, 6) })}
                  placeholder={t("emailCodePlaceholder")}
                  autoComplete="one-time-code"
                  required
                />
              </Field>
            </div>
            <label className={styles.consent}>
              <input type="checkbox" checked={agreed} onChange={(event) => setAgreed(event.target.checked)} />
              <span>
                {t("agreePrefix")} <Link href="#">{t("userAgreement")}</Link> {t("and")} <Link href="#">{t("privacyPolicy")}</Link>
              </span>
            </label>

            {message && (
              <p className={styles.success} role="status">
                <CheckCircle2 size={16} />
                <span>{message}</span>
              </p>
            )}
            {error && <p className={styles.error} role="alert">{error}</p>}

            <button className={styles.primaryButton} type="submit" disabled={loading}>
              {loading ? (
                <span className={styles.buttonBusy}>
                  <LoaderCircle size={20} />
                  {t("registerBusy")}
                </span>
              ) : t("registerSubmit")}
            </button>
          </form>
        </section>
      </main>

      <aside className={styles.brandPanel} aria-label={t("brandAria")}>
        <div className={styles.brandFlow}>
          <p className={styles.eyebrow}>AI Education Platform</p>
          <h2>{t("brandTitle")}</h2>
          <p className={styles.brandText}>
            {t("brandText")}
          </p>
          <div className={styles.flowSteps} aria-label={t("flowAria")}>
            <Step number="01" title={t("stepSelectRoleTitle")} text={t("stepSelectRoleText")} />
            <Step number="02" title={t("stepEmailTitle")} text={t("stepEmailText")} />
            <Step
              number="03"
              title={t("stepProfileTitle")}
              text={t("stepProfileText", { role: role === "teacher" ? t("roleNameTeacher") : t("roleNameStudent") })}
            />
          </div>
        </div>
        <div className={styles.securityLine}>
          <ShieldCheck size={16} />
          <span>{t("securityLine")}</span>
        </div>
      </aside>
    </div>
  );
}

function Field({
  icon,
  label,
  required,
  children,
}: {
  icon: ReactNode;
  label: string;
  required?: boolean;
  children: ReactNode;
}) {
  return (
    <label className={styles.field}>
      <span className={styles.fieldLabel}>
        {icon}
        {label}
        {required && <em>*</em>}
      </span>
      {children}
    </label>
  );
}

function Step({ number, title, text }: { number: string; title: string; text: string }) {
  return (
    <div className={styles.flowStep}>
      <span>{number}</span>
      <div>
        <strong>{title}</strong>
        <p>{text}</p>
      </div>
    </div>
  );
}
