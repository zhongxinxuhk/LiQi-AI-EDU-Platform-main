import { NextResponse } from "next/server";
import { cookies } from "next/headers";
import { createSession } from "@/lib/session";
import { auditForwardHeaders, backendJson } from "@/lib/backend-api";
import { getRuntimeConfig } from "@/lib/runtime-config";
import { getDefaultRole, type AuthenticatedIdentity } from "@/lib/auth/identity";

interface OrganizationAuthView {
  id: string;
  code: string;
  name: string;
  idps: Array<{
    id: string;
    name: string;
    type: string;
    mode: string;
  }>;
}

function getStaticProviderAuthUrl(provider: string): string | undefined {
  if (provider === "chaoxing") {
    return getRuntimeConfig().chaoxingOauthUrl || undefined;
  }
  return undefined;
}

const MANAGED_OAUTH_PROVIDERS = {
  feishu: {
    stateCookie: "feishu_oauth_state",
    authorizationPath: "/api/auth/feishu/authorization",
    callbackPath: "/api/auth/feishu/callback",
    cancelMessage: "用户取消飞书授权。",
    unconfiguredMessage: "飞书登录尚未配置。",
    failureMessage: "飞书登录失败。",
  },
  "today-campus": {
    stateCookie: "today_campus_oauth_state",
    authorizationPath: "/api/auth/today-campus/authorization",
    callbackPath: "/api/auth/today-campus/callback",
    cancelMessage: "用户取消今日校园授权。",
    unconfiguredMessage: "今日校园登录尚未配置。",
    failureMessage: "今日校园登录失败。",
  },
} as const;

export async function GET(
  request: Request,
  { params }: { params: Promise<{ provider: string }> }
) {
  const { provider } = await params;
  const requestUrl = new URL(request.url);
  const { searchParams } = requestUrl;
  const code = searchParams.get("code");
  const error = searchParams.get("error");
  const state = searchParams.get("state");
  const role = searchParams.get("role") ?? "student";
  const requestedOrg = searchParams.get("org");
  const requestedAppId = searchParams.get("app");
  const appCookie = provider === "feishu" ? "feishu_oauth_app" : null;

  if (provider === "chaoxing") {
    return handleChaoxingOAuth(request, requestUrl, { code, error, state, requestedOrg, role });
  }

  const managedProvider = MANAGED_OAUTH_PROVIDERS[provider as keyof typeof MANAGED_OAUTH_PROVIDERS];

  if (managedProvider) {
    if (error) {
      return NextResponse.redirect(
        new URL(`/login?error=${encodeURIComponent(managedProvider.cancelMessage)}`, request.url)
      );
    }

    const redirectUri = `${requestUrl.origin}${requestUrl.pathname}`;

    if (code) {
      const cookieStore = await cookies();
      const expectedState = cookieStore.get(managedProvider.stateCookie)?.value;
      if (!state || !expectedState || state !== expectedState) {
        return NextResponse.redirect(
          new URL(`/login?error=${encodeURIComponent("第三方登录状态校验失败。")}`, request.url)
        );
      }

      try {
        const appId = appCookie ? cookieStore.get(appCookie)?.value : null;
        const identity = await backendJson<AuthenticatedIdentity>(managedProvider.callbackPath, {
          method: "POST",
          headers: auditForwardHeaders(request),
          body: JSON.stringify({ code, redirectUri, ...(appId ? { appId } : {}) }),
        });
        const activeRole = resolveOAuthDefaultRole(provider, identity);
        await createSession(identity.userId, identity.roles, activeRole);

        const response = NextResponse.redirect(new URL("/login/roles", request.url));
        response.cookies.delete(managedProvider.stateCookie);
        if (appCookie) response.cookies.delete(appCookie);
        return response;
      } catch (err) {
        const message = err instanceof Error ? err.message : managedProvider.failureMessage;
        console.error(`${provider} OAuth callback failed`, err);
        return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(message)}`, request.url));
      }
    }

    try {
      const oauthState = crypto.randomUUID();
      const appId = appCookie ? requestedAppId : null;
      const result = await backendJson<{ authorizationUrl: string }>(managedProvider.authorizationPath, {
        method: "POST",
        body: JSON.stringify({
          redirectUri,
          state: oauthState,
          ...(appId ? { appId } : {}),
        }),
      });
      const response = NextResponse.redirect(result.authorizationUrl);
      response.cookies.set(managedProvider.stateCookie, oauthState, {
        httpOnly: true,
        secure: process.env.NODE_ENV === "production",
        sameSite: "lax",
        maxAge: 10 * 60,
        path: "/",
      });
      if (appCookie) {
        if (appId) {
          response.cookies.set(appCookie, appId, {
            httpOnly: true,
            secure: process.env.NODE_ENV === "production",
            sameSite: "lax",
            maxAge: 10 * 60,
            path: "/",
          });
        } else {
          response.cookies.delete(appCookie);
        }
      }
      return response;
    } catch (err) {
      const message = err instanceof Error ? err.message : managedProvider.unconfiguredMessage;
      console.error(`${provider} OAuth authorization failed`, err);
      return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(message)}`, request.url));
    }
  }

  const authUrl = getStaticProviderAuthUrl(provider);

  if (!authUrl) {
    return NextResponse.json(
      {
        message: "第三方登录尚未配置授权地址。",
        provider,
        role,
      },
      { status: 501 }
    );
  }

  const target = new URL(authUrl);
  target.searchParams.set("role", role);
  return NextResponse.redirect(target);
}

