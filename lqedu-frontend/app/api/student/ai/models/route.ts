import { NextResponse } from "next/server";
import { backendAdminJson, expectBackendArray } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");
const tc = getTranslations("Api.common");


export const GET = withBff(async () => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }
  const models = expectBackendArray<{ enabled: boolean }>(
    await backendAdminJson("/api/admin/ai-models"),
    "/api/admin/ai-models",
  );
  return NextResponse.json(models.filter((model) => model.enabled));
}, t("modelsLoadFailed"));
