"use client";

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

const SCOPE_LABELS: Record<string, string> = {
  PUBLIC: "公开",
  COURSE: "课程可见",
  TEAM: "团队可见",
  PERSONAL: "个人私有",
};

const RUN_STATUS_LABELS: Record<string, string> = {
  SUCCEEDED: "成功",
  FAILED: "失败",
  RUNNING: "运行中",
  PENDING: "排队中",
};

function formatDateTime(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("zh-CN", { hour12: false });
}

export default function AiContent() {
  const t = getTranslations("Student");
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
        throw new Error(body?.message ?? "获取运行历史失败。");
      }
      if (!Array.isArray(body)) {
        throw new Error("运行历史数据格式异常，请联系管理员。");
      }
      setRuns(body);
    } catch (err) {
      // 运行历史是辅助面板：失败不阻断主流程，但必须在原位可见，不能装作「暂无记录」。
      setRunsError(err instanceof Error ? err.message : "获取运行历史失败。");
    }
  }, []);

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
          malformed.push("模型列表");
        }
      } else {
        setError(modelsBody.message ?? "获取模型列表失败。");
      }
      if (templatesRes.ok) {
        if (Array.isArray(templatesBody)) {
          setTemplates(templatesBody);
        } else {
          malformed.push("提示词模板");
        }
      } else {
        setError(templatesBody.message ?? "获取提示词模板失败。");
      }
      if (basesRes.ok) {
        if (Array.isArray(basesBody)) {
          setBases(basesBody);
          setBaseId((current) => current || basesBody[0]?.id || "");
        } else {
          malformed.push("知识库列表");
        }
      } else {
        setError(basesBody.message ?? "获取知识库列表失败。");
      }
      if (flowsRes.ok) {
        if (Array.isArray(flowsBody)) {
          setFlows(flowsBody);
          setFlowId((current) => current || flowsBody[0]?.id || "");
        } else {
          malformed.push("流程列表");
        }
      } else {
        setError(flowsBody.message ?? "获取流程列表失败。");
      }
      if (malformed.length > 0) {
        setError(`${malformed.join("、")}数据格式异常，请联系管理员。`);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "加载 AI 配置失败。");
    }
  }, [setError, setModelId, setBaseId, setFlowId]);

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
        throw new Error(body.message ?? "模型调用失败。");
      }
      setMessages((current) => [...current, {
        id: createMessageId(),
        role: "assistant",
        content: body.reply,
        meta: `${body.modelCode} · 输入 ${body.inputTokens} / 输出 ${body.outputTokens} tokens`,
      }]);
    } catch (err) {
      const message = err instanceof Error ? err.message : "模型调用失败。";
      setError(message);
      setMessages((current) => [...current, { id: createMessageId(), role: "assistant", content: `调用失败：${message}` }]);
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
        throw new Error(body.message ?? "知识库问答失败。");
      }
      setAnswer(body.answer ?? "");
      setHits(
        Array.isArray(body.hits)
          ? (body.hits as RagHit[]).map((hit, index) => ({ ...hit, key: `${hit.title}#${index}` }))
          : [],
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : "知识库问答失败。");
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
        throw new Error(body.message ?? "流程运行失败。");
      }
      setAgentOutput(body.output ?? body.error ?? "（无输出）");
      setSuccess(`流程运行${body.status === "SUCCEEDED" ? "成功" : "结束"}（当前为 Mock 编排）。`);
      await refreshRuns();
    } catch (err) {
      setError(err instanceof Error ? err.message : "流程运行失败。");
    } finally {
      setRunning(false);
    }
  }

  const tabs: { key: TabKey; label: string; icon: typeof MessageSquare }[] = [
    { key: "chat", label: t("ai.promptLab"), icon: MessageSquare },
    { key: "rag", label: t("ai.ragWorkbench"), icon: Database },
    { key: "agent", label: t("ai.agentStudio"), icon: GitBranch },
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
                  {item.key === "chat" && "在线调用平台模型服务"}
                  {item.key === "rag" && "基于课程知识库问答"}
                  {item.key === "agent" && "运行编排流程并查看轨迹"}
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
              当前为接口预留模式：模型调用返回 Mock 结果并写入调用审计，接入 OpenAI 兼容模型服务后自动切换为真实推理。
            </div>

            <div className="grid gap-3 sm:grid-cols-3">
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">模型</span>
                <select
                  value={modelId}
                  onChange={(event) => setModelId(event.target.value)}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="">请选择模型</option>
                  {models.map((model) => (
                    <option key={model.id} value={model.id}>
                      {model.name}（{model.providerName}）
                    </option>
                  ))}
                </select>
              </label>
              <label className="space-y-1.5 sm:col-span-2">
                <span className="text-xs font-medium text-muted-foreground">提示词模板（可选）</span>
                <select
                  value={templateId}
                  onChange={(event) => handleTemplateChange(event.target.value)}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="">不使用模板</option>
                  {templates.map((template) => (
                    <option key={template.id} value={template.id}>{template.title}</option>
                  ))}
                </select>
              </label>
            </div>

            {/* 对话记录 */}
            <div className="min-h-56 space-y-3 rounded-lg border bg-muted/20 p-3">
              {messages.length === 0 ? (
                <p className="py-16 text-center text-sm text-muted-foreground">
                  输入问题开始对话。选择模板可自动填充提示词。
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
                placeholder="输入你的问题，Enter 发送"
              />
              <Button className="gap-1" onClick={() => void send()} disabled={chatting || !prompt.trim() || !modelId}>
                <Send className="size-4" /> {chatting ? "生成中" : "发送"}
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
              当前为词法检索 Mock（Embedding 向量检索接入后替换），仅返回你有权限访问的知识库。
            </div>

            <label className="space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">知识库</span>
              <select
                value={baseId}
                onChange={(event) => setBaseId(event.target.value)}
                className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
              >
                <option value="">请选择知识库</option>
                {bases.map((base) => (
                  <option key={base.id} value={base.id}>
                    {base.name}（{SCOPE_LABELS[base.scope] ?? base.scope} · {base.documentCount} 文档）
                  </option>
                ))}
              </select>
            </label>

            {bases.length === 0 && (
              <p className="rounded-lg border border-dashed py-8 text-center text-sm text-muted-foreground">
                暂无可访问的知识库，请联系教师创建并授权。
              </p>
            )}

            <div className="flex gap-2">
              <Input
                value={question}
                onChange={(event) => setQuestion(event.target.value)}
                placeholder="针对知识库提问"
              />
              <Button
                className="gap-1"
                onClick={() => void ask()}
                disabled={querying || !question.trim() || !baseId}
              >
                <Sparkles className="size-4" /> {querying ? "检索中" : "提问"}
              </Button>
            </div>

            {answer && (
              <div className="space-y-3">
                <div className="rounded-lg border bg-background p-3">
                  <p className="mb-1 text-xs font-medium text-muted-foreground">回答</p>
                  <p className="whitespace-pre-wrap text-sm">{answer}</p>
                </div>
                {hits.length > 0 && (
                  <div className="space-y-2">
                    <p className="text-xs font-medium text-muted-foreground">命中片段（{hits.length}）</p>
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
              当前为 Mock 编排：按流程定义顺序输出执行轨迹，接入自研编排引擎后返回真实结果。
            </div>

            <label className="space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">流程</span>
              <select
                value={flowId}
                onChange={(event) => setFlowId(event.target.value)}
                className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
              >
                <option value="">请选择流程</option>
                {flows.map((flow) => (
                  <option key={flow.id} value={flow.id}>{flow.name}</option>
                ))}
              </select>
            </label>

            {flows.length === 0 && (
              <p className="rounded-lg border border-dashed py-8 text-center text-sm text-muted-foreground">
                暂无可运行的流程，请联系教师创建并发布。
              </p>
            )}

            <label className="space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">输入内容</span>
              <textarea
                value={agentInput}
                onChange={(event) => setAgentInput(event.target.value)}
                placeholder="例如：分析这份实验报告的结论是否合理"
                className="min-h-20 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
              />
            </label>

            <div className="flex justify-end">
              <Button className="gap-1" onClick={() => void runFlow()} disabled={running || !flowId}>
                <Play className="size-4" /> {running ? "运行中" : "运行流程"}
              </Button>
            </div>

            {agentOutput && (
              <div className="rounded-lg border bg-background p-3">
                <p className="mb-1 text-xs font-medium text-muted-foreground">执行轨迹</p>
                <p className="whitespace-pre-wrap text-sm">{agentOutput}</p>
              </div>
            )}

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <p className="text-xs font-medium text-muted-foreground">运行历史（{runs.length}）</p>
                <Button
                  variant="ghost"
                  size="sm"
                  className="h-7 gap-1 text-xs"
                  onClick={() => void refreshRuns()}
                >
                  <RefreshCw className="size-3" /> 刷新
                </Button>
              </div>
              {runsError ? (
                <p className="rounded-lg border border-dashed py-6 text-center text-xs text-muted-foreground">
                  {runsError}
                </p>
              ) : runs.length === 0 ? (
                <p className="rounded-lg border border-dashed py-6 text-center text-xs text-muted-foreground">
                  暂无运行记录。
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
                        {RUN_STATUS_LABELS[run.status] ?? run.status}
                      </Badge>
                    </div>
                    {run.input && (
                      <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">输入：{run.input}</p>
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
          <Badge variant="outline" className="text-[10px]">数据权限</Badge>
          知识库与流程仅展示你所在班级授权课程范围内、已发布的内容；模型调用会记录调用审计。
        </CardContent>
      </Card>
    </div>
  );
}
