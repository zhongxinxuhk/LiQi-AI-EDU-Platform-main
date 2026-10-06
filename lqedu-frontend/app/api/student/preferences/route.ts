import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");
const tc = getTranslations("Api.common");


/**
 * 学生偏好（通知 / 渠道 / 语音 / 隐私开关）转发。
 *
 * <p>后端路径为 {@code /api/admin/students/{studentId}/preferences}，
 * 但 BFF <b>不接收前端传入的 studentId</b>，一律用当前会话的 userId 填充，
 * 与 {@code app/api/student/courses/route.ts}、{@code .../notifications} 的既有约定一致，
 * 从根上消除「改 URL 就能读写别人偏好」的越权面。
 */

type Preferences = Record<string, boolean | string>;

function isValidPreferences(value: unknown): value is Preferences {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return false;
  }
  return Object.values(value as Record<string, unknown>).every(
    (item) => typeof item === "boolean" || typeof item === "string",
  );
}

export const GET = withBff(async () => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }
  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/preferences`),
  );
}, t("preferencesLoadFailed"));

export const PUT = withBff(async (request: Request) => {
  const session = await getSession();
  if (!session || session.role !== "student" || !session.roles.includes("student")) {
    return NextResponse.json({ message: tc("needStudent") }, { status: 403 });
  }

  const body = (await request.json().catch(() => null)) as { preferences?: unknown } | null;
  if (!isValidPreferences(body?.preferences)) {
    return NextResponse.json({ message: t("preferencesBodyInvalid") }, { status: 400 });
  }

  return NextResponse.json(
    await backendAdminJson(`/api/admin/students/${session.userId}/preferences`, {
      method: "PUT",
      body: JSON.stringify({ preferences: body.preferences }),
    }),
  );
}, t("preferencesSaveFailed"));
