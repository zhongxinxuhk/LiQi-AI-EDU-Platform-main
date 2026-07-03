"use client";

import { useState } from "react";
import { Link, useRouter } from "@/i18n/navigation";
import { useTranslations } from "next-intl";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Separator } from "@/components/ui/separator";
import { ThemeToggle } from "@/components/theme-toggle";
import { LocaleSwitcher } from "@/components/locale-switcher";
import {
  GraduationCap,
  User,
  Lock,
  Eye,
  EyeOff,
  ArrowRight,
  Shield,
  Cpu,
  BookOpen,
  FlaskConical,
} from "lucide-react";
import {
  WeChatIcon,
  QQIcon,
  DouyinIcon,
  FeishuIcon,
  ChaoxingIcon,
  NationalAuthIcon,
  LdapIcon,
  SSOIcon,
  SamlIcon,
  OidcIcon,
  OAuthIcon,
} from "@/components/auth/provider-icons";

const SOCIAL_PROVIDERS = [
  { key: "wechat", nameKey: "wechat" as const, icon: WeChatIcon, color: "hover:border-[#07C160] hover:bg-[#07C160]/5" },
  { key: "qq", nameKey: "qq" as const, icon: QQIcon, color: "hover:border-[#12B7F5] hover:bg-[#12B7F5]/5" },
  { key: "douyin", nameKey: "douyin" as const, icon: DouyinIcon, color: "hover:border-[#FE2C55] hover:bg-[#FE2C55]/5" },
] as const;

const EDUCATION_PROVIDERS = [
  { key: "chaoxing", nameKey: "chaoxing" as const, icon: ChaoxingIcon, color: "hover:border-[#F5222D] hover:bg-[#F5222D]/5" },
  { key: "feishu", nameKey: "feishu" as const, icon: FeishuIcon, color: "hover:border-[#3370FF] hover:bg-[#3370FF]/5" },
] as const;

const ENTERPRISE_PROVIDERS = [
  { key: "national", nameKey: "national" as const, icon: NationalAuthIcon, color: "hover:border-[#C41D22] hover:bg-[#C41D22]/5" },
  { key: "ldap", nameKey: "ldap" as const, icon: LdapIcon, color: "hover:border-[#4A90D9] hover:bg-[#4A90D9]/5" },
  { key: "sso", nameKey: "sso" as const, icon: SSOIcon, color: "hover:border-[#6366F1] hover:bg-[#6366F1]/5" },
  { key: "saml", nameKey: "saml" as const, icon: SamlIcon, color: "hover:border-[#F59E0B] hover:bg-[#F59E0B]/5" },
  { key: "oidc", nameKey: "oidc" as const, icon: OidcIcon, color: "hover:border-[#10B981] hover:bg-[#10B981]/5" },
  { key: "oauth", nameKey: "oauth" as const, icon: OAuthIcon, color: "hover:border-[#3B82F6] hover:bg-[#3B82F6]/5" },
] as const;

const LEFT_FEATURES = ["featureTeach", "featureLab", "featureAI", "featureSecurity"] as const;
const LEFT_FEATURE_ICONS = [BookOpen, FlaskConical, Cpu, Shield];

