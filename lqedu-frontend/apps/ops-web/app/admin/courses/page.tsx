import { CourseCatalogBoard } from "@/components/courses/course-catalog-board";

export default async function AdminCoursesPage() {
  return (
    <CourseCatalogBoard
      role="admin"
      title="全校课程与教学班"
      subtitle="统一浏览已开课实验项目与教务班级运行情况"
    />
  );
}
