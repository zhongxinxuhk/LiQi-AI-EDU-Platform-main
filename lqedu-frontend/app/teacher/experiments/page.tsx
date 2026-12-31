import { LabManagementBoard } from "@/components/labs/lab-management-board";

export default async function TeacherExperimentsPage() {
  return (
    <LabManagementBoard
      title="实验项目管理"
      subtitle="创建与维护实验模板、容器算力规格及自动评测用例，实时同步学生提交与平均分"
      createLabel="创建实验"
    />
  );
}
