import { notFound } from "next/navigation";
import { setRequestLocale } from "next-intl/server";
import { LAB_EXPERIMENTS, getLabExperiment } from "@/lib/student-labs";
import LabDetailContent from "./lab-detail-content";

type Props = {
  params: Promise<{ locale: string; id: string }>;
};

export function generateStaticParams() {
  return LAB_EXPERIMENTS.map((experiment) => ({ id: experiment.id }));
}

export default async function LabDetailPage({ params }: Props) {
  const { locale, id } = await params;
  setRequestLocale(locale);

  const experiment = getLabExperiment(id);
  if (!experiment) {
    notFound();
  }

  return <LabDetailContent experiment={experiment} />;
}
