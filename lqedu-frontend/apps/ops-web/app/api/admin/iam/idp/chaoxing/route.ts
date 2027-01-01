import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

interface OrgSummary {
  id: string;
  code: string;
  name: string;
  status: string;
}

interface OrgIdpRow {
  id: string;
  name: string;
  type: string;
  mode: string;
  endpoint: string | null;
  client_id: string | null;
  has_secret: boolean;
  priority: number;
  is_default: boolean;
  enabled: boolean;
  config_json: Record<string, unknown>;
}

const DEFAULT_CHAOXING_CONFIG = {
  enabled: false,
  name: "超星学习通登录",
  appId: "",
  hasSecret: false,
  fid: "",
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

function mapIdpToConfig(idp: OrgIdpRow | undefined) {
  if (!idp) {
    return { ...DEFAULT_CHAOXING_CONFIG };
  }
  const cfg = idp.config_json ?? {};
  return {
    id: idp.id,
    enabled: Boolean(idp.enabled),
    name: idp.name || DEFAULT_CHAOXING_CONFIG.name,
    appId: idp.client_id ?? "",
    hasSecret: Boolean(idp.has_secret),
    fid: typeof cfg.fid === "string" ? cfg.fid : "",
    hasAccessToken: Boolean(cfg.hasAccessToken),
    accessTokenExpireTime: typeof cfg.accessTokenExpireTime === "string" ? cfg.accessTokenExpireTime : "",
    authorizationUrl:
      typeof cfg.authorizationUrl === "string" && cfg.authorizationUrl
        ? cfg.authorizationUrl
        : DEFAULT_CHAOXING_CONFIG.authorizationUrl,
    tokenUrl:
      typeof cfg.tokenUrl === "string" && cfg.tokenUrl
        ? cfg.tokenUrl
        : DEFAULT_CHAOXING_CONFIG.tokenUrl,
    userinfoUrl:
      typeof cfg.userinfoUrl === "string" && cfg.userinfoUrl
        ? cfg.userinfoUrl
        : DEFAULT_CHAOXING_CONFIG.userinfoUrl,
    basicTokenUrl:
      typeof cfg.basicTokenUrl === "string" && cfg.basicTokenUrl
        ? cfg.basicTokenUrl
        : DEFAULT_CHAOXING_CONFIG.basicTokenUrl,
    scopes:
      typeof cfg.scopes === "string" && cfg.scopes
        ? cfg.scopes
        : DEFAULT_CHAOXING_CONFIG.scopes,
    redirectUri: typeof cfg.redirectUri === "string" ? cfg.redirectUri : "",
    role: typeof cfg.role === "string" && cfg.role ? cfg.role : "student",
  };
}

export async function GET(request: Request) {
  try {
    await requireAdminSession();
    const url = new URL(request.url);
    const requestedOrg = url.searchParams.get("org")?.trim();

    const organizations = await backendAdminJson<OrgSummary[]>("/api/admin/iam/organizations");
    const activeOrg =
      organizations.find((o) => requestedOrg && (o.code === requestedOrg || o.id === requestedOrg)) ??
      organizations[0] ??
      null;

    if (!activeOrg) {
      return NextResponse.json({
        organizations: [],
        activeOrg: null,
        config: { ...DEFAULT_CHAOXING_CONFIG },
      });
    }

    const idps = await backendAdminJson<OrgIdpRow[]>(
      `/api/admin/iam/organizations/${encodeURIComponent(activeOrg.code)}/idps`
    );
    const chaoxing = idps.find((item) => item.type === "CHAOXING");

    return NextResponse.json({
      organizations,
      activeOrg,
      config: mapIdpToConfig(chaoxing),
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取学习通组织配置失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function PUT(request: Request) {
  try {
    await requireAdminSession();
    const body = (await request.json()) as Record<string, unknown>;
    const orgCode = typeof body.orgCode === "string" ? body.orgCode.trim() : "";
    if (!orgCode) {
      return NextResponse.json({ message: "请先选择或创建所属机构编码。" }, { status: 400 });
    }

    const configPayload: Record<string, unknown> = {
      fid: typeof body.fid === "string" ? body.fid.trim() : "",
      authorizationUrl:
        typeof body.authorizationUrl === "string" && body.authorizationUrl.trim()
          ? body.authorizationUrl.trim()
          : DEFAULT_CHAOXING_CONFIG.authorizationUrl,
      tokenUrl:
        typeof body.tokenUrl === "string" && body.tokenUrl.trim()
          ? body.tokenUrl.trim()
          : DEFAULT_CHAOXING_CONFIG.tokenUrl,
      userinfoUrl:
        typeof body.userinfoUrl === "string" && body.userinfoUrl.trim()
          ? body.userinfoUrl.trim()
          : DEFAULT_CHAOXING_CONFIG.userinfoUrl,
      basicTokenUrl:
        typeof body.basicTokenUrl === "string" && body.basicTokenUrl.trim()
          ? body.basicTokenUrl.trim()
          : DEFAULT_CHAOXING_CONFIG.basicTokenUrl,
      scopes:
        typeof body.scopes === "string" && body.scopes.trim()
          ? body.scopes.trim()
          : DEFAULT_CHAOXING_CONFIG.scopes,
      redirectUri: typeof body.redirectUri === "string" ? body.redirectUri.trim() : "",
      role: typeof body.role === "string" && body.role.trim() ? body.role.trim() : "student",
    };

    if (typeof body.accessToken === "string" && body.accessToken.trim()) {
      configPayload.accessToken = body.accessToken.trim();
    }

    const saved = await backendAdminJson<OrgIdpRow>(
      `/api/admin/iam/organizations/${encodeURIComponent(orgCode)}/idps/CHAOXING`,
      {
        method: "PUT",
        body: JSON.stringify({
          name: typeof body.name === "string" && body.name.trim() ? body.name.trim() : "超星学习通登录",
          mode: "REDIRECT",
          endpoint: configPayload.authorizationUrl,
          clientId: typeof body.appId === "string" ? body.appId.trim() : "",
          secret: typeof body.appKey === "string" && body.appKey.trim() ? body.appKey.trim() : null,
          config: configPayload,
          priority: 15,
          isDefault: Boolean(body.isDefault),
          enabled: Boolean(body.enabled),
        }),
      }
    );

    return NextResponse.json({
      orgCode,
      config: mapIdpToConfig(saved),
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "保存学习通组织配置失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function POST(request: Request) {
  try {
    await requireAdminSession();
    const body = (await request.json()) as Record<string, unknown>;
    const orgCode = typeof body.orgCode === "string" ? body.orgCode.trim() : "";
    if (!orgCode) {
      return NextResponse.json({ message: "缺少所属机构编码 orgCode。" }, { status: 400 });
    }
    const result = await backendAdminJson<Record<string, unknown>>(
      `/api/admin/iam/organizations/${encodeURIComponent(orgCode)}/idps/CHAOXING/access-token`,
      { method: "POST" }
    );
    return NextResponse.json(result);
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取学习通基础 AccessToken 失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 502 });
  }
}
