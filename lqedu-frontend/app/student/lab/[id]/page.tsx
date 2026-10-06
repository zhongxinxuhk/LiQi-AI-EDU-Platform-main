import LabDetailContent from "./lab-detail-content";

export default async function LabDetailPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <LabDetailContent labId={id} />;
}
