"use client";

import { useCallback, useEffect, useState } from "react";
import { KeyRound, RefreshCw, Save, ShieldCheck } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";

interface OrgOption {
  id: string;
  code: string;
  name: string;
  status: string;
}

interface ChaoxingConfigState {
  enabled: boolean;
  name: string;
  appId: string;
  appKey: string;
  hasSecret: boolean;
  fid: string;
  accessToken: string;
  hasAccessToken: boolean;
  accessTokenExpireTime: string;
  authorizationUrl: string;
  tokenUrl: string;
  userinfoUrl: string;
  basicTokenUrl: string;
  scopes: string;
  redirectUri: string;
  role: string;
}

const USERINFO_PRESETS = [
  {
    value: "https://v1.chaoxing.com/backSchool/user/getUserByTokenNew",
    label: "带角色 · getUserByTokenNew（接入 Demo 默认）",
  },
  {
    value: "https://v1.chaoxing.com/backSchool/user/getUserByTokenFormMooc",
    label: "带角色 · getUserByTokenFormMooc（开放平台文档）",
  },
  {
    value: "https://passport2-api.chaoxing.com/api/getUserinfoByTokenV2",
    label: "无角色安全版 · getUserinfoByTokenV2",
  },
  {
    value: "https://passport2-api.chaoxing.com/api/getUserinfoByToken",
    label: "无角色标准版 · getUserinfoByToken",
  },
];

const INITIAL_CONFIG: ChaoxingConfigState = {
  enabled: false,
  name: "超星学习通登录",
  appId: "",
  appKey: "",
  hasSecret: false,
  fid: "",
  accessToken: "",
  hasAccessToken: false,
  accessTokenExpireTime: "",
  authorizationUrl: "https://auth.chaoxing.com/connect/oauth2/authorize",
  tokenUrl: "https://auth.chaoxing.com/sns/oauth2/access_token/v1.0",
  userinfoUrl: "https://v1.chaoxing.com/backSchool/user/getUserByTokenNew",
  basicTokenUrl: "https://v1.chaoxing.com/openInter/getAccessToken",
  scopes: "snsapi_base",
  redirectUri: "",
  role: "student",
};

