import { NextResponse } from "next/server";
import { createAuthChallenge } from "@/lib/auth/server-crypto";
import type { LoginRole } from "@/lib/auth/secure-login";

const LOGIN_ROLES = new Set(["student", "teacher", "admin"]);

export async function GET(request: Request) {
  const { searchParams } = new URL(request.url);
  const role = searchParams.get("role") ?? "student";

  if (!LOGIN_ROLES.has(role)) {
    return NextResponse.json({ message: "未知登录角色。" }, { status: 400 });
  }

  return NextResponse.json(createAuthChallenge(role as LoginRole));
}
