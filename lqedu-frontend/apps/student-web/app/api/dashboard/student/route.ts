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
  description: string;
  imageId: string;
  cpuCores: number;
  memoryMb: number;
  gpuCount: number;
  ttlMinutes: number;
  enabled: boolean;
}

interface LabSubmissionDto {
  id: string;
  templateId: string;
  userId: string;
  jobId: string | null;
  jobStatus: string | null;
  workspaceUrl: string | null;
  status: string;
  score: number | null;
  maxScore: number;
  feedback: string | null;
  submittedAt: string | null;
  evaluatedAt: string | null;
  createdAt: string;
}

export async function GET() {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: "未登录。" }, { status: 401 });
  }

  const [templatesRes, submissionsRes, classesRes] = await Promise.all([
    safeJson<LabTemplateDto[]>("/api/labs/templates?enabledOnly=true", []),
    safeJson<LabSubmissionDto[]>(
      `/api/labs/submissions?userId=${encodeURIComponent(session.userId)}&limit=30`,
      []
    ),
    safeJson<{ items?: Array<{ id: string; name: string; code?: string; studentCount?: number }> }>(
      "/api/admin/academic/classes?page=1&pageSize=12",
      { items: [] }
    ),
  ]);

  const templates = Array.isArray(templatesRes.data) ? templatesRes.data : [];
  const submissions = Array.isArray(submissionsRes.data) ? submissionsRes.data : [];
  const classes = classesRes.data.items ?? [];
  const templateMap = new Map(templates.map((t) => [t.id, t]));

  const completedCount = submissions.filter((s) => s.status === "GRADED").length;
  const inProgressCount = submissions.filter((s) => s.status === "IN_PROGRESS" || s.status === "SUBMITTED").length;
  const avgScore = (() => {
    const scored = submissions.filter((s) => s.score != null);
    if (scored.length === 0) return null;
    return Math.round(scored.reduce((acc, s) => acc + (s.score ?? 0), 0) / scored.length);
  })();

  return NextResponse.json({
    updatedAt: new Date().toISOString(),
    userId: session.userId,
    sources: {
      lab: templatesRes.ok,
      academic: classesRes.ok,
    },
    summary: {
      availableLabs: templates.length,
      inProgressLabs: inProgressCount,
      completedLabs: completedCount,
      classCount: classes.length,
      avgScore,
    },
    templates,
    submissions: submissions.map((s) => {
      const tpl = templateMap.get(s.templateId);
      return {
        ...s,
        templateTitle: tpl?.title || s.templateId.slice(0, 8),
        courseCode: tpl?.courseCode || "AI-LAB",
      };
    }),
    classes: classes.slice(0, 6),
  });
}
