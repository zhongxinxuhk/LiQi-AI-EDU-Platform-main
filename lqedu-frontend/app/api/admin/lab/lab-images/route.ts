import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/lab-images"));
}, t("labImagesLoadFailed"));

export const POST = withBff(async (request: Request) => {
  const session = await requireAdminSession();
  const body = await request.json();
  return NextResponse.json(
    await backendAdminJson("/api/admin/lab-images", {
      method: "POST",
      body: JSON.stringify(body),
      headers: { "X-LQEDU-Actor-User-Id": session.userId },
    })
  );
}, t("labImageCreateFailed"));
