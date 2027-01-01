import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

export async function POST() {
  try {
    await requireAdminSession();
    return NextResponse.json(
      await backendAdminJson("/api/scheduler/outbox/flush", { method: "POST" }),
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : "冲刷 Outbox 队列失败。";
    return NextResponse.json({ message }, { status: message.includes("管理员") ? 403 : 400 });
  }
}
