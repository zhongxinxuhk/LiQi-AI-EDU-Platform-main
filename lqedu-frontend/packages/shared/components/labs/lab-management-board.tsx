"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  CheckCircle2,
  Clock,
  Cpu,
  Edit,
  FlaskConical,
  ListChecks,
  Plus,
  RefreshCw,
  Search,
  Trash2,
  X,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

export interface LabTemplateItem {
  id: string;
  code: string;
  title: string;
  courseCode: string | null;
  version: string;
  description: string | null;
  imageId: string;
  cpuCores: number;
  memoryMb: number;
  gpuCount: number;
  ttlMinutes: number;
  starterCode: string | null;
  enabled: boolean;
  createdAt?: string;
  updatedAt?: string;
}

interface LabSubmissionSummary {
  id: string;
  templateId: string;
  status: string;
  score: number | null;
  maxScore: number;
}

interface LabTestCaseItem {
  id: string;
  templateId: string;
  name: string;
  expectedKeyword: string;
  weight: number;
  sortOrder: number;
}

interface TemplateFormState {
  code: string;
  title: string;
  courseCode: string;
  version: string;
  description: string;
  imageId: string;
  cpuCores: number;
  memoryMb: number;
  gpuCount: number;
  ttlMinutes: number;
  starterCode: string;
  enabled: boolean;
}

const EMPTY_FORM: TemplateFormState = {
  code: "",
  title: "",
  courseCode: "AI-101",
  version: "1.0.0",
  description: "",
  imageId: "jupyter/base-notebook:latest",
  cpuCores: 2,
  memoryMb: 2048,
  gpuCount: 0,
  ttlMinutes: 120,
  starterCode: "# 在此处编写实验代码\n",
  enabled: true,
};

