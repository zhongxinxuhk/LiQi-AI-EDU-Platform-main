"use client";

import { useCallback, useEffect, useState } from "react";
import {
  Activity,
  ArrowLeftRight,
  CalendarClock,
  CheckCircle2,
  Cpu,
  Flame,
  Plus,
  RefreshCw,
  RotateCcw,
  Server,
  Zap,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface ComputeOverviewPayload {
  schedulerOnline: boolean;
  provisionerOnline: boolean;
  kappaView: {
    totalKappa?: number;
    availableKappa?: number;
    pools?: Array<{
      poolId?: string;
      pool_id?: string;
      totalKappa?: number;
      availableKappa?: number;
      nodeCount?: number;
    }>;
  };
  nodes: Array<{
    nodeId: string;
    poolId: string | null;
    providerType?: string | null;
    cpuTotal?: number;
    cpuFree?: number;
    memoryMbTotal?: number;
    memoryMbFree?: number;
    gpuTotal?: number;
    gpuFree?: number;
    gpuModel?: string | null;
    kappa?: number;
    stale?: boolean;
    status?: string;
  }>;
  jobStats: {
    total?: number;
    queue_depth?: number;
    statuses?: Record<string, number>;
  };
  outboxStats?: {
    enabled?: boolean;
    mode?: string;
    pending?: number;
    published?: number;
    deadLetter?: number;
  };
  reservations: Array<{
    id: string;
    pool_id?: string;
    poolId?: string;
    course_code?: string;
    courseCode?: string;
    image_id?: string;
    imageId?: string;
    gpu_kappa?: number;
    gpuKappa?: number;
    cpu_cores?: number;
    cpuCores?: number;
    state?: string;
    start_at?: string;
    end_at?: string;
  }>;
  borrows: Array<{
    id: string;
    from_pool_id?: string;
    to_pool_id?: string;
    gpu_kappa?: number;
    cpu_cores?: number;
    state?: string;
    artifact_s3_uri?: string | null;
    expires_at?: string;
  }>;
  providers: Array<{
    type: string;
    health?: { healthy?: boolean; message?: string };
    nodes?: unknown[];
    images?: unknown[];
  }>;
}

export function HeterogeneousComputeBoard() {
  const [data, setData] = useState<ComputeOverviewPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // Reservation quick form
  const [resPool, setResPool] = useState("pool-teaching");
  const [resCourse, setResCourse] = useState("AI-301");
  const [resKappa, setResKappa] = useState(2);

  // Borrow quick form
  const [borrowFrom, setBorrowFrom] = useState("pool-openstack-az1");
  const [borrowTo, setBorrowTo] = useState("pool-teaching");
  const [borrowKappa, setBorrowKappa] = useState(1.5);

  // Tenant quota form
  const [quotaOrgId, setQuotaOrgId] = useState("00000000-0000-0000-0000-000000000001");
  const [quotaMaxJobs, setQuotaMaxJobs] = useState(50);
  const [quotaMaxGpu, setQuotaMaxGpu] = useState(8);
  const [quotaMaxCpu, setQuotaMaxCpu] = useState(128);
  const [quotaUsage, setQuotaUsage] = useState<{ activeJobs: number; activeGpuCount: number; activeCpuCores: number } | null>(null);

  const load = useCallback(async () => {
    await Promise.resolve();
    setLoading(true);
    setError(null);
    try {
      const res = await fetch("/api/admin/compute/overview", { cache: "no-store" });
      const json = await res.json();
      if (!res.ok) throw new Error(json?.message || "加载算力视图失败");
      setData(json as ComputeOverviewPayload);
      const qRes = await fetch(`/api/admin/compute/quotas?organizationId=${encodeURIComponent(quotaOrgId)}`, { cache: "no-store" }).catch(() => null);
      if (qRes && qRes.ok) {
        const qJson = await qRes.json().catch(() => null);
        if (qJson && typeof qJson.maxConcurrentJobs === "number") {
          setQuotaMaxJobs(qJson.maxConcurrentJobs);
          setQuotaMaxGpu(qJson.maxGpuCount ?? 8);
          setQuotaMaxCpu(qJson.maxCpuCores ?? 128);
          setQuotaUsage({
            activeJobs: qJson.activeJobs ?? 0,
            activeGpuCount: qJson.activeGpuCount ?? 0,
            activeCpuCores: qJson.activeCpuCores ?? 0,
          });
        }
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载算力视图失败");
    } finally {
      setLoading(false);
    }
  }, [quotaOrgId]);

  useEffect(() => {
    const timer = setTimeout(() => {
      void load();
    }, 0);
    return () => clearTimeout(timer);
  }, [load]);

  const handleCreateReservation = async () => {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const now = Date.now();
      const res = await fetch("/api/admin/compute/reservations", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          poolId: resPool.trim() || "pool-teaching",
          courseCode: resCourse.trim() || "AI-301",
          imageId: "jupyter/base-notebook:latest",
          gpuKappa: Number(resKappa) || 1,
          cpuCores: 8,
          startAt: new Date(now + 10 * 60 * 1000).toISOString(),
          endAt: new Date(now + 130 * 60 * 1000).toISOString(),
        }),
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json?.message || "预约失败");
      setNotice(`已创建课程 ${resCourse} 教学时间窗预约（${resKappa} κ）`);
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "预约失败");
    } finally {
      setBusy(false);
    }
  };

  const handlePrewarm = async (id: string) => {
    setBusy(true);
    setError(null);
    try {
      const res = await fetch(`/api/admin/compute/reservations/${encodeURIComponent(id)}/prewarm`, {
        method: "POST",
      });
      if (!res.ok) throw new Error("镜像预热失败");
      setNotice("已标记镜像预热就绪");
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "镜像预热失败");
    } finally {
      setBusy(false);
    }
  };

  const handleCreateBorrow = async () => {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/admin/compute/borrows", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          fromPoolId: borrowFrom.trim() || "pool-openstack-az1",
          toPoolId: borrowTo.trim() || "pool-teaching",
          gpuKappa: Number(borrowKappa) || 1,
          cpuCores: 4,
          leaseSeconds: 3600,
        }),
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json?.message || "创建跨池借用失败");
      setNotice(`已建立跨池弹性借用（${borrowFrom} → ${borrowTo}，${borrowKappa} κ）`);
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "创建跨池借用失败");
    } finally {
      setBusy(false);
    }
  };

  const handleReturnBorrow = async (id: string) => {
    setBusy(true);
    setError(null);
    try {
      const res = await fetch(`/api/admin/compute/borrows/${encodeURIComponent(id)}/return`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ artifactS3Uri: `s3://lqedu-artifacts/borrows/${id}/checkpoint.tar.gz` }),
      });
      if (!res.ok) throw new Error("归还租约失败");
      setNotice("已同步产物至 S3 并归还借用算力");
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "归还租约失败");
    } finally {
      setBusy(false);
    }
  };

  const handleReclaimExpired = async () => {
    setBusy(true);
    setError(null);
    try {
      const res = await fetch("/api/admin/compute/borrows/reclaim-expired", { method: "POST" });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error("回收失败");
      setNotice(`已完成到期借用巡检，回收 ${json.reclaimed ?? 0} 条过期租约`);
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "到期回收失败");
    } finally {
      setBusy(false);
    }
  };

  const handleFlushOutbox = async () => {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/admin/compute/outbox/flush", { method: "POST" });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json?.message || "冲刷 Outbox 失败");
      setNotice(`Outbox 中继完成（${json.mode ?? "LOG"}）：已投递 ${json.published ?? 0} 条，失败 ${json.failed ?? 0} 条`);
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "冲刷 Outbox 失败");
    } finally {
      setBusy(false);
    }
  };

  const handleSaveQuota = async () => {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/admin/compute/quotas", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          organizationId: quotaOrgId.trim(),
          maxConcurrentJobs: Number(quotaMaxJobs) || 50,
          maxGpuCount: Number(quotaMaxGpu) || 0,
          maxCpuCores: Number(quotaMaxCpu) || 128,
        }),
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json?.message || "更新租户配额失败");
      setNotice(`已更新机构算力配额（并发 ${json.maxConcurrentJobs} 作业 / ${json.maxGpuCount} GPU / ${json.maxCpuCores} CPU）`);
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "更新租户配额失败");
    } finally {
      setBusy(false);
    }
  };

  const nodes = data?.nodes ?? [];
  const onlineNodes = nodes.filter((n) => !n.stale).length;
  const providers = data?.providers ?? [];
  const healthyProviders = providers.filter((p) => p.health?.healthy).length;
  const totalKappa = data?.kappaView?.totalKappa ?? nodes.reduce((a, n) => a + (n.kappa ?? 0), 0);
  const queuedJobs = data?.jobStats?.queue_depth ?? 0;
  const runningJobs = data?.jobStats?.statuses?.RUNNING ?? 0;

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">异构算力与混合 GPU 弹性调度</h1>
          <p className="text-sm text-muted-foreground">
            统一观测 Docker / OpenStack / PVE 异构节点、κ 算力当量、教学时间窗预约与跨池弹性借用
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Badge variant={data?.schedulerOnline ? "default" : "secondary"}>
            Scheduler {data?.schedulerOnline ? "在线" : "离线"}
          </Badge>
          <Badge variant={data?.provisionerOnline ? "default" : "secondary"}>
            Provisioner {data?.provisionerOnline ? "在线" : "离线"}
          </Badge>
          <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新
          </Button>
        </div>
      </div>

      {notice && (
        <div className="flex items-center gap-2 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-2 text-sm text-emerald-700 dark:text-emerald-300">
          <CheckCircle2 className="size-4 shrink-0" />
          <span>{notice}</span>
        </div>
      )}
      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-4">
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Cpu className="size-5 text-blue-600" />
            <div>
              <p className="text-xl font-bold">{Number(totalKappa).toFixed(1)} κ</p>
              <p className="text-xs text-muted-foreground">全集群算力当量</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Server className="size-5 text-green-600" />
            <div>
              <p className="text-xl font-bold">
                {onlineNodes}/{nodes.length}
              </p>
              <p className="text-xs text-muted-foreground">在线算力节点</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Activity className="size-5 text-orange-600" />
            <div>
              <p className="text-xl font-bold">
                {healthyProviders}/{providers.length}
              </p>
              <p className="text-xs text-muted-foreground">异构 Provider 就绪</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Zap className="size-5 text-purple-600" />
            <div>
              <p className="text-xl font-bold">
                {runningJobs} / {queuedJobs}
              </p>
              <p className="text-xs text-muted-foreground">运行中 / 排队作业</p>
            </div>
          </CardContent>
        </Card>
      </div>

      {/* 异构 Provider 注册表 */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="text-base">异构算力 Provider 注册表（Docker / OpenStack / PVE）</CardTitle>
        </CardHeader>
        <CardContent>
          {providers.length === 0 ? (
            <p className="text-xs text-muted-foreground">未检测到已注册 Provider（请确认 lqedu-provisioner 8091 已启动）。</p>
          ) : (
            <div className="grid gap-3 sm:grid-cols-3">
              {providers.map((p) => (
                <div key={p.type} className="rounded-lg border p-3.5">
                  <div className="flex items-center justify-between">
                    <span className="font-semibold">{p.type}</span>
                    <Badge variant={p.health?.healthy ? "default" : "secondary"} className="text-[10px]">
                      {p.health?.healthy ? "HEALTHY" : "DEGRADED"}
                    </Badge>
                  </div>
                  <p className="mt-1 text-xs text-muted-foreground">{p.health?.message || "就绪"}</p>
                  <p className="mt-2 text-xs text-muted-foreground">
                    节点 {p.nodes?.length ?? 0} · 镜像 {p.images?.length ?? 0}
                  </p>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>

      {/* 节点实时资源视图 */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="text-base">算力节点实时资源视图</CardTitle>
        </CardHeader>
        <CardContent>
          {nodes.length === 0 ? (
            <p className="text-xs text-muted-foreground">当前暂无上报心跳的算力节点（lqedu-node-agent 每 5s 上报）。</p>
          ) : (
            <div className="space-y-2.5">
              {nodes.map((node) => {
                const cpuUsed = node.cpuTotal ? Math.round(((node.cpuTotal - (node.cpuFree ?? 0)) / node.cpuTotal) * 100) : 0;
                const memUsed = node.memoryMbTotal ? Math.round(((node.memoryMbTotal - (node.memoryMbFree ?? 0)) / node.memoryMbTotal) * 100) : 0;
                return (
                  <div key={node.nodeId} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border p-3.5">
                    <div>
                      <div className="flex items-center gap-2">
                        <span className={`size-2.5 rounded-full ${node.stale ? "bg-red-500" : "bg-emerald-500"}`} />
                        <span className="font-mono text-sm font-medium">{node.nodeId}</span>
                        {node.poolId && <Badge variant="outline" className="text-[10px]">{node.poolId}</Badge>}
                        {node.gpuModel && <Badge variant="secondary" className="text-[10px]">{node.gpuModel}</Badge>}
                      </div>
                      <p className="mt-1 text-xs text-muted-foreground">
                        CPU 可用 {node.cpuFree ?? 0}/{node.cpuTotal ?? 0}C · 内存可用 {Math.round((node.memoryMbFree ?? 0) / 1024)}/{Math.round((node.memoryMbTotal ?? 0) / 1024)}G · GPU {node.gpuFree ?? 0}/{node.gpuTotal ?? 0}
                      </p>
                    </div>
                    <div className="flex items-center gap-4 text-xs">
                      <span>CPU {cpuUsed}%</span>
                      <span>MEM {memUsed}%</span>
                      <Badge variant="default">{(node.kappa ?? 0).toFixed(1)} κ</Badge>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </CardContent>
      </Card>

      {/* 教学时间窗预约 & 跨池弹性借用 */}
      <div className="grid gap-4 lg:grid-cols-2">
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <CalendarClock className="size-4 text-primary" />
              教学时间窗预约与镜像预热
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3">
            <div className="grid grid-cols-3 gap-2">
              <Input value={resPool} onChange={(e) => setResPool(e.target.value)} placeholder="目标池" className="h-8 text-xs" />
              <Input value={resCourse} onChange={(e) => setResCourse(e.target.value)} placeholder="课程编码" className="h-8 text-xs" />
              <div className="flex gap-1">
                <Input type="number" step="0.5" value={resKappa} onChange={(e) => setResKappa(Number(e.target.value))} className="h-8 text-xs" />
                <Button size="sm" className="h-8 px-2" disabled={busy} onClick={() => void handleCreateReservation()}>
                  <Plus className="size-3.5" />
                </Button>
              </div>
            </div>
            {(data?.reservations ?? []).length === 0 ? (
              <p className="text-xs text-muted-foreground">暂无预约记录。</p>
            ) : (
              <div className="space-y-2">
                {(data?.reservations ?? []).slice(0, 6).map((r) => (
                  <div key={r.id} className="flex items-center justify-between rounded-md border px-3 py-2 text-xs">
                    <div>
                      <span className="font-medium">{r.course_code || r.courseCode}</span>
                      <span className="ml-2 text-muted-foreground">{r.pool_id || r.poolId} · {r.gpu_kappa ?? r.gpuKappa} κ</span>
                    </div>
                    <div className="flex items-center gap-2">
                      <Badge variant="outline" className="text-[10px]">{r.state || "SCHEDULED"}</Badge>
                      {r.state !== "PREWARMED" && (
                        <Button size="sm" variant="ghost" className="h-7 gap-1 px-2 text-xs" disabled={busy} onClick={() => void handlePrewarm(r.id)}>
                          <Flame className="size-3" />
                          预热
                        </Button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <ArrowLeftRight className="size-4 text-primary" />
              跨池弹性借用与 S3 产物归还
            </CardTitle>
            <Button size="sm" variant="outline" className="h-7 gap-1 text-xs" disabled={busy} onClick={() => void handleReclaimExpired()}>
              <RotateCcw className="size-3" />
              回收过期
            </Button>
          </CardHeader>
          <CardContent className="space-y-3">
            <div className="grid grid-cols-3 gap-2">
              <Input value={borrowFrom} onChange={(e) => setBorrowFrom(e.target.value)} placeholder="源算力池" className="h-8 text-xs" />
              <Input value={borrowTo} onChange={(e) => setBorrowTo(e.target.value)} placeholder="目标算力池" className="h-8 text-xs" />
              <div className="flex gap-1">
                <Input type="number" step="0.5" value={borrowKappa} onChange={(e) => setBorrowKappa(Number(e.target.value))} className="h-8 text-xs" />
                <Button size="sm" className="h-8 px-2" disabled={busy} onClick={() => void handleCreateBorrow()}>
                  <Plus className="size-3.5" />
                </Button>
              </div>
            </div>
            {(data?.borrows ?? []).length === 0 ? (
              <p className="text-xs text-muted-foreground">暂无跨池借用记录。</p>
            ) : (
              <div className="space-y-2">
                {(data?.borrows ?? []).slice(0, 6).map((b) => (
                  <div key={b.id} className="flex items-center justify-between rounded-md border px-3 py-2 text-xs">
                    <div>
                      <span className="font-medium">
                        {b.from_pool_id} → {b.to_pool_id}
                      </span>
                      <span className="ml-2 text-muted-foreground">{b.gpu_kappa} κ</span>
                    </div>
                    <div className="flex items-center gap-2">
                      <Badge variant={b.state === "ACTIVE" ? "default" : "secondary"} className="text-[10px]">
                        {b.state}
                      </Badge>
                      {b.state === "ACTIVE" && (
                        <Button size="sm" variant="outline" className="h-7 px-2 text-xs" disabled={busy} onClick={() => void handleReturnBorrow(b.id)}>
                          同步归还
                        </Button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </CardContent>
        </Card>
      </div>
      {/* 租户算力配额守卫 & Outbox 事务外发中继 */}
      <div className="grid gap-4 lg:grid-cols-2">
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="text-base">机构租户算力配额守卫（429 防护）</CardTitle>
          </CardHeader>
          <CardContent className="space-y-3">
            <div className="space-y-1.5">
              <label className="text-xs text-muted-foreground">机构域 ID</label>
              <Input value={quotaOrgId} onChange={(e) => setQuotaOrgId(e.target.value)} className="h-8 font-mono text-xs" />
            </div>
            <div className="grid grid-cols-3 gap-2">
              <div className="space-y-1">
                <label className="text-[11px] text-muted-foreground">最大并发作业</label>
                <Input type="number" min={1} value={quotaMaxJobs} onChange={(e) => setQuotaMaxJobs(Number(e.target.value))} className="h-8 text-xs" />
              </div>
              <div className="space-y-1">
                <label className="text-[11px] text-muted-foreground">GPU 卡数上限</label>
                <Input type="number" min={0} value={quotaMaxGpu} onChange={(e) => setQuotaMaxGpu(Number(e.target.value))} className="h-8 text-xs" />
              </div>
              <div className="space-y-1">
                <label className="text-[11px] text-muted-foreground">CPU 核数上限</label>
                <Input type="number" min={1} value={quotaMaxCpu} onChange={(e) => setQuotaMaxCpu(Number(e.target.value))} className="h-8 text-xs" />
              </div>
            </div>
            <div className="flex items-center justify-between pt-1">
              <span className="text-xs text-muted-foreground">
                {quotaUsage
                  ? `当前活跃：${quotaUsage.activeJobs} 作业 · ${quotaUsage.activeGpuCount} GPU · ${quotaUsage.activeCpuCores}C CPU`
                  : "提交作业时按 X-LQEdu-Org-Id 自动拦截超额请求"}
              </span>
              <Button size="sm" className="h-8 text-xs" disabled={busy} onClick={() => void handleSaveQuota()}>
                保存配额
              </Button>
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="text-base">调度 Outbox 事务外发中继</CardTitle>
            <Button size="sm" variant="outline" className="h-7 gap-1 text-xs" disabled={busy} onClick={() => void handleFlushOutbox()}>
              <Zap className="size-3" />
              立即冲刷
            </Button>
          </CardHeader>
          <CardContent>
            <div className="grid grid-cols-3 gap-3">
              <div className="rounded-lg border bg-muted/30 p-3">
                <p className="text-[11px] text-muted-foreground">待投递 Pending</p>
                <p className="mt-0.5 text-lg font-bold">{data?.outboxStats?.pending ?? 0}</p>
              </div>
              <div className="rounded-lg border bg-muted/30 p-3">
                <p className="text-[11px] text-muted-foreground">已投递 Published</p>
                <p className="mt-0.5 text-lg font-bold text-emerald-600">{data?.outboxStats?.published ?? 0}</p>
              </div>
              <div className="rounded-lg border bg-muted/30 p-3">
                <p className="text-[11px] text-muted-foreground">死信 Dead-Letter</p>
                <p className="mt-0.5 text-lg font-bold text-destructive">{data?.outboxStats?.deadLetter ?? 0}</p>
              </div>
            </div>
            <p className="mt-2.5 text-xs text-muted-foreground">
              当前中继模式：<Badge variant="outline" className="ml-1 text-[10px]">{data?.outboxStats?.mode || "LOG"}</Badge>
            </p>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
