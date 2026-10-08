"use client";

import { getTranslations } from "@/lib/static-translations";
import Image from "next/image";
import Link from "next/link";
import {
  GraduationCap,
  BookOpen,
  FlaskConical,
  Brain,
  ShieldCheck,
  ArrowRight,
  Cpu,
  Server,
  Globe,
  Monitor,
  Cloud,
  Sparkles,
  Bot,
  Eye,
  MessageSquare,
  Network,
  BadgeCheck,
  Lock,
  Award,
  UserPlus,
} from "lucide-react";
import { useEffect, useState } from "react";
import { ThemeToggle } from "@/components/theme-toggle";
import { useClientMounted } from "@/lib/use-client-mounted";

/*
 * 门户首页（营销展示页）—— 按 §5.1.2 口径「标注保留」，不建 `sys_portal_content`：
 * 本页不含任何接口取数，核心能力 / 技术架构 / 课程 / 资质均为静态展示内容；
 * footer 显式标注「静态介绍页」，课程与实验数量为展示示例，绝不冒充实时数据。
 */
export default function HomePage() {
  return <HomeContent />;
}

const CAPABILITIES = [
  {
    icon: BookOpen,
    titleKey: "capTeachTitle",
    descKey: "capTeachDesc",
    gradient: "from-violet-500/20 to-purple-600/10",
    iconBg: "bg-violet-500/10 text-violet-500",
  },
  {
    icon: FlaskConical,
    titleKey: "capLabTitle",
    descKey: "capLabDesc",
    gradient: "from-fuchsia-500/20 to-pink-600/10",
    iconBg: "bg-fuchsia-500/10 text-fuchsia-500",
  },
  {
    icon: Brain,
    titleKey: "capAiTitle",
    descKey: "capAiDesc",
    gradient: "from-indigo-500/20 to-blue-600/10",
    iconBg: "bg-indigo-500/10 text-indigo-500",
  },
  {
    icon: Globe,
    titleKey: "capIdentityTitle",
    descKey: "capIdentityDesc",
    gradient: "from-sky-500/20 to-cyan-600/10",
    iconBg: "bg-sky-500/10 text-sky-500",
  },
  {
    icon: Cpu,
    titleKey: "capComputeTitle",
    descKey: "capComputeDesc",
    gradient: "from-violet-500/20 to-purple-600/10",
    iconBg: "bg-violet-500/10 text-violet-500",
  },
  {
    icon: ShieldCheck,
    titleKey: "capSecurityTitle",
    descKey: "capSecurityDesc",
    gradient: "from-fuchsia-500/20 to-pink-600/10",
    iconBg: "bg-fuchsia-500/10 text-fuchsia-500",
  },
];

const ARCHITECTURE = [
  {
    icon: Server,
    titleKey: "archBackendTitle",
    itemKeys: ["archBackendItem1", "archBackendItem2", "archBackendItem3", "archBackendItem4", "archBackendItem5"],
  },
  {
    icon: Monitor,
    titleKey: "archFrontendTitle",
    itemKeys: ["archFrontendItem1", "archFrontendItem2", "archFrontendItem3", "archFrontendItem4", "archFrontendItem5"],
  },
  {
    icon: Cloud,
    titleKey: "archInfraTitle",
    itemKeys: ["archInfraItem1", "archInfraItem2", "archInfraItem3", "archInfraItem4", "archInfraItem5"],
  },
];

