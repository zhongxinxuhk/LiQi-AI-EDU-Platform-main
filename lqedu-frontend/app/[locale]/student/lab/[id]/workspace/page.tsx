import { notFound } from "next/navigation";
import { setRequestLocale } from "next-intl/server";
import {
  LAB_EXPERIMENTS,
  getDefaultWorkbench,
  getLabExperiment,
  type WorkbenchType,
} from "@/lib/student-labs";
import LabWorkspace from "./workspace-content";

type Props = {
  params: Promise<{ locale: string; id: string }>;
  searchParams: Promise<{ type?: string }>;
};

export function generateStaticParams() {
  return LAB_EXPERIMENTS.map((experiment) => ({ id: experiment.id }));
}

export default async function LabWorkspacePage({ params, searchParams }: Props) {
  const { locale, id } = await params;
  const { type } = await searchParams;
  setRequestLocale(locale);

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
