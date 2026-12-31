import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function DELETE(
  _request: Request,
  { params }: { params: Promise<{ id: string; caseId: string }> }
) {
  try {
    const session = await getSession();
    if (!session || (session.role !== "admin" && session.role !== "teacher")) {
      return NextResponse.json({ message: "仅教师或管理员可删除评测用例。" }, { status: 403 });
    }
    const { id, caseId } = await params;
    await backendAdminJson(
      `/api/labs/templates/${encodeURIComponent(id)}/cases/${encodeURIComponent(caseId)}`,
      { method: "DELETE" }
    );
    return new NextResponse(null, { status: 204 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "删除评测用例失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
