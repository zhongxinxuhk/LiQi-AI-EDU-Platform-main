"use client";

import { useCallback, useEffect, useState } from "react";
import { Mail, Plus, Save, Trash2, Send, Settings } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
  SheetDescription,
} from "@/components/ui/sheet";

interface SmtpConfig {
  id: string | null;
  enabled: boolean;
  host: string | null;
  port: number;
  username: string | null;
  password: string | null;
  configured: boolean;
  protocol: string | null;
  fromAddress: string | null;
  fromName: string | null;
  authEnabled: boolean;
  starttlsEnabled: boolean;
  sslEnabled: boolean;
  connectionTimeoutMs: number;
  readTimeoutMs: number;
  writeTimeoutMs: number;
  description: string | null;
  priority: number;
  dailySentCount: number;
  lastSentDate: string | null;
  maxDailySends: number;
  imapHost: string | null;
  imapPort: number;
  imapSslEnabled: boolean;
  purposes: string | null;
}

const PURPOSE_OPTIONS = [
  { value: "register", label: "注册/登录验证码" },
  { value: "notification", label: "站内通知" },
  { value: "billing", label: "账单通知" },
];

const defaultConfig: SmtpConfig = {
  id: null,
  enabled: false,
  host: "",
  port: 465,
  username: "",
  password: "",
  configured: false,
  protocol: "smtps",
  fromAddress: "",
  fromName: "LiQi AI 实训平台",
  authEnabled: true,
  starttlsEnabled: false,
  sslEnabled: true,
  connectionTimeoutMs: 5000,
  readTimeoutMs: 5000,
  writeTimeoutMs: 5000,
  description: "",
  priority: 0,
  dailySentCount: 0,
  lastSentDate: null,
  maxDailySends: 400,
  imapHost: "",
  imapPort: 993,
  imapSslEnabled: true,
  purposes: "register",
};

