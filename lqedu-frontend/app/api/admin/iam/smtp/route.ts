import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";
import { withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.admin");

export const GET = withBff(async () => {
  await requireAdminSession();
  return NextResponse.json(await backendAdminJson("/api/admin/iam/smtp"));
}, t("smtpLoadFailed"));

export const PUT = withBff(async (request: Request) => {
  await requireAdminSession();
  const body = await request.json();
  const servers = Array.isArray(body) ? body : [body];
  const payload = servers.map((server: Record<string, unknown>) => {
    const item: Record<string, unknown> = {};
    if (server.id) item.id = server.id;
    item.enabled = server.enabled;
    item.host = server.host;
    item.port = server.port;
    item.username = server.username;
    item.password = server.password;
    item.protocol = server.protocol;
    item.fromAddress = server.fromAddress;
    item.fromName = server.fromName;
    item.authEnabled = server.authEnabled;
    item.starttlsEnabled = server.starttlsEnabled;
    item.sslEnabled = server.sslEnabled;
    item.connectionTimeoutMs = server.connectionTimeoutMs;
    item.readTimeoutMs = server.readTimeoutMs;
    item.writeTimeoutMs = server.writeTimeoutMs;
    item.description = server.description;
    item.priority = server.priority;
    item.maxDailySends = server.maxDailySends;
    item.imapHost = server.imapHost;
    item.imapPort = server.imapPort;
    item.imapSslEnabled = server.imapSslEnabled;
    item.purposes = server.purposes;
    return item;
  });
  return NextResponse.json(await backendAdminJson("/api/admin/iam/smtp", {
    method: "PUT",
    body: JSON.stringify(payload),
  }));
}, t("smtpSaveFailed"));
