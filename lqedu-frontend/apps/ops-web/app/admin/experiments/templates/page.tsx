import { LabManagementBoard } from "@/components/labs/lab-management-board";

export default async function AdminExperimentTemplatesPage() {
  return (
    <LabManagementBoard
      title="实验模板库"
      subtitle="维护实验环境镜像模板、代码骨架与自动评测规则，供教师与学生快速拉起工作区"
      createLabel="新建模板"
    />
  );
}
