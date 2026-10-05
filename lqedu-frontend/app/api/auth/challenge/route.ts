import { NextResponse } from "next/server";
import { createAuthChallenge } from "@/lib/auth/server-crypto";
import { withBff } from "@/lib/bff";
import type { LoginRole } from "@/lib/auth/secure-login";

const LOGIN_ROLES = new Set(["student", "teacher", "admin"]);

export const GET = withBff(async (request: Request) => {
  const { searchParams } = new URL(request.url);
  const role = searchParams.get("role") ?? "student";

  if (!LOGIN_ROLES.has(role)) {
    return NextResponse.json({ message: "未知登录角色。" }, { status: 400 });
  }

  return NextResponse.json(createAuthChallenge(role as LoginRole));
}, "获取认证挑战失败。");
