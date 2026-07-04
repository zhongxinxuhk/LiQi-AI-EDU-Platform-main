import { NextResponse } from "next/server";
import { cookies } from "next/headers";
import { createSession } from "@/lib/session";
import { backendJson } from "@/lib/backend-api";
import { getDefaultRole, type AuthenticatedIdentity } from "@/lib/auth/identity";

const PROVIDER_AUTH_URL: Record<string, string | undefined> = {
  chaoxing: process.env.CHAOXING_OAUTH_URL,
  "today-campus": process.env.TODAY_CAMPUS_OAUTH_URL,
};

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

  if (provider === "feishu") {
    if (error) {
      return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent("用户取消飞书授权。")}`, request.url));
    }

    const redirectUri = `${requestUrl.origin}${requestUrl.pathname}`;

    if (code) {
      const cookieStore = await cookies();
      const expectedState = cookieStore.get("feishu_oauth_state")?.value;
      if (!state || !expectedState || state !== expectedState) {
        return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent("飞书登录状态校验失败。")}`, request.url));
      }

      try {
        const identity = await backendJson<AuthenticatedIdentity>("/api/auth/feishu/callback", {
          method: "POST",
          body: JSON.stringify({ code, redirectUri }),
        });
        const activeRole = identity.roles.length === 1 ? getDefaultRole(identity.roles) : null;
        await createSession(identity.userId, identity.roles, activeRole);

        const response = NextResponse.redirect(new URL(activeRole ? `/${activeRole}/dashboard` : "/login/roles", request.url));
        response.cookies.delete("feishu_oauth_state");
        return response;
      } catch (err) {
        const message = err instanceof Error ? err.message : "飞书登录失败。";
        console.error("Feishu OAuth callback failed", err);
        return NextResponse.redirect(new URL(`/login?error=${encodeURIComponent(message)}`, request.url));
      }
    }

    try {
      const oauthState = crypto.randomUUID();
      const result = await backendJson<{ authorizationUrl: string }>("/api/auth/feishu/authorization", {
        method: "POST",
        body: JSON.stringify({
          redirectUri,
          state: oauthState,
        }),
      });
      const response = NextResponse.redirect(result.authorizationUrl);
      response.cookies.set("feishu_oauth_state", oauthState, {
        httpOnly: true,
        secure: process.env.NODE_ENV === "production",
        sameSite: "lax",
        maxAge: 10 * 60,
        path: "/",
      });
      return response;
    } catch (err) {
      const message = err instanceof Error ? err.message : "飞书登录尚未配置。";
      console.error("Feishu OAuth authorization failed", err);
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
