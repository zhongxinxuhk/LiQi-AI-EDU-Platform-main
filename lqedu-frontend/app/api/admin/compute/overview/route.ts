import { NextResponse } from "next/server";
import { backendAdminJson } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

async function safeGet<T>(path: string, fallback: T): Promise<{ ok: boolean; data: T }> {
  try {
    const data = await backendAdminJson<T>(path);
    return { ok: true, data };
  } catch {
    return { ok: false, data: fallback };
  }
}

export async function GET() {
  const session = await getSession();
  if (!session || (session.role !== "admin" && session.role !== "teacher")) {
    return NextResponse.json({ message: "仅管理员或教师可查看异构算力视图。" }, { status: 403 });
  }

  const [kappa, nodes, stats, outbox, reservations, borrows, providers] = await Promise.all([
    safeGet<Record<string, unknown>>("/api/scheduler/kappa-view", {}),
    safeGet<unknown[]>("/api/scheduler/resource-view?includeStale=true", []),
    safeGet<Record<string, unknown>>("/api/scheduler/queue/stats", {}),
    safeGet<Record<string, unknown>>("/api/scheduler/outbox/stats", {}),
    safeGet<unknown[]>("/api/scheduler/reservations", []),
    safeGet<unknown[]>("/api/scheduler/borrows", []),
    safeGet<unknown[]>("/api/provisioner/providers", []),
  ]);

  return NextResponse.json({
    schedulerOnline: kappa.ok || nodes.ok || stats.ok,
    provisionerOnline: providers.ok,
    kappaView: kappa.data,
    nodes: nodes.data,
    jobStats: stats.data,
    outboxStats: outbox.data,
    reservations: reservations.data,
    borrows: borrows.data,
    providers: providers.data,
  });
}
