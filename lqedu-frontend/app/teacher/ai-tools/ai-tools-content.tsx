"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import {
  Sparkles,
  Wand2,
  BookOpen,
  GitBranch,
  Plus,
  Archive,
  Upload,
  FileText,
  Server,
  RefreshCw,
  Activity,
  RotateCcw,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

type TabKey = "prompt" | "rag" | "agent" | "audit";

interface CourseOption {
  id: string;
  name: string;
}

interface AiModel {
  id: string;
  code: string;
  name: string;
  providerName: string;
  maxTokens: number;
  enabled: boolean;
}

interface PromptTemplate {
  id: string;
  code?: string | null;
  title: string;
  template: string;
  status: string;
}

interface KnowledgeBase {
  id: string;
  name: string;
  scope: string;
  courseId?: string | null;
  documentCount: number;
  chunkCount: number;
  status: string;
}

interface AgentFlow {
  id: string;
  name: string;
  description?: string | null;
  definition?: string | null;
  status: string;
  courseId?: string | null;
  runCount: number;
}

interface CallLogItem {
  id: string;
  userName: string;
  modelName: string;
  providerName: string;
  prompt?: string | null;
  inputTokens: number;
  outputTokens: number;
  status: string;
  error?: string | null;
  latencyMs: number;
  createdAt: string;
}

interface CallLogPage {
  items: CallLogItem[];
  total: number;
  page: number;
  pageSize: number;
  inputTokens: number;
  outputTokens: number;
}

const SCOPE_LABELS: Record<string, string> = {
  PUBLIC: "公开",
  COURSE: "课程可见",
  PERSONAL: "个人私有",
  TEAM: "团队可见",
};

const STATUS_LABELS: Record<string, string> = {
  ACTIVE: "启用中",
  ARCHIVED: "已归档",
  DRAFT: "草稿",
  PUBLISHED: "已发布",
};

const CALL_STATUS_LABELS: Record<string, string> = {
  SUCCEEDED: "成功",
  FAILED: "失败",
};

function formatDateTime(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("zh-CN", { hour12: false });
}

