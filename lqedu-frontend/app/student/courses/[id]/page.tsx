import CourseDetailContent from "./course-detail-content";

export default async function StudentCourseDetailPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <CourseDetailContent courseId={id} />;
}