import { notFound } from "next/navigation";
import {
  getDefaultWorkbench,
  getLabExperimentById,
  listLabExperimentIds,
} from "@/lib/labs/catalog";
import type { WorkbenchType } from "@/lib/labs/types";
import LabWorkspace from "./workspace-content";

type Props = {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ type?: string }>;
};

export function generateStaticParams() {
  return listLabExperimentIds().map((id) => ({ id }));
}

export default async function LabWorkspacePage({ params, searchParams }: Props) {
  const { id } = await params;
  const { type } = await searchParams;

  const experiment = getLabExperimentById(id);
  if (!experiment) {
    notFound();
  }

  const requestedType = type as WorkbenchType | undefined;
  const workbenchType = experiment.workbenches.some((item) => item.type === requestedType)
    ? requestedType!
    : getDefaultWorkbench(experiment);

  return <LabWorkspace experiment={experiment} workbenchType={workbenchType} />;
}
