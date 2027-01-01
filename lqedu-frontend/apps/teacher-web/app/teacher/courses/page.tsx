import { CourseCatalogBoard } from "@/components/courses/course-catalog-board";

export default async function TeacherCoursesPage() {
  return (
    <CourseCatalogBoard
      role="teacher"
      title="我的课程与教学班"
      subtitle="实时聚合实验课程目录与教务班级成员规模"
    />
  );
}
