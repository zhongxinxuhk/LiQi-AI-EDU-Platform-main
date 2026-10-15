"use client";
import { SelectField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Cpu, Plus, Power, RefreshCw, Server, Sparkles } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

type PanelMode = "provider" | "model" | null;

interface ModelProvider {
  id: string;
  code: string;
  name: string;
  baseUrl?: string | null;
  apiKeyRef?: string | null;
  enabled: boolean;
}

interface AiModelRecord {
  id: string;
  providerId?: string | null;
  providerName: string;
  code: string;
  name: string;
  maxTokens: number;
  enabled: boolean;
}

const EMPTY_PROVIDER = { code: "", name: "", baseUrl: "", apiKeyRef: "" };
const EMPTY_MODEL = { providerId: "", code: "", name: "", maxTokens: "8192" };

export function AdminAiModelsContent() {
  const t = getTranslations("Admin.aiModels");
  const [providers, setProviders] = useState<ModelProvider[]>([]);
  const [models, setModels] = useState<AiModelRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [panelMode, setPanelMode] = useState<PanelMode>(null);
  const [submitting, setSubmitting] = useState(false);
  const [actionId, setActionId] = useState<string | null>(null);
  const [providerForm, setProviderForm] = useState(EMPTY_PROVIDER);
  const [modelForm, setModelForm] = useState(EMPTY_MODEL);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [providersRes, modelsRes] = await Promise.all([
        fetch("/api/admin/ai/providers", { cache: "no-store", credentials: "include" }),
        fetch("/api/admin/ai/models", { cache: "no-store", credentials: "include" }),
      ]);
      const [providersBody, modelsBody] = await Promise.all([
        providersRes.json(),
        modelsRes.json(),
      ]);
      // 200 但载荷不是数组 → 契约不完整。绝不能静默忽略：那会表现为「配置是空的」，
      // 而不是「系统出问题了」，运维会把契约损坏误读成「还没配」。
      const malformed: string[] = [];
      if (providersRes.ok) {
        if (Array.isArray(providersBody)) {
          setProviders(providersBody);
        } else {
          malformed.push(t("malformedProviders"));
        }
      } else {
        setError(providersBody.message ?? t("loadFailed"));
      }
      if (modelsRes.ok) {
        if (Array.isArray(modelsBody)) {
          setModels(modelsBody);
          setModelForm((current) => ({
            ...current,
            providerId: current.providerId || modelsBody[0]?.providerId || "",
          }));
        } else {
          malformed.push(t("malformedModels"));
        }
      } else {
        setError(modelsBody.message ?? t("loadFailed"));
      }
      if (malformed.length > 0) {
        setError(t("malformedData", { items: malformed.join("、") }));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadAll();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadAll]);

  function openPanel(mode: Exclude<PanelMode, null>) {
    setPanelMode(mode);
    setError("");
    setSuccess("");
    if (mode === "model") {
      setModelForm({ ...EMPTY_MODEL, providerId: providers[0]?.id ?? "" });
    }
  }

  async function submitProvider() {
    setSubmitting(true);
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/admin/ai/providers", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          code: providerForm.code.trim(),
          name: providerForm.name.trim(),
          baseUrl: providerForm.baseUrl.trim() || null,
          apiKeyRef: providerForm.apiKeyRef.trim() || null,
        }),
      });
      const body = await response.json();
      if (!response.ok) throw new Error(body.message ?? t("createProviderFailed"));
      setSuccess(t("providerCreated"));
      setPanelMode(null);
      setProviderForm(EMPTY_PROVIDER);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("createProviderFailed"));
    } finally {
      setSubmitting(false);
    }
  }

  async function submitModel() {
    // 原实现 `Number(x) || 8192` 会把非法输入（"abc"、0、负数）静默改成 8192；
    // 现在显式校验，用户填错必须看得见（后端 normalizeMaxTokens 仍保留「未填→8192」的默认）。
    const maxTokens = Number(modelForm.maxTokens);
    if (!Number.isInteger(maxTokens) || maxTokens <= 0) {
      setError(t("invalidMaxTokens"));
      setSuccess("");
      return;
    }
    setSubmitting(true);
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/admin/ai/models", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          providerId: modelForm.providerId || null,
          code: modelForm.code.trim(),
          name: modelForm.name.trim(),
          maxTokens,
        }),
      });
      const body = await response.json();
      if (!response.ok) throw new Error(body.message ?? t("createModelFailed"));
      setSuccess(t("modelCreated"));
      setPanelMode(null);
      setModelForm(EMPTY_MODEL);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("createModelFailed"));
    } finally {
      setSubmitting(false);
    }
  }

  async function changeProviderStatus(provider: ModelProvider, action: "enable" | "disable") {
    setActionId(provider.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/ai/providers/${provider.id}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) throw new Error(body.message ?? t("updateProviderFailed"));
      setSuccess(t(action === "enable" ? "providerEnabled" : "providerDisabled"));
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("updateProviderFailed"));
    } finally {
      setActionId(null);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" className="gap-2" onClick={() => void loadAll()} disabled={loading}>
            <RefreshCw className="size-4" /> {t("refresh")}
          </Button>
          <Button variant="outline" className="gap-2" onClick={() => openPanel("provider")}>
            <Server className="size-4" /> {t("createProvider")}
          </Button>
          <Button className="gap-2" onClick={() => openPanel("model")} disabled={providers.length === 0}>
            <Plus className="size-4" /> {t("createModel")}
          </Button>
        </div>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {panelMode === "provider" && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">{t("createProvider")}</h2>
              <Button variant="ghost" size="sm" onClick={() => setPanelMode(null)}>{t("close")}</Button>
            </div>
            <div className="grid gap-3 md:grid-cols-2">
              <Field label={t("providerCodeLabel")} value={providerForm.code} onChange={(v) => setProviderForm((f) => ({ ...f, code: v }))} placeholder="openai-compatible" />
              <Field label={t("providerNameLabel")} value={providerForm.name} onChange={(v) => setProviderForm((f) => ({ ...f, name: v }))} placeholder={t("providerNamePlaceholder")} />
              <Field label="Base URL" value={providerForm.baseUrl} onChange={(v) => setProviderForm((f) => ({ ...f, baseUrl: v }))} placeholder="https://api.openai.com/v1" />
              <Field label={t("apiKeyRefLabel")} value={providerForm.apiKeyRef} onChange={(v) => setProviderForm((f) => ({ ...f, apiKeyRef: v }))} placeholder="env:OPENAI_API_KEY" />
            </div>
            <div className="flex justify-end">
              <Button onClick={() => void submitProvider()} disabled={submitting || !providerForm.code.trim() || !providerForm.name.trim()}>
                {t("submitProvider")}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {panelMode === "model" && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">{t("createModel")}</h2>
              <Button variant="ghost" size="sm" onClick={() => setPanelMode(null)}>{t("close")}</Button>
            </div>
            <div className="grid gap-3 md:grid-cols-2">
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("providerLabel")}</span>
                <SelectField
                  value={modelForm.providerId}
                  onChange={(event) => setModelForm((f) => ({ ...f, providerId: event.target.value }))}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="">{t("selectProvider")}</option>
                  {providers.map((provider) => (
                    <option key={provider.id} value={provider.id}>{provider.name}</option>
                  ))}
                </SelectField>
              </label>
              <Field label={t("maxTokensLabel")} value={modelForm.maxTokens} onChange={(v) => setModelForm((f) => ({ ...f, maxTokens: v }))} placeholder="8192" />
              <Field label={t("modelCodeLabel")} value={modelForm.code} onChange={(v) => setModelForm((f) => ({ ...f, code: v }))} placeholder="gpt-4o-mini" />
              <Field label={t("modelNameLabel")} value={modelForm.name} onChange={(v) => setModelForm((f) => ({ ...f, name: v }))} placeholder="GPT-4o mini" />
            </div>
            <div className="flex justify-end">
              <Button onClick={() => void submitModel()} disabled={submitting || !modelForm.providerId || !modelForm.code.trim() || !modelForm.name.trim()}>
                {t("submitModel")}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      <div className="grid gap-3 md:grid-cols-3">
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Server className="size-4 text-primary" />
            <span className="text-sm text-muted-foreground">{t("statsProviders")}</span>
            <span className="ml-auto text-xl font-semibold">{providers.length}</span>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Cpu className="size-4 text-primary" />
            <span className="text-sm text-muted-foreground">{t("statsModels")}</span>
            <span className="ml-auto text-xl font-semibold">{models.length}</span>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <Sparkles className="size-4 text-primary" />
            <span className="text-sm text-muted-foreground">{t("statsEnabledModels")}</span>
            <span className="ml-auto text-xl font-semibold">{models.filter((model) => model.enabled).length}</span>
          </CardContent>
        </Card>
      </div>

      {loading ? (
        <p className="py-10 text-center text-sm text-muted-foreground">{t("loading")}</p>
      ) : (
        <div className="grid gap-4 lg:grid-cols-2">
          <div className="space-y-3">
            <h2 className="text-sm font-semibold">{t("providersSection")}</h2>
            {providers.length === 0 ? (
              <p className="rounded-xl border border-dashed py-8 text-center text-sm text-muted-foreground">
                {t("providersEmpty")}
              </p>
            ) : (
              providers.map((provider) => (
                <Card key={provider.id}>
                  <CardContent className="space-y-1.5 p-4">
                    <div className="flex items-center justify-between gap-2">
                      <h3 className="truncate text-sm font-semibold">{provider.name}</h3>
                      <Badge variant={provider.enabled ? "default" : "secondary"} className="shrink-0 text-[10px]">
                        {provider.enabled ? t("enabled") : t("disabled")}
                      </Badge>
                    </div>
                    <p className="font-mono text-[10px] text-muted-foreground">{provider.code}</p>
                    <p className="truncate text-xs text-muted-foreground">
                      {provider.baseUrl ?? t("baseUrlUnset")}
                      {provider.apiKeyRef ? ` · ${provider.apiKeyRef}` : ""}
                    </p>
                    <div className="flex justify-end pt-1">
                      <Button
                        variant="ghost"
                        size="sm"
                        className={cn(
                          "h-7 gap-1 text-xs",
                          provider.enabled ? "text-destructive" : "text-green-600"
                        )}
                        disabled={actionId !== null}
                        onClick={() =>
                          void changeProviderStatus(provider, provider.enabled ? "disable" : "enable")
                        }
                      >
                        <Power className="size-3.5" /> {provider.enabled ? t("disable") : t("enable")}
                      </Button>
                    </div>
                  </CardContent>
                </Card>
              ))
            )}
          </div>

          <div className="space-y-3">
            <h2 className="text-sm font-semibold">{t("modelsSection")}</h2>
            {models.length === 0 ? (
              <p className="rounded-xl border border-dashed py-8 text-center text-sm text-muted-foreground">
                {t("modelsEmpty")}
              </p>
            ) : (
              models.map((model) => (
                <Card key={model.id}>
                  <CardContent className="space-y-1.5 p-4">
                    <div className="flex items-center justify-between gap-2">
                      <h3 className="truncate text-sm font-semibold">{model.name}</h3>
                      <Badge variant={model.enabled ? "default" : "secondary"} className="shrink-0 text-[10px]">
                        {model.enabled ? t("enabled") : t("disabled")}
                      </Badge>
                    </div>
                    <p className="font-mono text-[10px] text-muted-foreground">{model.code}</p>
                    <p className="text-xs text-muted-foreground">
                      {model.providerName || t("unknownProvider")} · {model.maxTokens} tokens
                    </p>
                  </CardContent>
                </Card>
              ))
            )}
          </div>
        </div>
      )}

      <Card>
        <CardContent className="flex items-start gap-2 p-4 text-xs text-muted-foreground">
          <Sparkles className="mt-0.5 size-3.5 shrink-0" />
          {t("mockHint")}
        </CardContent>
      </Card>
    </div>
  );
}

function Field({
  label,
  value,
  onChange,
  placeholder,
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
}) {
  return (
    <label className="space-y-1.5">
      <span className="text-xs font-medium text-muted-foreground">{label}</span>
      <Input value={value} onChange={(event) => onChange(event.target.value)} placeholder={placeholder} />
    </label>
  );
}
