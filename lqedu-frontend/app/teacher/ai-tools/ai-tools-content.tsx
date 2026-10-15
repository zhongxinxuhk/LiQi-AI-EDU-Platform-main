"use client";
import { SelectField, TextareaField } from "@/components/ui/form-controls";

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

const SCOPE_LABEL_KEYS: Record<string, string> = {
  PUBLIC: "scopeLabels.PUBLIC",
  COURSE: "scopeLabels.COURSE",
  PERSONAL: "scopeLabels.PERSONAL",
  TEAM: "scopeLabels.TEAM",
};

const STATUS_LABEL_KEYS: Record<string, string> = {
  ACTIVE: "statusLabels.ACTIVE",
  ARCHIVED: "statusLabels.ARCHIVED",
  DRAFT: "statusLabels.DRAFT",
  PUBLISHED: "statusLabels.PUBLISHED",
};

const CALL_STATUS_LABEL_KEYS: Record<string, string> = {
  SUCCEEDED: "callStatusLabels.SUCCEEDED",
  FAILED: "callStatusLabels.FAILED",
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
          setError(basesBody.message ?? t("loadFailed"));
      }
    } catch (err) {
        setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
    }, [t]);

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
          throw new Error(body.message ?? t("auditLoadFailed"));
      }
      if (!body || !Array.isArray(body.items)) {
          throw new Error(t("auditInvalid"));
      }
      setCallLogs(body);
    } catch (err) {
      // 审计加载失败不阻断其他模块，但必须在原位可见，不能显示成「暂无调用记录」。
        setAuditError(err instanceof Error ? err.message : t("auditLoadFailed"));
    } finally {
      setAuditLoading(false);
    }
    }, [t]);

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
          throw new Error(body.message ?? t("createPromptFailed"));
      }
        setSuccess(t("promptCreated"));
      setFormOpen(false);
      setPromptForm({ code: "", title: "", template: "" });
      await loadAll();
    } catch (err) {
        setError(err instanceof Error ? err.message : t("createPromptFailed"));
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
          throw new Error(body.message ?? t("createBaseFailed"));
      }
        setSuccess(t("baseCreated"));
      setFormOpen(false);
      setBaseForm({ name: "", scope: "PUBLIC", courseId: "" });
      await loadAll();
    } catch (err) {
        setError(err instanceof Error ? err.message : t("createBaseFailed"));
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
          definition: JSON.stringify({ nodes: nodes.length > 0 ? nodes : [t("defaultStartNode"), t("defaultEndNode")] }),
          courseId: flowForm.courseId || null,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
          throw new Error(body.message ?? t("createFlowFailed"));
      }
        setSuccess(t("flowCreated"));
      setFormOpen(false);
      setFlowForm({ name: "", description: "", nodes: "", courseId: "" });
      await loadAll();
    } catch (err) {
        setError(err instanceof Error ? err.message : t("createFlowFailed"));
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
            title: docForm.title.trim() || t("unnamedDoc"),
          content: docForm.content.trim(),
        }),
      });
      const body = await response.json();
      if (!response.ok) {
          throw new Error(body.message ?? t("docFailed"));
      }
        setSuccess(t("docIngested", { count: body.chunkCount ?? 0 }));
      setDocTarget(null);
      setDocForm({ title: "", content: "" });
      await loadAll();
    } catch (err) {
        setError(err instanceof Error ? err.message : t("docFailed"));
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
          throw new Error(body.message ?? t("flowStatusFailed"));
      }
        setSuccess(action === "publish" ? t("flowPublished") : t("flowArchived"));
      await loadAll();
    } catch (err) {
        setError(err instanceof Error ? err.message : t("flowStatusFailed"));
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
          throw new Error(body.message ?? t("templateStatusFailed"));
      }
        setSuccess(action === "archive" ? t("templateArchived") : t("templateActivated"));
      await loadAll();
    } catch (err) {
        setError(err instanceof Error ? err.message : t("templateStatusFailed"));
    } finally {
      setActionId(null);
    }
  }

  const tabs: { key: TabKey; label: string; desc: string; icon: typeof Wand2 }[] = [
    { key: "prompt", label: t("tabLabels.prompt"), desc: t("tabDescs.prompt"), icon: Wand2 },
    { key: "rag", label: t("tabLabels.rag"), desc: t("tabDescs.rag"), icon: BookOpen },
    { key: "agent", label: t("tabLabels.agent"), desc: t("tabDescs.agent"), icon: GitBranch },
    { key: "audit", label: t("tabLabels.audit"), desc: t("tabDescs.audit"), icon: Activity },
  ];

  const createLabel = tab === "prompt" ? t("createLabels.prompt") : tab === "rag" ? t("createLabels.rag") : t("createLabels.flow");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">
              {t("pageSubtitle")}
          </p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" className="gap-2" onClick={() => void loadAll()} disabled={loading}>
              <RefreshCw className="size-4" /> {t("refresh")}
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
              <h2 className="text-sm font-semibold">{t("modelService")}</h2>
              <Badge variant="outline" className="text-[10px]">{t("interfaceReserved")}</Badge>
          </div>
          {models.length === 0 ? (
            <p className="text-xs text-muted-foreground">
                {t("noModels")}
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
                    {t("modelChip", { name: model.name, provider: model.providerName, tokens: model.maxTokens })}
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
                <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>{t("close")}</Button>
            </div>

            {tab === "prompt" && (
              <>
                <div className="grid gap-3 md:grid-cols-2">
                    <Field label={t("templateTitleLabel")} value={promptForm.title} onChange={(v) => setPromptForm((f) => ({ ...f, title: v }))} />
                    <Field label={t("templateCodeLabel")} value={promptForm.code} onChange={(v) => setPromptForm((f) => ({ ...f, code: v }))} />
                </div>
                <label className="block space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">
                      {t("templateContentLabel")}
                  </span>
                  <TextareaField
                    value={promptForm.template}
                    onChange={(event) => setPromptForm((f) => ({ ...f, template: event.target.value }))}
                    className="min-h-24 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                      placeholder={t("templatePlaceholder")}
                  />
                </label>
                <div className="flex justify-end">
                  <Button onClick={() => void submitPrompt()} disabled={actionId !== null || !promptForm.title.trim() || !promptForm.template.trim()}>
                      {t("createTemplate")}
                  </Button>
                </div>
              </>
            )}

            {tab === "rag" && (
              <>
                <div className="grid gap-3 md:grid-cols-3">
                    <Field label={t("baseNameLabel")} value={baseForm.name} onChange={(v) => setBaseForm((f) => ({ ...f, name: v }))} />
                  <label className="space-y-1.5">
                      <span className="text-xs font-medium text-muted-foreground">{t("scopeLabel")}</span>
                    <SelectField
                      value={baseForm.scope}
                      onChange={(event) => setBaseForm((f) => ({ ...f, scope: event.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                        <option value="PUBLIC">{t("scopePublicOption")}</option>
                        <option value="COURSE">{t("scopeLabels.COURSE")}</option>
                        <option value="PERSONAL">{t("scopeLabels.PERSONAL")}</option>
                    </SelectField>
                  </label>
                  {baseForm.scope === "COURSE" && (
                    <label className="space-y-1.5">
                        <span className="text-xs font-medium text-muted-foreground">{t("courseLabel")}</span>
                      <SelectField
                        value={baseForm.courseId}
                        onChange={(event) => setBaseForm((f) => ({ ...f, courseId: event.target.value }))}
                        className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                      >
                          <option value="">{t("selectCourse")}</option>
                        {courses.map((course) => (
                          <option key={course.id} value={course.id}>{course.name}</option>
                        ))}
                      </SelectField>
                    </label>
                  )}
                </div>
                <div className="flex justify-end">
                  <Button onClick={() => void submitBase()} disabled={actionId !== null || !baseForm.name.trim()}>
                      {t("createBase")}
                  </Button>
                </div>
              </>
            )}

            {tab === "agent" && (
              <>
                <div className="grid gap-3 md:grid-cols-2">
                    <Field label={t("flowNameLabel")} value={flowForm.name} onChange={(v) => setFlowForm((f) => ({ ...f, name: v }))} />
                    <Field label={t("flowDescLabel")} value={flowForm.description} onChange={(v) => setFlowForm((f) => ({ ...f, description: v }))} />
                </div>
                <label className="block space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">
                      {t("nodesLabel")}
                  </span>
                  <TextareaField
                    value={flowForm.nodes}
                    onChange={(event) => setFlowForm((f) => ({ ...f, nodes: event.target.value }))}
                    className="min-h-24 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                      placeholder={t("nodesPlaceholder")}
                  />
                </label>
                <label className="space-y-1.5">
                    <span className="text-xs font-medium text-muted-foreground">{t("flowCourseLabel")}</span>
                  <SelectField
                    value={flowForm.courseId}
                    onChange={(event) => setFlowForm((f) => ({ ...f, courseId: event.target.value }))}
                    className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                  >
                      <option value="">{t("noCourseOption")}</option>
                    {courses.map((course) => (
                      <option key={course.id} value={course.id}>{course.name}</option>
                    ))}
                  </SelectField>
                </label>
                <div className="flex justify-end">
                  <Button onClick={() => void submitFlow()} disabled={actionId !== null || !flowForm.name.trim()}>
                      {t("createFlow")}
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
                <h2 className="text-base font-semibold">{t("docDialogTitle", { name: docTarget.name })}</h2>
                <Button variant="ghost" size="sm" onClick={() => setDocTarget(null)}>{t("close")}</Button>
            </div>
              <Field label={t("docTitleLabel")} value={docForm.title} onChange={(v) => setDocForm((f) => ({ ...f, title: v }))} />
            <label className="block space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("docContentLabel")}</span>
              <TextareaField
                value={docForm.content}
                onChange={(event) => setDocForm((f) => ({ ...f, content: event.target.value }))}
                className="min-h-32 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                  placeholder={t("docContentPlaceholder")}
              />
            </label>
            <div className="flex justify-end">
              <Button onClick={() => void submitDocument()} disabled={actionId !== null || !docForm.content.trim()}>
                  {t("ingestDoc")}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {/* 列表 */}
      {loading ? (
          <p className="py-10 text-center text-sm text-muted-foreground">{t("loading")}</p>
      ) : tab === "prompt" ? (
        <div className="grid gap-3 md:grid-cols-2">
          {templates.length === 0 ? (
              <p className="col-span-full py-10 text-center text-sm text-muted-foreground">{t("emptyTemplates")}</p>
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
                        {STATUS_LABEL_KEYS[template.status] ? t(STATUS_LABEL_KEYS[template.status]) : template.status}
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
                          <Archive className="size-3.5" /> {t("archive")}
                      </Button>
                    ) : (
                      <Button
                        variant="ghost"
                        size="sm"
                        className="h-7 gap-1 text-xs text-green-600"
                        disabled={actionId !== null}
                        onClick={() => void changeTemplateStatus(template, "activate")}
                      >
                          <RotateCcw className="size-3.5" /> {t("activate")}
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
              <p className="py-10 text-center text-sm text-muted-foreground">{t("emptyBases")}</p>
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
                          {SCOPE_LABEL_KEYS[base.scope] ? t(SCOPE_LABEL_KEYS[base.scope]) : base.scope}
                      </Badge>
                    </div>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                        {t("docCount", { docs: base.documentCount, chunks: base.chunkCount })}
                        {base.courseId ? ` · ${t("boundCourse")}` : ""}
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
                      <FileText className="size-3.5" /> {t("addDocument")}
                  </Button>
                </CardContent>
              </Card>
            ))
          )}
        </div>
      ) : tab === "agent" ? (
        <div className="space-y-3">
          {flows.length === 0 ? (
              <p className="py-10 text-center text-sm text-muted-foreground">{t("emptyFlows")}</p>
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
                          {STATUS_LABEL_KEYS[flow.status] ? t(STATUS_LABEL_KEYS[flow.status]) : flow.status}
                      </Badge>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">
                        {flow.description || t("noDescription")} · {t("runCount", { count: flow.runCount })}
                        {flow.courseId ? ` · ${t("boundCourse")}` : ""}
                    </p>
                  </div>
                  <div className="flex shrink-0 gap-1">
                    {flow.status === "DRAFT" && (
                      <Button
                        variant="ghost"
                        size="icon"
                        className="size-8 text-green-600"
                          title={t("publish")}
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
                          title={t("archive")}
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
                  <h2 className="text-sm font-semibold">{t("auditTitle")}</h2>
              </div>
              {callLogs && (
                <span className="text-xs text-muted-foreground">
                    {t("auditSummary", { total: callLogs.total, input: callLogs.inputTokens, output: callLogs.outputTokens })}
                </span>
              )}
              <Button
                variant="outline"
                size="sm"
                className="ml-auto gap-1"
                onClick={() => void loadAudit()}
                disabled={auditLoading}
              >
                  <RefreshCw className="size-3.5" /> {auditLoading ? t("loadingShort") : t("refresh")}
              </Button>
            </CardContent>
          </Card>

          <p className="text-xs text-muted-foreground">
              {t("auditScope", { count: callLogs?.pageSize ?? 20 })}
          </p>

          {auditError ? (
            <p className="py-10 text-center text-sm text-muted-foreground">{auditError}</p>
          ) : !callLogs || callLogs.items.length === 0 ? (
            <p className="py-10 text-center text-sm text-muted-foreground">
                {t("emptyCalls")}
            </p>
          ) : (
            <div className="overflow-x-auto rounded-xl border">
              <table className="w-full text-left text-xs">
                <thead className="bg-muted/40 text-muted-foreground">
                  <tr>
                      <th className="px-3 py-2 font-medium">{t("colTime")}</th>
                      <th className="px-3 py-2 font-medium">{t("colUser")}</th>
                      <th className="px-3 py-2 font-medium">{t("colModel")}</th>
                      <th className="px-3 py-2 font-medium">{t("colTokens")}</th>
                      <th className="px-3 py-2 font-medium">{t("colLatency")}</th>
                      <th className="px-3 py-2 font-medium">{t("colStatus")}</th>
                      <th className="px-3 py-2 font-medium">{t("colPrompt")}</th>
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
                          <span className="ml-1 text-muted-foreground">{t("providerSuffix", { provider: item.providerName })}</span>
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
                            {CALL_STATUS_LABEL_KEYS[item.status] ? t(CALL_STATUS_LABEL_KEYS[item.status]) : item.status}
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
