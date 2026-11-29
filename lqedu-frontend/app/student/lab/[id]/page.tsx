import { notFound } from "next/navigation";
import { LAB_EXPERIMENTS, getLabExperiment } from "@/lib/student-labs";
import LabDetailContent from "./lab-detail-content";

type Props = {
  params: Promise<{ id: string }>;
};

export function generateStaticParams() {
  return LAB_EXPERIMENTS.map((experiment) => ({ id: experiment.id }));
}

export default async function LabDetailPage({ params }: Props) {
  const { id } = await params;

  const experiment = getLabExperiment(id);
  if (!experiment) {
    notFound();
  }

  return <LabDetailContent experiment={experiment} />;
}
