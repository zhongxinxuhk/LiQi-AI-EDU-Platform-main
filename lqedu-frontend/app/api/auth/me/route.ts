import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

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

export const GET = withBff(async () => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${session.userId}`));
}, t("profileLoadFailed"));

export const PUT = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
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
}, t("profileSaveFailed"));