async function resolveChaoxingOrgIdp(requestedOrg: string | null) {
  const organizations = await backendJson<OrganizationAuthView[]>("/api/auth/organizations");
  const candidates = organizations.flatMap((org) =>
    (org.idps ?? [])
      .filter((idp) => idp.type === "CHAOXING")
      .map((idp) => ({ orgCode: org.code, idpId: idp.id }))
  );
  if (requestedOrg) {
    const matched = candidates.find(
      (item) => item.orgCode.toLowerCase() === requestedOrg.trim().toLowerCase()
    );
    if (matched) return matched;
  }
  return candidates[0] ?? null;
}

async function handleChaoxingOAuth(
  request: Request,
  requestUrl: URL,
  params: {
    code: string | null;
    error: string | null;
    state: string | null;
    requestedOrg: string | null;
    role: string;
  }
) {
  const { code, error, state, requestedOrg, role } = params;
  if (error) {
    return NextResponse.redirect(
      new URL(`/login?error=${encodeURIComponent("用户取消超星学习通授权。")}`, request.url)
    );
  }

  const redirectUri = `${requestUrl.origin}${requestUrl.pathname}`;
  const cookieStore = await cookies();

  if (code) {
    const cookieOrg = cookieStore.get("chaoxing_oauth_org")?.value ?? null;
    const cookieIdp = cookieStore.get("chaoxing_oauth_idp")?.value ?? null;
    const expectedState = cookieStore.get("chaoxing_oauth_state")?.value ?? null;

    // 若由本站发起授权则校验 state；若从超星微服务门户直接免跳进入（带 code+state）则允许直连解析
    if (expectedState && (!state || state !== expectedState)) {
      return NextResponse.redirect(
        new URL(`/login?error=${encodeURIComponent("学习通登录状态校验失败。")}`, request.url)
      );
    }

    try {
      const target =
        cookieOrg && cookieIdp
          ? { orgCode: cookieOrg, idpId: cookieIdp }
          : await resolveChaoxingOrgIdp(requestedOrg);

      if (!target) {
        return NextResponse.redirect(
          new URL(
            `/login?error=${encodeURIComponent("尚未配置启用的学习通机构身份源，请由机构管理员开通。")}`,
            request.url
          )
        );
      }

      const identity = await backendJson<AuthenticatedIdentity>("/api/auth/callback", {
        method: "POST",
        headers: auditForwardHeaders(request),
        body: JSON.stringify({
          orgCode: target.orgCode,
          idpId: target.idpId,
          code,
          redirectUri,
          state: state ?? undefined,
        }),
      });
      const activeRole = resolveOAuthDefaultRole("chaoxing", identity);
      await createSession(identity.userId, identity.roles, activeRole);

      const response = NextResponse.redirect(new URL("/login/roles", request.url));
      response.cookies.delete("chaoxing_oauth_state");
      response.cookies.delete("chaoxing_oauth_org");
      response.cookies.delete("chaoxing_oauth_idp");
      return response;
    } catch (err) {
      const message = err instanceof Error ? err.message : "学习通登录失败。";
      console.error("chaoxing OAuth callback failed", err);
      return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(message)}`, request.url));
    }
  }

  try {
    const target = await resolveChaoxingOrgIdp(requestedOrg);
    if (!target) {
      const chaoxingFallback = getStaticProviderAuthUrl("chaoxing");
      if (chaoxingFallback) {
        const fallback = new URL(chaoxingFallback);
        fallback.searchParams.set("role", role);
        return NextResponse.redirect(fallback);
      }
      return NextResponse.redirect(
        new URL(
          `/login?error=${encodeURIComponent("尚未配置学习通机构身份源，请联系机构管理员在系统设置中开通。")}`,
          request.url
        )
      );
    }

    const oauthState = crypto.randomUUID().replace(/-/g, "");
    const result = await backendJson<{ authorizationUrl: string }>("/api/auth/authorize", {
      method: "POST",
      body: JSON.stringify({
        orgCode: target.orgCode,
        idpId: target.idpId,
        redirectUri,
        state: oauthState,
      }),
    });

    const response = NextResponse.redirect(result.authorizationUrl);
    const cookieOpts = {
      httpOnly: true,
      secure: process.env.NODE_ENV === "production",
      sameSite: "lax" as const,
      maxAge: 10 * 60,
      path: "/",
    };
    response.cookies.set("chaoxing_oauth_state", oauthState, cookieOpts);
    response.cookies.set("chaoxing_oauth_org", target.orgCode, cookieOpts);
    response.cookies.set("chaoxing_oauth_idp", target.idpId, cookieOpts);
    return response;
  } catch (err) {
    const message = err instanceof Error ? err.message : "学习通登录初始化失败。";
    console.error("chaoxing OAuth authorization failed", err);
    return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(message)}`, request.url));
  }
}

function resolveOAuthDefaultRole(provider: string, identity: AuthenticatedIdentity) {
  if (provider === "today-campus" || provider === "chaoxing") {
    const matched = identity.externalIdentities?.find((item) => item.provider === provider);
    if (matched?.displayLabel?.includes("教师") && identity.roles.includes("teacher")) {
      return "teacher";
    }
    if (matched?.displayLabel?.includes("学生") && identity.roles.includes("student")) {
      return "student";
    }
  }

  return identity.roles.length === 1 ? getDefaultRole(identity.roles) : null;
}