export function LabManagementBoard({
  title,
  subtitle,
  createLabel = "新建实验模板",
}: {
  title: string;
  subtitle: string;
  createLabel?: string;
}) {
  const [templates, setTemplates] = useState<LabTemplateItem[]>([]);
  const [submissions, setSubmissions] = useState<LabSubmissionSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<"all" | "enabled" | "disabled">("all");

  // Create / Edit form
  const [editingId, setEditingId] = useState<string | "new" | null>(null);
  const [form, setForm] = useState<TemplateFormState>(EMPTY_FORM);
  const [saving, setSaving] = useState(false);

  // Test cases panel
  const [casesTemplate, setCasesTemplate] = useState<LabTemplateItem | null>(null);
  const [cases, setCases] = useState<LabTestCaseItem[]>([]);
  const [casesLoading, setCasesLoading] = useState(false);
  const [newCaseName, setNewCaseName] = useState("");
  const [newCaseKeyword, setNewCaseKeyword] = useState("");
  const [newCaseWeight, setNewCaseWeight] = useState(50);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [tplRes, subRes] = await Promise.all([
        fetch("/api/labs/templates", { cache: "no-store" }),
        fetch("/api/labs/submissions?limit=200", { cache: "no-store" }),
      ]);
      if (!tplRes.ok) {
        const body = await tplRes.json().catch(() => ({}));
        throw new Error(body?.message || "加载实验模板失败");
      }
      const tplData = (await tplRes.json()) as LabTemplateItem[];
      setTemplates(Array.isArray(tplData) ? tplData : []);
      if (subRes.ok) {
        const subData = (await subRes.json()) as LabSubmissionSummary[];
        setSubmissions(Array.isArray(subData) ? subData : []);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载实验数据失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => {
      void loadData();
    }, 0);
    return () => clearTimeout(timer);
  }, [loadData]);

  const statsByTemplate = useMemo(() => {
    const map = new Map<string, { count: number; graded: number; sumScore: number }>();
    for (const s of submissions) {
      const cur = map.get(s.templateId) ?? { count: 0, graded: 0, sumScore: 0 };
      cur.count += 1;
      if (s.score != null) {
        cur.graded += 1;
        cur.sumScore += s.score;
      }
      map.set(s.templateId, cur);
    }
    return map;
  }, [submissions]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return templates.filter((tpl) => {
      if (statusFilter === "enabled" && !tpl.enabled) return false;
      if (statusFilter === "disabled" && tpl.enabled) return false;
      if (!q) return true;
      return (
        tpl.title.toLowerCase().includes(q) ||
        tpl.code.toLowerCase().includes(q) ||
        (tpl.courseCode || "").toLowerCase().includes(q) ||
        tpl.imageId.toLowerCase().includes(q)
      );
    });
  }, [templates, search, statusFilter]);

  const openCreate = () => {
    setEditingId("new");
    setForm(EMPTY_FORM);
    setNotice(null);
    setError(null);
  };

  const openEdit = (tpl: LabTemplateItem) => {
    setEditingId(tpl.id);
    setForm({
      code: tpl.code,
      title: tpl.title,
      courseCode: tpl.courseCode || "",
      version: tpl.version || "1.0.0",
      description: tpl.description || "",
      imageId: tpl.imageId,
      cpuCores: tpl.cpuCores,
      memoryMb: tpl.memoryMb,
      gpuCount: tpl.gpuCount,
      ttlMinutes: tpl.ttlMinutes,
      starterCode: tpl.starterCode || "",
      enabled: tpl.enabled,
    });
    setNotice(null);
    setError(null);
  };

  const handleSave = async () => {
    if (!form.title.trim() || (editingId === "new" && !form.code.trim())) {
      setError("请填写模板编码与标题。");
      return;
    }
    setSaving(true);
    setError(null);
    setNotice(null);
    try {
      const isNew = editingId === "new";
      const url = isNew
        ? "/api/labs/templates"
        : `/api/labs/templates/${encodeURIComponent(editingId as string)}`;
      const res = await fetch(url, {
        method: isNew ? "POST" : "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(form),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data?.message || "保存失败");
      setNotice(isNew ? `已创建实验模板「${form.title}」` : `已更新实验模板「${form.title}」`);
      setEditingId(null);
      await loadData();
    } catch (e) {
      setError(e instanceof Error ? e.message : "保存实验模板失败");
    } finally {
      setSaving(false);
    }
  };

  const handleToggleEnabled = async (tpl: LabTemplateItem) => {
    setError(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(tpl.id)}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ enabled: !tpl.enabled }),
      });
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body?.message || "状态切换失败");
      }
      setNotice(`已${tpl.enabled ? "停用" : "启用"}「${tpl.title}」`);
      await loadData();
    } catch (e) {
      setError(e instanceof Error ? e.message : "切换状态失败");
    }
  };

  const handleDelete = async (tpl: LabTemplateItem) => {
    if (!window.confirm(`确认删除实验模板「${tpl.title}」？`)) return;
    setError(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(tpl.id)}`, {
        method: "DELETE",
      });
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body?.message || "删除失败");
      }
      setNotice(`已删除「${tpl.title}」`);
      if (casesTemplate?.id === tpl.id) setCasesTemplate(null);
      await loadData();
    } catch (e) {
      setError(e instanceof Error ? e.message : "删除失败");
    }
  };

  const openCases = async (tpl: LabTemplateItem) => {
    setCasesTemplate(tpl);
    setCasesLoading(true);
    setError(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(tpl.id)}/cases`, {
        cache: "no-store",
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "加载评测用例失败");
      setCases(Array.isArray(data) ? data : []);
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载评测用例失败");
    } finally {
      setCasesLoading(false);
    }
  };

  const handleAddCase = async () => {
    if (!casesTemplate || !newCaseName.trim() || !newCaseKeyword.trim()) {
      setError("请填写用例名称与期望关键字。");
      return;
    }
    setError(null);
    try {
      const res = await fetch(`/api/labs/templates/${encodeURIComponent(casesTemplate.id)}/cases`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: newCaseName.trim(),
          expectedKeyword: newCaseKeyword.trim(),
          weight: Number(newCaseWeight) || 50,
          sortOrder: cases.length + 1,
        }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "新增用例失败");
      setNewCaseName("");
      setNewCaseKeyword("");
      setNewCaseWeight(50);
      await openCases(casesTemplate);
    } catch (e) {
      setError(e instanceof Error ? e.message : "新增评测用例失败");
    }
  };

  const handleDeleteCase = async (caseId: string) => {
    if (!casesTemplate) return;
    try {
      const res = await fetch(
        `/api/labs/templates/${encodeURIComponent(casesTemplate.id)}/cases/${encodeURIComponent(caseId)}`,
        { method: "DELETE" }
      );
      if (!res.ok) throw new Error("删除用例失败");
      await openCases(casesTemplate);
    } catch (e) {
      setError(e instanceof Error ? e.message : "删除用例失败");
    }
  };

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{title}</h1>
          <p className="text-sm text-muted-foreground">{subtitle}</p>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={() => void loadData()} disabled={loading} className="gap-1.5">
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新
          </Button>
          <Button size="sm" className="gap-1.5" onClick={openCreate}>
            <Plus className="size-4" />
            {createLabel}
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

      {editingId && (
        <Card className="border-primary/40">
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="text-base">
              {editingId === "new" ? "新建实验模板" : "编辑实验模板"}
            </CardTitle>
            <Button variant="ghost" size="icon" className="size-7" onClick={() => setEditingId(null)}>
              <X className="size-4" />
            </Button>
          </CardHeader>
          <CardContent className="space-y-3">
            <div className="grid gap-3 sm:grid-cols-3">
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">模板编码</label>
                <Input
                  value={form.code}
                  disabled={editingId !== "new"}
                  onChange={(e) => setForm({ ...form, code: e.target.value })}
                  placeholder="如 lab-cnn-mnist"
                />
              </div>
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">实验标题</label>
                <Input
                  value={form.title}
                  onChange={(e) => setForm({ ...form, title: e.target.value })}
                  placeholder="如 CNN 图像分类实验"
                />
              </div>
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">所属课程编码</label>
                <Input
                  value={form.courseCode}
                  onChange={(e) => setForm({ ...form, courseCode: e.target.value })}
                  placeholder="如 AI-301"
                />
              </div>
            </div>
            <div className="grid gap-3 sm:grid-cols-5">
              <div className="sm:col-span-2">
                <label className="mb-1 block text-xs text-muted-foreground">容器镜像</label>
                <Input
                  value={form.imageId}
                  onChange={(e) => setForm({ ...form, imageId: e.target.value })}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">CPU 核数</label>
                <Input
                  type="number"
                  min={1}
                  max={64}
                  value={form.cpuCores}
                  onChange={(e) => setForm({ ...form, cpuCores: Number(e.target.value) || 2 })}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">内存 (MB)</label>
                <Input
                  type="number"
                  min={512}
                  max={262144}
                  value={form.memoryMb}
                  onChange={(e) => setForm({ ...form, memoryMb: Number(e.target.value) || 2048 })}
                />
              </div>
              <div>
                <label className="mb-1 block text-xs text-muted-foreground">GPU / TTL(分)</label>
                <div className="flex gap-1.5">
                  <Input
                    type="number"
                    min={0}
                    max={16}
                    value={form.gpuCount}
                    onChange={(e) => setForm({ ...form, gpuCount: Number(e.target.value) || 0 })}
                  />
                  <Input
                    type="number"
                    min={15}
                    max={1440}
                    value={form.ttlMinutes}
                    onChange={(e) => setForm({ ...form, ttlMinutes: Number(e.target.value) || 120 })}
                  />
                </div>
              </div>
            </div>
            <div>
              <label className="mb-1 block text-xs text-muted-foreground">实验简介</label>
              <Input
                value={form.description}
                onChange={(e) => setForm({ ...form, description: e.target.value })}
                placeholder="实验目标与环境说明"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs text-muted-foreground">初始代码骨架 (Starter Code)</label>
              <textarea
                rows={4}
                value={form.starterCode}
                onChange={(e) => setForm({ ...form, starterCode: e.target.value })}
                className="w-full rounded-md border bg-background p-2.5 font-mono text-xs"
              />
            </div>
            <div className="flex justify-end gap-2">
              <Button variant="outline" size="sm" onClick={() => setEditingId(null)}>
                取消
              </Button>
              <Button size="sm" disabled={saving} onClick={() => void handleSave()}>
                {saving ? "保存中…" : "保存模板"}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {casesTemplate && (
        <Card className="border-blue-500/40">
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <ListChecks className="size-4 text-primary" />
              评测用例 · {casesTemplate.title}
            </CardTitle>
            <Button variant="ghost" size="icon" className="size-7" onClick={() => setCasesTemplate(null)}>
              <X className="size-4" />
            </Button>
          </CardHeader>
          <CardContent className="space-y-3">
            {casesLoading ? (
              <p className="text-xs text-muted-foreground">加载评测用例中…</p>
            ) : cases.length === 0 ? (
              <p className="text-xs text-muted-foreground">暂无评测用例（未配置用例时自动评测默认 100 分）。</p>
            ) : (
              <div className="space-y-2">
                {cases.map((c) => (
                  <div key={c.id} className="flex items-center justify-between rounded-md border px-3 py-2 text-xs">
                    <div className="flex items-center gap-3">
                      <span className="font-medium">{c.name}</span>
                      <code className="rounded bg-muted px-1.5 py-0.5">{c.expectedKeyword}</code>
                      <Badge variant="secondary">{c.weight} 分</Badge>
                    </div>
                    <Button variant="ghost" size="icon" className="size-7 text-destructive" onClick={() => void handleDeleteCase(c.id)}>
                      <Trash2 className="size-3.5" />
                    </Button>
                  </div>
                ))}
              </div>
            )}
            <div className="grid gap-2 pt-2 sm:grid-cols-4">
              <Input
                value={newCaseName}
                onChange={(e) => setNewCaseName(e.target.value)}
                placeholder="用例名称，如 检查损失函数"
              />
              <Input
                value={newCaseKeyword}
                onChange={(e) => setNewCaseKeyword(e.target.value)}
                placeholder="期望关键字，如 MSELoss"
              />
              <Input
                type="number"
                min={1}
                max={100}
                value={newCaseWeight}
                onChange={(e) => setNewCaseWeight(Number(e.target.value) || 50)}
                placeholder="分值权重"
              />
              <Button size="sm" onClick={() => void handleAddCase()}>
                添加评测用例
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      <div className="flex flex-wrap gap-2">
        <div className="relative min-w-[220px] flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="搜索模板标题、编码、课程或镜像…"
            className="h-9 pl-9"
          />
        </div>
        {(["all", "enabled", "disabled"] as const).map((st) => (
          <Button
            key={st}
            variant={statusFilter === st ? "default" : "outline"}
            size="sm"
            onClick={() => setStatusFilter(st)}
          >
            {st === "all" ? "全部" : st === "enabled" ? "已启用" : "已停用"}
          </Button>
        ))}
      </div>

      {loading ? (
        <Card>
          <CardContent className="p-8 text-center text-sm text-muted-foreground">
            正在同步实验模板目录…
          </CardContent>
        </Card>
      ) : filtered.length === 0 ? (
        <Card>
          <CardContent className="p-8 text-center text-sm text-muted-foreground">
            暂无匹配的实验模板，点击右上角「{createLabel}」创建。
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-3">
          {filtered.map((tpl) => {
            const st = statsByTemplate.get(tpl.id);
            const avg = st && st.graded > 0 ? (st.sumScore / st.graded).toFixed(1) : "-";
            return (
              <Card key={tpl.id} className="transition-shadow hover:shadow-md">
                <CardContent className="flex flex-wrap items-center gap-4 p-4">
                  <div className="flex size-11 shrink-0 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950">
                    <FlaskConical className="size-5 text-green-600 dark:text-green-400" />
                  </div>
                  <div className="min-w-[220px] flex-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-sm font-semibold">{tpl.title}</h3>
                      <Badge variant={tpl.enabled ? "default" : "secondary"} className="text-[10px]">
                        {tpl.enabled ? "已启用" : "已停用"}
                      </Badge>
                      {tpl.courseCode && (
                        <Badge variant="outline" className="text-[10px]">
                          {tpl.courseCode}
                        </Badge>
                      )}
                      <span className="font-mono text-[11px] text-muted-foreground">{tpl.code}</span>
                    </div>
                    <div className="mt-1 flex flex-wrap items-center gap-3 text-xs text-muted-foreground">
                      <span>{tpl.imageId}</span>
                      <span className="inline-flex items-center gap-1">
                        <Cpu className="size-3" />
                        {tpl.cpuCores}C / {Math.round(tpl.memoryMb / 1024)}G{tpl.gpuCount > 0 ? ` / ${tpl.gpuCount} GPU` : ""}
                      </span>
                      <span className="inline-flex items-center gap-1">
                        <Clock className="size-3" />
                        {tpl.ttlMinutes}m
                      </span>
                    </div>
                  </div>
                  <div className="flex items-center gap-6 text-center">
                    <div>
                      <p className="text-lg font-bold">{st?.count ?? 0}</p>
                      <p className="text-xs text-muted-foreground">提交数</p>
                    </div>
                    <div>
                      <p className="text-lg font-bold">{avg}</p>
                      <p className="text-xs text-muted-foreground">平均分</p>
                    </div>
                  </div>
                  <div className="flex items-center gap-1">
                    <Button variant="outline" size="sm" onClick={() => void openCases(tpl)}>
                      用例
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => void handleToggleEnabled(tpl)}>
                      {tpl.enabled ? "停用" : "启用"}
                    </Button>
                    <Button variant="ghost" size="icon" className="size-8" onClick={() => openEdit(tpl)} title="编辑">
                      <Edit className="size-4" />
                    </Button>
                    <Button
                      variant="ghost"
                      size="icon"
                      className="size-8 text-destructive"
                      onClick={() => void handleDelete(tpl)}
                      title="删除"
                    >
                      <Trash2 className="size-4" />
                    </Button>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
