import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function GET() {
  try {
    await requireAdminSession();
    return NextResponse.json(await backendAdminJson("/api/admin/iam/smtp"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "获取 SMTP 配置失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}

export async function PUT(request: Request) {
  try {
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
  } catch (error) {
    const message = error instanceof Error ? error.message : "保存 SMTP 配置失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