export function ChaoxingIdpSettings() {
  const [organizations, setOrganizations] = useState<OrgOption[]>([]);
  const [orgCode, setOrgCode] = useState("");
  const [config, setConfig] = useState<ChaoxingConfigState>(INITIAL_CONFIG);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [fetchingToken, setFetchingToken] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [currentCallbackUrl] = useState(() =>
    typeof window === "undefined"
      ? "http://localhost:3000/api/auth/oauth/chaoxing"
      : `${window.location.origin}/api/auth/oauth/chaoxing`
  );

  const load = useCallback(async (targetOrg?: string) => {
    setLoading(true);
    setError("");
    try {
      const qs = targetOrg ? `?org=${encodeURIComponent(targetOrg)}` : "";
      const response = await fetch(`/api/admin/iam/idp/chaoxing${qs}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取学习通组织配置失败。");
      }
      setOrganizations(Array.isArray(body.organizations) ? body.organizations : []);
      setOrgCode(body.activeOrg?.code ?? "");
      if (body.config) {
        setConfig({
          ...INITIAL_CONFIG,
          ...body.config,
          appKey: "",
          accessToken: "",
        });
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取学习通组织配置失败。");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => {
      void load();
    }, 0);
    return () => clearTimeout(timer);
  }, [load]);

  async function save() {
    if (!orgCode) {
      setError("请先在 IAM 注册机构后再配置学习通凭据。");
      return;
    }
    setSaving(true);
    setMessage("");
    setError("");
    try {
      const response = await fetch("/api/admin/iam/idp/chaoxing", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({
          orgCode,
          enabled: config.enabled,
          name: config.name,
          appId: config.appId,
          appKey: config.appKey,
          fid: config.fid,
          accessToken: config.accessToken,
          authorizationUrl: config.authorizationUrl,
          tokenUrl: config.tokenUrl,
          userinfoUrl: config.userinfoUrl,
          basicTokenUrl: config.basicTokenUrl,
          scopes: config.scopes,
          redirectUri: config.redirectUri || currentCallbackUrl,
          role: config.role,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存学习通配置失败。");
      }
      setConfig((prev) => ({
        ...prev,
        ...body.config,
        appKey: "",
        accessToken: "",
      }));
      setMessage(`机构 ${orgCode} 的学习通身份源配置已加密保存。`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存学习通配置失败。");
    } finally {
      setSaving(false);
    }
  }

  async function fetchBasicAccessToken() {
    if (!orgCode) {
      setError("请先选择所属机构并保存 APPID 与 APPKEY。");
      return;
    }
    setFetchingToken(true);
    setMessage("");
    setError("");
    try {
      const response = await fetch("/api/admin/iam/idp/chaoxing", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({ orgCode }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取学习通 AccessToken 失败。");
      }
      setConfig((prev) => ({
        ...prev,
        hasAccessToken: true,
        accessTokenExpireTime: body.expireTime || prev.accessTokenExpireTime,
      }));
      setMessage(
        body.expireTime
          ? `已从超星开放平台获取并加密保存 AccessToken（有效期至 ${body.expireTime}）。`
          : "已从超星开放平台获取并加密保存 AccessToken。"
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取学习通 AccessToken 失败。");
    } finally {
      setFetchingToken(false);
    }
  }

  return (
    <Card>
      <CardHeader className="flex flex-row items-center justify-between gap-3">
        <CardTitle className="flex items-center gap-2 text-base">
          <ShieldCheck className="size-4 text-primary" />
          超星学习通登录配置
        </CardTitle>
        <div className="flex items-center gap-2">
          {config.hasSecret && <Badge variant="secondary">APPKEY 已加密</Badge>}
          {config.hasAccessToken && <Badge variant="outline">AccessToken 已就绪</Badge>}
        </div>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border p-4">
          <div>
            <p className="text-sm font-medium">启用学习通 OAuth 2.0 登录</p>
            <p className="text-xs text-muted-foreground">按机构配置 APPID、APPKEY、FID 与 AccessToken。</p>
          </div>
          <button
            type="button"
            onClick={() => setConfig((current) => ({ ...current, enabled: !current.enabled }))}
            className={`flex h-6 w-11 items-center rounded-full p-0.5 transition ${
              config.enabled ? "bg-primary" : "bg-muted"
            }`}
            aria-label="启用或停用超星学习通登录"
          >
            <span className={`size-5 rounded-full bg-white transition ${config.enabled ? "translate-x-5" : ""}`} />
          </button>
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <div className="space-y-1.5">
            <label className="text-sm font-medium">所属机构（Organization）</label>
            <select
              value={orgCode}
              onChange={(e) => {
                const next = e.target.value;
                setOrgCode(next);
                void load(next);
              }}
              disabled={loading || organizations.length === 0}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs"
            >
              {organizations.length === 0 ? (
                <option value="">暂无已注册机构</option>
              ) : (
                organizations.map((org) => (
                  <option key={org.id} value={org.code}>
                    {org.name}（{org.code}）
                  </option>
                ))
              )}
            </select>
          </div>

          <div className="space-y-1.5">
            <label className="text-sm font-medium">单位 FID（可选，默认 state）</label>
            <Input
              value={config.fid}
              onChange={(e) => setConfig((c) => ({ ...c, fid: e.target.value }))}
              placeholder="例如：1385（超星单位 fid）"
              disabled={loading}
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-sm font-medium">APPID</label>
            <Input
              value={config.appId}
              onChange={(e) => setConfig((c) => ({ ...c, appId: e.target.value }))}
              placeholder="超星开放平台应用 APPID"
              disabled={loading}
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-sm font-medium">APPKEY（Secret）</label>
            <Input
              type="password"
              value={config.appKey}
              onChange={(e) => setConfig((c) => ({ ...c, appKey: e.target.value }))}
              placeholder={config.hasSecret ? "已 SM4 加密保存，留空保持不变" : "超星开放平台应用 APPKEY"}
              disabled={loading}
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-sm font-medium">基础 AccessToken（可选）</label>
            <Input
              type="password"
              value={config.accessToken}
              onChange={(e) => setConfig((c) => ({ ...c, accessToken: e.target.value }))}
              placeholder={
                config.hasAccessToken
                  ? `已加密保存${config.accessTokenExpireTime ? `（至 ${config.accessTokenExpireTime}）` : ""}，留空不变`
                  : "可手工填写或点击下方按钮一键换取"
              }
              disabled={loading}
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-sm font-medium">用户信息接口模式</label>
            <select
              value={config.userinfoUrl}
              onChange={(e) => setConfig((c) => ({ ...c, userinfoUrl: e.target.value }))}
              disabled={loading}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs"
            >
              {USERINFO_PRESETS.map((preset) => (
                <option key={preset.value} value={preset.value}>
                  {preset.label}
                </option>
              ))}
            </select>
          </div>

          <div className="space-y-1.5">
            <label className="text-sm font-medium">默认 Scope</label>
            <Input
              value={config.scopes}
              onChange={(e) => setConfig((c) => ({ ...c, scopes: e.target.value }))}
              placeholder="snsapi_base"
              disabled={loading}
            />
          </div>

          <div className="space-y-1.5">
            <label className="text-sm font-medium">授权回调地址（redirect_uri）</label>
            <Input
              value={config.redirectUri}
              onChange={(e) => setConfig((c) => ({ ...c, redirectUri: e.target.value }))}
              placeholder={currentCallbackUrl}
              disabled={loading}
            />
          </div>
        </div>

        <p className="text-xs text-muted-foreground">
          推荐回调地址：<code className="rounded bg-muted px-1.5 py-0.5">{currentCallbackUrl}</code>
          （请在超星开放平台应用配置中填写一致的服务/回调地址）
        </p>

        {message && (
          <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-2 text-xs text-emerald-700 dark:text-emerald-300">
            {message}
          </div>
        )}
        {error && (
          <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-2 text-xs text-red-700 dark:text-red-300">
            {error}
          </div>
        )}

        <div className="flex flex-wrap items-center justify-end gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => void fetchBasicAccessToken()}
            disabled={loading || saving || fetchingToken || !orgCode}
            className="gap-1.5"
          >
            {fetchingToken ? <RefreshCw className="size-3.5 animate-spin" /> : <KeyRound className="size-3.5" />}
            {fetchingToken ? "获取中…" : "一键获取学习通 AccessToken"}
          </Button>
          <Button
            type="button"
            size="sm"
            onClick={() => void save()}
            disabled={loading || saving || !orgCode}
            className="gap-1.5"
          >
            <Save className="size-3.5" />
            {saving ? "保存中…" : "保存学习通配置"}
          </Button>
        </div>
      </CardContent>
    </Card>
  );
}
