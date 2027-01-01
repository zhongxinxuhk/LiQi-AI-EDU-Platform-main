"use client";

import { useCallback, useEffect, useState } from "react";
import { Building2, Plus, RefreshCw } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface TenantRow {
  id: string;
  org_code: string;
  org_name: string;
  plan_tier: string;
  max_students: number;
  max_teachers: number;
  monthly_gpu_hours: number;
  storage_quota_gb: number;
  status: string;
  contact_name?: string;
  contact_email?: string;
  remark?: string;
}

const STATUS_BADGE: Record<string, string> = {
  ACTIVE: "bg-emerald-500/15 text-emerald-700 border-emerald-500/30",
  PENDING: "bg-amber-500/15 text-amber-700 border-amber-500/30",
  SUSPENDED: "bg-rose-500/15 text-rose-700 border-rose-500/30",
  EXPIRED: "bg-slate-500/15 text-slate-600 border-slate-500/30",
};

export default function AdminTenantsPage() {
  const [rows, setRows] = useState<TenantRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [creating, setCreating] = useState(false);
  const [form, setForm] = useState({
    orgCode: "",
    orgName: "",
    planTier: "CAMPUS",
    maxStudents: "1000",
    maxTeachers: "80",
    monthlyGpuHours: "500",
    storageQuotaGb: "200",
    contactName: "",
    contactEmail: "",
  });

  const load = useCallback(async (q?: string) => {
    setLoading(true);
    setError(null);
    try {
      const qs = q?.trim() ? `?q=${encodeURIComponent(q.trim())}` : "";
      const res = await fetch(`/api/ops/tenants${qs}`, { cache: "no-store" });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "加载机构租户列表失败");
      setRows(Array.isArray(data) ? (data as TenantRow[]) : []);
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const t = setTimeout(() => {
      void load();
    }, 0);
    return () => clearTimeout(t);
  }, [load]);

  const handleCreate = async () => {
    if (!form.orgCode.trim() || !form.orgName.trim()) {
      setError("请填写机构编码与机构名称");
      return;
    }
    setCreating(true);
    setError(null);
    try {
      const res = await fetch("/api/ops/tenants", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          orgCode: form.orgCode.trim(),
          orgName: form.orgName.trim(),
          planTier: form.planTier,
          maxStudents: Number(form.maxStudents) || 500,
          maxTeachers: Number(form.maxTeachers) || 50,
          monthlyGpuHours: Number(form.monthlyGpuHours) || 200,
          storageQuotaGb: Number(form.storageQuotaGb) || 100,
          contactName: form.contactName.trim() || undefined,
          contactEmail: form.contactEmail.trim() || undefined,
        }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "开通机构租户失败");
      setForm({
        orgCode: "",
        orgName: "",
        planTier: "CAMPUS",
        maxStudents: "1000",
        maxTeachers: "80",
        monthlyGpuHours: "500",
        storageQuotaGb: "200",
        contactName: "",
        contactEmail: "",
      });
      await load(query);
    } catch (e) {
      setError(e instanceof Error ? e.message : "开通失败");
    } finally {
      setCreating(false);
    }
  };

  const toggleStatus = async (row: TenantRow) => {
    const next = row.status === "ACTIVE" ? "SUSPENDED" : "ACTIVE";
    const res = await fetch(`/api/ops/tenants/${row.id}/status`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ status: next }),
    });
    if (res.ok) {
      await load(query);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight flex items-center gap-2">
            <Building2 className="size-5 text-primary" />
            机构租户与算力配额运营
          </h1>
          <p className="text-xs text-muted-foreground mt-1">
            管理合作高校/机构入驻状态、套餐档位、师生席位上限及月度 GPU 算力额度
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="搜索机构编码或名称…"
            className="w-56 h-8 text-xs"
          />
          <Button size="sm" variant="outline" onClick={() => void load(query)} disabled={loading}>
            <RefreshCw className="size-3.5 mr-1" /> 刷新
          </Button>
        </div>
      </div>

      {error && (
        <div className="rounded-md border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-xs text-rose-700">
          {error}
        </div>
      )}

      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="text-sm font-medium flex items-center gap-1.5">
            <Plus className="size-4" /> 开通新机构租户
          </CardTitle>
        </CardHeader>
        <CardContent>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
            <Input
              placeholder="机构编码（如 hnu-ai）"
              value={form.orgCode}
              onChange={(e) => setForm({ ...form, orgCode: e.target.value })}
            />
            <Input
              placeholder="机构名称（如 湖南人工智能学院）"
              value={form.orgName}
              onChange={(e) => setForm({ ...form, orgName: e.target.value })}
            />
            <select
              className="h-9 rounded-md border bg-background px-3 text-sm"
              value={form.planTier}
              onChange={(e) => setForm({ ...form, planTier: e.target.value })}
            >
              <option value="FREE">FREE 试用版</option>
              <option value="STANDARD">STANDARD 标准版</option>
              <option value="CAMPUS">CAMPUS 高校版</option>
              <option value="ENTERPRISE">ENTERPRISE 科研专享</option>
            </select>
            <Input
              type="number"
              placeholder="月度 GPU 小时"
              value={form.monthlyGpuHours}
              onChange={(e) => setForm({ ...form, monthlyGpuHours: e.target.value })}
            />
            <Input
              type="number"
              placeholder="最大学生数"
              value={form.maxStudents}
              onChange={(e) => setForm({ ...form, maxStudents: e.target.value })}
            />
            <Input
              type="number"
              placeholder="最大教师数"
              value={form.maxTeachers}
              onChange={(e) => setForm({ ...form, maxTeachers: e.target.value })}
            />
            <Input
              placeholder="联系人"
              value={form.contactName}
              onChange={(e) => setForm({ ...form, contactName: e.target.value })}
            />
            <Button onClick={() => void handleCreate()} disabled={creating}>
              {creating ? "提交中…" : "确认开通"}
            </Button>
          </div>
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-sm font-medium">已入驻机构列表（{rows.length}）</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead>
                <tr className="border-b text-left text-muted-foreground">
                  <th className="py-2 pr-3">机构名称 / 编码</th>
                  <th className="py-2 pr-3">套餐</th>
                  <th className="py-2 pr-3">师生席位</th>
                  <th className="py-2 pr-3">月度 GPU / 存储</th>
                  <th className="py-2 pr-3">联系人</th>
                  <th className="py-2 pr-3">状态</th>
                  <th className="py-2 text-right">操作</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id} className="border-b last:border-0">
                    <td className="py-2.5 pr-3">
                      <div className="font-medium">{row.org_name}</div>
                      <div className="text-[11px] text-muted-foreground font-mono">{row.org_code}</div>
                    </td>
                    <td className="py-2.5 pr-3">
                      <Badge variant="outline">{row.plan_tier}</Badge>
                    </td>
                    <td className="py-2.5 pr-3">
                      学生 {row.max_students} / 教师 {row.max_teachers}
                    </td>
                    <td className="py-2.5 pr-3">
                      {row.monthly_gpu_hours} 卡时 · {row.storage_quota_gb} GB
                    </td>
                    <td className="py-2.5 pr-3">
                      <div>{row.contact_name || "—"}</div>
                      <div className="text-[11px] text-muted-foreground">{row.contact_email || ""}</div>
                    </td>
                    <td className="py-2.5 pr-3">
                      <Badge variant="outline" className={STATUS_BADGE[row.status] ?? ""}>
                        {row.status}
                      </Badge>
                    </td>
                    <td className="py-2.5 text-right">
                      <Button
                        size="sm"
                        variant="outline"
                        className="h-7 text-xs"
                        onClick={() => void toggleStatus(row)}
                      >
                        {row.status === "ACTIVE" ? "暂停服务" : "恢复启用"}
                      </Button>
                    </td>
                  </tr>
                ))}
                {!loading && rows.length === 0 && (
                  <tr>
                    <td colSpan={7} className="py-8 text-center text-muted-foreground">
                      暂无机构租户记录
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
