"use client";

import { useCallback, useEffect, useState, type ReactNode } from "react";
import { Link } from "@/lib/navigation";
import { Tabs } from "antd";
import {
  User,
  Mail,
  Phone,
  Building,
  GraduationCap,
  Award,
  BookOpen,
  TrendingUp,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { cn } from "@/lib/utils";
import { getTranslations, type Translator } from "@/lib/static-translations";
import { getActiveIdentityOption, getDisplayName, getInitial } from "@/lib/auth/user-display";
import { NotIntegratedNote } from "@/components/student/preference-feedback";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";

/**
 * 学生个人中心（学业档案）。
 *
 * <p>第 3 期改动：把原版硬编码的「成绩 + 学分 + 学习轨迹」换成真实数据源
 * （{@code GET /api/student/profile} → 后端 {@code edu_submission} 聚合 +
 * {@code edu_learning_event} 轨迹）。<b>版式保持原样</b>，只替换数据位。
 *
 * <p>三处不能编造的地方：
 * <ol>
 *   <li><b>GPA / 总学分</b>：库里没有课程学分字段，也没有绩点换算规则，
 *       这两个量<b>算不出来</b>。数据位按约定标注「未接入」，不用近似值冒充；</li>
 *   <li><b>尚无成绩</b>：后端返回 {@code null} 而不是 0，这里显示「暂无成绩」；
 *       0 分与「还没批改」是完全不同的两件事；</li>
 *   <li><b>学习轨迹</b>：后端解析不到事件标题时给 {@code null}，
 *       这里降级为只显示动作名，绝不编造标题。</li>
 * </ol>
 *
 * <p>文案已接入 i18n（第 8 期收尾）：词条见 {@code messages/zh.json} 的 {@code Student.profile}。
 */

/* ── 响应契约 ── */

type ScoreSummary = {
  /**
   * 百分制加权均分；无已评分作业时为 null。
   *
   * <p><b>本字段只做契约校验，故意不渲染</b>（2026-10-05 用户拍板，见
   * `docs/第3期交付与自检报告.md` §4.2）。原版个人中心只有 GPA / 总学分 / 已修课程三格，
   * 全是学业「总量」槽位，而均分是「质量」指标：塞进 GPA 格须连标签一起改（借位），
   * 新增第 4 格又会破坏版式（1280–1440px 下格内容宽仅 53–71px，见下方 GPA 格注释）；
   * 且逐门课均分已在「课程成绩」列表全部呈现，页级再聚合属冗余。
   * <b>要给它加数据位，请先重新征得同意。</b>
   */
  averageScore: number | null;
  gradedCourseCount: number;
  enrolledCourseCount: number;
  submissionCount: number;
  gradedSubmissionCount: number;
  pendingSubmissionCount: number;
};

type CourseGrade = {
  courseId: string;
  courseName: string;
  submittedCount: number;
  gradedCount: number;
  /** 尚无已评分作业时为 null */
  averageScore: number | null;
};

type ExamCourseGrade = Pick<CourseGrade, "courseId" | "courseName" | "gradedCount" | "averageScore">;

type LearningEvent = {
  id: string;
  /** 中文动作名；事件类型已不被后端识别时为 null */
  label: string | null;
  objectTitle: string | null;
  courseName: string | null;
  occurredAt: string;
};

type ProfileSummary = {
  score: ScoreSummary;
  grades: CourseGrade[];
  examGrades: ExamCourseGrade[] | null;
  examSummary: { count: number; average: number | null } | null;
  events: LearningEvent[];
  notIntegrated: string[];
};

/* ── 契约校验 ──
 *
 * 只保留「字段完整到足以渲染」的行：一条契约不完整的记录会让整页白屏，
 * 而少显示一行只是少一条信息。能降级掉一行，不能崩整页。
 */

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/** 必填数值：不是有限数字即视为契约不符。 */
function num(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) ? value : null;
}

/** 可空数值：null / 缺失 → null（合法）；数字 → 数字；其它 → undefined（契约不符）。 */
function nullableNum(value: unknown): number | null | undefined {
  if (value === null || value === undefined) return null;
  return typeof value === "number" && Number.isFinite(value) ? value : undefined;
}

function str(value: unknown): string | null {
  return typeof value === "string" ? value : null;
}

