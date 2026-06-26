import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import { BookOpen, Search, Plus, Eye, Edit, Archive, CheckCircle, Clock } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminCoursesPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <CoursesContent />;
}

const COURSES = [
  { id: "C001", title: "深度学习原理与实践", teacher: "王教授", students: 68, experiments: 6, status: "published", updatedAt: "2024-06-20" },
  { id: "C002", title: "Python 机器学习", teacher: "李教授", students: 56, experiments: 5, status: "published", updatedAt: "2024-06-18" },
  { id: "C003", title: "大语言模型应用开发", teacher: "张教授", students: 42, experiments: 4, status: "published", updatedAt: "2024-06-15" },
  { id: "C004", title: "计算机视觉基础", teacher: "刘老师", students: 38, experiments: 3, status: "draft", updatedAt: "2024-06-10" },
  { id: "C005", title: "AI Agent 工程实训", teacher: "赵老师", students: 0, experiments: 0, status: "pending", updatedAt: "2024-06-08" },
];

function CoursesContent() {
  const t = useTranslations("Admin.courses");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2">
          <Plus className="size-4" /> {t("createCourse")}
        </Button>
      </div>

      <div className="flex gap-3">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder={t("searchPlaceholder")} className="h-9 pl-9" />
        </div>
        <Button variant="outline" size="sm">{t("filterAll")}</Button>
        <Button variant="ghost" size="sm">{t("filterPublished")}</Button>
        <Button variant="ghost" size="sm">{t("filterPending")}</Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {COURSES.map((course) => (
          <Card key={course.id} className="group cursor-pointer transition-shadow hover:shadow-md">
            <CardContent className="p-5">
              <div className="flex items-start justify-between">
                <div className="flex size-10 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
                  <BookOpen className="size-5 text-blue-600 dark:text-blue-400" />
                </div>
                <Badge variant={course.status === "published" ? "default" : course.status === "draft" ? "secondary" : "outline"} className="text-[10px]">
                  {course.status === "published" ? t("statusPublished") : course.status === "draft" ? t("statusDraft") : t("statusPending")}
                </Badge>
              </div>
              <h3 className="mt-3 text-sm font-semibold line-clamp-1">{course.title}</h3>
              <p className="mt-1 text-xs text-muted-foreground">{t("teacher")}: {course.teacher}</p>
              <div className="mt-2 flex items-center gap-3 text-xs text-muted-foreground">
                <span>{course.students} {t("students")}</span>
                <span>{course.experiments} {t("experiments")}</span>
              </div>
              <div className="mt-3 flex items-center justify-between border-t pt-3">
                <span className="text-xs text-muted-foreground">{course.updatedAt}</span>
                <div className="flex gap-1">
                  <Button variant="ghost" size="icon" className="size-7"><Eye className="size-3.5" /></Button>
                  <Button variant="ghost" size="icon" className="size-7"><Edit className="size-3.5" /></Button>
                  {course.status === "pending" && (
                    <Button variant="ghost" size="icon" className="size-7 text-green-600"><CheckCircle className="size-3.5" /></Button>
                  )}
                </div>
              </div>
            </CardContent>
          </Card>
        ))}
      </div>
    </div>
  );
}
