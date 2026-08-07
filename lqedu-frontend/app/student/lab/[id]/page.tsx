import { notFound } from "next/navigation";
import { getLabExperimentById, listLabExperimentIds } from "@/lib/labs/catalog";
import LabDetailContent from "./lab-detail-content";

type Props = {
  params: Promise<{ id: string }>;
};

export function generateStaticParams() {
  return listLabExperimentIds().map((id) => ({ id }));
}

export default async function LabDetailPage({ params }: Props) {
  const { id } = await params;

  const experiment = getLabExperimentById(id);
  if (!experiment) {
    notFound();
  }

  return <LabDetailContent experiment={experiment} />;
}
