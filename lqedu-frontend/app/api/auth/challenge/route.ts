import { NextResponse } from "next/server";
import { createAuthChallenge } from "@/lib/auth/server-crypto";
import { withBff } from "@/lib/bff";
import type { LoginRole } from "@/lib/auth/secure-login";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

const LOGIN_ROLES = new Set(["student", "teacher", "admin"]);

export const GET = withBff(async (request: Request) => {
  const { searchParams } = new URL(request.url);
  const role = searchParams.get("role") ?? "student";

  if (!LOGIN_ROLES.has(role)) {
    return NextResponse.json({ message: t("unknownLoginRole") }, { status: 400 });
  }

  return NextResponse.json(await createAuthChallenge(role as LoginRole));
}, t("challengeCreateFailed"));