const COURSES = [
  {
    icon: Sparkles,
    titleKey: "courseDlTitle",
    descKey: "courseDlDesc",
    gradient: "from-violet-500/20 to-purple-600/10",
    iconBg: "bg-violet-500/10 text-violet-500",
    chapters: 12,
    experiments: 6,
  },
  {
    icon: Brain,
    titleKey: "courseMlTitle",
    descKey: "courseMlDesc",
    gradient: "from-fuchsia-500/20 to-pink-600/10",
    iconBg: "bg-fuchsia-500/10 text-fuchsia-500",
    chapters: 10,
    experiments: 5,
  },
  {
    icon: Bot,
    titleKey: "courseLlmTitle",
    descKey: "courseLlmDesc",
    gradient: "from-indigo-500/20 to-blue-600/10",
    iconBg: "bg-indigo-500/10 text-indigo-500",
    chapters: 8,
    experiments: 4,
  },
  {
    icon: Eye,
    titleKey: "courseCvTitle",
    descKey: "courseCvDesc",
    gradient: "from-sky-500/20 to-cyan-600/10",
    iconBg: "bg-sky-500/10 text-sky-500",
    chapters: 9,
    experiments: 3,
  },
  {
    icon: MessageSquare,
    titleKey: "courseNlpTitle",
    descKey: "courseNlpDesc",
    gradient: "from-emerald-500/20 to-teal-600/10",
    iconBg: "bg-emerald-500/10 text-emerald-500",
    chapters: 11,
    experiments: 5,
  },
  {
    icon: Network,
    titleKey: "courseAgentTitle",
    descKey: "courseAgentDesc",
    gradient: "from-orange-500/20 to-amber-600/10",
    iconBg: "bg-orange-500/10 text-orange-500",
    chapters: 6,
    experiments: 8,
  },
];

