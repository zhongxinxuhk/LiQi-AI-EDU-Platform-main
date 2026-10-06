"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations, type Translator } from "@/lib/static-translations";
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
  { value: "register", labelKey: "purposeRegister" },
  { value: "notification", labelKey: "purposeNotification" },
  { value: "billing", labelKey: "purposeBilling" },
];

function buildDefaultConfig(t: Translator): SmtpConfig {
  return {
    id: null,
    enabled: false,
    host: "",
    port: 465,
    username: "",
    password: "",
    configured: false,
    protocol: "smtps",
    fromAddress: "",
    fromName: t("defaultFromName"),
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
}

export function SmtpMailSettings() {
  const t = getTranslations("Admin.smtpMail");
  const [servers, setServers] = useState<SmtpConfig[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editingIndex, setEditingIndex] = useState<number | null>(null);
  const [editing, setEditing] = useState<SmtpConfig>(() => buildDefaultConfig(t));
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
        throw new Error(body.message ?? t("loadFailed"));
      }
      const list = Array.isArray(body) ? body : [body];
      const defaults = buildDefaultConfig(t);
      setServers(list.map((item: SmtpConfig) => ({ ...defaults, ...item, id: item.id || null })));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [t]);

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
        throw new Error(body.message ?? t("saveFailed"));
      }
      await load();
      setMessage(t("saved"));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("saveFailed"));
    } finally {
      setSaving(false);
    }
  }

  function openAddDrawer() {
    setEditingIndex(null);
    setEditing(buildDefaultConfig(t));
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
        throw new Error(body.message ?? t("testFailed"));
      }
      setTestResult("success");
      setTestMessage(t("testSuccess"));
    } catch (err) {
      setTestResult("error");
      setTestMessage(err instanceof Error ? err.message : t("testFailed"));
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
    if (!purposes) return t("purposesUnset");
    return purposes.split(",").map((p) => {
      const opt = PURPOSE_OPTIONS.find((o) => o.value === p.trim());
      return opt ? t(opt.labelKey) : p;
    }).join("、");
  };

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <Mail className="size-4 text-primary" />
          {t("title")}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {loading ? (
          <p className="text-sm text-muted-foreground">{t("loading")}</p>
        ) : (
          <>
            {servers.length === 0 && (
              <p className="text-sm text-muted-foreground">{t("empty")}</p>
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
                          {server.description || server.host || t("serverFallback", { index: index + 1 })}
                        </span>
                        {server.configured && sentInfo && (
                          <span className="rounded-full bg-muted px-2 py-0.5 text-xs text-muted-foreground shrink-0">
                            {t("sentToday", { info: sentInfo })}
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
                        aria-label={t("toggleServerAria")}
                      >
                        <span className={`size-5 rounded-full bg-white transition ${server.enabled ? "translate-x-5" : ""}`} />
                      </button>
                      <button
                        type="button"
                        onClick={() => removeServer(index)}
                        className="rounded p-1 text-muted-foreground hover:bg-destructive/10 hover:text-destructive"
                        aria-label={t("removeServerAria")}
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
                {t("addServer")}
              </Button>
              <Button type="button" className="gap-2" onClick={() => void save()} disabled={loading || saving}>
                <Save className="size-4" />
                {saving ? t("saving") : t("saveConfig")}
              </Button>
            </div>
          </>
        )}
      </CardContent>

      <Sheet open={drawerOpen} onOpenChange={setDrawerOpen}>
        <SheetContent side="right" className="w-full gap-0 overflow-y-auto border-l data-[side=right]:sm:max-w-none data-[side=right]:w-1/3">
          <SheetHeader className="px-6 py-4">
            <SheetTitle className="text-lg font-semibold">
              {editingIndex != null ? t("sheetEditTitle") : t("sheetAddTitle")}
            </SheetTitle>
            <SheetDescription>
              {editingIndex != null ? t("sheetEditHint") : t("sheetAddHint")}
            </SheetDescription>
          </SheetHeader>

          <div className="flex-1 space-y-3 px-6 pb-4">
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label={t("fieldDescription")}>
                <Input
                  value={editing.description ?? ""}
                  onChange={(e) => setEditing({ ...editing, description: e.target.value })}
                  placeholder={t("descriptionPlaceholder")}
                />
              </Field>
              <Field label={t("fieldPriority")}>
                <Input
                  value={editing.priority}
                  onChange={(e) => setEditing({ ...editing, priority: Number(e.target.value || 0) })}
                  type="number"
                  min={0}
                />
              </Field>
            </div>

            <div className="border-t pt-3">
              <p className="mb-2 text-xs font-semibold uppercase text-muted-foreground">{t("sectionSmtp")}</p>
              <div className="grid gap-3 sm:grid-cols-3">
                <Field label={t("fieldHost")}>
                  <Input
                    value={editing.host ?? ""}
                    onChange={(e) => setEditing({ ...editing, host: e.target.value })}
                    placeholder="smtp.feishu.cn"
                  />
                </Field>
                <Field label={t("fieldPort")}>
                  <Input
                    value={editing.port}
                    onChange={(e) => setEditing({ ...editing, port: Number(e.target.value || 465) })}
                    type="number"
                    min={1}
                    max={65535}
                  />
                </Field>
                <Field label={t("fieldMaxDaily")}>
                  <Input
                    value={editing.maxDailySends}
                    onChange={(e) => setEditing({ ...editing, maxDailySends: Number(e.target.value || 400) })}
                    type="number"
                    min={1}
                  />
                </Field>
                <Field label={t("fieldFromAddress")}>
                  <Input
                    value={editing.fromAddress ?? ""}
                    onChange={(e) => setEditing({ ...editing, fromAddress: e.target.value })}
                    type="email"
                    placeholder="no-reply@feishu.cn"
                  />
                </Field>
                <Field label={t("fieldFromName")}>
                  <Input
                    value={editing.fromName ?? ""}
                    onChange={(e) => setEditing({ ...editing, fromName: e.target.value })}
                    placeholder={t("defaultFromName")}
                  />
                </Field>
                <Field label={t("fieldConnectionTimeout")}>
                  <Input
                    value={editing.connectionTimeoutMs}
                    onChange={(e) => setEditing({ ...editing, connectionTimeoutMs: Number(e.target.value || 5000) })}
                    type="number"
                    min={1000}
                    max={60000}
                  />
                </Field>
                <Field label={t("fieldUsername")}>
                  <Input
                    value={editing.username ?? ""}
                    onChange={(e) => setEditing({ ...editing, username: e.target.value })}
                    placeholder={t("usernamePlaceholder")}
                  />
                </Field>
                <Field label={t("fieldPassword")}>
                  <Input
                    value={editing.password ?? ""}
                    onChange={(e) => setEditing({ ...editing, password: e.target.value })}
                    placeholder={editing.configured ? t("passwordPlaceholderKeep") : t("passwordPlaceholderNew")}
                  />
                </Field>
              </div>
              <div className="mt-2 flex gap-3">
                <Toggle label={t("toggleAuth")} checked={editing.authEnabled} onClick={() => setEditing({ ...editing, authEnabled: !editing.authEnabled })} />
                <Toggle label="SSL/TLS" checked={editing.sslEnabled} onClick={() => {
                  const ssl = !editing.sslEnabled;
                  setEditing({ ...editing, sslEnabled: ssl, protocol: ssl ? "smtps" : "smtp", starttlsEnabled: ssl ? false : editing.starttlsEnabled });
                }} />
              </div>
            </div>

            <div className="border-t pt-3">
              <p className="mb-2 text-xs font-semibold uppercase text-muted-foreground">{t("sectionImap")}</p>
              <div className="flex items-start gap-3">
                <div className="grid flex-1 gap-3 sm:grid-cols-2">
                  <Field label={t("fieldImapHost")}>
                    <Input
                      value={editing.imapHost ?? ""}
                      onChange={(e) => setEditing({ ...editing, imapHost: e.target.value })}
                      placeholder="imap.feishu.cn"
                    />
                  </Field>
                  <Field label={t("fieldImapPort")}>
                    <Input
                      value={editing.imapPort}
                      onChange={(e) => setEditing({ ...editing, imapPort: Number(e.target.value || 993) })}
                      type="number"
                      min={1}
                      max={65535}
                    />
                  </Field>
                </div>
                <div className="mt-6 shrink-0">
                  <Toggle label="IMAP SSL" checked={editing.imapSslEnabled} onClick={() => setEditing({ ...editing, imapSslEnabled: !editing.imapSslEnabled })} />
                </div>
              </div>
            </div>

            <div className="border-t pt-3">
              <p className="mb-2 text-xs font-semibold uppercase text-muted-foreground">{t("sectionPurposes")}</p>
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
                    {t(opt.labelKey)}
                  </button>
                ))}
              </div>
            </div>

            <div className="border-t pt-3">
              <p className="mb-2 text-xs font-semibold uppercase text-muted-foreground">{t("sectionTest")}</p>
              <div className="flex gap-2">
                <Input
                  value={testEmail}
                  onChange={(e) => setTestEmail(e.target.value)}
                  placeholder={t("testEmailPlaceholder")}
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
                  {testing ? t("sending") : t("testSend")}
                </Button>
              </div>
              {testResult && (
                <p className={`mt-2 rounded-lg border px-3 py-2 text-sm ${testResult === "success" ? "border-emerald-200 bg-emerald-50 text-emerald-700" : "border-red-200 bg-red-50 text-red-700"}`}>
                  {testMessage}
                </p>
              )}
            </div>
          </div>

          <div className="border-t px-6 py-3">
            <Button type="button" className="w-full gap-2" onClick={handleDrawerConfirm}>
              {editingIndex != null ? t("saveChanges") : t("submitAdd")}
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
