"use client";

import { useCallback, useEffect, useState } from "react";
import { Mail, Save } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

interface SmtpConfig {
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
}

const defaultConfig: SmtpConfig = {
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
};

export function SmtpMailSettings() {
  const [config, setConfig] = useState<SmtpConfig>(defaultConfig);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");

    try {
      const response = await fetch("/api/admin/iam/smtp", { cache: "no-store", credentials: "include" });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取 SMTP 配置失败。");
      }
      setConfig({ ...defaultConfig, ...body });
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
        body: JSON.stringify(config),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存 SMTP 配置失败。");
      }
      setConfig({ ...defaultConfig, ...body });
      setMessage("SMTP 发件配置已保存。");
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存 SMTP 配置失败。");
    } finally {
      setSaving(false);
    }
  }

  const patch = <K extends keyof SmtpConfig>(key: K, value: SmtpConfig[K]) => {
    setConfig((current) => ({ ...current, [key]: value }));
  };

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <Mail className="size-4 text-primary" />
          邮件发件服务 / SMTP 配置
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="flex items-center justify-between rounded-lg border p-4">
          <div>
            <p className="text-sm font-medium">启用注册验证码邮件</p>
            <p className="text-xs text-muted-foreground">启用后，新用户必须通过邮箱验证码完成注册。</p>
          </div>
          <button
            type="button"
            onClick={() => patch("enabled", !config.enabled)}
            className={`flex h-6 w-11 items-center rounded-full p-0.5 transition ${config.enabled ? "bg-primary" : "bg-muted"}`}
            aria-label="启用或停用 SMTP 发件服务"
          >
            <span className={`size-5 rounded-full bg-white transition ${config.enabled ? "translate-x-5" : ""}`} />
          </button>
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="SMTP 服务器">
            <Input
              value={config.host ?? ""}
              onChange={(event) => patch("host", event.target.value)}
              placeholder="smtp.example.com"
              disabled={loading}
            />
          </Field>
          <Field label="端口">
            <Input
              value={config.port}
              onChange={(event) => patch("port", Number(event.target.value || 587))}
              type="number"
              min={1}
              max={65535}
              disabled={loading}
            />
          </Field>
          <Field label="用户名">
            <Input
              value={config.username ?? ""}
              onChange={(event) => patch("username", event.target.value)}
              placeholder="通常为发件邮箱"
              disabled={loading}
            />
          </Field>
          <Field label="SMTP 密码 / 授权码">
            <Input
              value={config.password ?? ""}
              onChange={(event) => patch("password", event.target.value)}
              placeholder={config.configured ? "保持原密码可不修改" : "请输入 SMTP 密码或授权码"}
              disabled={loading}
            />
          </Field>
          <Field label="发件邮箱">
            <Input
              value={config.fromAddress ?? ""}
              onChange={(event) => patch("fromAddress", event.target.value)}
              type="email"
              placeholder="no-reply@example.com"
              disabled={loading}
            />
          </Field>
          <Field label="发件人名称">
            <Input
              value={config.fromName ?? ""}
              onChange={(event) => patch("fromName", event.target.value)}
              placeholder="LiQi AI 实训平台"
              disabled={loading}
            />
          </Field>
          <Field label="连接超时（毫秒）">
            <Input
              value={config.connectionTimeoutMs}
              onChange={(event) => patch("connectionTimeoutMs", Number(event.target.value || 5000))}
              type="number"
              min={1000}
              max={60000}
              disabled={loading}
            />
          </Field>
          <Field label="读取超时（毫秒）">
            <Input
              value={config.readTimeoutMs}
              onChange={(event) => patch("readTimeoutMs", Number(event.target.value || 5000))}
              type="number"
              min={1000}
              max={60000}
              disabled={loading}
            />
          </Field>
        </div>

        <div className="grid gap-3 sm:grid-cols-3">
          <Toggle label="SMTP 认证" checked={config.authEnabled} onClick={() => patch("authEnabled", !config.authEnabled)} />
          <Toggle label="STARTTLS" checked={config.starttlsEnabled} onClick={() => patch("starttlsEnabled", !config.starttlsEnabled)} />
          <Toggle label="SSL/TLS" checked={config.sslEnabled} onClick={() => patch("sslEnabled", !config.sslEnabled)} />
        </div>

        {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
        {message && <p className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{message}</p>}

        <Button type="button" className="gap-2" onClick={() => void save()} disabled={loading || saving}>
          <Save className="size-4" />
          {saving ? "保存中..." : "保存 SMTP 配置"}
        </Button>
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