export default function AiToolsContent() {
  const t = getTranslations("Teacher.aiTools");
  const [tab, setTab] = useState<TabKey>("prompt");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [actionId, setActionId] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState(false);

  const [models, setModels] = useState<AiModel[]>([]);
  const [templates, setTemplates] = useState<PromptTemplate[]>([]);
  const [bases, setBases] = useState<KnowledgeBase[]>([]);
  const [flows, setFlows] = useState<AgentFlow[]>([]);
  const [courses, setCourses] = useState<CourseOption[]>([]);
  const [callLogs, setCallLogs] = useState<CallLogPage | null>(null);
  const [auditLoading, setAuditLoading] = useState(false);
  const [auditError, setAuditError] = useState("");

  const [promptForm, setPromptForm] = useState({ code: "", title: "", template: "" });
  const [baseForm, setBaseForm] = useState({ name: "", scope: "PUBLIC", courseId: "" });
  const [flowForm, setFlowForm] = useState({ name: "", description: "", nodes: "", courseId: "" });
  const [docTarget, setDocTarget] = useState<KnowledgeBase | null>(null);
  const [docForm, setDocForm] = useState({ title: "", content: "" });

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [modelsRes, templatesRes, basesRes, flowsRes, coursesRes] = await Promise.all([
        fetch("/api/teacher/ai/models", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/ai/prompt-templates", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/rag/bases", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/agent/flows", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/courses", { cache: "no-store", credentials: "include" }),
      ]);
      const [modelsBody, templatesBody, basesBody, flowsBody, coursesBody] = await Promise.all([
        modelsRes.json(), templatesRes.json(), basesRes.json(), flowsRes.json(), coursesRes.json(),
      ]);
      if (modelsRes.ok && Array.isArray(modelsBody)) setModels(modelsBody);
      if (templatesRes.ok && Array.isArray(templatesBody)) setTemplates(templatesBody);
      if (basesRes.ok && Array.isArray(basesBody)) setBases(basesBody);
      if (flowsRes.ok && Array.isArray(flowsBody)) setFlows(flowsBody);
      if (coursesRes.ok && Array.isArray(coursesBody)) setCourses(coursesBody);
      if (!basesRes.ok) {
        setError(basesBody.message ?? "加载 AI 资源失败。");
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "加载 AI 资源失败。");
    } finally {
      setLoading(false);
    }
  }, [setError]);

  const loadAudit = useCallback(async () => {
    setAuditLoading(true);
    setAuditError("");
    try {
      const response = await fetch("/api/teacher/ai/call-logs?page=1&pageSize=20", {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取调用审计失败。");
      }
      if (!body || !Array.isArray(body.items)) {
        throw new Error("调用审计数据格式异常，请联系管理员。");
      }
      setCallLogs(body);
    } catch (err) {
      // 审计加载失败不阻断其他模块，但必须在原位可见，不能显示成「暂无调用记录」。
      setAuditError(err instanceof Error ? err.message : "获取调用审计失败。");
    } finally {
      setAuditLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadAll();
      void loadAudit();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadAll, loadAudit]);

  function openForm() {
    setFormOpen(true);
    setError("");
    setSuccess("");
  }

  async function submitPrompt() {
    setActionId("create-prompt");
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/teacher/ai/prompt-templates", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          code: promptForm.code.trim() || null,
          title: promptForm.title.trim(),
          template: promptForm.template.trim(),
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "创建提示词模板失败。");
      }
      setSuccess("提示词模板已创建。");
      setFormOpen(false);
      setPromptForm({ code: "", title: "", template: "" });
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "创建提示词模板失败。");
    } finally {
      setActionId(null);
    }
  }

  async function submitBase() {
    setActionId("create-base");
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/teacher/rag/bases", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: baseForm.name.trim(),
          scope: baseForm.scope,
          courseId: baseForm.scope === "COURSE" ? baseForm.courseId || null : null,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "创建知识库失败。");
      }
      setSuccess("知识库已创建。");
      setFormOpen(false);
      setBaseForm({ name: "", scope: "PUBLIC", courseId: "" });
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "创建知识库失败。");
    } finally {
      setActionId(null);
    }
  }

  async function submitFlow() {
    setActionId("create-flow");
    setError("");
    setSuccess("");
    try {
      const nodes = flowForm.nodes
        .split(/[\n,，;；]+/)
        .map((item) => item.trim())
        .filter(Boolean);
      const response = await fetch("/api/teacher/agent/flows", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: flowForm.name.trim(),
          description: flowForm.description.trim() || null,
          definition: JSON.stringify({ nodes: nodes.length > 0 ? nodes : ["开始", "结束"] }),
          courseId: flowForm.courseId || null,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "创建流程失败。");
      }
      setSuccess("流程已创建（草稿），发布后学生可运行。");
      setFormOpen(false);
      setFlowForm({ name: "", description: "", nodes: "", courseId: "" });
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "创建流程失败。");
    } finally {
      setActionId(null);
    }
  }

  async function submitDocument() {
    if (!docTarget) return;
    setActionId(docTarget.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/rag/bases/${docTarget.id}/documents`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          title: docForm.title.trim() || "未命名文档",
          content: docForm.content.trim(),
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "入库文档失败。");
      }
      setSuccess(`文档已入库，切分为 ${body.chunkCount ?? 0} 个检索片段。`);
      setDocTarget(null);
      setDocForm({ title: "", content: "" });
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "入库文档失败。");
    } finally {
      setActionId(null);
    }
  }

  async function changeFlowStatus(flow: AgentFlow, action: "publish" | "archive") {
    setActionId(flow.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/agent/flows/${flow.id}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "更新流程状态失败。");
      }
      setSuccess(action === "publish" ? "流程已发布。" : "流程已归档。");
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "更新流程状态失败。");
    } finally {
      setActionId(null);
    }
  }

  async function changeTemplateStatus(template: PromptTemplate, action: "archive" | "activate") {
    setActionId(template.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/ai/prompt-templates/${template.id}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "更新模板状态失败。");
      }
      setSuccess(action === "archive" ? "模板已归档，学生端不再可见。" : "模板已重新启用。");
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "更新模板状态失败。");
    } finally {
      setActionId(null);
    }
  }

  const tabs: { key: TabKey; label: string; desc: string; icon: typeof Wand2 }[] = [
    { key: "prompt", label: "Prompt 模板库", desc: "沉淀可复用提示词", icon: Wand2 },
    { key: "rag", label: "RAG 知识库", desc: "课程资料向量检索", icon: BookOpen },
    { key: "agent", label: "Agent 流程", desc: "多步编排与工具调用", icon: GitBranch },
    { key: "audit", label: "调用审计", desc: "模型调用与用量统计", icon: Activity },
  ];

  const createLabel = tab === "prompt" ? "新建模板" : tab === "rag" ? "新建知识库" : "新建流程";

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">
            管理 AI 实训资产：提示词模板、知识库与 Agent 编排流程。
          </p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" className="gap-2" onClick={() => void loadAll()} disabled={loading}>
            <RefreshCw className="size-4" /> 刷新
          </Button>
          {tab !== "audit" && (
            <Button className="gap-2" onClick={openForm}>
              <Plus className="size-4" /> {createLabel}
            </Button>
          )}
        </div>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {/* 模型服务概览 */}
      <Card>
        <CardContent className="space-y-3 p-4">
          <div className="flex items-center gap-2">
            <Server className="size-4 text-primary" />
            <h2 className="text-sm font-semibold">模型服务</h2>
            <Badge variant="outline" className="text-[10px]">接口预留</Badge>
          </div>
          {models.length === 0 ? (
            <p className="text-xs text-muted-foreground">
              暂无已配置模型，请联系管理员在模型服务中添加 OpenAI 兼容或国产模型接口。
            </p>
          ) : (
            <div className="flex flex-wrap gap-2">
              {models.map((model) => (
                <Badge
                  key={model.id}
                  variant={model.enabled ? "default" : "outline"}
                  className="gap-1 text-[11px]"
                >
                  <Sparkles className="size-3" />
                  {model.name}（{model.providerName} · {model.maxTokens} tokens）
                </Badge>
              ))}
            </div>
          )}
        </CardContent>
      </Card>

      {/* Tab 切换 */}
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        {tabs.map((item) => {
          const Icon = item.icon;
          const active = tab === item.key;
          return (
            <button
              key={item.key}
              type="button"
              onClick={() => {
                setTab(item.key);
                setFormOpen(false);
                setDocTarget(null);
                setError("");
                setSuccess("");
              }}
              className={cn(
                "flex items-center gap-3 rounded-xl border p-4 text-left transition-all",
                active ? "border-primary bg-primary/5 shadow-sm" : "hover:border-primary/40 hover:bg-accent/50"
              )}
            >
              <span
                className={cn(
                  "flex size-10 shrink-0 items-center justify-center rounded-xl",
                  active ? "bg-primary text-primary-foreground" : "bg-muted text-muted-foreground"
                )}
              >
                <Icon className="size-5" />
              </span>
              <span className="min-w-0">
                <span className="block truncate text-sm font-semibold">{item.label}</span>
                <span className="block truncate text-xs text-muted-foreground">{item.desc}</span>
              </span>
            </button>
          );
        })}
      </div>

      {/* 创建表单 */}
      {formOpen && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">{createLabel}</h2>
              <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>关闭</Button>
            </div>

            {tab === "prompt" && (
              <>
                <div className="grid gap-3 md:grid-cols-2">
                  <Field label="模板名称（必填）" value={promptForm.title} onChange={(v) => setPromptForm((f) => ({ ...f, title: v }))} />
                  <Field label="模板编码（可空）" value={promptForm.code} onChange={(v) => setPromptForm((f) => ({ ...f, code: v }))} />
                </div>
                <label className="block space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">
                    模板内容（必填，变量用 {"{变量名}"} 表示）
                  </span>
                  <textarea
                    value={promptForm.template}
                    onChange={(event) => setPromptForm((f) => ({ ...f, template: event.target.value }))}
                    className="min-h-24 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                    placeholder="请解释以下代码的作用：{code}"
                  />
                </label>
                <div className="flex justify-end">
                  <Button onClick={() => void submitPrompt()} disabled={actionId !== null || !promptForm.title.trim() || !promptForm.template.trim()}>
                    创建模板
                  </Button>
                </div>
              </>
            )}

            {tab === "rag" && (
              <>
                <div className="grid gap-3 md:grid-cols-3">
                  <Field label="知识库名称（必填）" value={baseForm.name} onChange={(v) => setBaseForm((f) => ({ ...f, name: v }))} />
                  <label className="space-y-1.5">
                    <span className="text-xs font-medium text-muted-foreground">访问范围</span>
                    <select
                      value={baseForm.scope}
                      onChange={(event) => setBaseForm((f) => ({ ...f, scope: event.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                      <option value="PUBLIC">公开（全校可查）</option>
                      <option value="COURSE">课程可见</option>
                      <option value="PERSONAL">个人私有</option>
                    </select>
                  </label>
                  {baseForm.scope === "COURSE" && (
                    <label className="space-y-1.5">
                      <span className="text-xs font-medium text-muted-foreground">所属课程</span>
                      <select
                        value={baseForm.courseId}
                        onChange={(event) => setBaseForm((f) => ({ ...f, courseId: event.target.value }))}
                        className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                      >
                        <option value="">请选择课程</option>
                        {courses.map((course) => (
                          <option key={course.id} value={course.id}>{course.name}</option>
                        ))}
                      </select>
                    </label>
                  )}
                </div>
                <div className="flex justify-end">
                  <Button onClick={() => void submitBase()} disabled={actionId !== null || !baseForm.name.trim()}>
                    创建知识库
                  </Button>
                </div>
              </>
            )}

            {tab === "agent" && (
              <>
                <div className="grid gap-3 md:grid-cols-2">
                  <Field label="流程名称（必填）" value={flowForm.name} onChange={(v) => setFlowForm((f) => ({ ...f, name: v }))} />
                  <Field label="流程说明" value={flowForm.description} onChange={(v) => setFlowForm((f) => ({ ...f, description: v }))} />
                </div>
                <label className="block space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">
                    节点列表（每行一个，依序执行）
                  </span>
                  <textarea
                    value={flowForm.nodes}
                    onChange={(event) => setFlowForm((f) => ({ ...f, nodes: event.target.value }))}
                    className="min-h-24 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                    placeholder={"检索资料\n分析推理\n生成结论"}
                  />
                </label>
                <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">所属课程（可空，绑定后仅该课程学生可运行）</span>
                  <select
                    value={flowForm.courseId}
                    onChange={(event) => setFlowForm((f) => ({ ...f, courseId: event.target.value }))}
                    className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                  >
                    <option value="">不绑定课程</option>
                    {courses.map((course) => (
                      <option key={course.id} value={course.id}>{course.name}</option>
                    ))}
                  </select>
                </label>
                <div className="flex justify-end">
                  <Button onClick={() => void submitFlow()} disabled={actionId !== null || !flowForm.name.trim()}>
                    创建流程
                  </Button>
                </div>
              </>
            )}
          </CardContent>
        </Card>
      )}

      {/* 文档入库 */}
      {docTarget && (
        <Card>
          <CardContent className="space-y-3 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">向「{docTarget.name}」添加文档</h2>
              <Button variant="ghost" size="sm" onClick={() => setDocTarget(null)}>关闭</Button>
            </div>
            <Field label="文档标题" value={docForm.title} onChange={(v) => setDocForm((f) => ({ ...f, title: v }))} />
            <label className="block space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">文档内容（必填，将按 400 字切分入库）</span>
              <textarea
                value={docForm.content}
                onChange={(event) => setDocForm((f) => ({ ...f, content: event.target.value }))}
                className="min-h-32 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                placeholder="粘贴课程资料内容……"
              />
            </label>
            <div className="flex justify-end">
              <Button onClick={() => void submitDocument()} disabled={actionId !== null || !docForm.content.trim()}>
                入库文档
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {/* 列表 */}
      {loading ? (
        <p className="py-10 text-center text-sm text-muted-foreground">加载中...</p>
      ) : tab === "prompt" ? (
        <div className="grid gap-3 md:grid-cols-2">
          {templates.length === 0 ? (
            <p className="col-span-full py-10 text-center text-sm text-muted-foreground">暂无提示词模板。</p>
          ) : (
            templates.map((template) => (
              <Card key={template.id}>
                <CardContent className="space-y-2 p-4">
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <Wand2 className="size-4 shrink-0 text-blue-600 dark:text-blue-400" />
                      <h3 className="truncate text-sm font-semibold">{template.title}</h3>
                    </div>
                    <Badge variant={template.status === "ACTIVE" ? "default" : "secondary"} className="shrink-0 text-[10px]">
                      {STATUS_LABELS[template.status] ?? template.status}
                    </Badge>
                  </div>
                  {template.code && (
                    <p className="font-mono text-[10px] text-muted-foreground">{template.code}</p>
                  )}
                  <p className="line-clamp-3 whitespace-pre-wrap rounded-lg bg-muted/30 px-3 py-2 text-xs text-muted-foreground">
                    {template.template}
                  </p>
                  <div className="flex justify-end gap-1 pt-1">
                    {template.status === "ACTIVE" ? (
                      <Button
                        variant="ghost"
                        size="sm"
                        className="h-7 gap-1 text-xs text-destructive"
                        disabled={actionId !== null}
                        onClick={() => void changeTemplateStatus(template, "archive")}
                      >
                        <Archive className="size-3.5" /> 归档
                      </Button>
                    ) : (
                      <Button
                        variant="ghost"
                        size="sm"
                        className="h-7 gap-1 text-xs text-green-600"
                        disabled={actionId !== null}
                        onClick={() => void changeTemplateStatus(template, "activate")}
                      >
                        <RotateCcw className="size-3.5" /> 启用
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            ))
          )}
        </div>
      ) : tab === "rag" ? (
        <div className="space-y-3">
          {bases.length === 0 ? (
            <p className="py-10 text-center text-sm text-muted-foreground">暂无知识库。</p>
          ) : (
            bases.map((base) => (
              <Card key={base.id}>
                <CardContent className="flex items-center gap-4 p-4">
                  <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950">
                    <BookOpen className="size-6 text-green-600 dark:text-green-400" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="truncate text-sm font-semibold">{base.name}</h3>
                      <Badge variant="outline" className="text-[10px]">
                        {SCOPE_LABELS[base.scope] ?? base.scope}
                      </Badge>
                    </div>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {base.documentCount} 个文档 · {base.chunkCount} 个检索片段
                      {base.courseId ? " · 已绑定课程" : ""}
                    </p>
                  </div>
                  <Button
                    variant="outline"
                    size="sm"
                    className="shrink-0 gap-1"
                    onClick={() => {
                      setDocTarget(base);
                      setDocForm({ title: "", content: "" });
                      setError("");
                      setSuccess("");
                    }}
                  >
                    <FileText className="size-3.5" /> 添加文档
                  </Button>
                </CardContent>
              </Card>
            ))
          )}
        </div>
      ) : tab === "agent" ? (
        <div className="space-y-3">
          {flows.length === 0 ? (
            <p className="py-10 text-center text-sm text-muted-foreground">暂无 Agent 流程。</p>
          ) : (
            flows.map((flow) => (
              <Card key={flow.id}>
                <CardContent className="flex items-center gap-4 p-4">
                  <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-purple-100 dark:bg-purple-950">
                    <GitBranch className="size-6 text-purple-600 dark:text-purple-400" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="truncate text-sm font-semibold">{flow.name}</h3>
                      <Badge variant={flow.status === "PUBLISHED" ? "default" : "secondary"} className="text-[10px]">
                        {STATUS_LABELS[flow.status] ?? flow.status}
                      </Badge>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">
                      {flow.description || "暂无说明"} · 已运行 {flow.runCount} 次
                      {flow.courseId ? " · 已绑定课程" : ""}
                    </p>
                  </div>
                  <div className="flex shrink-0 gap-1">
                    {flow.status === "DRAFT" && (
                      <Button
                        variant="ghost"
                        size="icon"
                        className="size-8 text-green-600"
                        title="发布"
                        disabled={actionId !== null}
                        onClick={() => void changeFlowStatus(flow, "publish")}
                      >
                        <Upload className="size-4" />
                      </Button>
                    )}
                    {flow.status !== "ARCHIVED" && (
                      <Button
                        variant="ghost"
                        size="icon"
                        className="size-8 text-destructive"
                        title="归档"
                        disabled={actionId !== null}
                        onClick={() => void changeFlowStatus(flow, "archive")}
                      >
                        <Archive className="size-4" />
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            ))
          )}
        </div>
      ) : (
        <div className="space-y-3">
          <Card>
            <CardContent className="flex flex-wrap items-center gap-4 p-4">
              <div className="flex items-center gap-2">
                <Activity className="size-4 text-primary" />
                <h2 className="text-sm font-semibold">调用审计</h2>
              </div>
              {callLogs && (
                <span className="text-xs text-muted-foreground">
                  共 {callLogs.total} 次调用 · 输入 {callLogs.inputTokens} tokens ·
                  输出 {callLogs.outputTokens} tokens
                </span>
              )}
              <Button
                variant="outline"
                size="sm"
                className="ml-auto gap-1"
                onClick={() => void loadAudit()}
                disabled={auditLoading}
              >
                <RefreshCw className="size-3.5" /> {auditLoading ? "加载中" : "刷新"}
              </Button>
            </CardContent>
          </Card>

          <p className="text-xs text-muted-foreground">
            仅展示本人（教师账号）发起的模型调用，最近 {callLogs?.pageSize ?? 20} 条。
          </p>

          {auditError ? (
            <p className="py-10 text-center text-sm text-muted-foreground">{auditError}</p>
          ) : !callLogs || callLogs.items.length === 0 ? (
            <p className="py-10 text-center text-sm text-muted-foreground">
              暂无调用记录。学生使用模型对话时也会产生调用审计。
            </p>
          ) : (
            <div className="overflow-x-auto rounded-xl border">
              <table className="w-full text-left text-xs">
                <thead className="bg-muted/40 text-muted-foreground">
                  <tr>
                    <th className="px-3 py-2 font-medium">时间</th>
                    <th className="px-3 py-2 font-medium">调用者</th>
                    <th className="px-3 py-2 font-medium">模型</th>
                    <th className="px-3 py-2 font-medium">Token（入/出）</th>
                    <th className="px-3 py-2 font-medium">耗时</th>
                    <th className="px-3 py-2 font-medium">状态</th>
                    <th className="px-3 py-2 font-medium">提示词</th>
                  </tr>
                </thead>
                <tbody>
                  {callLogs.items.map((item) => (
                    <tr key={item.id} className="border-t">
                      <td className="whitespace-nowrap px-3 py-2 text-muted-foreground">
                        {formatDateTime(item.createdAt)}
                      </td>
                      <td className="px-3 py-2">{item.userName}</td>
                      <td className="px-3 py-2">
                        {item.modelName}
                        <span className="ml-1 text-muted-foreground">（{item.providerName}）</span>
                      </td>
                      <td className="whitespace-nowrap px-3 py-2">
                        {item.inputTokens} / {item.outputTokens}
                      </td>
                      <td className="whitespace-nowrap px-3 py-2 text-muted-foreground">
                        {item.latencyMs} ms
                      </td>
                      <td className="px-3 py-2">
                        <Badge
                          variant={item.status === "SUCCEEDED" ? "default" : "secondary"}
                          className="text-[10px]"
                        >
                          {CALL_STATUS_LABELS[item.status] ?? item.status}
                        </Badge>
                      </td>
                      <td className="max-w-[18rem] truncate px-3 py-2 text-muted-foreground">
                        {item.prompt ?? "-"}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </div>
  );
}

function Field({
  label,
  value,
  onChange,
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
}) {
  return (
    <label className="space-y-1.5">
      <span className="text-xs font-medium text-muted-foreground">{label}</span>
      <Input value={value} onChange={(event) => onChange(event.target.value)} />
    </label>
  );
}
