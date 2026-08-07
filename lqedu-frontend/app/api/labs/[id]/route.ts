import { NextResponse } from "next/server";
import { getLabExperimentById } from "@/lib/labs/catalog";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) {
  const { id } = await params;
  const experiment = getLabExperimentById(id);
  if (!experiment) {
    return NextResponse.json({ message: "实验不存在。" }, { status: 404 });
  }
  return NextResponse.json(experiment);
}
