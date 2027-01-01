import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

type ProfilePayload = {
  displayNameZh?: unknown;
  displayNameEn?: unknown;
  avatarUrl?: unknown;
  mobile?: unknown;
  email?: unknown;
  departmentInfo?: unknown;
  identityNumber?: unknown;
  schoolName?: unknown;
  collegeName?: unknown;
  majorName?: unknown;
  activeIdentityId?: unknown;
};

function textOrNull(value: unknown) {
  return typeof value === "string" ? value : null;
}

export async function GET() {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${session.userId}`));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取账号资料失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}

export async function PUT(request: Request) {
  try {
    const session = await getSession();
    if (!session) {
      return NextResponse.json({ message: "未登录。" }, { status: 401 });
    }
    const body = await request.json() as ProfilePayload;
    const payload = {
      displayNameZh: textOrNull(body.displayNameZh),
      displayNameEn: textOrNull(body.displayNameEn),
      avatarUrl: textOrNull(body.avatarUrl),
      mobile: textOrNull(body.mobile),
      email: textOrNull(body.email),
      departmentInfo: textOrNull(body.departmentInfo),
      identityNumber: textOrNull(body.identityNumber),
      schoolName: textOrNull(body.schoolName),
      collegeName: textOrNull(body.collegeName),
      majorName: textOrNull(body.majorName),
      activeIdentityId: textOrNull(body.activeIdentityId),
    };
    return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${session.userId}/profile`, {
      method: "PUT",
      body: JSON.stringify(payload),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "保存账号资料失败。";
    return NextResponse.json({ message }, { status: 400 });
  }
}
