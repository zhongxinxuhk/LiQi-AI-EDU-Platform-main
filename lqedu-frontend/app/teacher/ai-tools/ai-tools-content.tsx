"use client";

import { useCallback, useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import {
  Wand2,
  BookOpen,
  GitBranch,
  Plus,
  Upload,
  Archive,
  FileText,
  Box,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

type TabKey = "prompt" | "rag" | "agent";

interface CourseOption {
  id: string;
  name: string;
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

interface AiModel {
  id: string;
  code: string;
  name: string;
  providerName: string;
  maxTokens: number;
  enabled: boolean;
}

const SCOPE_LABELS: Record<string, string> = {
  PUBLIC: "公开",
  COURSE: "课程可见",
  TEAM: "团队可见",
  PERSONAL: "个人私有",
};

const STATUS_LABELS: Record<string, string> = {
  DRAFT: "草稿",
  PUBLISHED: "已发布",
  ARCHIVED: "已归档",
  ACTIVE: "有效",
};

export default function AiToolsContent() {
  const t = useTranslations("Teacher.aiTools");
  const [tab, setTab] = useState<TabKey>("prompt");
  const [courses, setCourses] = useState<CourseOption[]>([]);
  const [templates, setTemplates] = useState<PromptTemplate[]>([]);
  const [bases, setBases] = useState<KnowledgeBase[]>([]);
  const [flows, setFlows] = useState<AgentFlow[]>([]);
  const [models, setModels] = useState<AiModel[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [actionId, setActionId] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [docTarget, setDocTarget] = useState<KnowledgeBase | null>(null);

  const [promptForm, setPromptForm] = useState({ code: "", title: "", template: "" });
  const [baseForm, setBaseForm] = useState({ name: "", scope: "PUBLIC", courseId: "" });
  const [flowForm, setFlowForm] = useState({ name: "", description: "", nodes: "", courseId: "" });
  const [docForm, setDocForm] = useState({ title: "", content: "" });

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [coursesRes, templatesRes, basesRes, flowsRes, modelsRes] = await Promise.all([
        fetch("/api/teacher/courses", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/ai/prompt-templates", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/rag/bases", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/agent/flows", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/ai/models", { cache: "no-store", credentials: "include" }),
      ]);
      const [coursesBody, templatesBody, basesBody, flowsBody, modelsBody] = await Promise.all([
        coursesRes.json(), templatesRes.json(), basesRes.json(), flowsRes.json(), modelsRes.json(),
      ]);
      if (Array.isArray(coursesBody)) setCourses(coursesBody);
      if (Array.isArray(templatesBody)) setTemplates(templatesBody);
      if (Array.isArray(basesBody)) setBases(basesBody);
      if (Array.isArray(flowsBody)) setFlows(flowsBody);
      if (Array.isArray(modelsBody)) setModels(modelsBody);
    } catch (err) {
      setError(err instanceof Error ? err.message : "加载 AI 资产失败。");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadAll();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadAll]);

  async function submitPrompt() {
    setActionId("create");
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
          template: promptForm.template,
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
    setActionId("create");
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
    setActionId("create");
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
          definition: JSON.stringify({ nodes }),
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
          content: docForm.content,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "添加文档失败。");
      }
      setSuccess(`文档已入库，切分为 ${body.chunkCount ?? 0} 个片段。`);
      setDocTarget(null);
      setDocForm({ title: "", content: "" });
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "添加文档失败。");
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

  function openForm() {
    setFormOpen(true);
    setError("");
    setSuccess("");
  }

  const tabs: { key: TabKey; label: string; icon: typeof Wand2 }[] = [
    { key: "prompt", label: "Prompt 模板库", icon: Wand2 },
    { key: "rag", label: "RAG 知识库", icon: BookOpen },
    { key: "agent", label: "Agent 流程", icon: GitBranch },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">
            管理 AI 实训资产：提示词模板、RAG 知识库与 Agent 编排流程。
          </p>
        </div>
        <Button className="gap-2" onClick={openForm}>
          <Plus className="size-4" />
          {tab === "prompt" ? "新建模板" : tab === "rag" ? "新建知识库" : "新建流程"}
        </Button>
      </div>

      {/* 可用模型概览 */}
      <Card>
        <CardContent className="flex flex-wrap items-center gap-3 p-4">
          <span className="flex items-center gap-1.5 text-xs font-medium text-muted-foreground">
            <Box className="size-3.5" /> 可用模型
          </span>
          {models.length === 0 ? (
            <span className="text-xs text-muted-foreground">暂无模型，需管理员在模型服务中配置。</span>
          ) : (
            models.map((model) => (
              <Badge key={model.id} variant={model.enabled ? "default" : "outline"} className="text-[11px]">
                {model.name}（{model.providerName} · {model.maxTokens} tokens）
              </Badge>
            ))
          )}
        </CardContent>
      </Card>

      <div className="flex flex-wrap gap-2">
        {tabs.map((item) => {
          const Icon = item.icon;
          return (
            <Button
              key={item.key}
              variant={tab === item.key ? "default" : "outline"}
              size="sm"
              className="gap-1"
              onClick={() => {
                setTab(item.key);
                setFormOpen(false);
                setDocTarget(null);
              }}
            >
              <Icon className="size-3.5" /> {item.label}
            </Button>
          );
        })}
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {/* 创建表单 */}
      {formOpen && tab === "prompt" && (
        <Card>
          <CardContent className="space-y-3 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">新建提示词模板</h2>
              <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>关闭</Button>
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="模板编码（可空）" value={promptForm.code} onChange={(v) => setPromptForm((f) => ({ ...f, code: v }))} />
              <Field label="模板名称（必填）" value={promptForm.title} onChange={(v) => setPromptForm((f) => ({ ...f, title: v }))} />
            </div>
            <label className="block space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">模板内容（用 {"{变量名}"} 占位）</span>
              <textarea
                value={promptForm.template}
                onChange={(event) => setPromptForm((f) => ({ ...f, template: event.target.value }))}
                className="min-h-24 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                placeholder="请以教师身份点评以下代码：{code}"
              />
            </label>
            <div className="flex justify-end">
              <Button onClick={() => void submitPrompt()} disabled={actionId !== null || !promptForm.title.trim() || !promptForm.template.trim()}>
                保存模板
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {formOpen && tab === "rag" && (
        <Card>
          <CardContent className="space-y-3 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">新建知识库</h2>
              <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>关闭</Button>
            </div>
            <div className="grid gap-3 sm:grid-cols-3">
              <Field label="知识库名称（必填）" value={baseForm.name} onChange={(v) => setBaseForm((f) => ({ ...f, name: v }))} />
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">访问范围</span>
                <select
                  value={baseForm.scope}
                  onChange={(event) => setBaseForm((f) => ({ ...f, scope: event.target.value }))}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="PUBLIC">公开（全校可见）</option>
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
          </CardContent>
        </Card>
      )}

      {formOpen && tab === "agent" && (
        <Card>
          <CardContent className="space-y-3 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">新建 Agent 流程</h2>
              <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>关闭</Button>
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="流程名称（必填）" value={flowForm.name} onChange={(v) => setFlowForm((f) => ({ ...f, name: v }))} />
              <Field label="流程描述" value={flowForm.description} onChange={(v) => setFlowForm((f) => ({ ...f, description: v }))} />
            </div>
            <label className="block space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">节点顺序（每行一个节点名）</span>
              <textarea
                value={flowForm.nodes}
                onChange={(event) => setFlowForm((f) => ({ ...f, nodes: event.target.value }))}
                className="min-h-20 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                placeholder={"检索资料\n分析推理\n生成结论"}
              />
            </label>
            <label className="space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">绑定课程（可空，绑定后仅该课程学生可运行）</span>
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
          </CardContent>
        </Card>
      )}

      {/* 文档入库表单 */}
      {docTarget && (
        <Card>
          <CardContent className="space-y-3 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">添加文档：{docTarget.name}</h2>
              <Button variant="ghost" size="sm" onClick={() => setDocTarget(null)}>关闭</Button>
            </div>
            <Field label="文档标题" value={docForm.title} onChange={(v) => setDocForm((f) => ({ ...f, title: v }))} />
            <label className="block space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">文档内容（必填）</span>
              <textarea
                value={docForm.content}
                onChange={(event) => setDocForm((f) => ({ ...f, content: event.target.value }))}
                className="min-h-32 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                placeholder="粘贴课程资料内容，入库后按 400 字切分为检索片段"
              />
            </label>
            <div className="flex justify-end">
              <Button onClick={() => void submitDocument()} disabled={actionId !== null || !docForm.content.trim()}>
                入库
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {/* 列表区 */}
      {loading ? (
        <p className="py-10 text-center text-sm text-muted-foreground">加载中...</p>
      ) : tab === "prompt" ? (
        <div className="space-y-3">
          {templates.length === 0 ? (
            <p className="rounded-xl border border-dashed py-10 text-center text-sm text-muted-foreground">
              暂无提示词模板。
            </p>
          ) : (
            templates.map((template) => (
              <Card key={template.id}>
                <CardContent className="flex items-start gap-4 p-4">
                  <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
                    <Wand2 className="size-6 text-blue-600 dark:text-blue-400" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="truncate text-sm font-semibold">{template.title}</h3>
                      <Badge variant={template.status === "ACTIVE" ? "default" : "secondary"} className="text-[10px]">
                        {STATUS_LABELS[template.status] ?? template.status}
                      </Badge>
                    </div>
                    <p className="mt-1 line-clamp-2 whitespace-pre-wrap text-xs text-muted-foreground">
                      {template.template}
                    </p>
                    {template.code && (
                      <p className="mt-1 font-mono text-[10px] text-muted-foreground">{template.code}</p>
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
            <p className="rounded-xl border border-dashed py-10 text-center text-sm text-muted-foreground">
              暂无知识库。
            </p>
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
                      <Badge variant="secondary" className="text-[10px]">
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
      ) : (
        <div className="space-y-3">
          {flows.length === 0 ? (
            <p className="rounded-xl border border-dashed py-10 text-center text-sm text-muted-foreground">
              暂无 Agent 流程。
            </p>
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
                      {flow.description || "暂无描述"} · 已运行 {flow.runCount} 次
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