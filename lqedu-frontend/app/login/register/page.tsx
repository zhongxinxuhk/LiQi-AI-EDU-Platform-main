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
import styles from "./register.module.css";

type RegisterRole = "student" | "teacher";

export default function RegisterPage() {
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
      setError("请先填写邮箱地址。");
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
      const body = await response.json().catch(() => ({ message: "验证码发送失败，请稍后重试。" }));

      if (!response.ok) {
        throw new Error(body.message ?? "验证码发送失败，请稍后重试。");
      }

      setCooldown(Number(body.cooldownSeconds ?? 60));
      setMessage("验证码已发送，请查收邮箱。");
    } catch (err) {
      setError(err instanceof Error ? err.message : "验证码发送失败，请稍后重试。");
    } finally {
      setSendingCode(false);
    }
  }

  async function submit(event: FormEvent) {
    event.preventDefault();

    if (!agreed) {
      setError("请先阅读并同意用户协议和隐私政策。");
      return;
    }
    if (!form.email.trim() || !form.emailCode.trim()) {
      setError("请填写邮箱和验证码。");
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
      const body = await response.json().catch(() => ({ message: "注册失败，请稍后重试。" }));

      if (!response.ok) {
        throw new Error(body.message ?? "注册失败，请稍后重试。");
      }

      beginNavigationFeedback("register-success");
      router.replace(body.redirectTo);
    } catch (err) {
      setError(err instanceof Error ? err.message : "注册失败，请稍后重试。");
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className={styles.page}>
      <Link href="/" className={styles.homeLink}>
        <Home size={18} />
        <span>返回首页</span>
      </Link>

      <main className={styles.registerStage}>
        <section className={styles.card} aria-label={role === "teacher" ? "注册教师账号" : "注册学生账号"} data-loading={loading}>
          <div className={styles.cardActions}>
            <Link href="/login?from=register" className={styles.backLink}>
              <span>前往登录</span>
              <ArrowRight size={18} />
            </Link>
          </div>

          <div className={styles.cardHeader}>
            <span className={styles.logoMark}>
              <UserPlus size={28} />
            </span>
            <div>
              <p className={styles.eyebrow}>{role === "teacher" ? "Teacher Account" : "Student Account"}</p>
              <h1>{role === "teacher" ? "注册教师身份" : "注册学生身份"}</h1>
              <p>先用邮箱完成注册并进入系统，姓名、密码和学校院系稍后到账户设置补全。</p>
            </div>
          </div>

          <form className={styles.form} onSubmit={submit}>
            <div className={styles.roleSwitch} aria-label="选择注册账号类型">
              <button type="button" data-active={role === "student"} onClick={() => selectRole("student")}>
                <UserRound size={18} />
                <span>学生账号</span>
              </button>
              <button type="button" data-active={role === "teacher"} onClick={() => selectRole("teacher")}>
                <GraduationCap size={18} />
                <span>教师账号</span>
              </button>
            </div>

            <div className={styles.fieldGrid}>
              <Field icon={<Mail size={18} />} label="邮箱" required>
                <div className={styles.codeField}>
                  <input
                    type="email"
                    value={form.email}
                    onChange={(event) => setForm({ ...form, email: event.target.value })}
                    placeholder="学校邮箱"
                    autoComplete="email"
                    required
                  />
                  <button
                    type="button"
                    onClick={() => void sendEmailCode()}
                    disabled={sendingCode || cooldown > 0 || !form.email.trim()}
                  >
                    {cooldown > 0 ? `${cooldown}s` : sendingCode ? "发送中" : "验证码"}
                  </button>
                </div>
              </Field>
              <Field icon={<MailCheck size={18} />} label="邮箱验证码" required>
                <input
                  inputMode="numeric"
                  maxLength={6}
                  value={form.emailCode}
                  onChange={(event) => setForm({ ...form, emailCode: event.target.value.replace(/\D/g, "").slice(0, 6) })}
                  placeholder="6 位数字"
                  autoComplete="one-time-code"
                  required
                />
              </Field>
            </div>
            <label className={styles.consent}>
              <input type="checkbox" checked={agreed} onChange={(event) => setAgreed(event.target.checked)} />
              <span>
                我已阅读并同意 <Link href="#">用户协议</Link> 和 <Link href="#">隐私政策</Link>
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
                  注册中
                </span>
              ) : "验证邮箱并进入"}
            </button>
          </form>
        </section>
      </main>

      <aside className={styles.brandPanel} aria-label="平台介绍">
        <div className={styles.brandFlow}>
          <p className={styles.eyebrow}>AI Education Platform</p>
          <h2>高校 AI 教学实验室</h2>
          <p className={styles.brandText}>
            连接课程、算力与模型，为高校师生打造从理论到实践的一站式 AI 教学协作空间。
          </p>
          <div className={styles.flowSteps} aria-label="注册流程">
            <Step number="01" title="选择身份" text="选择学生或教师角色" />
            <Step number="02" title="邮箱校验" text="验证码确认本人邮箱" />
            <Step number="03" title="补全资料" text={`进入${role === "teacher" ? "教师" : "学生"}设置页后补全账号信息`} />
          </div>
        </div>
        <div className={styles.securityLine}>
          <ShieldCheck size={16} />
          <span>邮箱验证 / 统一身份会话 / 设置页补全资料</span>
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
