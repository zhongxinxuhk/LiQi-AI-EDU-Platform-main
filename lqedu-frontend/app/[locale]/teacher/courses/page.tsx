import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import {
  BookOpen,
  Plus,
  Search,
  Users,
  FlaskConical,
  MoreHorizontal,
  Eye,
  Edit,
  Archive,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Props = { params: Promise<{ locale: string }> };

export default async function TeacherCoursesPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <CoursesContent />;
}

const COURSES = [
  { id: "1", title: "深度学习原理与实践", students: 68, experiments: 6, chapters: 12, status: "published", updatedAt: "2024-06-20" },
  { id: "2", title: "Python 机器学习", students: 56, experiments: 5, chapters: 10, status: "published", updatedAt: "2024-06-18" },
  { id: "3", title: "大语言模型应用开发", students: 42, experiments: 4, chapters: 8, status: "published", updatedAt: "2024-06-15" },
  { id: "4", title: "计算机视觉基础", students: 38, experiments: 3, chapters: 9, status: "draft", updatedAt: "2024-06-10" },
  { id: "5", title: "自然语言处理", students: 0, experiments: 0, chapters: 0, status: "draft", updatedAt: "2024-06-08" },
  { id: "6", title: "AI Agent 工程实训", students: 0, experiments: 0, chapters: 0, status: "archived", updatedAt: "2024-05-20" },
];

function CoursesContent() {
  const t = useTranslations("Teacher.courses");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* 顶部操作栏 */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2">
          <Plus className="size-4" />
          {t("createCourse")}
        </Button>
      </div>

      {/* 搜索与筛选 */}
      <div className="flex gap-3">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder={t("searchPlaceholder")} className="h-9 pl-9" />
        </div>
        <Button variant="outline" size="sm">{t("filter.all")}</Button>
        <Button variant="ghost" size="sm">{t("filter.published")}</Button>
        <Button variant="ghost" size="sm">{t("filter.draft")}</Button>
      </div>

      {/* 课程列表 */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {COURSES.map((course) => (
          <Card key={course.id} className="group cursor-pointer transition-shadow hover:shadow-md">
            <CardContent className="p-5">
              <div className="flex items-start justify-between">
                <div className="flex size-10 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
                  <BookOpen className="size-5 text-blue-600 dark:text-blue-400" />
                </div>
                <Badge
                  variant={course.status === "published" ? "default" : course.status === "draft" ? "secondary" : "outline"}
                  className="text-[10px]"
                >
                  {course.status === "published" ? t("status.published") : course.status === "draft" ? t("status.draft") : t("status.archived")}
                </Badge>
              </div>
              <h3 className="mt-3 text-sm font-semibold line-clamp-1">{course.title}</h3>
              <div className="mt-2 flex items-center gap-3 text-xs text-muted-foreground">
                <span className="flex items-center gap-1"><Users className="size-3" /> {course.students} 人</span>
                <span className="flex items-center gap-1"><FlaskConical className="size-3" /> {course.experiments} 个</span>
                <span>{course.chapters} 章</span>
              </div>
              <div className="mt-3 flex items-center justify-between border-t pt-3">
                <span className="text-xs text-muted-foreground">{t("updatedAt")} {course.updatedAt}</span>
                <div className="flex gap-1">
                  <Button variant="ghost" size="icon" className="size-7"><Eye className="size-3.5" /></Button>
                  <Button variant="ghost" size="icon" className="size-7"><Edit className="size-3.5" /></Button>
                </div>
              </div>
            </CardContent>
          </Card>
        ))}
      </div>
    </div>
  );
}
