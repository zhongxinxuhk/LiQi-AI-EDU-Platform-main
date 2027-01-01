import { NextResponse } from "next/server";
import { backendJson } from "@/lib/backend-api";

export async function GET() {
  try {
    return NextResponse.json(await backendJson("/api/auth/feishu/apps"));
  } catch (error) {
    console.error("Feishu app list request failed", error);
    const message = error instanceof Error ? error.message : "获取飞书应用列表失败。";
    return NextResponse.json({ message }, { status: 502 });
  }
}