/** 可空字符串：null / 缺失 → null（合法）；字符串 → 字符串；其它 → undefined（契约不符）。 */
function nullableStr(value: unknown): string | null | undefined {
  if (value === null || value === undefined) return null;
  return typeof value === "string" ? value : undefined;
}

function readScore(value: unknown): ScoreSummary | null {
  if (!isRecord(value)) return null;
  const averageScore = nullableNum(value.averageScore);
  const gradedCourseCount = num(value.gradedCourseCount);
  const enrolledCourseCount = num(value.enrolledCourseCount);
  const submissionCount = num(value.submissionCount);
  const gradedSubmissionCount = num(value.gradedSubmissionCount);
  const pendingSubmissionCount = num(value.pendingSubmissionCount);
  if (
    averageScore === undefined ||
    gradedCourseCount === null ||
    enrolledCourseCount === null ||
    submissionCount === null ||
    gradedSubmissionCount === null ||
    pendingSubmissionCount === null
  ) {
    return null;
  }
  return {
    averageScore,
    gradedCourseCount,
    enrolledCourseCount,
    submissionCount,
    gradedSubmissionCount,
    pendingSubmissionCount,
  };
}

function readGrades(value: unknown): CourseGrade[] | null {
  if (!Array.isArray(value)) return null;
  const rows: CourseGrade[] = [];
  for (const item of value) {
    if (!isRecord(item)) continue;
    const courseId = str(item.courseId);
    const courseName = str(item.courseName);
    const averageScore = nullableNum(item.averageScore);
    const submittedCount = num(item.submittedCount);
    const gradedCount = num(item.gradedCount);
    if (
      courseId === null ||
      courseName === null ||
      averageScore === undefined ||
      submittedCount === null ||
      gradedCount === null
    ) {
      continue;
    }
    rows.push({ courseId, courseName, submittedCount, gradedCount, averageScore });
  }
  return rows;
}

function readEvents(value: unknown): LearningEvent[] | null {
  if (!Array.isArray(value)) return null;
  const rows: LearningEvent[] = [];
  for (const item of value) {
    if (!isRecord(item)) continue;
    const id = str(item.id);
    const label = nullableStr(item.label);
    const objectTitle = nullableStr(item.objectTitle);
    const courseName = nullableStr(item.courseName);
    const occurredAt = str(item.occurredAt);
    if (
      id === null ||
      label === undefined ||
      objectTitle === undefined ||
      courseName === undefined ||
      occurredAt === null ||
      Number.isNaN(Date.parse(occurredAt))
    ) {
      continue;
    }
    rows.push({ id, label, objectTitle, courseName, occurredAt });
  }
  return rows;
}

function readStringList(value: unknown): string[] {
  if (!Array.isArray(value)) return [];
  return value.filter((item): item is string => typeof item === "string");
}

function readSummary(value: unknown): ProfileSummary | null {
  if (!isRecord(value)) return null;
  const score = readScore(value.score);
  const grades = readGrades(value.grades);
  const events = readEvents(value.events);
  if (score === null || grades === null || events === null) return null;
  let examGrades: ExamCourseGrade[] | null = null;
  if (Array.isArray(value.examGrades)) {
    examGrades = [];
    for (const row of value.examGrades) {
      if (!isRecord(row) || typeof row.courseId !== "string" || typeof row.courseName !== "string" ||
          typeof row.gradedCount !== "number" || !Number.isInteger(row.gradedCount) || row.gradedCount < 0) continue;
      const averageScore = nullableNum(row.averageScore);
      if (averageScore !== undefined) examGrades.push({ courseId: row.courseId, courseName: row.courseName,
        gradedCount: row.gradedCount, averageScore });
    }
  }
  const count = isRecord(value.score) ? num(value.score.examGradedCount) : null;
  const average = isRecord(value.score) ? nullableNum(value.score.examAverageScore) : undefined;
  const examSummary = count !== null && average !== undefined ? { count, average } : null;
  return { score, grades, examGrades, examSummary, events, notIntegrated: readStringList(value.notIntegrated) };
}

/* ── 展示辅助 ── */

/* 分数等级颜色（原版逻辑原样保留） */
function scoreColor(score: number) {
  if (score >= 90) return "text-emerald-600 dark:text-emerald-400";
  if (score >= 80) return "text-blue-600 dark:text-blue-400";
  if (score >= 70) return "text-amber-600 dark:text-amber-400";
  return "text-red-600 dark:text-red-400";
}

