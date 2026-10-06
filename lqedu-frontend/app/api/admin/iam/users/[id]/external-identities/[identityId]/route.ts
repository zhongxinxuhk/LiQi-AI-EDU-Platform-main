import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const DELETE = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string; identityId: string }> }
) => {
  await requireAdminSession();
  const { id, identityId } = await params;
  return NextResponse.json(await backendAdminJson(`/api/admin/iam/users/${id}/external-identities/${identityId}`, {
    method: "DELETE",
  }));
}, t("userUnbindExternalFailed"));
