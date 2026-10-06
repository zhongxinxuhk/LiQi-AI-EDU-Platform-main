"use client";

import { useCallback, useEffect, useState, useSyncExternalStore } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Save, ShieldCheck } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

/** 浏览器来源在页面生命周期内不变，无需订阅。 */
const subscribeBrowserOrigin = () => () => {};
const getBrowserOrigin = () => window.location.origin;
const getServerOrigin = () => "";

interface TodayCampusConfig {
  enabled: boolean;
  appId: string | null;
  appSecret: string | null;
  configured: boolean;
  scopes: string | null;
  redirectUri: string | null;
}

export function TodayCampusIdpSettings() {
  const t = getTranslations("Admin.todayCampusIdp");
  const [config, setConfig] = useState<TodayCampusConfig>({
    enabled: false,
    appId: "",
    appSecret: "",
    configured: false,
    scopes: "basic_info",
    redirectUri: "",
  });
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  // 回调地址由运行时来源推导，禁止内置 localhost 兜底。
  // 用 useSyncExternalStore 读取浏览器来源：SSR 快照回退空串，水合后自动更新，不存在 hydration 不一致。
  const appOrigin = useSyncExternalStore(subscribeBrowserOrigin, getBrowserOrigin, getServerOrigin);
  const currentCallbackUrl = appOrigin ? `${appOrigin}/api/auth/oauth/today-campus` : "";

  const load = useCallback(async () => {
    setLoading(true);
    setError("");

    try {
      const response = await fetch("/api/admin/iam/idp/today-campus", { cache: "no-store", credentials: "include" });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadFailed"));
      }
      setConfig(body);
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
      const response = await fetch("/api/admin/iam/idp/today-campus", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({
          enabled: config.enabled,
          appId: config.appId,
          appSecret: config.appSecret,
          scopes: config.scopes,
          redirectUri: config.redirectUri,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("saveFailed"));
      }
      setConfig(body);
      setMessage(t("saved"));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("saveFailed"));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <ShieldCheck className="size-4 text-primary" />
          {t("title")}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="flex items-center justify-between rounded-lg border p-4">
          <div>
            <p className="text-sm font-medium">{t("enableLabel")}</p>
            <p className="text-xs text-muted-foreground">{t("enableHint")}</p>
          </div>
          <button
            type="button"
            onClick={() => setConfig((current) => ({ ...current, enabled: !current.enabled }))}
            className={`flex h-6 w-11 items-center rounded-full p-0.5 transition ${config.enabled ? "bg-primary" : "bg-muted"}`}
            aria-label={t("toggleAria")}
          >
            <span className={`size-5 rounded-full bg-white transition ${config.enabled ? "translate-x-5" : ""}`} />
          </button>
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="App Key">
            <Input
              value={config.appId ?? ""}
              onChange={(event) => setConfig({ ...config, appId: event.target.value })}
              placeholder={t("appKeyPlaceholder")}
              disabled={loading}
            />
          </Field>
          <Field label="App Secret">
            <Input
              value={config.appSecret ?? ""}
              onChange={(event) => setConfig({ ...config, appSecret: event.target.value })}
              placeholder={config.configured ? t("secretKeepPlaceholder") : t("secretPlaceholder")}
              disabled={loading}
            />
          </Field>
          <Field label="Scope">
            <Input
              value={config.scopes ?? "basic_info"}
              onChange={(event) => setConfig({ ...config, scopes: event.target.value })}
              placeholder="basic_info"
              disabled={loading}
            />
          </Field>
          <Field label={t("callbackLabel")}>
            <div className="flex gap-2">
              <Input
                value={config.redirectUri ?? ""}
                onChange={(event) => setConfig({ ...config, redirectUri: event.target.value })}
                placeholder={currentCallbackUrl}
                disabled={loading}
              />
              <Button
                type="button"
                variant="outline"
                onClick={() => setConfig((current) => ({ ...current, redirectUri: currentCallbackUrl }))}
                disabled={loading}
              >
                {t("useCurrent")}
              </Button>
            </div>
            <p className="text-xs leading-5 text-muted-foreground">
              {t("callbackHintPrefix")} <code className="rounded bg-muted px-1.5 py-0.5">{currentCallbackUrl}</code>。
            </p>
          </Field>
        </div>

        {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
        {message && <p className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{message}</p>}

        <Button type="button" className="gap-2" onClick={() => void save()} disabled={loading || saving}>
          <Save className="size-4" />
          {saving ? t("saving") : t("saveConfig")}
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
