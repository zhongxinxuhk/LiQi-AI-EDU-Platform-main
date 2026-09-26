import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

type RouteContext = { params: Promise<{ resourceId: string }> };

export async function POST(_request: Request, context: RouteContext) {
  try {
    const session = await getSession();
    if (!session || session.role !== "teacher" || !session.roles.includes("teacher")) {
      return NextResponse.json({ message: "需要教师权限。" }, { status: 403 });
    }
    const { resourceId } = await context.params;
    return NextResponse.json(
      await backendAdminJson(`/api/admin/teachers/${session.userId}/resources/${resourceId}/archive`, {
        method: "POST",
      })
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "归档资源失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}