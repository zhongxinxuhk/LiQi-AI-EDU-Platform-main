import { NextResponse } from "next/server";
import { backendJson } from "@/lib/backend-api";
import { withBff } from "@/lib/bff";

export const POST = withBff(async (request: Request) => {
  const body = await request.json() as { email?: string };
  return NextResponse.json(await backendJson("/api/auth/register/email-code", {
    method: "POST",
    body: JSON.stringify({ email: body.email }),
  }));
}, "验证码发送失败，请稍后重试。");
