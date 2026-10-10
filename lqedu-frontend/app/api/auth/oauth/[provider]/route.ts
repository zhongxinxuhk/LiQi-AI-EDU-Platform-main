import { NextResponse } from "next/server";
import { cookies } from "next/headers";
import { createSession } from "@/lib/session";
import { auditForwardHeaders, backendJson } from "@/lib/backend-api";
import { bffMessage } from "@/lib/bff";
import { expectAuthenticatedIdentity, getDefaultRole, toSessionAuthTokens, type AuthenticatedIdentity } from "@/lib/auth/identity";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

const CHAOXING_OAUTH_URL = process.env.CHAOXING_OAUTH_URL;

const PROVIDER_AUTH_URL: Record<string, string | undefined> = {
  chaoxing: CHAOXING_OAUTH_URL,
};

const MANAGED_OAUTH_PROVIDERS = {
  feishu: {
    stateCookie: "feishu_oauth_state",
    authorizationPath: "/api/auth/feishu/authorization",
    callbackPath: "/api/auth/feishu/callback",
    cancelMessage: t("oauthCancelFeishu"),
    unconfiguredMessage: t("oauthUnconfiguredFeishu"),
    failureMessage: t("oauthFailedFeishu"),
  },
  "today-campus": {
    stateCookie: "today_campus_oauth_state",
    authorizationPath: "/api/auth/today-campus/authorization",
    callbackPath: "/api/auth/today-campus/callback",
    cancelMessage: t("oauthCancelTodayCampus"),
    unconfiguredMessage: t("oauthUnconfiguredTodayCampus"),
    failureMessage: t("oauthFailedTodayCampus"),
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
        return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(t("oauthStateMismatch"))}`, request.url));
      }

      try {
        // 与其余会话建立点同口径：上游 2xx 形状不符 → BackendShapeError → 302 回登录页；
        // 绝不把形状不符的身份落成会话（`createSession` 对入参不做校验）。
        const identity = expectAuthenticatedIdentity(
          await backendJson<unknown>(managedProvider.callbackPath, {
            method: "POST",
            headers: auditForwardHeaders(request),
            body: JSON.stringify({ code, redirectUri }),
          }),
          managedProvider.callbackPath,
        );
        const activeRole = resolveOAuthDefaultRole(provider, identity);
        // dual / bearer 下后端会随回调应答签发令牌对（deviceId 未绑定：OAuth 无设备标识）；
        // legacy 下缺席 → null，会话与改造前一致。
        await createSession(identity.userId, identity.roles, activeRole, toSessionAuthTokens(identity));

        const response = NextResponse.redirect(new URL("/login/roles", request.url));
        response.cookies.delete(managedProvider.stateCookie);
        return response;
      } catch (err) {
        console.error(`${provider} OAuth callback failed`, err);
        // 本路由的错误契约是「302 回登录页」而非 JSON，故不能套 withBff；
        // 但文案仍走统一分类，避免把 Node 原始错误文本塞进 URL。
        const message = bffMessage(err, managedProvider.failureMessage);
        return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(message)}`, request.url));
      }
    }

    try {
      const oauthState = crypto.randomUUID();
      const result = await backendJson<{ authorizationUrl: string }>(managedProvider.authorizationPath, {
        method: "POST",
        body: JSON.stringify({
          redirectUri,
          state: oauthState,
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
      return response;
    } catch (err) {
      console.error(`${provider} OAuth authorization failed`, err);
      const message = bffMessage(err, managedProvider.unconfiguredMessage);
      return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(message)}`, request.url));
    }
  }

  const authUrl = PROVIDER_AUTH_URL[provider];

  if (!authUrl) {
    return NextResponse.json(
      {
        message: t("oauthAuthUrlMissing"),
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
    if (todayCampusIdentity?.displayLabel?.includes(t("todayCampusTeacherLabel")) && identity.roles.includes("teacher")) {
      return "teacher";
    }
    if (todayCampusIdentity?.displayLabel?.includes(t("todayCampusStudentLabel")) && identity.roles.includes("student")) {
      return "student";
    }
  }

  return identity.roles.length === 1 ? getDefaultRole(identity.roles) : null;
}
