"use client";

import { useCallback, useEffect, useState } from "react";
import { Mail, Plus, Save, Trash2, ChevronDown, ChevronUp } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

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
}

const defaultConfig: SmtpConfig = {
  id: null,
  enabled: false,
  host: "",
  port: 587,
  username: "",
  password: "",
  configured: false,
  protocol: "smtp",
  fromAddress: "",
  fromName: "LiQi AI 实训平台",
  authEnabled: true,
  starttlsEnabled: true,
  sslEnabled: false,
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
};

export function SmtpMailSettings() {
  const [servers, setServers] = useState<SmtpConfig[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [expandedServer, setExpandedServer] = useState<string | null>(null);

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
      setServers(list.map((item: SmtpConfig) => ({ ...defaultConfig, ...item })));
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

  function addServer() {
    const newServer = { ...defaultConfig };
    setServers([...servers, newServer]);
    setExpandedServer(null);
  }

  function removeServer(index: number) {
    const updated = servers.filter((_, i) => i !== index);
    setServers(updated);
    if (expandedServer === servers[index]?.id) {
      setExpandedServer(null);
    }
  }

  function patchServer(index: number, patch: Partial<SmtpConfig>) {
    setServers((current) =>
      current.map((server, i) => (i === index ? { ...server, ...patch } : server))
    );
  }

  function toggleExpand(id: string | null) {
    setExpandedServer((current) => (current === id ? null : id));
  }

  const formatSentInfo = (server: SmtpConfig) => {
    if (!server.configured) return null;
    const today = new Date().toISOString().slice(0, 10);
    const effectiveCount = server.lastSentDate === today ? server.dailySentCount : 0;
    return `${effectiveCount}/${server.maxDailySends}`;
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
              const isExpanded = expandedServer === server.id;
              const sentInfo = formatSentInfo(server);

              return (
                <div key={server.id ?? `new-${index}`} className="rounded-lg border">
                  <div className="flex items-center justify-between p-4">
                    <button
                      type="button"
                      onClick={() => toggleExpand(server.id)}
                      className="flex items-center gap-2 text-left"
                    >
                      {isExpanded ? <ChevronUp className="size-4" /> : <ChevronDown className="size-4" />}
                      <span className="text-sm font-medium">
                        {server.description || server.host || `服务器 ${index + 1}`}
                      </span>
                      {server.configured && sentInfo && (
                        <span className="rounded-full bg-muted px-2 py-0.5 text-xs text-muted-foreground">
                          今日已发: {sentInfo}
                        </span>
                      )}
                    </button>
                    <div className="flex items-center gap-2">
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

                  {isExpanded && (
                    <div className="border-t p-4 space-y-4">
                      <div className="grid gap-4 sm:grid-cols-2">
                        <Field label="描述 / 备注">
                          <Input
                            value={server.description ?? ""}
                            onChange={(event) => patchServer(index, { description: event.target.value })}
                            placeholder="如：飞书邮箱 1、QQ 邮箱"
                          />
                        </Field>
                        <Field label="优先级（越小越优先）">
                          <Input
                            value={server.priority}
                            onChange={(event) => patchServer(index, { priority: Number(event.target.value || 0) })}
                            type="number"
                            min={0}
                          />
                        </Field>
                      </div>

                      <div className="border-t pt-4">
                        <p className="mb-3 text-xs font-semibold uppercase text-muted-foreground">SMTP 配置</p>
                        <div className="grid gap-4 sm:grid-cols-2">
                          <Field label="SMTP 服务器">
                            <Input
                              value={server.host ?? ""}
                              onChange={(event) => patchServer(index, { host: event.target.value })}
                              placeholder="smtp.feishu.cn"
                            />
                          </Field>
                          <Field label="端口">
                            <Input
                              value={server.port}
                              onChange={(event) => patchServer(index, { port: Number(event.target.value || 587) })}
                              type="number"
                              min={1}
                              max={65535}
                            />
                          </Field>
                          <Field label="用户名">
                            <Input
                              value={server.username ?? ""}
                              onChange={(event) => patchServer(index, { username: event.target.value })}
                              placeholder="通常为发件邮箱"
                            />
                          </Field>
                          <Field label="SMTP 密码 / 授权码">
                            <Input
                              value={server.password ?? ""}
                              onChange={(event) => patchServer(index, { password: event.target.value })}
                              placeholder={server.configured ? "保持原密码可不修改" : "请输入 SMTP 密码或授权码"}
                            />
                          </Field>
                          <Field label="发件邮箱">
                            <Input
                              value={server.fromAddress ?? ""}
                              onChange={(event) => patchServer(index, { fromAddress: event.target.value })}
                              type="email"
                              placeholder="no-reply@example.com"
                            />
                          </Field>
                          <Field label="发件人名称">
                            <Input
                              value={server.fromName ?? ""}
                              onChange={(event) => patchServer(index, { fromName: event.target.value })}
                              placeholder="LiQi AI 实训平台"
                            />
                          </Field>
                          <Field label="日发送上限">
                            <Input
                              value={server.maxDailySends}
                              onChange={(event) => patchServer(index, { maxDailySends: Number(event.target.value || 400) })}
                              type="number"
                              min={1}
                            />
                          </Field>
                          <Field label="连接超时（毫秒）">
                            <Input
                              value={server.connectionTimeoutMs}
                              onChange={(event) => patchServer(index, { connectionTimeoutMs: Number(event.target.value || 5000) })}
                              type="number"
                              min={1000}
                              max={60000}
                            />
                          </Field>
                          <Field label="读取超时（毫秒）">
                            <Input
                              value={server.readTimeoutMs}
                              onChange={(event) => patchServer(index, { readTimeoutMs: Number(event.target.value || 5000) })}
                              type="number"
                              min={1000}
                              max={60000}
                            />
                          </Field>
                        </div>

                        <div className="mt-3 grid gap-3 sm:grid-cols-3">
                          <Toggle label="SMTP 认证" checked={server.authEnabled} onClick={() => patchServer(index, { authEnabled: !server.authEnabled })} />
                          <Toggle label="STARTTLS" checked={server.starttlsEnabled} onClick={() => patchServer(index, { starttlsEnabled: !server.starttlsEnabled })} />
                          <Toggle label="SSL/TLS" checked={server.sslEnabled} onClick={() => patchServer(index, { sslEnabled: !server.sslEnabled })} />
                        </div>
                      </div>

                      <div className="border-t pt-4">
                        <p className="mb-3 text-xs font-semibold uppercase text-muted-foreground">IMAP 配置（可选）</p>
                        <div className="grid gap-4 sm:grid-cols-2">
                          <Field label="IMAP 服务器">
                            <Input
                              value={server.imapHost ?? ""}
                              onChange={(event) => patchServer(index, { imapHost: event.target.value })}
                              placeholder="imap.feishu.cn"
                            />
                          </Field>
                          <Field label="IMAP 端口">
                            <Input
                              value={server.imapPort}
                              onChange={(event) => patchServer(index, { imapPort: Number(event.target.value || 993) })}
                              type="number"
                              min={1}
                              max={65535}
                            />
                          </Field>
                        </div>
                        <div className="mt-3">
                          <Toggle label="IMAP SSL" checked={server.imapSslEnabled} onClick={() => patchServer(index, { imapSslEnabled: !server.imapSslEnabled })} />
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              );
            })}

            {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
            {message && <p className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{message}</p>}

            <div className="flex gap-2">
              <Button type="button" variant="outline" className="gap-2" onClick={addServer} disabled={loading}>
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
