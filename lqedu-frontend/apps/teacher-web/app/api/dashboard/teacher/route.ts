import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

async function safeJson<T>(path: string, fallback: T): Promise<{ ok: boolean; data: T }> {
  try {
    const res = await backendAdminFetch(path, { signal: AbortSignal.timeout(2500) });
    if (!res.ok) return { ok: false, data: fallback };
    return { ok: true, data: (await res.json()) as T };
  } catch {
    return { ok: false, data: fallback };
  }
}

interface LabTemplateDto {
  id: string;
  code: string;
  title: string;
  courseCode: string;
  version: string;
  enabled: boolean;
  cpuCores: number;
  memoryMb: number;
  gpuCount: number;
}

interface LabSubmissionDto {
  id: string;
  templateId: string;
  userId: string;
  status: string;
  score: number | null;
  maxScore: number;
  jobStatus: string | null;
  submittedAt: string | null;
  createdAt: string;
}

interface AcademicClassDto {
  id: string;
  name: string;
  code?: string;
  status?: string;
  studentCount?: number;
}

export async function GET() {
  const session = await getSession();
  if (!session || (session.role !== "teacher" && session.role !== "admin")) {
    return NextResponse.json({ message: "需要教师或管理员权限。" }, { status: 403 });
  }

  const [classesRes, templatesRes, submissionsRes] = await Promise.all([
    safeJson<{ total?: number; items?: AcademicClassDto[] }>("/api/admin/academic/classes?page=1&pageSize=20", {
      total: 0,
      items: [],
    }),
    safeJson<LabTemplateDto[]>("/api/labs/templates", []),
    safeJson<LabSubmissionDto[]>("/api/labs/submissions?limit=50", []),
  ]);

  const classes = classesRes.data.items ?? [];
  const templates = Array.isArray(templatesRes.data) ? templatesRes.data : [];
  const submissions = Array.isArray(submissionsRes.data) ? submissionsRes.data : [];

  const templateMap = new Map(templates.map((t) => [t.id, t]));
  const pendingSubmissions = submissions.filter((s) => s.status === "SUBMITTED");
  const gradedSubmissions = submissions.filter((s) => s.status === "GRADED");
  const passedSubmissions = gradedSubmissions.filter(
    (s) => s.score != null && s.maxScore > 0 && s.score >= s.maxScore * 0.6
  );

  const avgCompletion =
    submissions.length > 0
      ? Math.round(((pendingSubmissions.length + gradedSubmissions.length) / submissions.length) * 100)
      : 0;
  const passRate =
    gradedSubmissions.length > 0 ? Math.round((passedSubmissions.length / gradedSubmissions.length) * 100) : 0;

  const totalStudents = classes.reduce((sum, c) => sum + (c.studentCount ?? 0), 0);

  const gradingTasks = pendingSubmissions.slice(0, 8).map((s) => {
    const tpl = templateMap.get(s.templateId);
    return {
      submissionId: s.id,
      templateId: s.templateId,
      course: tpl?.courseCode || "AI 实验课",
      task: tpl?.title || s.templateId.slice(0, 8),
      studentId: s.userId,
      submittedAt: s.submittedAt || s.createdAt,
      status: s.status,
    };
  });

  const alerts = gradedSubmissions
    .filter((s) => s.score != null && s.maxScore > 0 && s.score < s.maxScore * 0.6)
    .slice(0, 6)
    .map((s) => {
      const tpl = templateMap.get(s.templateId);
      return {
        studentId: s.userId,
        reason: `《${tpl?.title || "实验"}》成绩 ${s.score}/${s.maxScore}（低于及格线）`,
        severity: (s.score ?? 0) < s.maxScore * 0.4 ? ("high" as const) : ("medium" as const),
      };
    });

  return NextResponse.json({
    updatedAt: new Date().toISOString(),
    sources: {
      academic: classesRes.ok,
      lab: templatesRes.ok && submissionsRes.ok,
    },
    stats: {
      activeClasses: classes.length,
      activeExperiments: templates.filter((t) => t.enabled).length,
      totalTemplates: templates.length,
      totalStudents,
      pendingGradingCount: pendingSubmissions.length,
      gradedCount: gradedSubmissions.length,
      avgCompletion,
      passRate,
    },
    gradingTasks,
    alerts,
    courses: classes.slice(0, 6).map((c) => ({
      id: c.id,
      title: c.name,
      code: c.code || "",
      students: c.studentCount ?? 0,
      status: c.status || "ACTIVE",
    })),
    templates: templates.slice(0, 8),
  });
}
