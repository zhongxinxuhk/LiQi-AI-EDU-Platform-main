"use client";

import { useTranslations } from "@/lib/static-translations";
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
  Layers,
  Globe,
  Monitor,
  Cloud,
} from "lucide-react";
import { useEffect, useState } from "react";
import { ThemeToggle } from "@/components/theme-toggle";

export default function HomePage() {
  return <HomeContent />;
}

const CAPABILITIES = [
  {
    icon: BookOpen,
    title: "教学管理",
    desc: "课程编排、作业分发、学情追踪、考试评测 — 一站式教学闭环管理",
    gradient: "from-violet-500/20 to-purple-600/10",
    iconBg: "bg-violet-500/10 text-violet-500",
  },
  {
    icon: FlaskConical,
    title: "在线实验",
    desc: "JupyterLab、VSCode、终端 — 云端即开即用的开发环境，按需启动隔离工作空间",
    gradient: "from-fuchsia-500/20 to-pink-600/10",
    iconBg: "bg-fuchsia-500/10 text-fuchsia-500",
  },
  {
    icon: Brain,
    title: "AI 实训",
    desc: "Prompt 调试、RAG 构建、Agent 编排 — 覆盖从入门到企业级的 AI 工程实践",
    gradient: "from-indigo-500/20 to-blue-600/10",
    iconBg: "bg-indigo-500/10 text-indigo-500",
  },
  {
    icon: Globe,
    title: "多身份认证",
    desc: "飞书 · 超星 · 今日校园 — 多 IdP 统一身份认证，SM2/SM4 国密加密保障安全",
    gradient: "from-sky-500/20 to-cyan-600/10",
    iconBg: "bg-sky-500/10 text-sky-500",
  },
  {
    icon: Cpu,
    title: "算力调度",
    desc: "GPU 资源池管理、任务队列调度、镜像分发 — 弹性伸缩的算力基础设施",
    gradient: "from-violet-500/20 to-purple-600/10",
    iconBg: "bg-violet-500/10 text-violet-500",
  },
  {
    icon: ShieldCheck,
    title: "安全合规",
    desc: "SM2 + SM4 混合加密、单设备会话策略、等保合规审计 — 全方位安全防护",
    gradient: "from-fuchsia-500/20 to-pink-600/10",
    iconBg: "bg-fuchsia-500/10 text-fuchsia-500",
  },
];

const ARCHITECTURE = [
  {
    icon: Server,
    title: "后端服务",
    items: ["Spring Boot 4.1", "gRPC 微服务", "PostgreSQL 16", "Redis 7.4", "RabbitMQ 3.13"],
  },
  {
    icon: Monitor,
    title: "前端应用",
    items: ["Next.js 16", "React 19", "Ant Design 6", "Tailwind CSS 4", "shadcn/ui"],
  },
  {
    icon: Cloud,
    title: "基础设施",
    items: ["Docker Compose", "Nginx 反向代理", "GPU 算力池", "WebSocket 实时通信", "SM2/SM4 国密"],
  },
];

const ROLES = [
  {
    icon: GraduationCap,
    title: "学生端",
    desc: "课程学习、实验实训、考试竞赛、AI 工具、消息通知",
    href: "/student/dashboard",
    color: "from-violet-500 to-purple-600",
  },
  {
    icon: BookOpen,
    title: "教师端",
    desc: "课程管理、实验编排、成绩评定、学情监控、AI 辅助教学",
    href: "/teacher/dashboard",
    color: "from-fuchsia-500 to-pink-600",
  },
  {
    icon: Layers,
    title: "管理后台",
    desc: "用户管理、资源调度、安全审计、等保合规、系统监控",
    href: "/admin/dashboard",
    color: "from-indigo-500 to-blue-600",
  },
];

