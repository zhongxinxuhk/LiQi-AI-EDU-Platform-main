import { normalizeWorkbenchType } from "@/lib/student-labs";
import LabWorkspace from "./workspace-content";

type Props = {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ type?: string }>;
};

export default async function LabWorkspacePage({ params, searchParams }: Props) {
  const { id } = await params;
  const { type } = await searchParams;

  return <LabWorkspace labId={id} workbenchType={normalizeWorkbenchType(type)} />;
}
