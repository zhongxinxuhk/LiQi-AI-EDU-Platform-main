"use client";

import { useTranslations } from "@/lib/static-translations";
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

const COURSES = [
  {
    icon: Sparkles,
    title: "深度学习原理与实践",
    desc: "从神经网络基础到 CNN/RNN/Transformer，覆盖图像识别、序列建模等核心算法，配套 6 个 GPU 云端实验",
    gradient: "from-violet-500/20 to-purple-600/10",
    iconBg: "bg-violet-500/10 text-violet-500",
    chapters: 12,
    experiments: 6,
  },
  {
    icon: Brain,
    title: "Python 机器学习",
    desc: "系统学习监督学习、无监督学习与特征工程，掌握 Scikit-learn / XGBoost 等主流框架的工程实践",
    gradient: "from-fuchsia-500/20 to-pink-600/10",
    iconBg: "bg-fuchsia-500/10 text-fuchsia-500",
    chapters: 10,
    experiments: 5,
  },
  {
    icon: Bot,
    title: "大语言模型应用开发",
    desc: "深入 Prompt Engineering、RAG 检索增强生成、Agent 编排，基于 LangChain 构建企业级 LLM 应用",
    gradient: "from-indigo-500/20 to-blue-600/10",
    iconBg: "bg-indigo-500/10 text-indigo-500",
    chapters: 8,
    experiments: 4,
  },
  {
    icon: Eye,
    title: "计算机视觉基础",
    desc: "涵盖图像分类、目标检测、语义分割等经典任务，基于 PyTorch 实战 CV 模型训练与部署",
    gradient: "from-sky-500/20 to-cyan-600/10",
    iconBg: "bg-sky-500/10 text-sky-500",
    chapters: 9,
    experiments: 3,
  },
  {
    icon: MessageSquare,
    title: "自然语言处理",
    desc: "从词向量到预训练语言模型，覆盖文本分类、命名实体识别、机器翻译等 NLP 核心任务",
    gradient: "from-emerald-500/20 to-teal-600/10",
    iconBg: "bg-emerald-500/10 text-emerald-500",
    chapters: 11,
    experiments: 5,
  },
  {
    icon: Network,
    title: "AI Agent 工程实训",
    desc: "多智能体协作、工具调用、记忆管理 — 从零构建可落地的自主 AI Agent 系统",
    gradient: "from-orange-500/20 to-amber-600/10",
    iconBg: "bg-orange-500/10 text-orange-500",
    chapters: 6,
    experiments: 8,
  },
];