function HomeContent() {
  const t = useTranslations("Home");
  const tCommon = useTranslations("Common");
  const [mounted, setMounted] = useState(false);
  const [scrolled, setScrolled] = useState(false);

  useEffect(() => {
    setMounted(true);
  }, []);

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
          <Link href="/login">
            <div className="group inline-flex h-9 items-center gap-2 overflow-hidden rounded-lg bg-primary px-5 text-sm font-semibold text-primary-foreground shadow-lg shadow-primary/20 transition-all hover:bg-primary/90 hover:shadow-xl hover:shadow-primary/25 active:scale-[0.97]">
              <span>统一登录</span>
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
              面向高校的下一代 AI 教学实训平台
            </span>
          </div>

          <h1
            className={`mt-8 w-full font-heading text-5xl leading-[1.06] tracking-tight transition-all duration-1000 delay-100 sm:text-6xl lg:text-7xl xl:text-8xl ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
          >
            连接教学与产业，
            <br />
            <span className="bg-gradient-to-r from-violet-500 via-purple-500 to-fuchsia-500 bg-clip-text text-transparent">
              培养 AI 时代人才
            </span>
          </h1>

          <p
            className={`mt-6 max-w-2xl text-base text-muted-foreground leading-relaxed transition-all duration-1000 delay-200 sm:text-lg ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
          >
            集成课程管理、在线实验、AI 模型实训、算力调度与安全合规的一体化平台。
            支持多身份提供者统一认证，采用国密混合加密保障数据安全。
          </p>

          <div
            className={`mt-10 flex items-center gap-4 transition-all duration-1000 delay-300 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
          >
            <Link href="/login">
              <div className="group inline-flex h-12 items-center gap-2.5 rounded-xl bg-primary px-8 text-base font-semibold text-primary-foreground shadow-lg shadow-primary/25 transition-all hover:shadow-xl hover:shadow-primary/30 active:scale-[0.97]">
                统一登录
                <ArrowRight className="size-4 transition-transform group-hover:translate-x-1" />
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
                平台核心能力
              </h2>
              <p className="mt-3 max-w-xl text-muted-foreground">
                LiQi AI 教育平台围绕六大核心能力构建，覆盖 AI 教学全生命周期
              </p>
            </div>

            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {CAPABILITIES.map((cap, i) => {
                const Icon = cap.icon;
                return (
                  <div
                    key={cap.title}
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
                        {cap.title}
                      </h3>
                      <p className="mt-2 text-sm text-muted-foreground leading-relaxed">
                        {cap.desc}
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
                系统技术架构
              </h2>
              <p className="mt-3 max-w-xl text-muted-foreground">
                前后端分离、微服务架构、国产加密标准，构建坚实的技术底座
              </p>
            </div>

            <div className="grid gap-6 sm:grid-cols-3">
              {ARCHITECTURE.map((arch, i) => {
                const Icon = arch.icon;
                return (
                  <div
                    key={arch.title}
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
                      {arch.title}
                    </h3>
                    <ul className="mt-4 space-y-2">
                      {arch.items.map((item) => (
                        <li key={item} className="flex items-center gap-2 text-sm text-muted-foreground">
                          <span className="h-1 w-1 rounded-full bg-primary/40 flex-shrink-0" />
                          {item}
                        </li>
                      ))}
                    </ul>
                  </div>
                );
              })}
            </div>
          </div>
        </section>

        {/* ── Three Roles Section ── */}
        <section className="w-full px-6 py-24 lg:px-8 lg:py-32">
          <div className="mx-auto max-w-6xl">
            <div
              className={`mb-16 text-center transition-all duration-1000 delay-600 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
            >
              <h2 className="font-heading text-3xl tracking-tight sm:text-4xl">
                三大工作台
              </h2>
              <p className="mt-3 text-muted-foreground">
                学生、教师、管理员 — 每个角色拥有专属的工作空间
              </p>
            </div>

            <div className="grid gap-5 sm:grid-cols-3">
              {ROLES.map((role, i) => {
                const Icon = role.icon;
                return (
                  <Link key={role.title} href={role.href} className="group block">
                    <div
                      className={`relative overflow-hidden rounded-2xl border border-border/40 bg-card/60 p-8 backdrop-blur-sm transition-all duration-500 hover:-translate-y-1 hover:border-border hover:shadow-2xl ${
                        mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-12"
                      }`}
                      style={{
                        transitionDelay: mounted ? `${600 + i * 100}ms` : "0ms",
                      }}
                    >
                      <div className="relative z-10">
                        <div
                          className={`inline-flex h-12 w-12 items-center justify-center rounded-xl bg-gradient-to-br ${role.color} text-white shadow-lg`}
                        >
                          <Icon className="size-5" />
                        </div>
                        <h3 className="mt-5 font-heading text-xl tracking-tight">
                          {role.title}
                        </h3>
                        <p className="mt-2 text-sm text-muted-foreground leading-relaxed">
                          {role.desc}
                        </p>
                      </div>
                      <div
                        className={`absolute -right-8 -top-8 h-32 w-32 rounded-full bg-gradient-to-br ${role.color} opacity-[0.06] blur-2xl transition-opacity duration-500 group-hover:opacity-[0.12]`}
                      />
                    </div>
                  </Link>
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
              准备好开始了吗？
            </h2>
            <p className="mt-4 text-muted-foreground">
              统一身份认证，一次登录即可访问全部功能
            </p>
            <div className="mt-8">
              <Link href="/login">
                <div className="group mx-auto inline-flex h-12 w-fit items-center gap-2.5 rounded-xl bg-primary px-10 text-base font-semibold text-primary-foreground shadow-lg shadow-primary/25 transition-all hover:bg-primary/90 hover:shadow-xl hover:shadow-primary/30 active:scale-[0.97]">
                  统一登录
                  <ArrowRight className="size-4 transition-transform group-hover:translate-x-1" />
                </div>
              </Link>
            </div>
          </div>
        </section>
      </main>

      <footer className="relative z-10 border-t border-border/30 py-8 text-center">
        <p className="text-xs text-muted-foreground">
          © 2026 LiQi AI — {tCommon("appName")}
        </p>
      </footer>
    </div>
  );
}
