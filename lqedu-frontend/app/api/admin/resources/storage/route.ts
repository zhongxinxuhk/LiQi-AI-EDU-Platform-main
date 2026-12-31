import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { requireAdminSession } from "@/lib/auth/admin-guard";

async function safeJson<T>(path: string, fallback: T): Promise<{ ok: boolean; data: T; latencyMs: number }> {
  const t0 = Date.now();
  try {
    const res = await backendAdminFetch(path, { signal: AbortSignal.timeout(2500) });
    const latencyMs = Date.now() - t0;
    if (!res.ok) return { ok: false, data: fallback, latencyMs };
    return { ok: true, data: (await res.json()) as T, latencyMs };
  } catch {
    return { ok: false, data: fallback, latencyMs: Date.now() - t0 };
  }
}

export async function GET() {
  try {
    await requireAdminSession();
  } catch (error) {
    const message = error instanceof Error ? error.message : "需要管理员权限。";
    return NextResponse.json({ message }, { status: 403 });
  }

  const [middlewareRes, templatesRes, submissionsRes, pingRes] = await Promise.all([
    safeJson<Record<string, unknown>>("/api/system/middleware/health", {}),
    safeJson<Array<{ id: string; title: string; imageId: string; memoryMb: number }>>("/api/labs/templates", []),
    safeJson<Array<{ id: string; status: string }>>("/api/labs/submissions?limit=200", []),
    safeJson<{ service?: string; version?: string; storage?: string; tables?: number }>("/api/v1/ping", {}),
  ]);

  return NextResponse.json({
    updatedAt: new Date().toISOString(),
    consoleOnline: pingRes.ok,
    consoleStorage: pingRes.data,
    middlewareOnline: middlewareRes.ok,
    middlewareHealth: middlewareRes.data,
    templateCount: Array.isArray(templatesRes.data) ? templatesRes.data.length : 0,
    submissionCount: Array.isArray(submissionsRes.data) ? submissionsRes.data.length : 0,
  });
}
