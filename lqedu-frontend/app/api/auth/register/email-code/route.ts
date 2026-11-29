import { NextResponse } from "next/server";
import { backendJson } from "@/lib/backend-api";

export async function POST(request: Request) {
  try {
    const body = await request.json() as { email?: string };
    return NextResponse.json(await backendJson("/api/auth/register/email-code", {
      method: "POST",
      body: JSON.stringify({ email: body.email }),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "验证码发送失败，请稍后重试。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