function scoreBadgeVariant(score: number): "default" | "secondary" | "outline" {
  if (score >= 90) return "default";
  if (score >= 80) return "secondary";
  return "outline";
}

function CourseGradeRows({ rows, exams = false }: { rows: ExamCourseGrade[]; exams?: boolean }) {
  const t = getTranslations("Student.profile");
  return <ul className="space-y-3">
    {rows.map(item => (
      <li key={item.courseId} className="flex items-center justify-between gap-2 rounded-lg p-2.5 transition-colors hover:bg-accent">
        <div className="min-w-0 text-sm font-medium">
          {item.courseName}
          {exams && <p className="text-xs font-normal text-muted-foreground">{t("publishedExamCount", { count: item.gradedCount })}</p>}
        </div>
        {item.averageScore === null ? (
          <Badge variant="outline" className="text-sm font-semibold text-muted-foreground">{t("noScore")}</Badge>
        ) : (
          <Badge variant={scoreBadgeVariant(item.averageScore)} className={cn("text-sm font-semibold", scoreColor(item.averageScore))}>
            {item.averageScore}
          </Badge>
        )}
      </li>
    ))}
  </ul>;
}

/**
 * 相对时间由前端计算，而不是后端返回。
 *
 * <p>后端返回的是绝对时间（{@code occurredAt}）：响应一旦被缓存，后端算好的
 * 「2 小时前」就永久失真了。
 *
 * <p>只在客户端调用 —— 数据经 {@code useEffect} 取回后才渲染，
 * 因此不存在服务端 / 客户端时间差导致的 hydration 不一致。
 */
