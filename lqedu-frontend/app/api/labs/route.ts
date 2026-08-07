import { NextResponse } from "next/server";
import { listLabExperiments } from "@/lib/labs/catalog";
import type { LabType } from "@/lib/student-labs";

export async function GET(request: Request) {
  const url = new URL(request.url);
  const typeParam = url.searchParams.get("type");
  const q = url.searchParams.get("q") ?? undefined;

  const type =
    typeParam === "coding" || typeParam === "training" || typeParam === "data"
      ? (typeParam as LabType)
      : typeParam === "all" || !typeParam
        ? "all"
        : undefined;

  if (typeParam && type === undefined) {
    return NextResponse.json({ message: "无效的实验类型。" }, { status: 400 });
  }

  return NextResponse.json(listLabExperiments({ type: type ?? "all", q }));
}
