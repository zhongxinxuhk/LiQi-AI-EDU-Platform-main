import { LabManagementBoard } from "@/components/labs/lab-management-board";

export default async function AdminExperimentsPage() {
  return (
    <LabManagementBoard
      title="全局实验管理"
      subtitle="统一治理全校实验模板、资源配额、评测用例及运行提交统计"
      createLabel="新建实验"
    />
  );
}
