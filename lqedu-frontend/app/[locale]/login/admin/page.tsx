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
} from "lucide-react";

export default function AdminLoginPage() {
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
      router.push("/admin/dashboard");
    }, 1000);
  };

  return (
    <div className="flex min-h-dvh bg-background">
      {/* ═══ 左侧面板 — 管理员专属深色主题 ═══ */}
      <div className="relative hidden w-[520px] shrink-0 flex-col justify-between overflow-hidden bg-gradient-to-br from-gray-900 via-slate-900 to-zinc-950 p-10 lg:flex">
        <div className="pointer-events-none absolute inset-0">
          <div className="absolute -right-20 -top-20 size-80 rounded-full bg-white/5" />
          <div className="absolute -bottom-32 -left-32 size-96 rounded-full bg-white/5" />
        </div>

        <div className="relative z-10">
          <Link href="/" className="flex items-center gap-3">
            <div className="flex size-10 items-center justify-center rounded-xl bg-white/10 backdrop-blur-sm">
              <GraduationCap className="size-6 text-white" />
            </div>
            <span className="text-xl font-bold text-white">{tCommon("appName")}</span>
          </Link>
        </div>

        <div className="relative z-10 space-y-6">
          <h1 className="text-3xl font-bold leading-tight text-white">
            {t("adminTitle")}
          </h1>
          <p className="max-w-sm text-base leading-relaxed text-white/70">
            {t("adminDesc")}
          </p>
        </div>

        <p className="relative z-10 text-sm text-white/40">
          © 2026 LiQi AI
        </p>
      </div>

      {/* ═══ 右侧面板 ═══ */}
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
              <h2 className="text-2xl font-bold tracking-tight">{t("adminWelcome")}</h2>
              <p className="mt-1.5 text-sm text-muted-foreground">{t("adminSubtitle")}</p>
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

            <div className="mt-8">
              <Separator />
              <div className="mt-4 flex flex-col gap-2">
                <Link href="/login">
                  <Button variant="outline" className="w-full">{t("studentLoginLink")}</Button>
                </Link>
                <Link href="/login/teacher">
                  <Button variant="ghost" className="w-full text-sm">{t("teacherWelcome")}</Button>
                </Link>
              </div>
            </div>

            <p className="mt-6 text-center text-xs text-muted-foreground">
              {t("agreement")}{" "}
              <Link href="#" className="text-primary hover:underline">{t("terms")}</Link>{" "}
              {t("and")}{" "}
              <Link href="#" className="text-primary hover:underline">{t("privacy")}</Link>
            </p>
          </div>
        </main>
      </div>
    </div>
  );
}
