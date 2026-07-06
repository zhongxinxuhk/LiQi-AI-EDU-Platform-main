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
    const payload = {
      enabled: body.enabled,
      host: body.host,
      port: body.port,
      username: body.username,
      password: body.password,
      protocol: body.protocol,
      fromAddress: body.fromAddress,
      fromName: body.fromName,
      authEnabled: body.authEnabled,
      starttlsEnabled: body.starttlsEnabled,
      sslEnabled: body.sslEnabled,
      connectionTimeoutMs: body.connectionTimeoutMs,
      readTimeoutMs: body.readTimeoutMs,
      writeTimeoutMs: body.writeTimeoutMs,
    };
    return NextResponse.json(await backendAdminJson("/api/admin/iam/smtp", {
      method: "PUT",
      body: JSON.stringify(payload),
    }));
  } catch (error) {
    const message = error instanceof Error ? error.message : "保存 SMTP 配置失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