export function SmtpMailSettings() {
  const [servers, setServers] = useState<SmtpConfig[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editingIndex, setEditingIndex] = useState<number | null>(null);
  const [editing, setEditing] = useState<SmtpConfig>({ ...defaultConfig });
  const [testEmail, setTestEmail] = useState("");
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<"success" | "error" | null>(null);
  const [testMessage, setTestMessage] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");

    try {
      const response = await fetch("/api/admin/iam/smtp", { cache: "no-store", credentials: "include" });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取 SMTP 配置失败。");
      }
      const list = Array.isArray(body) ? body : [body];
      setServers(list.map((item: SmtpConfig) => ({ ...defaultConfig, ...item, id: item.id || null })));
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取 SMTP 配置失败。");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  async function save() {
    setSaving(true);
    setMessage("");
    setError("");

    try {
      const response = await fetch("/api/admin/iam/smtp", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify(servers),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存 SMTP 配置失败。");
      }
      await load();
      setMessage("SMTP 发件配置已保存。");
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存 SMTP 配置失败。");
    } finally {
      setSaving(false);
    }
  }

  function openAddDrawer() {
    setEditingIndex(null);
    setEditing({ ...defaultConfig });
    setTestEmail("");
    setTestResult(null);
    setTestMessage("");
    setDrawerOpen(true);
  }

  function openEditDrawer(index: number) {
    setEditingIndex(index);
    setEditing({ ...servers[index] });
    setTestEmail("");
    setTestResult(null);
    setTestMessage("");
    setDrawerOpen(true);
  }

  function handleDrawerConfirm() {
    if (editingIndex != null) {
      const updated = servers.map((s, i) => (i === editingIndex ? editing : s));
      setServers(updated);
    } else {
      setServers([...servers, editing]);
    }
    setDrawerOpen(false);
  }

  function removeServer(index: number) {
    const updated = servers.filter((_, i) => i !== index);
    setServers(updated);
  }

  function patchServer(index: number, patch: Partial<SmtpConfig>) {
    setServers((current) =>
      current.map((server, i) => (i === index ? { ...server, ...patch } : server))
    );
  }

  async function handleTestSend() {
    setTesting(true);
    setTestResult(null);
    setTestMessage("");

    try {
      const response = await fetch("/api/admin/iam/smtp/test", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({ serverId: editing.id, testEmail: testEmail }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "测试发送失败。");
      }
      setTestResult("success");
      setTestMessage("测试邮件发送成功，请查收邮箱。");
    } catch (err) {
      setTestResult("error");
      setTestMessage(err instanceof Error ? err.message : "测试发送失败。");
    } finally {
      setTesting(false);
    }
  }

  function togglePurpose(purpose: string) {
    const current = editing.purposes ? editing.purposes.split(",").map((p) => p.trim()).filter(Boolean) : [];
    if (current.includes(purpose)) {
      setEditing({ ...editing, purposes: current.filter((p) => p !== purpose).join(",") || null });
    } else {
      setEditing({ ...editing, purposes: [...current, purpose].join(",") });
    }
  }

  function hasPurpose(purpose: string) {
    if (!editing.purposes) return false;
    return editing.purposes.split(",").map((p) => p.trim()).includes(purpose);
  }

  const formatSentInfo = (server: SmtpConfig) => {
    if (!server.configured) return null;
    const today = new Date().toISOString().slice(0, 10);
    const effectiveCount = server.lastSentDate === today ? server.dailySentCount : 0;
    return `${effectiveCount}/${server.maxDailySends}`;
  };

  const formatPurposes = (purposes: string | null) => {
    if (!purposes) return "未设置";
    return purposes.split(",").map((p) => {
      const opt = PURPOSE_OPTIONS.find((o) => o.value === p.trim());
      return opt ? opt.label : p;
    }).join("、");
  };

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <Mail className="size-4 text-primary" />
          邮件发件服务 / SMTP 多服务器配置
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {loading ? (
          <p className="text-sm text-muted-foreground">加载配置中...</p>
        ) : (
          <>
            {servers.length === 0 && (
              <p className="text-sm text-muted-foreground">尚未配置发件服务器，请添加至少一个 SMTP 服务器。</p>
            )}

            {servers.map((server, index) => {
              const sentInfo = formatSentInfo(server);

              return (
                <div key={server.id ?? `new-${index}`} className="rounded-lg border">
                  <div className="flex items-center justify-between p-4">
                    <div className="flex items-center gap-2 min-w-0">
                      <button
                        type="button"
                        onClick={() => openEditDrawer(index)}
                        className="flex items-center gap-2 text-left min-w-0 hover:underline"
                      >
                        <Settings className="size-4 shrink-0 text-muted-foreground" />
                        <span className="text-sm font-medium truncate">
                          {server.description || server.host || `服务器 ${index + 1}`}
                        </span>
                        {server.configured && sentInfo && (
                          <span className="rounded-full bg-muted px-2 py-0.5 text-xs text-muted-foreground shrink-0">
                            今日已发: {sentInfo}
                          </span>
                        )}
                      </button>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      <span className="text-xs text-muted-foreground">
                        {formatPurposes(server.purposes)}
                      </span>
                      <button
                        type="button"
                        onClick={() => patchServer(index, { enabled: !server.enabled })}
                        className={`flex h-6 w-11 items-center rounded-full p-0.5 transition ${server.enabled ? "bg-primary" : "bg-muted"}`}
                        aria-label="启用或停用此服务器"
                      >
                        <span className={`size-5 rounded-full bg-white transition ${server.enabled ? "translate-x-5" : ""}`} />
                      </button>
                      <button
                        type="button"
                        onClick={() => removeServer(index)}
                        className="rounded p-1 text-muted-foreground hover:bg-destructive/10 hover:text-destructive"
                        aria-label="删除此服务器"
                      >
                        <Trash2 className="size-4" />
                      </button>
                    </div>
                  </div>
                </div>
              );
            })}

            {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
            {message && <p className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{message}</p>}

            <div className="flex gap-2">
              <Button type="button" variant="outline" className="gap-2" onClick={openAddDrawer} disabled={loading}>
                <Plus className="size-4" />
                添加发件服务器
              </Button>
              <Button type="button" className="gap-2" onClick={() => void save()} disabled={loading || saving}>
                <Save className="size-4" />
                {saving ? "保存中..." : "保存 SMTP 配置"}
              </Button>
            </div>
          </>
        )}
      </CardContent>

      <Sheet open={drawerOpen} onOpenChange={setDrawerOpen}>
        <SheetContent side="right" className="w-full gap-0 overflow-y-auto border-l sm:max-w-[520px]">
          <SheetHeader className="px-6 py-5">
            <SheetTitle className="text-lg font-semibold">
              {editingIndex != null ? "编辑发件服务器" : "添加发件服务器"}
            </SheetTitle>
            <SheetDescription>
              {editingIndex != null ? "修改服务器配置后点击保存。" : "填写 SMTP 配置信息并添加服务器。"}
            </SheetDescription>
          </SheetHeader>

          <div className="flex-1 space-y-5 px-6 pb-8">
            <div className="space-y-1.5">
              <span className="text-sm font-medium">描述 / 备注</span>
              <Input
                value={editing.description ?? ""}
                onChange={(e) => setEditing({ ...editing, description: e.target.value })}
                placeholder="如：飞书邮箱"
              />
            </div>

            <div className="space-y-1.5">
              <span className="text-sm font-medium">优先级（越小越优先）</span>
              <Input
                value={editing.priority}
                onChange={(e) => setEditing({ ...editing, priority: Number(e.target.value || 0) })}
                type="number"
                min={0}
              />
            </div>

            <div className="border-t pt-4">
              <p className="mb-3 text-xs font-semibold uppercase text-muted-foreground">SMTP 发件配置</p>
              <div className="space-y-4">
                <div className="grid gap-4 sm:grid-cols-2">
                  <Field label="SMTP 服务器地址">
                    <Input
                      value={editing.host ?? ""}
                      onChange={(e) => setEditing({ ...editing, host: e.target.value })}
                      placeholder="smtp.feishu.cn"
                    />
                  </Field>
                  <Field label="端口">
                    <Input
                      value={editing.port}
                      onChange={(e) => setEditing({ ...editing, port: Number(e.target.value || 465) })}
                      type="number"
                      min={1}
                      max={65535}
                    />
                  </Field>
                  <Field label="发件邮箱地址">
                    <Input
                      value={editing.fromAddress ?? ""}
                      onChange={(e) => setEditing({ ...editing, fromAddress: e.target.value })}
                      type="email"
                      placeholder="no-reply@feishu.cn"
                    />
                  </Field>
                  <Field label="发件人名称">
                    <Input
                      value={editing.fromName ?? ""}
                      onChange={(e) => setEditing({ ...editing, fromName: e.target.value })}
                      placeholder="LiQi AI 实训平台"
                    />
                  </Field>
                  <Field label="用户名（邮箱）">
                    <Input
                      value={editing.username ?? ""}
                      onChange={(e) => setEditing({ ...editing, username: e.target.value })}
                      placeholder="通常为发件邮箱"
                    />
                  </Field>
                  <Field label="SMTP 密码 / 授权码">
                    <Input
                      value={editing.password ?? ""}
                      onChange={(e) => setEditing({ ...editing, password: e.target.value })}
                      placeholder={editing.configured ? "保持原密码可不修改" : "请输入 SMTP 密码或授权码"}
                    />
                  </Field>
                  <Field label="日发送上限">
                    <Input
                      value={editing.maxDailySends}
                      onChange={(e) => setEditing({ ...editing, maxDailySends: Number(e.target.value || 400) })}
                      type="number"
                      min={1}
                    />
                  </Field>
                  <Field label="连接超时（毫秒）">
                    <Input
                      value={editing.connectionTimeoutMs}
                      onChange={(e) => setEditing({ ...editing, connectionTimeoutMs: Number(e.target.value || 5000) })}
                      type="number"
                      min={1000}
                      max={60000}
                    />
                  </Field>
                </div>
                <div className="grid gap-3 sm:grid-cols-3">
                  <Toggle label="SMTP 认证" checked={editing.authEnabled} onClick={() => setEditing({ ...editing, authEnabled: !editing.authEnabled })} />
                  <Toggle label="SSL/TLS" checked={editing.sslEnabled} onClick={() => {
                    const ssl = !editing.sslEnabled;
                    setEditing({ ...editing, sslEnabled: ssl, protocol: ssl ? "smtps" : "smtp", starttlsEnabled: ssl ? false : editing.starttlsEnabled });
                  }} />
                </div>
              </div>
            </div>

            <div className="border-t pt-4">
              <p className="mb-3 text-xs font-semibold uppercase text-muted-foreground">IMAP 收件配置（可选）</p>
              <div className="grid gap-4 sm:grid-cols-2">
                <Field label="IMAP 服务器">
                  <Input
                    value={editing.imapHost ?? ""}
                    onChange={(e) => setEditing({ ...editing, imapHost: e.target.value })}
                    placeholder="imap.feishu.cn"
                  />
                </Field>
                <Field label="IMAP 端口">
                  <Input
                    value={editing.imapPort}
                    onChange={(e) => setEditing({ ...editing, imapPort: Number(e.target.value || 993) })}
                    type="number"
                    min={1}
                    max={65535}
                  />
                </Field>
              </div>
              <div className="mt-3">
                <Toggle label="IMAP SSL" checked={editing.imapSslEnabled} onClick={() => setEditing({ ...editing, imapSslEnabled: !editing.imapSslEnabled })} />
              </div>
            </div>

            <div className="border-t pt-4">
              <p className="mb-3 text-xs font-semibold uppercase text-muted-foreground">邮件使用范围</p>
              <div className="flex flex-wrap gap-2">
                {PURPOSE_OPTIONS.map((opt) => (
                  <button
                    key={opt.value}
                    type="button"
                    onClick={() => togglePurpose(opt.value)}
                    className={`rounded-lg border px-3 py-2 text-sm transition ${
                      hasPurpose(opt.value)
                        ? "border-primary/40 bg-primary/5 text-foreground"
                        : "bg-background text-muted-foreground"
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="border-t pt-4">
              <p className="mb-3 text-xs font-semibold uppercase text-muted-foreground">测试发送</p>
              <div className="flex gap-2">
                <Input
                  value={testEmail}
                  onChange={(e) => setTestEmail(e.target.value)}
                  placeholder="输入接收测试邮件的邮箱"
                  type="email"
                  className="flex-1"
                />
                <Button
                  type="button"
                  variant="outline"
                  className="gap-2 shrink-0"
                  onClick={() => void handleTestSend()}
                  disabled={testing || !testEmail.trim()}
                >
                  <Send className="size-3.5" />
                  {testing ? "发送中..." : "测试发送"}
                </Button>
              </div>
              {testResult && (
                <p className={`mt-2 rounded-lg border px-3 py-2 text-sm ${testResult === "success" ? "border-emerald-200 bg-emerald-50 text-emerald-700" : "border-red-200 bg-red-50 text-red-700"}`}>
                  {testMessage}
                </p>
              )}
            </div>
          </div>

          <div className="border-t px-6 py-4">
            <Button type="button" className="w-full gap-2" onClick={handleDrawerConfirm}>
              {editingIndex != null ? "保存修改" : "添加服务器"}
            </Button>
          </div>
        </SheetContent>
      </Sheet>
    </Card>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="space-y-1.5">
      <span className="text-sm font-medium">{label}</span>
      {children}
    </div>
  );
}

function Toggle({ label, checked, onClick }: { label: string; checked: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={`flex items-center justify-between rounded-lg border px-3 py-2 text-sm transition ${checked ? "border-primary/40 bg-primary/5 text-foreground" : "bg-background text-muted-foreground"}`}
    >
      <span>{label}</span>
      <span className={`flex h-5 w-9 items-center rounded-full p-0.5 transition ${checked ? "bg-primary" : "bg-muted"}`}>
        <span className={`size-4 rounded-full bg-white transition ${checked ? "translate-x-4" : ""}`} />
      </span>
    </button>
  );
}
