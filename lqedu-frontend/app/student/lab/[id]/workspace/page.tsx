import { notFound } from "next/navigation";
import {
  LAB_EXPERIMENTS,
  getDefaultWorkbench,
  getLabExperiment,
  type WorkbenchType,
} from "@/lib/student-labs";
import LabWorkspace from "./workspace-content";

type Props = {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ type?: string }>;
};

export function generateStaticParams() {
  return LAB_EXPERIMENTS.map((experiment) => ({ id: experiment.id }));
}

export default async function LabWorkspacePage({ params, searchParams }: Props) {
  const { id } = await params;
  const { type } = await searchParams;

  const experiment = getLabExperiment(id);
  if (!experiment) {
    notFound();
  }

  const requestedType = type as WorkbenchType | undefined;
  const workbenchType = experiment.workbenches.some((item) => item.type === requestedType)
    ? requestedType!
    : getDefaultWorkbench(experiment);

  return <LabWorkspace experiment={experiment} workbenchType={workbenchType} />;
}
