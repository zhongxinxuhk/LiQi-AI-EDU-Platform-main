import { NextResponse } from "next/server";
import { cookies } from "next/headers";
import { createSession } from "@/lib/session";
import { auditForwardHeaders, backendJson } from "@/lib/backend-api";
import { getDefaultRole, type AuthenticatedIdentity } from "@/lib/auth/identity";

const CHAOXING_OAUTH_URL = process.env.CHAOXING_OAUTH_URL;

const PROVIDER_AUTH_URL: Record<string, string | undefined> = {
  chaoxing: CHAOXING_OAUTH_URL,
};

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
  const requestedAppId = searchParams.get("app");
  const appCookie = provider === "feishu" ? "feishu_oauth_app" : null;

  const managedProvider = MANAGED_OAUTH_PROVIDERS[provider as keyof typeof MANAGED_OAUTH_PROVIDERS];

  if (managedProvider) {
    if (error) {
      return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(managedProvider.cancelMessage)}`, request.url));
    }

    const redirectUri = `${requestUrl.origin}${requestUrl.pathname}`;

    if (code) {
      const cookieStore = await cookies();
      const expectedState = cookieStore.get(managedProvider.stateCookie)?.value;
      if (!state || !expectedState || state !== expectedState) {
        return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent("第三方登录状态校验失败。")}`, request.url));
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

  const authUrl = PROVIDER_AUTH_URL[provider];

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

function resolveOAuthDefaultRole(provider: string, identity: AuthenticatedIdentity) {
  if (provider === "today-campus") {
    const todayCampusIdentity = identity.externalIdentities?.find((item) => item.provider === "today-campus");
    if (todayCampusIdentity?.displayLabel?.includes("教师") && identity.roles.includes("teacher")) {
      return "teacher";
    }
    if (todayCampusIdentity?.displayLabel?.includes("学生") && identity.roles.includes("student")) {
      return "student";
    }
  }

  return identity.roles.length === 1 ? getDefaultRole(identity.roles) : null;
}
