import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

type ProbeResult<T> = { ok: boolean; data: T | null; statusCode?: number; latencyMs: number };

async function safeFetchJson<T>(path: string): Promise<ProbeResult<T>> {
  const started = Date.now();
  try {
    const res = await backendAdminFetch(path, {
      signal: AbortSignal.timeout(2500),
    });
    const latencyMs = Date.now() - started;
    if (!res.ok) {
      return { ok: false, data: null, statusCode: res.status, latencyMs };
    }
    const data = (await res.json()) as T;
    return { ok: true, data, statusCode: res.status, latencyMs };
  } catch {
    return { ok: false, data: null, latencyMs: Date.now() - started };
  }
}

export async function GET() {
  try {
    await requireAdminSession();
  } catch (error) {
    const message = error instanceof Error ? error.message : "需要管理员权限。";
    return NextResponse.json({ message }, { status: 403 });
  }

  const [usersRes, classesRes, auditRes, templatesRes, submissionsRes, schedulerStatsRes, kappaRes, gatewayRes, opsRes] =
    await Promise.all([
      safeFetchJson<{ total?: number; items?: unknown[] }>("/api/admin/iam/users?page=1&pageSize=1"),
      safeFetchJson<{ total?: number; items?: Array<{ id?: string; name?: string; studentCount?: number }> }>(
        "/api/admin/academic/classes?page=1&pageSize=20"
      ),
      safeFetchJson<{
        total?: number;
        items?: Array<{
          id?: string;
          type?: string;
          action?: string;
          actorUsername?: string;
          actorUserId?: string;
          summary?: string;
          createdAt?: string;
        }>;
      }>("/api/admin/audit/logs?page=1&pageSize=8"),
      safeFetchJson<Array<{ id: string; title: string; enabled: boolean }>>("/api/labs/templates"),
      safeFetchJson<Array<{ id: string; status: string; score?: number | null }>>("/api/labs/submissions?limit=50"),
      safeFetchJson<Record<string, number>>("/api/scheduler/jobs/stats"),
      safeFetchJson<{
        baselineModel?: string;
        nodeCount?: number;
        totalGpuKappa?: number;
        freeGpuKappa?: number;
        nodes?: Array<{
          nodeId: string;
          provider: string;
          status: string;
          fresh: boolean;
          freeCpuCores: number;
          freeMemoryMb: number;
          totalGpuCount: number;
          freeGpuCount: number;
        }>;
      }>("/api/scheduler/kappa-view"),
      safeFetchJson<{ snapshotRoutes?: string[]; registeredServices?: string[] }>("/api/gateway/routes"),
      safeFetchJson<{
        tenants?: { total?: number; active?: number; pending?: number };
        announcements?: { total?: number; published?: number };
        tickets?: { total?: number; open?: number; inProgress?: number };
        reviews?: { total?: number; pending?: number; featured?: number };
        pendingTodoTotal?: number;
      }>("/api/ops/overview"),
    ]);

  const totalUsers = usersRes.data?.total ?? 0;
  const totalClasses = classesRes.data?.total ?? classesRes.data?.items?.length ?? 0;
  const totalTemplates = Array.isArray(templatesRes.data) ? templatesRes.data.length : 0;
  const totalSubmissions = Array.isArray(submissionsRes.data) ? submissionsRes.data.length : 0;
  const runningJobs = schedulerStatsRes.data?.RUNNING ?? 0;
  const queuedJobs = schedulerStatsRes.data?.QUEUED ?? 0;

  const nodes = kappaRes.data?.nodes ?? [];
  const totalGpuKappa = kappaRes.data?.totalGpuKappa ?? 0;
  const freeGpuKappa = kappaRes.data?.freeGpuKappa ?? 0;
  const gpuUsedPct = totalGpuKappa > 0 ? Math.round(((totalGpuKappa - freeGpuKappa) / totalGpuKappa) * 100) : 0;
  const healthyNodes = nodes.filter((n) => n.fresh && n.status === "READY").length;
  const offlineNodes = nodes.filter((n) => !n.fresh || n.status !== "READY");

  const alerts: Array<{ type: "error" | "warning" | "info"; msg: string; time: string }> = [];
  for (const n of offlineNodes) {
    alerts.push({
      type: "error",
      msg: `算力节点 ${n.nodeId} (${n.provider}) 状态异常：${n.status}`,
      time: "实时心跳",
    });
  }
  if (!schedulerStatsRes.ok) {
    alerts.push({ type: "warning", msg: "调度服务 lqedu-scheduler 当前不可达，算力视图降级", time: "刚刚" });
  }
  if (!templatesRes.ok) {
    alerts.push({ type: "warning", msg: "实验教学服务 lqedu-lab 当前不可达", time: "刚刚" });
  }
  if (!usersRes.ok) {
    alerts.push({ type: "warning", msg: "IAM 认证服务 lqedu-iam 当前不可达", time: "刚刚" });
  }
  if (alerts.length === 0) {
    alerts.push({
      type: "info",
      msg: `核心微服务运行平稳，在线算力节点 ${healthyNodes}/${nodes.length}，运行中作业 ${runningJobs}`,
      time: "实时巡检",
    });
  }

  const operations = (auditRes.data?.items ?? []).slice(0, 6).map((item) => ({
    user: item.actorUsername || item.actorUserId || "系统",
    action: item.summary || item.action || item.type || "执行平台操作",
    time: item.createdAt ? new Date(item.createdAt).toLocaleString("zh-CN") : "刚刚",
  }));

  const services = [
    { name: "API Gateway", key: "gateway", probe: gatewayRes },
    { name: "业务运营中后台 (Ops)", key: "ops", probe: opsRes },
    { name: "IAM 认证服务", key: "iam", probe: usersRes },
    { name: "教务班级服务", key: "academic", probe: classesRes },
    { name: "实验教学服务 (Lab)", key: "lab", probe: templatesRes },
    { name: "审计日志服务", key: "audit", probe: auditRes },
    { name: "弹性算力调度器", key: "scheduler", probe: schedulerStatsRes },
  ].map((svc) => ({
    name: svc.name,
    status: svc.probe.ok ? "healthy" : "offline",
    latencyMs: svc.probe.latencyMs,
  }));

  return NextResponse.json({
    updatedAt: new Date().toISOString(),
    opsOverview: {
      activeTenants: opsRes.data?.tenants?.active ?? 0,
      totalTenants: opsRes.data?.tenants?.total ?? 0,
      pendingReviews: opsRes.data?.reviews?.pending ?? 0,
      featuredContents: opsRes.data?.reviews?.featured ?? 0,
      openTickets: (opsRes.data?.tickets?.open ?? 0) + (opsRes.data?.tickets?.inProgress ?? 0),
      publishedAnnouncements: opsRes.data?.announcements?.published ?? 0,
      pendingTodoTotal: opsRes.data?.pendingTodoTotal ?? 0,
    },
    metrics: {
      totalUsers,
      totalClasses,
      totalExperiments: totalTemplates,
      totalSubmissions,
      runningJobs,
      queuedJobs,
      registeredServices: gatewayRes.data?.registeredServices?.length ?? 0,
    },
    resources: {
      nodeCount: nodes.length,
      healthyNodes,
      totalGpuKappa,
      freeGpuKappa,
      gpuUsedPct,
      totalFreeCpuCores: nodes.reduce((acc, n) => acc + (n.freeCpuCores || 0), 0),
      totalFreeMemoryGb: Math.round(nodes.reduce((acc, n) => acc + (n.freeMemoryMb || 0), 0) / 1024),
    },
    alerts,
    operations,
    services,
  });
}
