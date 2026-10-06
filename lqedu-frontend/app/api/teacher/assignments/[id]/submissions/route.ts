import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");
const tc = getTranslations("Api.common");

type RouteContext = { params: Promise<{ id: string }> };

export const GET = withBff(async (request: Request, context: RouteContext) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { id } = await context.params;
  const url = new URL(request.url);
  const params = new URLSearchParams();
  for (const key of ["page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) params.set(key, value);
  }
  const query = params.toString();
  return NextResponse.json(
    await backendAdminJson(
      `/api/admin/teachers/${session.userId}/assignments/${id}/submissions${query ? `?${query}` : ""}`
    )
  );
}, t("submissionsLoadFailed"));