function HomeContent() {
  const tCommon = useTranslations("Common");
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
    <div className="relative flex min-h-dvh flex-col bg-background pb-16">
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
              <span>去注册</span>
            </div>
          </Link>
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
            className={`mt-10 flex flex-col items-center gap-3 transition-all duration-1000 delay-300 sm:flex-row sm:gap-4 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
          >
            <Link href="/login">
              <div className="group inline-flex h-12 items-center gap-2.5 rounded-xl bg-primary px-8 text-base font-semibold text-primary-foreground shadow-lg shadow-primary/25 transition-all hover:shadow-xl hover:shadow-primary/30 active:scale-[0.97]">
                统一登录
                <ArrowRight className="size-4 transition-transform group-hover:translate-x-1" />
              </div>
            </Link>
            <Link href="/login/register">
              <div className="group inline-flex h-12 items-center gap-2.5 rounded-xl border border-border/50 bg-background/70 px-8 text-base font-semibold text-foreground backdrop-blur-sm transition-all hover:border-primary/40 hover:bg-primary/10 hover:text-primary active:scale-[0.97]">
                去注册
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

        {/* ── Certifications Section ── */}
        <section className="w-full px-6 py-20 lg:px-8 lg:py-28">
          <div className="mx-auto max-w-4xl">
            <div
              className={`mb-12 text-center transition-all duration-1000 delay-530 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
            >
              <h2 className="font-heading text-3xl tracking-tight sm:text-4xl">
                安全与资质认证
              </h2>
              <p className="mt-3 text-muted-foreground">
                国家级安全标准，权威资质认证，为教学数据保驾护航
              </p>
            </div>

            <div className="grid gap-5 sm:grid-cols-3">
              {[
                {
                  icon: Lock,
                  title: "国密算法加密",
                  subtitle: "SM2/SM4",
                  desc: "非对称与对称混合加密体系，通过国家密码管理局认证的商用密码算法，保障数据传输与存储安全",
                },
                {
                  icon: ShieldCheck,
                  title: "等保三级",
                  subtitle: "GB/T 22239",
                  desc: "信息安全技术网络安全等级保护第三级认证，涵盖物理安全、网络安全、主机安全、应用安全与数据安全",
                },
                {
                  icon: Award,
                  title: "CMMI 三级",
                  subtitle: "能力成熟度模型集成",
                  desc: "软件能力与项目管理成熟度三级认证，标准化研发流程与质量管控体系，确保平台持续稳定交付",
                },
              ].map((cert, i) => {
                const Icon = cert.icon;
                return (
                  <div
                    key={cert.title}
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
                        {cert.subtitle}
                      </div>
                      <h3 className="mt-3 font-heading text-lg tracking-tight">
                        {cert.title}
                      </h3>
                      <p className="mt-2 text-sm text-muted-foreground leading-relaxed">
                        {cert.desc}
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
                AI 核心课程
              </h2>
              <p className="mt-3 text-muted-foreground">
                从机器学习基础到大模型前沿应用，涵盖 AI 全技术栈的体系化课程
              </p>
            </div>

            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {COURSES.map((course, i) => {
                const Icon = course.icon;
                return (
                  <div
                    key={course.title}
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
                            {course.chapters} 章
                          </span>
                          <span className="flex items-center gap-1">
                            <FlaskConical className="size-3" />
                            {course.experiments} 实验
                          </span>
                        </div>
                      </div>
                      <h3 className="mt-4 font-heading text-lg tracking-tight">
                        {course.title}
                      </h3>
                      <p className="mt-2 text-sm text-muted-foreground leading-relaxed">
                        {course.desc}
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
              准备好开始了吗？
            </h2>
            <p className="mt-4 text-muted-foreground">
              统一身份认证，一次登录即可访问全部功能
            </p>
            <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Link href="/login">
                <div className="group inline-flex h-12 w-fit items-center gap-2.5 rounded-xl bg-primary px-10 text-base font-semibold text-primary-foreground shadow-lg shadow-primary/25 transition-all hover:bg-primary/90 hover:shadow-xl hover:shadow-primary/30 active:scale-[0.97]">
                  统一登录
                  <ArrowRight className="size-4 transition-transform group-hover:translate-x-1" />
                </div>
              </Link>
              <Link href="/login/register">
                <div className="group inline-flex h-12 w-fit items-center gap-2.5 rounded-xl border border-border/50 bg-background/70 px-10 text-base font-semibold text-foreground backdrop-blur-sm transition-all hover:border-primary/40 hover:bg-primary/10 hover:text-primary active:scale-[0.97]">
                  注册账号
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
            研发合作单位
          </p>
          <div className="mx-auto mt-8 grid max-w-5xl grid-cols-1 gap-6 sm:grid-cols-3">
            {[
              {
                src: "/sponsor-xiling.png",
                alt: "海口希灵赛斯网络科技有限责任公司",
                name: "海口希灵赛斯网络科技有限责任公司",
                width: 180,
                height: 60,
                imageClassName: "h-14 w-auto max-w-[190px]",
              },
              {
                src: "/sponsor-agisec.png",
                alt: "通用人工智能安全研究院",
                name: "通用人工智能安全研究院",
                width: 180,
                height: 60,
                imageClassName: "h-14 w-auto max-w-[190px]",
              },
              {
                src: "/sponsor-hncst.png",
                alt: "海南软件职业技术学院",
                name: "海南软件职业技术学院",
                width: 180,
                height: 40,
                imageClassName: "h-10 w-auto max-w-[190px]",
              },
            ].map((sponsor) => (
              <div
                key={sponsor.src}
                className="flex flex-col items-center gap-3 rounded-2xl border border-border/40 bg-white p-5 shadow-sm"
              >
                <div className="flex h-16 w-full items-center justify-center">
                  <Image
                    src={sponsor.src}
                    alt={sponsor.alt}
                    width={sponsor.width}
                    height={sponsor.height}
                    className={`${sponsor.imageClassName} object-contain transition-transform duration-300 hover:scale-105`}
                  />
                </div>
                <span className="text-center text-sm leading-6 text-slate-600">{sponsor.name}</span>
              </div>
            ))}
          </div>
        </div>
      </section>

      <footer className="relative z-10 border-t border-border/30 py-8 text-center">
        <p className="text-xs text-muted-foreground">
          © 2026 LiQi AI — {tCommon("appName")}
        </p>
        <p className="mt-2 text-xs text-muted-foreground">
          开发者 XU ZHONGXIN ·{" "}
          <a
            className="font-medium text-sky-600 underline underline-offset-2 dark:text-sky-400"
            href="https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main"
            target="_blank"
            rel="noreferrer"
          >
            原始仓库
          </a>{" "}
          · Source-Available License 1.1
        </p>
      </footer>
    </div>
  );
}
