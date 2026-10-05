import { NextResponse } from "next/server";
import { getLabExperimentById } from "@/lib/labs/catalog";
import { withBff } from "@/lib/bff";

export const GET = withBff(async (
  _request: Request,
  { params }: { params: Promise<{ id: string }> }
) => {
  const { id } = await params;
  const experiment = getLabExperimentById(id);
  if (!experiment) {
    return NextResponse.json({ message: "实验不存在。" }, { status: 404 });
  }
  return NextResponse.json(experiment);
}, "获取实验详情失败。");