function formatRelativeTime(iso: string, t: Translator): string {
  const then = new Date(iso).getTime();
  if (!Number.isFinite(then)) return "";

  const diffMs = Date.now() - then;
  // 服务端时钟略超前于浏览器时，别把「未来」渲染成「-3 分钟前」
  if (diffMs < 0) return t("timeJustNow");

  const minutes = Math.floor(diffMs / 60_000);
  if (minutes < 1) return t("timeJustNow");
  if (minutes < 60) return t("timeMinutesAgo", { minutes });

  const hours = Math.floor(minutes / 60);
  if (hours < 24) return t("timeHoursAgo", { hours });

  const days = Math.floor(hours / 24);
  if (days === 1) return t("timeYesterday");
  if (days < 30) return t("timeDaysAgo", { days });

  // 超过 30 天改用日期：「87 天前」不易换算
  const date = new Date(then);
  const pad = (value2: number) => String(value2).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/**
 * 组合一条学习轨迹的正文。
 *
 * <p>三种缺失都要降级（少显示一段），不能编造：
 * {@code label} 为 null 表示事件类型已不被当前代码识别；
 * {@code objectTitle} / {@code courseName} 为 null 表示关联对象已不存在。
 */
function eventText(event: LearningEvent, t: Translator): string {
  const action = event.label ?? t("eventFallback");
  const target = [event.courseName, event.objectTitle].filter(Boolean).join(" · ");
  return target ? `${action}：${target}` : action;
}

/**
 * 列表卡片的状态外壳：加载中 / 获取失败 / 空 / 有数据。
 *
 * <p>「加载中」与「获取失败」都不允许退化成「暂无数据」——
 * 那会把「还没回来」和「确实没有」说成同一件事。
 */
function ListShell({
  stateText,
  emptyText,
  isEmpty,
  children,
}: {
  stateText: string | null;
  emptyText: string;
  isEmpty: boolean;
  children: ReactNode;
}) {
  if (stateText !== null) {
    return <p className="py-8 text-center text-sm text-muted-foreground">{stateText}</p>;
  }
  if (isEmpty) {
    return <p className="py-8 text-center text-sm text-muted-foreground">{emptyText}</p>;
  }
  return <>{children}</>;
}

/* ── 组件 ── */

export function ProfileContent({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = getTranslations("Student.profile");
  const displayName = getDisplayName(identity);
  const initial = getInitial(identity);
  const activeIdentity = getActiveIdentityOption(identity);

  const [summary, setSummary] = useState<ProfileSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/student/profile", { cache: "no-store" });
      const body: unknown = await response.json().catch(() => null);
      if (!response.ok) {
        const message =
          isRecord(body) && typeof body.message === "string"
            ? body.message
            : t("loadFailed");
        setError(message);
        setSummary(null);
        return;
      }
      const parsed = readSummary(body);
      if (parsed === null) {
        setError(t("invalidData"));
        setSummary(null);
        return;
      }
      setSummary(parsed);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
      setSummary(null);
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const score = summary?.score ?? null;
  const grades = summary?.grades ?? [];
  const examGrades = summary?.examGrades;
  const events = summary?.events ?? [];
  const notIntegrated = summary?.notIntegrated ?? [];

  /* 三态文案，两个列表卡片共用（语义见 ListShell 注释） */
  const stateText = summary !== null ? null : loading ? t("loading") : t("unavailable");

  return (
    <div className="space-y-6">
      {/*
        原版本页没有按钮。失败重试是异步取数落地所必需的控件（否则接口一失败页面就无路可走），
        且只在失败时出现，不占据正常版式 —— 与第 1 期各页的处理一致。
      */}
      {error && (
        <div className="flex flex-wrap items-center gap-3 rounded-lg border border-red-200 bg-red-50 px-3 py-2">
          <p className="flex-1 text-sm text-red-700">{error}</p>
          <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading}>
              {t("retry")}
          </Button>
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-3">
        {/* ════════════ 左列：个人资料卡 ════════════ */}
        <Card>
          <CardContent className="flex flex-col items-center pt-6 text-center">
            <Avatar size="lg" className={cn("size-24")}>
              <AvatarImage src={identity?.profile?.avatarUrl ?? ""} alt={displayName} />
              <AvatarFallback className="text-2xl font-semibold bg-primary/10 text-primary">
                {initial}
              </AvatarFallback>
            </Avatar>

            <h2 className="mt-4 text-xl font-semibold tracking-tight">{displayName}</h2>

            <div className="mt-4 w-full space-y-3 text-left">
              <Separator />
              <div className="flex items-center gap-3 py-1">
                <User className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">{t("identityNumber")}</p>
                  <p className="text-sm font-medium">{activeIdentity?.identityNumber || t("notSet")}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 py-1">
                <GraduationCap className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">{t("school")}</p>
                  <p className="text-sm font-medium">{activeIdentity?.schoolName || t("notSet")}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 py-1">
                <Building className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">{t("department")}</p>
                  <p className="text-sm font-medium">{activeIdentity?.collegeName || activeIdentity?.majorName || t("notSet")}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 py-1">
                <Mail className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">{t("email")}</p>
                  <p className="text-sm font-medium">{identity?.profile?.email || t("notSet")}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 py-1">
                <Phone className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">{t("mobile")}</p>
                  <p className="text-sm font-medium">{identity?.profile?.mobile || t("notSet")}</p>
                </div>
              </div>
              <Separator />
            </div>

            {/* 原版即死控件；账号资料的真实编辑入口在「设置」页，接到那里而不是留假按钮 */}
            <Link href="/student/settings" className="block">
              <Button variant="outline" className="mt-4 w-full">
                {t("editProfile")}
              </Button>
            </Link>
          </CardContent>
        </Card>

        {/* ════════════ 中列：学业统计 ════════════ */}
        <div className="space-y-6">
          {/* 成绩概览 */}
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2 text-base">
                <Award className="size-4 text-primary" />
                {t("myGrades")}
              </CardTitle>
            </CardHeader>
            <CardContent>
              <div className="grid grid-cols-3 gap-4">
                <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                  <TrendingUp className="size-5 text-emerald-500 mb-1" />
                  {/*
                    GPA 无数据源：全库没有课程学分字段，也没有绩点换算规则，算不出来就不给近似值。

                    占位记号用「—」而非文案「未接入」，是为了**不动原版字号**（用户 2026-10-05 定案）。
                    注意字号的实际值：本项目 globals.css 把根字号钉在 14px，故
                    text-2xl(1.5rem) = 21px，行高 28px —— **不是 Tailwind 默认的 24px/32px**。

                    实测（1024–1600px 五档视口，2026-10-05）：
                      格内可用宽   42px(1024) / 51(1100) / 71(1280) / 89(1440) / 106(1600)
                      「未接入」   63px 宽 → 在 ≤1100px 下折成 2 行（数据位 28px→56px，撑高整排卡片）
                      「—」        19px 宽 → 任何宽度都是 1 行
                    中日韩文字允许逐字断行，所以「未接入」是**折行**而不是像原版的 96/160 那样横向溢出。
                    「—」既与 notIntegrated 的说明互为呼应，又使字号/行高与原版（原内容 3.72）逐像素一致。

                    具体原因不在此重复：后端 notIntegrated 第 1 条已给出（口子只有一个真源）。
                  */}
                  <span className="text-2xl font-bold text-foreground">—</span>
                  <span className="text-xs text-muted-foreground">{t("gpa")}</span>
                </div>
                <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                  <BookOpen className="size-5 text-blue-500 mb-1" />
                  {/* 学分进度同样无数据源（无培养方案、无课程学分）；理由见 notIntegrated 第 2 条 */}
                  <span className="text-2xl font-bold text-foreground">—</span>
                  <span className="text-xs text-muted-foreground">{t("totalCredits")}</span>
                </div>
                <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                  <GraduationCap className="size-5 text-purple-500 mb-1" />
                  {/*
                    这里的「—」语义与上面两格不同：上面是「该能力永久不可得」，
                    这里是「数据还没回来」。两者都是「无值」，但只有本格会随后变成数字。
                    底部 notIntegrated 说明了前者的原因，故共用同一记号不会造成误解。
                  */}
                  <span className="text-2xl font-bold text-foreground">
                    {score ? score.gradedCourseCount : "—"}
                    {/* 未取到数据时不显示单位，避免出现「—门」 */}
                    {score && <span className="text-sm font-normal text-muted-foreground">{t("courseCountUnit")}</span>}
                  </span>
                  <span className="text-xs text-muted-foreground">{t("completedCourses")}</span>
                </div>
              </div>
            </CardContent>
          </Card>

          {/* 课程成绩列表 */}
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2 text-base">
                <BookOpen className="size-4 text-primary" />
                {t("courseGrades")}
              </CardTitle>
            </CardHeader>
            <CardContent>
              <Tabs size="small" items={[
                { key: "assignments", label: t("assignmentGrades"), children:
                  <ListShell stateText={stateText} emptyText={t("emptyGrades")} isEmpty={grades.length === 0}>
                    <CourseGradeRows rows={grades} />
                  </ListShell> },
                { key: "exams", label: t("examGrades"), children:
                  <ListShell stateText={stateText ?? (examGrades == null ? t("unavailable") : null)}
                    emptyText={t("emptyExamGrades")} isEmpty={!examGrades?.length}>
                    {summary?.examSummary && <p className="mb-2 text-sm text-muted-foreground">
                      {t("publishedExamCount", { count: summary.examSummary.count })}
                      {summary.examSummary.average !== null && ` · ${t("examAverage", { score: summary.examSummary.average })}`}
                    </p>}
                    <CourseGradeRows rows={examGrades ?? []} exams />
                  </ListShell> },
              ]} />
            </CardContent>
          </Card>
        </div>

        {/* ════════════ 右列：学习轨迹 ════════════ */}
        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2 text-base">
              <TrendingUp className="size-4 text-primary" />
                {t("learningTrack")}
            </CardTitle>
          </CardHeader>
          <CardContent>
              <ListShell stateText={stateText} emptyText={t("emptyEvents")} isEmpty={events.length === 0}>
              <div className="relative space-y-0">
                {/* 时间线连接线 */}
                <div className="absolute left-[11px] top-2 bottom-2 w-px bg-border" />

                {events.map((activity, i) => (
                  <div key={activity.id} className="relative flex items-start gap-4 pb-6 last:pb-0">
                    {/* 时间线圆点 */}
                    <div
                      className={cn(
                        "relative z-10 mt-1 size-[22px] shrink-0 rounded-full border-2",
                        i === 0
                          ? "border-primary bg-primary/20"
                          : "border-border bg-background"
                      )}
                    >
                      <div
                        className={cn(
                          "absolute inset-1 rounded-full",
                          i === 0 ? "bg-primary" : "bg-muted-foreground/30"
                        )}
                      />
                    </div>

                    {/* 内容 */}
                    <div className="flex-1 pt-0.5">
                      <p className={cn("text-sm", i === 0 ? "font-medium" : "text-foreground/80")}>
                          {eventText(activity, t)}
                      </p>
                      <p className="mt-0.5 text-xs text-muted-foreground">
                          {formatRelativeTime(activity.occurredAt, t)}
                      </p>
                    </div>
                  </div>
                ))}
              </div>
            </ListShell>
          </CardContent>
        </Card>
      </div>

      {/*
        未接入能力与口径声明。由后端 notIntegrated 字段驱动、原文呈现：
        这些缺口必须由后端声明，前端不凭印象写死。
      */}
      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}
