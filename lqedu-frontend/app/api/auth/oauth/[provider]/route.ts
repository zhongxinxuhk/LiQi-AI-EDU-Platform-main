import { NextResponse } from "next/server";

const PROVIDER_AUTH_URL: Record<string, string | undefined> = {
  feishu: process.env.FEISHU_OAUTH_URL,
  chaoxing: process.env.CHAOXING_OAUTH_URL,
  "today-campus": process.env.TODAY_CAMPUS_OAUTH_URL,
};

export async function GET(
  request: Request,
  { params }: { params: Promise<{ provider: string }> }
) {
  const { provider } = await params;
  const { searchParams } = new URL(request.url);
  const role = searchParams.get("role") ?? "student";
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