function HomeContent() {
  const tCommon = getTranslations("Common");
  const t = getTranslations("Home");
  const mounted = useClientMounted();
  const [scrolled, setScrolled] = useState(false);

  useEffect(() => {
    const onScroll = () => {
      setScrolled(window.scrollY > 20);
    };
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  return (
    <div className="relative flex min-h-dvh flex-col bg-background">
      <header
        className={`fixed top-0 left-0 right-0 z-50 flex h-16 items-center justify-between border-b px-6 transition-all duration-300 lg:px-8 ${
          scrolled
            ? "border-border/30 bg-background/80 backdrop-blur-xl"
            : "border-transparent bg-transparent"
        }`}
      >
        <Link href="/" className="flex items-center gap-3">
          <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-primary">
            <GraduationCap className="size-5 text-primary-foreground" />
          </div>
          <span className="font-heading text-lg tracking-tight text-foreground">
            {tCommon("appName")}
          </span>
        </Link>
        <div className="flex items-center gap-3">
          <ThemeToggle />
          <Link href="/login/register">
            <div className="group inline-flex h-9 items-center gap-2 overflow-hidden rounded-lg border border-border/50 bg-background/70 px-4 text-sm font-semibold text-foreground backdrop-blur-sm transition-all hover:border-primary/40 hover:bg-primary/10 hover:text-primary active:scale-[0.97]">
              <UserPlus className="size-3.5" />
              <span>{t("goRegister")}</span>
            </div>
          </Link>
          <Link href="/login">
            <div className="group inline-flex h-9 items-center gap-2 overflow-hidden rounded-lg bg-primary px-5 text-sm font-semibold text-primary-foreground shadow-lg shadow-primary/20 transition-all hover:bg-primary/90 hover:shadow-xl hover:shadow-primary/25 active:scale-[0.97]">
              <span>{t("unifyLogin")}</span>
              <ArrowRight className="size-3.5 transition-transform group-hover:translate-x-0.5" />
            </div>
          </Link>
        </div>
      </header>

      {/* Decorative background blobs */}
      <div className="pointer-events-none fixed inset-0 z-0 overflow-hidden">
        <div className="absolute -top-48 -right-48 h-[600px] w-[600px] rounded-full bg-violet-500/10 blur-3xl" />
        <div className="absolute top-1/3 -left-48 h-[500px] w-[500px] rounded-full bg-fuchsia-500/8 blur-3xl" />
        <div className="absolute -bottom-32 right-1/3 h-[400px] w-[400px] rounded-full bg-indigo-500/8 blur-3xl" />
        <div className="absolute top-2/3 left-1/4 h-[300px] w-[300px] rounded-full bg-purple-500/10 blur-3xl" />
      </div>

      <main className="relative z-10 flex flex-1 flex-col">
        {/* ── Hero Section ── */}
        <section className="flex w-full flex-col items-center px-6 pb-24 pt-40 text-center lg:px-8 lg:pb-32 lg:pt-56">
          <div
            className={`transition-all duration-1000 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-6"}`}
          >
            <span className="inline-flex items-center gap-2 rounded-full border border-border/40 bg-background/60 px-4 py-1.5 text-xs font-medium text-muted-foreground backdrop-blur-sm">
              <span className="relative flex h-2 w-2">
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-primary/60 opacity-75" />
                <span className="relative inline-flex h-2 w-2 rounded-full bg-primary" />
              </span>
              {t("heroBadge")}
            </span>
          </div>

          <h1
            className={`mt-8 w-full font-heading text-5xl leading-[1.06] tracking-tight transition-all duration-1000 delay-100 sm:text-6xl lg:text-7xl xl:text-8xl ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
          >
            {t("heroTitleLine1")}
            <br />
            <span className="bg-gradient-to-r from-violet-500 via-purple-500 to-fuchsia-500 bg-clip-text text-transparent">
              {t("heroTitleLine2")}
            </span>
          </h1>

          <p
            className={`mt-6 max-w-2xl text-base text-muted-foreground leading-relaxed transition-all duration-1000 delay-200 sm:text-lg ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
          >
            {t("heroDescLine1")}
            {t("heroDescLine2")}
          </p>

          <div
            className={`mt-10 flex flex-col items-center gap-3 transition-all duration-1000 delay-300 sm:flex-row sm:gap-4 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
          >
            <Link href="/login">
              <div className="group inline-flex h-12 items-center gap-2.5 rounded-xl bg-primary px-8 text-base font-semibold text-primary-foreground shadow-lg shadow-primary/25 transition-all hover:shadow-xl hover:shadow-primary/30 active:scale-[0.97]">
                {t("unifyLogin")}
                <ArrowRight className="size-4 transition-transform group-hover:translate-x-1" />
              </div>
            </Link>
            <Link href="/login/register">
              <div className="group inline-flex h-12 items-center gap-2.5 rounded-xl border border-border/50 bg-background/70 px-8 text-base font-semibold text-foreground backdrop-blur-sm transition-all hover:border-primary/40 hover:bg-primary/10 hover:text-primary active:scale-[0.97]">
                {t("goRegister")}
                <UserPlus className="size-4 transition-transform group-hover:scale-110" />
              </div>
            </Link>
          </div>
        </section>

        {/* ── Platform Overview ── */}
        <section className="w-full px-6 pb-24 lg:px-8 lg:pb-32">
          <div className="mx-auto max-w-6xl">
            <div
              className={`mb-16 transition-all duration-1000 delay-400 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
            >
              <h2 className="font-heading text-3xl tracking-tight sm:text-4xl">
                {t("overviewTitle")}
              </h2>
              <p className="mt-3 max-w-xl text-muted-foreground">
                {t("overviewDesc")}
              </p>
            </div>

            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {CAPABILITIES.map((cap, i) => {
                const Icon = cap.icon;
                return (
                  <div
                    key={cap.titleKey}
                    className={`group relative overflow-hidden rounded-2xl border border-border/40 bg-card/60 p-6 backdrop-blur-sm transition-all duration-500 hover:border-border hover:bg-card hover:shadow-2xl ${
                      mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-12"
                    }`}
                    style={{
                      transitionDelay: mounted ? `${400 + i * 80}ms` : "0ms",
                    }}
                  >
                    <div
                      className={`absolute inset-0 bg-gradient-to-br ${cap.gradient} opacity-0 transition-opacity duration-500 group-hover:opacity-100`}
                    />
                    <div className="relative z-10">
                      <div
                        className={`inline-flex h-10 w-10 items-center justify-center rounded-xl ${cap.iconBg}`}
                      >
                        <Icon className="size-5" />
                      </div>
                      <h3 className="mt-4 font-heading text-lg tracking-tight">
                        {t(cap.titleKey)}
                      </h3>
                      <p className="mt-2 text-sm text-muted-foreground leading-relaxed">
                        {t(cap.descKey)}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </section>

        {/* ── Architecture Section ── */}
        <section className="w-full border-y border-border/30 bg-muted/30 px-6 py-24 lg:px-8 lg:py-32">
          <div className="mx-auto max-w-6xl">
            <div
              className={`mb-16 transition-all duration-1000 delay-500 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
            >
              <h2 className="font-heading text-3xl tracking-tight sm:text-4xl">
                {t("archTitle")}
              </h2>
              <p className="mt-3 max-w-xl text-muted-foreground">
                {t("archDesc")}
              </p>
            </div>

            <div className="grid gap-6 sm:grid-cols-3">
              {ARCHITECTURE.map((arch, i) => {
                const Icon = arch.icon;
                return (
                  <div
                    key={arch.titleKey}
                    className={`rounded-2xl border border-border/40 bg-card/60 p-6 backdrop-blur-sm transition-all duration-500 ${
                      mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-12"
                    }`}
                    style={{
                      transitionDelay: mounted ? `${500 + i * 100}ms` : "0ms",
                    }}
                  >
                    <div className="mb-4 inline-flex h-12 w-12 items-center justify-center rounded-xl bg-primary/10">
                      <Icon className="size-6 text-primary" />
                    </div>
                    <h3 className="font-heading text-xl tracking-tight">
                      {t(arch.titleKey)}
                    </h3>
                    <ul className="mt-4 space-y-2">
                      {arch.itemKeys.map((itemKey) => (
                        <li key={itemKey} className="flex items-center gap-2 text-sm text-muted-foreground">
                          <span className="h-1 w-1 rounded-full bg-primary/40 flex-shrink-0" />
                          {t(itemKey)}
                        </li>
                      ))}
                    </ul>
                  </div>
                );
              })}
            </div>
          </div>
        </section>

        {/* ── Certifications Section ── */}
        <section className="w-full px-6 py-20 lg:px-8 lg:py-28">
          <div className="mx-auto max-w-4xl">
            <div
              className={`mb-12 text-center transition-all duration-1000 delay-530 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
            >
              <h2 className="font-heading text-3xl tracking-tight sm:text-4xl">
                {t("certTitle")}
              </h2>
              <p className="mt-3 text-muted-foreground">
                {t("certDesc")}
              </p>
            </div>

            <div className="grid gap-5 sm:grid-cols-3">
              {[
                {
                  icon: Lock,
                  titleKey: "certCryptoTitle",
                  subtitleKey: "certCryptoSubtitle",
                  descKey: "certCryptoDesc",
                },
                {
                  icon: ShieldCheck,
                  titleKey: "certLevelTitle",
                  subtitleKey: "certLevelSubtitle",
                  descKey: "certLevelDesc",
                },
                {
                  icon: Award,
                  titleKey: "certCmmiTitle",
                  subtitleKey: "certCmmiSubtitle",
                  descKey: "certCmmiDesc",
                },
              ].map((cert, i) => {
                const Icon = cert.icon;
                return (
                  <div
                    key={cert.titleKey}
                    className={`group relative overflow-hidden rounded-2xl border border-border/40 bg-card/60 p-6 backdrop-blur-sm text-center transition-all duration-500 hover:border-border hover:bg-card hover:shadow-2xl ${
                      mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-12"
                    }`}
                    style={{
                      transitionDelay: mounted ? `${530 + i * 100}ms` : "0ms",
                    }}
                  >
                    <div className="absolute inset-0 bg-gradient-to-br from-violet-500/5 via-purple-500/3 to-transparent opacity-0 transition-opacity duration-500 group-hover:opacity-100" />
                    <div className="relative z-10">
                      <div className="mx-auto inline-flex h-14 w-14 items-center justify-center rounded-2xl bg-primary/10 text-primary ring-1 ring-primary/20 transition-all duration-500 group-hover:bg-primary group-hover:text-primary-foreground group-hover:ring-primary group-hover:shadow-lg group-hover:shadow-primary/25">
                        <Icon className="size-7" />
                      </div>
                      <div className="mt-4 inline-flex items-center gap-2 rounded-full border border-border/40 bg-background/60 px-3 py-0.5 text-xs font-medium text-muted-foreground backdrop-blur-sm">
                        <BadgeCheck className="size-3 text-primary" />
                        {t(cert.subtitleKey)}
                      </div>
                      <h3 className="mt-3 font-heading text-lg tracking-tight">
                        {t(cert.titleKey)}
                      </h3>
                      <p className="mt-2 text-sm text-muted-foreground leading-relaxed">
                        {t(cert.descKey)}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </section>

        {/* ── AI Courses Section ── */}
        <section className="w-full px-6 py-24 lg:px-8 lg:py-32">
          <div className="mx-auto max-w-6xl">
            <div
              className={`mb-16 text-center transition-all duration-1000 delay-550 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
            >
              <h2 className="font-heading text-3xl tracking-tight sm:text-4xl">
                {t("coursesTitle")}
              </h2>
              <p className="mt-3 text-muted-foreground">
                {t("coursesDesc")}
              </p>
            </div>

            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {COURSES.map((course, i) => {
                const Icon = course.icon;
                return (
                  <div
                    key={course.titleKey}
                    className={`group relative overflow-hidden rounded-2xl border border-border/40 bg-card/60 p-6 backdrop-blur-sm transition-all duration-500 hover:border-border hover:bg-card hover:shadow-2xl ${
                      mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-12"
                    }`}
                    style={{
                      transitionDelay: mounted ? `${550 + i * 80}ms` : "0ms",
                    }}
                  >
                    <div
                      className={`absolute inset-0 bg-gradient-to-br ${course.gradient} opacity-0 transition-opacity duration-500 group-hover:opacity-100`}
                    />
                    <div className="relative z-10">
                      <div className="flex items-start justify-between">
                        <div
                          className={`inline-flex h-10 w-10 items-center justify-center rounded-xl ${course.iconBg}`}
                        >
                          <Icon className="size-5" />
                        </div>
                        <div className="flex items-center gap-3 text-xs text-muted-foreground">
                          <span className="flex items-center gap-1">
                            <BookOpen className="size-3" />
                            {t("unitChapters", { count: course.chapters })}
                          </span>
                          <span className="flex items-center gap-1">
                            <FlaskConical className="size-3" />
                            {t("unitExperiments", { count: course.experiments })}
                          </span>
                        </div>
                      </div>
                      <h3 className="mt-4 font-heading text-lg tracking-tight">
                        {t(course.titleKey)}
                      </h3>
                      <p className="mt-2 text-sm text-muted-foreground leading-relaxed">
                        {t(course.descKey)}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </section>

        {/* ── CTA Section ── */}
        <section className="w-full border-t border-border/30 px-6 py-24 lg:px-8 lg:py-32">
          <div
            className={`mx-auto max-w-3xl text-center transition-all duration-1000 delay-700 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
          >
            <h2 className="font-heading text-3xl tracking-tight sm:text-4xl">
              {t("ctaTitle")}
            </h2>
            <p className="mt-4 text-muted-foreground">
              {t("ctaDesc")}
            </p>
            <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Link href="/login">
                <div className="group inline-flex h-12 w-fit items-center gap-2.5 rounded-xl bg-primary px-10 text-base font-semibold text-primary-foreground shadow-lg shadow-primary/25 transition-all hover:bg-primary/90 hover:shadow-xl hover:shadow-primary/30 active:scale-[0.97]">
                  {t("unifyLogin")}
                  <ArrowRight className="size-4 transition-transform group-hover:translate-x-1" />
                </div>
              </Link>
              <Link href="/login/register">
                <div className="group inline-flex h-12 w-fit items-center gap-2.5 rounded-xl border border-border/50 bg-background/70 px-10 text-base font-semibold text-foreground backdrop-blur-sm transition-all hover:border-primary/40 hover:bg-primary/10 hover:text-primary active:scale-[0.97]">
                  {t("registerAccount")}
                  <UserPlus className="size-4 transition-transform group-hover:scale-110" />
                </div>
              </Link>
            </div>
          </div>
        </section>
      </main>

      <section className="relative z-10 border-t border-border/30 px-6 py-16 lg:px-8">
        <div
          className={`mx-auto max-w-4xl text-center transition-all duration-1000 delay-900 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
        >
          <p className="text-sm font-medium tracking-widest text-muted-foreground uppercase">
            {t("partnersTitle")}
          </p>
          <div className="mt-8 flex flex-col items-center justify-center gap-10 sm:flex-row sm:gap-20">
            <div className="flex flex-col items-center gap-3">
              <Image
                src="/xseclogo.png"
                alt={t("partnerName")}
                width={160}
                height={80}
                className="h-20 w-auto object-contain transition-all duration-300 hover:scale-105 dark:brightness-[2]"
              />
              <span className="text-sm text-muted-foreground">{t("partnerName")}</span>
            </div>
          </div>
        </div>
      </section>

      <footer className="relative z-10 border-t border-border/30 py-8 text-center">
        <p className="text-xs text-muted-foreground">
          © 2026 LiQi AI — {tCommon("appName")}
        </p>
        <p className="mt-2 text-xs text-muted-foreground">
          {t("staticDisplayNote")}
        </p>
      </footer>
    </div>
  );
}
