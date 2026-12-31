import { CourseCatalogBoard } from "@/components/courses/course-catalog-board";

export default async function AdminCourseTemplatesPage() {
  return (
    <CourseCatalogBoard
      role="admin"
      title="课程模板与实验体系"
      subtitle="按课程编码聚合已配置实验模板与教学班，支持一键前往模板库增删改查"
    />
  );
}
