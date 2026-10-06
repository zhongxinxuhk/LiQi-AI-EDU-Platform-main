import { NextResponse } from "next/server";
import { backendJson } from "@/lib/backend-api";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

export const POST = withBff(async (request: Request) => {
  const body = await request.json() as { email?: string };
  return NextResponse.json(await backendJson("/api/auth/register/email-code", {
    method: "POST",
    body: JSON.stringify({ email: body.email }),
  }));
}, t("emailCodeSendFailed"));
