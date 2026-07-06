"use client";

import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Link, useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import {
  ArrowRight,
  CheckCircle2,
  GraduationCap,
  Home,
  Languages,
  LoaderCircle,
  LockKeyhole,
  Mail,
  MailCheck,
  Phone,
  ShieldCheck,
  UserRound,
  UserPlus,
} from "lucide-react";
import styles from "./register.module.css";

export default function RegisterPage() {
  const router = useRouter();
  const [form, setForm] = useState({
    username: "",
    password: "",
    displayNameZh: "",
    displayNameEn: "",
    mobile: "",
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

    setLoading(true);
    setMessage("");
    setError("");

    try {
      const response = await fetch("/api/auth/register", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify(form),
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
        <section className={styles.card} aria-label="注册学生账号" data-loading={loading}>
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
              <p className={styles.eyebrow}>Student Account</p>
              <h1>注册学生账号</h1>
              <p>完成邮箱验证后自动登录，并进入学生端角色空间。</p>
            </div>
          </div>

          <form className={styles.form} onSubmit={submit}>
            <div className={styles.fieldGrid}>
              <Field icon={<UserRound size={18} />} label="账号" required>
                <input
                  value={form.username}
                  onChange={(event) => setForm({ ...form, username: event.target.value })}
                  placeholder="学号 / 自定义账号"
                  autoComplete="username"
                  required
                />
              </Field>
              <Field icon={<LockKeyhole size={18} />} label="密码" required>
                <input
                  type="password"
                  value={form.password}
                  onChange={(event) => setForm({ ...form, password: event.target.value })}
                  placeholder="设置登录密码"
                  autoComplete="new-password"
                  required
                />
              </Field>
              <Field icon={<GraduationCap size={18} />} label="中文姓名">
                <input
                  value={form.displayNameZh}
                  onChange={(event) => setForm({ ...form, displayNameZh: event.target.value })}
                  placeholder="例如：李启"
                  autoComplete="name"
                />
              </Field>
              <Field icon={<Languages size={18} />} label="英文姓名">
                <input
                  value={form.displayNameEn}
                  onChange={(event) => setForm({ ...form, displayNameEn: event.target.value })}
                  placeholder="例如：Li Qi"
                  autoComplete="off"
                />
              </Field>
              <Field icon={<Phone size={18} />} label="手机号">
                <input
                  value={form.mobile}
                  onChange={(event) => setForm({ ...form, mobile: event.target.value })}
                  placeholder="用于账号安全通知"
                  autoComplete="tel"
                />
              </Field>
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
              ) : "注册并登录"}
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
            <Step number="01" title="创建身份" text="填写账号、姓名和联系方式" />
            <Step number="02" title="邮箱校验" text="验证码确认学生本人邮箱" />
            <Step number="03" title="进入空间" text="注册完成后自动登录学生端" />
          </div>
        </div>
        <div className={styles.securityLine}>
          <ShieldCheck size={16} />
          <span>邮箱验证 / 统一身份会话 / 学生端默认角色</span>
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