export default function TeacherLoginPage() {
  const t = useTranslations("Login");
  const tCommon = useTranslations("Common");
  const router = useRouter();
  const [showPassword, setShowPassword] = useState(false);
  const [account, setAccount] = useState("");
  const [password, setPassword] = useState("");
  const [loading, setLoading] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setTimeout(() => {
      router.push("/teacher/dashboard");
    }, 1000);
  };

  const handleProviderLogin = (key: string) => {
    console.log(`Teacher login with: ${key}`);
  };

  return (
    <div className="flex min-h-dvh bg-background">
      {/* ═══ 左侧面板 — 教师专属绿色主题 ═══ */}
      <div className="relative hidden w-[520px] shrink-0 flex-col justify-between overflow-hidden bg-gradient-to-br from-emerald-600 via-teal-600 to-cyan-700 p-10 lg:flex">
        <div className="pointer-events-none absolute inset-0">
          <div className="absolute -right-20 -top-20 size-80 rounded-full bg-white/5" />
          <div className="absolute -bottom-32 -left-32 size-96 rounded-full bg-white/5" />
          <div className="absolute bottom-20 right-10 size-40 rounded-full bg-white/5" />
        </div>

        <div className="relative z-10">
          <Link href="/" className="flex items-center gap-3">
            <div className="flex size-10 items-center justify-center rounded-xl bg-white/20 backdrop-blur-sm">
              <GraduationCap className="size-6 text-white" />
            </div>
            <span className="text-xl font-bold text-white">{tCommon("appName")}</span>
          </Link>
        </div>

        <div className="relative z-10 space-y-6">
          <h1 className="text-3xl font-bold leading-tight text-white whitespace-pre-line">
            {t("leftTitle")}
          </h1>
          <p className="max-w-sm text-base leading-relaxed text-white/80">
            {t("leftDesc")}
          </p>
          <div className="grid grid-cols-2 gap-4 pt-4">
            {LEFT_FEATURES.map((key, i) => {
              const Icon = LEFT_FEATURE_ICONS[i];
              return (
                <div key={key} className="flex items-center gap-2.5 rounded-lg bg-white/10 px-3 py-2.5 backdrop-blur-sm">
                  <Icon className="size-4 text-white/90" />
                  <span className="text-sm font-medium text-white">{t(key)}</span>
                </div>
              );
            })}
          </div>
        </div>

        <p className="relative z-10 text-sm text-white/50">
          © 2026 LiQi AI
        </p>
      </div>

      {/* ═══ 右侧面板 — 教师登录表单 ═══ */}
      <div className="flex flex-1 flex-col">
        <header className="flex h-14 items-center justify-between px-6">
          <Link href="/" className="flex items-center gap-2 lg:hidden">
            <GraduationCap className="size-5 text-primary" />
            <span className="text-base font-semibold">LiQi AI</span>
          </Link>
          <div className="hidden lg:block" />
          <div className="flex items-center gap-1.5">
            <LocaleSwitcher />
            <ThemeToggle />
          </div>
        </header>

        <main className="flex flex-1 items-center justify-center px-6 pb-12">
          <div className="w-full max-w-[420px]">
            <div className="mb-8">
              <h2 className="text-2xl font-bold tracking-tight">{t("teacherWelcome")}</h2>
              <p className="mt-1.5 text-sm text-muted-foreground">{t("teacherSubtitle")}</p>
            </div>

            <form onSubmit={handleSubmit} className="space-y-4">
              <div className="space-y-1.5">
                <label className="text-sm font-medium">{t("accountLabel")}</label>
                <div className="relative">
                  <User className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
                  <Input
                    type="text"
                    placeholder={t("accountPlaceholder")}
                    value={account}
                    onChange={(e) => setAccount(e.target.value)}
                    className="h-11 pl-10"
                    required
                  />
                </div>
              </div>

              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="text-sm font-medium">{t("passwordLabel")}</label>
                  <Link href="#" className="text-xs text-primary hover:underline">
                    {t("forgotPassword")}
                  </Link>
                </div>
                <div className="relative">
                  <Lock className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
                  <Input
                    type={showPassword ? "text" : "password"}
                    placeholder={t("passwordPlaceholder")}
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    className="h-11 pl-10 pr-10"
                    required
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword(!showPassword)}
                    className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground transition-colors hover:text-foreground"
                  >
                    {showPassword ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
                  </button>
                </div>
              </div>

              <div className="flex items-center gap-2">
                <input id="remember" type="checkbox" className="size-3.5 rounded border-gray-300" />
                <label htmlFor="remember" className="text-sm text-muted-foreground">
                  {t("rememberMe")}
                </label>
              </div>

              <Button type="submit" className="h-11 w-full gap-2 text-base" disabled={loading}>
                {loading ? (
                  <>
                    <span className="size-4 animate-spin rounded-full border-2 border-current border-t-transparent" />
                    {t("loggingIn")}
                  </>
                ) : (
                  <>
                    {t("loginBtn")}
                    <ArrowRight className="size-4" />
                  </>
                )}
              </Button>
            </form>

            {/* 其他登录方式 */}
            <div className="mt-8">
              <div className="relative flex items-center gap-3">
                <Separator className="flex-1" />
                <span className="shrink-0 text-xs text-muted-foreground">{t("otherMethods")}</span>
                <Separator className="flex-1" />
              </div>

              <div className="mt-5 space-y-4">
                <div>
                  <p className="mb-2.5 text-xs font-medium text-muted-foreground">{t("socialAccounts")}</p>
                  <div className="flex gap-3">
                    {SOCIAL_PROVIDERS.map((p) => {
                      const Icon = p.icon;
                      return (
                        <button key={p.key} onClick={() => handleProviderLogin(p.key)}
                          className={`group flex flex-col items-center gap-1.5 rounded-xl border bg-card p-3 transition-all ${p.color}`}>
                          <Icon className="size-7" />
                          <span className="text-[11px] text-muted-foreground group-hover:text-foreground">
                            {t(`providers.${p.nameKey}`)}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div>
                  <p className="mb-2.5 text-xs font-medium text-muted-foreground">{t("educationAccounts")}</p>
                  <div className="flex flex-wrap gap-3">
                    {EDUCATION_PROVIDERS.map((p) => {
                      const Icon = p.icon;
                      return (
                        <button key={p.key} onClick={() => handleProviderLogin(p.key)}
                          className={`group flex flex-col items-center gap-1.5 rounded-xl border bg-card p-3 transition-all ${p.color}`}>
                          <Icon className="size-7" />
                          <span className="text-[11px] text-muted-foreground group-hover:text-foreground">
                            {t(`providers.${p.nameKey}`)}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div>
                  <p className="mb-2.5 text-xs font-medium text-muted-foreground">{t("enterpriseProtocols")}</p>
                  <div className="flex flex-wrap gap-2.5">
                    {ENTERPRISE_PROVIDERS.map((p) => {
                      const Icon = p.icon;
                      return (
                        <button key={p.key} onClick={() => handleProviderLogin(p.key)}
                          className={`group flex items-center gap-2 rounded-lg border bg-card px-3 py-2 transition-all ${p.color}`}>
                          <Icon className="size-5 shrink-0" />
                          <span className="text-xs font-medium text-muted-foreground group-hover:text-foreground">
                            {t(`providers.${p.nameKey}`)}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                </div>
              </div>
            </div>

            {/* 底部：切换到学生登录 */}
            <div className="mt-8 flex flex-col items-center gap-3">
              <Link href="/login">
                <Button variant="outline" className="w-full">
                  {t("studentLoginLink")}
                </Button>
              </Link>
              <p className="text-center text-xs text-muted-foreground">
                {t("agreement")}{" "}
                <Link href="#" className="text-primary hover:underline">{t("terms")}</Link>{" "}
                {t("and")}{" "}
                <Link href="#" className="text-primary hover:underline">{t("privacy")}</Link>
              </p>
            </div>
          </div>
        </main>
      </div>
    </div>
  );
}
