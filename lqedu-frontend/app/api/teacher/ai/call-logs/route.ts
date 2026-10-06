import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.teacher");
const tc = getTranslations("Api.common");

export const GET = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
    return NextResponse.json({ message: tc("needTeacher") }, { status: 403 });
  }
  const { searchParams } = new URL(request.url);
  const page = searchParams.get("page") ?? "1";
  const pageSize = searchParams.get("pageSize") ?? "20";
  return NextResponse.json(
    await backendAdminJson(
      `/api/admin/users/${session.userId}/ai-call-logs?page=${page}&pageSize=${pageSize}`
    )
  );
}, t("callLogsLoadFailed"));
