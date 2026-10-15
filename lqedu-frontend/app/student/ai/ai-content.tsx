"use client";
import { SelectField, TextareaField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import {
  MessageSquare,
  Database,
  GitBranch,
  Send,
  Play,
  Sparkles,
  Info,
  RefreshCw,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

type TabKey = "chat" | "rag" | "agent";

interface AiModel {
  id: string;
  code: string;
  name: string;
  providerName: string;
  enabled: boolean;
}

interface PromptTemplate {
  id: string;
  code?: string | null;
  title: string;
  template: string;
}

interface KnowledgeBase {
  id: string;
  name: string;
  scope: string;
  documentCount: number;
  chunkCount: number;
}

interface RagHit {
  title: string;
  content: string;
  score: number;
}

/** 命中片段带展示用 key；列表按答案整体替换，key 在写入时生成即可稳定。 */
type RagHitView = RagHit & { key: string };

interface AgentFlow {
  id: string;
  name: string;
  description?: string | null;
  definition?: string | null;
  status: string;
}

interface AgentRun {
  id: string;
  flowId: string;
  flowName: string;
  input?: string | null;
  status: string;
  output?: string | null;
  error?: string | null;
  createdAt: string;
}

interface ChatMessage {
  id: string;
  role: "user" | "assistant";
  content: string;
  meta?: string;
}

/** 列表 key 用稳定 id：消息是追加写，用下标当 key 会在插入/重试时错位复用节点。 */
function createMessageId(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `msg-${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

const SCOPE_LABEL_KEYS: Record<string, string> = {
  PUBLIC: "scopePublic",
  COURSE: "scopeCourse",
  TEAM: "scopeTeam",
  PERSONAL: "scopePersonal",
};

const RUN_STATUS_LABEL_KEYS: Record<string, string> = {
  SUCCEEDED: "statusSucceeded",
  FAILED: "statusFailed",
  RUNNING: "running",
  PENDING: "statusPending",
};

function formatDateTime(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("zh-CN", { hour12: false });
}

export default function AiContent() {
  const t = getTranslations("Student.ai");
  const [tab, setTab] = useState<TabKey>("chat");
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  /* ── 模型对话 ── */
  const [models, setModels] = useState<AiModel[]>([]);
  const [templates, setTemplates] = useState<PromptTemplate[]>([]);
  const [modelId, setModelId] = useState("");
  const [templateId, setTemplateId] = useState("");
  const [prompt, setPrompt] = useState("");
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [chatting, setChatting] = useState(false);

  /* ── RAG ── */
  const [bases, setBases] = useState<KnowledgeBase[]>([]);
  const [baseId, setBaseId] = useState("");
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState("");
  const [hits, setHits] = useState<RagHitView[]>([]);
  const [querying, setQuerying] = useState(false);

  /* ── Agent ── */
  const [flows, setFlows] = useState<AgentFlow[]>([]);
  const [flowId, setFlowId] = useState("");
  const [agentInput, setAgentInput] = useState("");
  const [agentOutput, setAgentOutput] = useState("");
  const [running, setRunning] = useState(false);
  const [runs, setRuns] = useState<AgentRun[]>([]);
  const [runsError, setRunsError] = useState("");

  const refreshRuns = useCallback(async () => {
    setRunsError("");
    try {
      const response = await fetch("/api/student/agent/runs", { cache: "no-store", credentials: "include" });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body?.message ?? t("runsLoadFailed"));
      }
      if (!Array.isArray(body)) {
        throw new Error(t("runsInvalid"));
      }
      setRuns(body);
    } catch (err) {
      // 运行历史是辅助面板：失败不阻断主流程，但必须在原位可见，不能装作「暂无记录」。
      setRunsError(err instanceof Error ? err.message : t("runsLoadFailed"));
    }
  }, [t]);

  const loadOptions = useCallback(async () => {
    setError("");
    try {
      const [modelsRes, templatesRes, basesRes, flowsRes] = await Promise.all([
        fetch("/api/student/ai/models", { cache: "no-store", credentials: "include" }),
        fetch("/api/student/ai/prompt-templates", { cache: "no-store", credentials: "include" }),
        fetch("/api/student/rag/bases", { cache: "no-store", credentials: "include" }),
        fetch("/api/student/agent/flows", { cache: "no-store", credentials: "include" }),
      ]);
      const [modelsBody, templatesBody, basesBody, flowsBody] = await Promise.all([
        modelsRes.json(), templatesRes.json(), basesRes.json(), flowsRes.json(),
      ]);
      // 200 但载荷非数组 → 契约不完整；四个下拉都各有空态文案，
      // 若静默忽略，会把「后端坏了」显示成「这里本来就没有」。
      const malformed: string[] = [];
      if (modelsRes.ok) {
        if (Array.isArray(modelsBody)) {
          setModels(modelsBody);
          setModelId((current) => current || modelsBody[0]?.id || "");
        } else {
          malformed.push(t("malformedModels"));
        }
      } else {
        setError(modelsBody.message ?? t("modelsLoadFailed"));
      }
      if (templatesRes.ok) {
        if (Array.isArray(templatesBody)) {
          setTemplates(templatesBody);
        } else {
          malformed.push(t("malformedTemplates"));
        }
      } else {
        setError(templatesBody.message ?? t("templatesLoadFailed"));
      }
      if (basesRes.ok) {
        if (Array.isArray(basesBody)) {
          setBases(basesBody);
          setBaseId((current) => current || basesBody[0]?.id || "");
        } else {
          malformed.push(t("malformedBases"));
        }
      } else {
        setError(basesBody.message ?? t("basesLoadFailed"));
      }
      if (flowsRes.ok) {
        if (Array.isArray(flowsBody)) {
          setFlows(flowsBody);
          setFlowId((current) => current || flowsBody[0]?.id || "");
        } else {
          malformed.push(t("malformedFlows"));
        }
      } else {
        setError(flowsBody.message ?? t("flowsLoadFailed"));
      }
      if (malformed.length > 0) {
        setError(t("malformed", { items: malformed.join("、") }));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadOptionsFailed"));
    }
  }, [setError, setModelId, setBaseId, setFlowId, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadOptions();
      void refreshRuns();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadOptions, refreshRuns]);

  function handleTemplateChange(value: string) {
    setTemplateId(value);
    const template = templates.find((item) => item.id === value);
    if (template) {
      setPrompt(template.template);
    }
  }

  async function send() {
    const content = prompt.trim();
    if (!content || !modelId) return;
    setChatting(true);
    setError("");
    setSuccess("");
    setMessages((current) => [...current, { id: createMessageId(), role: "user", content }]);
    setPrompt("");
    try {
      const response = await fetch("/api/student/ai/chat", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ modelId, prompt: content, templateId: null, variables: null }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("chatFailed"));
      }
      setMessages((current) => [...current, {
        id: createMessageId(),
        role: "assistant",
        content: body.reply,
        meta: t("chatMeta", { model: body.modelCode, input: body.inputTokens, output: body.outputTokens }),
      }]);
    } catch (err) {
      const message = err instanceof Error ? err.message : t("chatFailed");
      setError(message);
      setMessages((current) => [...current, { id: createMessageId(), role: "assistant", content: t("callFailed", { message }) }]);
    } finally {
      setChatting(false);
    }
  }

  async function ask() {
    const content = question.trim();
    if (!content || !baseId) return;
    setQuerying(true);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/student/rag/bases/${baseId}/query`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ question: content, topK: 3 }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("ragFailed"));
      }
      setAnswer(body.answer ?? "");
      setHits(
        Array.isArray(body.hits)
          ? (body.hits as RagHit[]).map((hit, index) => ({ ...hit, key: `${hit.title}#${index}` }))
          : [],
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : t("ragFailed"));
    } finally {
      setQuerying(false);
    }
  }

  async function runFlow() {
    if (!flowId) return;
    setRunning(true);
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/student/agent/runs", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ flowId, input: agentInput.trim() || null }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("flowRunFailed"));
      }
      setAgentOutput(body.output ?? body.error ?? t("noOutput"));
      setSuccess(body.status === "SUCCEEDED" ? t("flowRunSucceeded") : t("flowRunEnded"));
      await refreshRuns();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("flowRunFailed"));
    } finally {
      setRunning(false);
    }
  }

  const tabs: { key: TabKey; label: string; icon: typeof MessageSquare }[] = [
    { key: "chat", label: t("promptLab"), icon: MessageSquare },
    { key: "rag", label: t("ragWorkbench"), icon: Database },
    { key: "agent", label: t("agentStudio"), icon: GitBranch },
  ];

  return (
    <div className="space-y-5">
      {/* 工具切换 */}
      <div className="grid gap-3 sm:grid-cols-3">
        {tabs.map((item) => {
          const Icon = item.icon;
          const active = tab === item.key;
          return (
            <button
              key={item.key}
              type="button"
              onClick={() => {
                setTab(item.key);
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
                <span className="block truncate text-xs text-muted-foreground">
                  {item.key === "chat" && t("tabChatDesc")}
                  {item.key === "rag" && t("tabRagDesc")}
                  {item.key === "agent" && t("tabAgentDesc")}
                </span>
              </span>
            </button>
          );
        })}
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {/* 模型对话 */}
      {tab === "chat" && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex flex-wrap items-start gap-2 rounded-lg border bg-muted/30 px-3 py-2 text-xs text-muted-foreground">
              <Info className="mt-0.5 size-3.5 shrink-0" />
              {t("chatNotice")}
            </div>

            <div className="grid gap-3 sm:grid-cols-3">
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("modelLabel")}</span>
                <SelectField
                  value={modelId}
                  onChange={(event) => setModelId(event.target.value)}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="">{t("selectModel")}</option>
                  {models.map((model) => (
                    <option key={model.id} value={model.id}>
                      {model.name}（{model.providerName}）
                    </option>
                  ))}
                </SelectField>
              </label>
              <label className="space-y-1.5 sm:col-span-2">
                <span className="text-xs font-medium text-muted-foreground">{t("templateLabel")}</span>
                <SelectField
                  value={templateId}
                  onChange={(event) => handleTemplateChange(event.target.value)}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="">{t("noTemplate")}</option>
                  {templates.map((template) => (
                    <option key={template.id} value={template.id}>{template.title}</option>
                  ))}
                </SelectField>
              </label>
            </div>

            {/* 对话记录 */}
            <div className="min-h-56 space-y-3 rounded-lg border bg-muted/20 p-3">
              {messages.length === 0 ? (
                <p className="py-16 text-center text-sm text-muted-foreground">
                  {t("chatEmpty")}
                </p>
              ) : (
                messages.map((message) => (
                  <div
                    key={message.id}
                    className={cn("flex", message.role === "user" ? "justify-end" : "justify-start")}
                  >
                    <div
                      className={cn(
                        "max-w-[85%] rounded-xl px-3 py-2 text-sm",
                        message.role === "user"
                          ? "bg-primary text-primary-foreground"
                          : "border bg-background"
                      )}
                    >
                      <p className="whitespace-pre-wrap">{message.content}</p>
                      {message.meta && (
                        <p className="mt-1 text-[10px] text-muted-foreground">{message.meta}</p>
                      )}
                    </div>
                  </div>
                ))
              )}
            </div>

            <div className="flex gap-2">
              <Input
                value={prompt}
                onChange={(event) => setPrompt(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === "Enter" && !event.shiftKey) {
                    event.preventDefault();
                    void send();
                  }
                }}
                placeholder={t("chatPlaceholder")}
              />
              <Button className="gap-1" onClick={() => void send()} disabled={chatting || !prompt.trim() || !modelId}>
                <Send className="size-4" /> {chatting ? t("generating") : t("send")}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {/* RAG 知识库问答 */}
      {tab === "rag" && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-start gap-2 rounded-lg border bg-muted/30 px-3 py-2 text-xs text-muted-foreground">
              <Info className="mt-0.5 size-3.5 shrink-0" />
              {t("ragNotice")}
            </div>

            <label className="space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">{t("kbLabel")}</span>
              <SelectField
                value={baseId}
                onChange={(event) => setBaseId(event.target.value)}
                className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
              >
                <option value="">{t("selectKb")}</option>
                {bases.map((base) => (
                  <option key={base.id} value={base.id}>
                    {t("kbOption", { name: base.name, scope: SCOPE_LABEL_KEYS[base.scope] ? t(SCOPE_LABEL_KEYS[base.scope]) : base.scope, count: base.documentCount })}
                  </option>
                ))}
              </SelectField>
            </label>

            {bases.length === 0 && (
              <p className="rounded-lg border border-dashed py-8 text-center text-sm text-muted-foreground">
                {t("emptyKb")}
              </p>
            )}

            <div className="flex gap-2">
              <Input
                value={question}
                onChange={(event) => setQuestion(event.target.value)}
                placeholder={t("ragPlaceholder")}
              />
              <Button
                className="gap-1"
                onClick={() => void ask()}
                disabled={querying || !question.trim() || !baseId}
              >
                <Sparkles className="size-4" /> {querying ? t("retrieving") : t("ask")}
              </Button>
            </div>

            {answer && (
              <div className="space-y-3">
                <div className="rounded-lg border bg-background p-3">
                  <p className="mb-1 text-xs font-medium text-muted-foreground">{t("answerLabel")}</p>
                  <p className="whitespace-pre-wrap text-sm">{answer}</p>
                </div>
                {hits.length > 0 && (
                  <div className="space-y-2">
                    <p className="text-xs font-medium text-muted-foreground">{t("hitsLabel", { count: hits.length })}</p>
                    {hits.map((hit) => (
                      <div key={hit.key} className="rounded-lg border bg-muted/20 p-3">
                        <p className="text-xs font-medium">{hit.title}</p>
                        <p className="mt-1 line-clamp-4 text-xs text-muted-foreground">{hit.content}</p>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}
          </CardContent>
        </Card>
      )}

      {/* Agent 编排 */}
      {tab === "agent" && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-start gap-2 rounded-lg border bg-muted/30 px-3 py-2 text-xs text-muted-foreground">
              <Info className="mt-0.5 size-3.5 shrink-0" />
              {t("agentNotice")}
            </div>

            <label className="space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">{t("flowLabel")}</span>
              <SelectField
                value={flowId}
                onChange={(event) => setFlowId(event.target.value)}
                className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
              >
                <option value="">{t("selectFlow")}</option>
                {flows.map((flow) => (
                  <option key={flow.id} value={flow.id}>{flow.name}</option>
                ))}
              </SelectField>
            </label>

            {flows.length === 0 && (
              <p className="rounded-lg border border-dashed py-8 text-center text-sm text-muted-foreground">
                {t("emptyFlows")}
              </p>
            )}

            <label className="space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">{t("agentInputLabel")}</span>
              <TextareaField
                value={agentInput}
                onChange={(event) => setAgentInput(event.target.value)}
                placeholder={t("agentInputPlaceholder")}
                className="min-h-20 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
              />
            </label>

            <div className="flex justify-end">
              <Button className="gap-1" onClick={() => void runFlow()} disabled={running || !flowId}>
                <Play className="size-4" /> {running ? t("running") : t("runFlow")}
              </Button>
            </div>

            {agentOutput && (
              <div className="rounded-lg border bg-background p-3">
                <p className="mb-1 text-xs font-medium text-muted-foreground">{t("traceLabel")}</p>
                <p className="whitespace-pre-wrap text-sm">{agentOutput}</p>
              </div>
            )}

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <p className="text-xs font-medium text-muted-foreground">{t("historyLabel", { count: runs.length })}</p>
                <Button
                  variant="ghost"
                  size="sm"
                  className="h-7 gap-1 text-xs"
                  onClick={() => void refreshRuns()}
                >
                  <RefreshCw className="size-3" /> {t("refresh")}
                </Button>
              </div>
              {runsError ? (
                <p className="rounded-lg border border-dashed py-6 text-center text-xs text-muted-foreground">
                  {runsError}
                </p>
              ) : runs.length === 0 ? (
                <p className="rounded-lg border border-dashed py-6 text-center text-xs text-muted-foreground">
                  {t("emptyRuns")}
                </p>
              ) : (
                runs.map((run) => (
                  <div key={run.id} className="rounded-lg border bg-muted/20 p-3">
                    <div className="flex items-center justify-between gap-2">
                      <p className="truncate text-xs font-medium">{run.flowName}</p>
                      <Badge
                        variant={run.status === "SUCCEEDED" ? "default" : "secondary"}
                        className="shrink-0 text-[10px]"
                      >
                        {RUN_STATUS_LABEL_KEYS[run.status] ? t(RUN_STATUS_LABEL_KEYS[run.status]) : run.status}
                      </Badge>
                    </div>
                    {run.input && (
                      <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{t("runInput", { input: run.input })}</p>
                    )}
                    <p className="mt-1 text-[10px] text-muted-foreground">{formatDateTime(run.createdAt)}</p>
                  </div>
                ))
              )}
            </div>
          </CardContent>
        </Card>
      )}

      {/* 权限说明 */}
      <Card>
        <CardContent className="flex items-center gap-2 p-4 text-xs text-muted-foreground">
          <Badge variant="outline" className="text-[10px]">{t("permBadge")}</Badge>
          {t("permNotice")}
        </CardContent>
      </Card>
    </div>
  );
}
