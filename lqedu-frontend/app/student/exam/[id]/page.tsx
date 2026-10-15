import { ExamWorkspace } from "@/components/student/exam-workspace";
export default async function ExamPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <ExamWorkspace key={id} id={id} />;
}
