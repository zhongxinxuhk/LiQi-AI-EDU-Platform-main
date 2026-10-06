import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

export const GET = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }
  const url = new URL(request.url);
  const params = new URLSearchParams({ actorUserId: session.userId });
  for (const key of ["type", "q", "page", "pageSize"]) {
    const value = url.searchParams.get(key);
    if (value) {
      params.set(key, value);
    }
  }
  return NextResponse.json(await backendAdminJson(`/api/admin/audit/logs?${params.toString()}`));
}, t("auditLogsLoadFailed"));
