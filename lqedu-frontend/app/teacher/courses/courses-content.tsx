"use client";

import { useCallback, useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import {
  BookOpen,
  Search,
  Users,
  Eye,
  Edit,
  Link2,
  X,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import CurriculumManager from "./curriculum-manager";

interface TeacherCourse {
  id: string;
  code?: string | null;
  name: string;
  description?: string | null;
  status: string;
  teacherCount: number;
  classCount: number;
  studentCount: number;
  updatedAt?: string | null;
  teachers?: { userId: string; name: string; roleLabel?: string | null; status: string }[];
  classes?: { classId: string; status: string }[];
}

type PanelMode = "edit" | "manage" | null;

const EMPTY_FORM = { code: "", name: "", description: "" };

function parseUuidList(value: string) {
  return value
    .split(/[\s,;，；]+/)
    .map((item) => item.trim())
    .filter(Boolean);
}

export default function TeacherCoursesContent() {
  const t = useTranslations("Teacher.courses");
  const [courses, setCourses] = useState<TeacherCourse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [panelMode, setPanelMode] = useState<PanelMode>(null);
  const [selectedCourse, setSelectedCourse] = useState<TeacherCourse | null>(null);
  const [form, setForm] = useState(EMPTY_FORM);
  const [classText, setClassText] = useState("");
  const [actionId, setActionId] = useState<string | null>(null);

  const loadCourses = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/teacher/courses", {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取课程列表失败。");
      }
      setCourses(Array.isArray(body) ? body : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取课程列表失败。");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadCourses();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadCourses]);

  const filteredCourses = courses.filter((course) =>
    course.name.toLowerCase().includes(searchQuery.toLowerCase())
  );

  function openEditPanel(item: TeacherCourse) {
    setPanelMode("edit");
    setSelectedCourse(item);
    setForm({ code: item.code ?? "", name: item.name, description: item.description ?? "" });
    setError("");
    setSuccess("");
  }

  async function openManagePanel(item: TeacherCourse) {
    setPanelMode("manage");
    setSelectedCourse(item);
    setClassText("");
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/courses/${item.id}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取课程详情失败。");
      }
      setSelectedCourse(body);
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取课程详情失败。");
    }
  }

  function closePanel() {
    setPanelMode(null);
    setSelectedCourse(null);
  }

  async function submitEdit() {
    if (!selectedCourse) return;
    setActionId(selectedCourse.id);
    setError("");
    setSuccess("");
    try {
      const payload = {
        code: form.code.trim() || null,
        name: form.name.trim(),
        description: form.description.trim() || null,
      };
      const response = await fetch(`/api/teacher/courses/${selectedCourse.id}`, {
        method: "PUT",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存课程失败。");
      }
      setSuccess("课程已更新。");
      closePanel();
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存课程失败。");
    } finally {
      setActionId(null);
    }
  }

  async function submitBindClasses() {
    if (!selectedCourse) return;
    setActionId(selectedCourse.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/courses/${selectedCourse.id}/classes`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ classIds: parseUuidList(classText) }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "绑定班级失败。");
      }
      setSuccess("课程班级已绑定。");
      setClassText("");
      await openManagePanel(selectedCourse);
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "绑定班级失败。");
    } finally {
      setActionId(null);
    }
  }

  async function unbindClass(courseId: string, classId: string) {
    setActionId(courseId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/courses/${courseId}/classes/${classId}`, {
        method: "DELETE",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "解绑班级失败。");
      }
      setSuccess("已解绑班级。");
      setSelectedCourse(body);
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "解绑班级失败。");
    } finally {
      setActionId(null);
    }
  }

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* 顶部操作栏 */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
      </div>

      {/* 搜索 */}
      <div className="relative">
        <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
        <Input
          placeholder={t("searchPlaceholder")}
          className="h-9 pl-9"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
        />
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {panelMode === "edit" && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold">编辑课程：{selectedCourse?.name}</h2>
                <p className="text-xs text-muted-foreground">修改课程基础信息。</p>
              </div>
              <Button variant="ghost" onClick={closePanel}>关闭</Button>
            </div>
            <div className="grid gap-3 md:grid-cols-3">
              <Field label="课程编码" value={form.code} onChange={(value) => setForm((f) => ({ ...f, code: value }))} />
              <Field label="课程名称" value={form.name} onChange={(value) => setForm((f) => ({ ...f, name: value }))} required />
              <Field label="课程描述" value={form.description} onChange={(value) => setForm((f) => ({ ...f, description: value }))} />
            </div>
            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={closePanel}>取消</Button>
              <Button onClick={() => void submitEdit()} disabled={actionId !== null}>保存课程</Button>
            </div>
          </CardContent>
        </Card>
      )}

      {panelMode === "manage" && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold">课程管理：{selectedCourse?.name}</h2>
                <p className="text-xs text-muted-foreground">查看已绑定教师与班级，添加班级请粘贴班级 UUID。</p>
              </div>
              <Button variant="ghost" onClick={closePanel}>关闭</Button>
            </div>

            <div>
              <p className="mb-2 text-xs font-medium text-muted-foreground">课程教师</p>
              <div className="flex flex-wrap gap-2">
                {(selectedCourse?.teachers ?? []).map((teacher) => (
                  <Badge key={teacher.userId} variant="secondary" className="gap-1">
                    <Users className="size-3" /> {teacher.name}
                  </Badge>
                ))}
                {(selectedCourse?.teachers ?? []).length === 0 && (
                  <span className="text-sm text-muted-foreground">暂无教师，请联系管理员分配。</span>
                )}
              </div>
            </div>

            <div>
              <p className="mb-2 text-xs font-medium text-muted-foreground">已绑定班级</p>
              <div className="flex flex-wrap gap-2">
                {(selectedCourse?.classes ?? []).map((relation) => (
                  <Badge key={relation.classId} variant="outline" className="gap-1">
                    <Link2 className="size-3" />
                    <span className="max-w-64 truncate font-mono text-[11px]" title={relation.classId}>
                      {relation.classId}
                    </span>
                    <button
                      type="button"
                      className="ml-1 rounded-sm hover:text-destructive"
                      onClick={() => void unbindClass(selectedCourse!.id, relation.classId)}
                      title="解绑班级"
                    >
                      <X className="size-3" />
                    </button>
                  </Badge>
                ))}
                {(selectedCourse?.classes ?? []).length === 0 && (
                  <span className="text-sm text-muted-foreground">暂无绑定班级。</span>
                )}
              </div>
            </div>

            <label className="block space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">班级 UUID 列表</span>
              <textarea
                value={classText}
                onChange={(event) => setClassText(event.target.value)}
                className="min-h-20 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                placeholder="00000000-0000-0000-0000-000000000001"
              />
            </label>

            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={closePanel}>关闭</Button>
              <Button onClick={() => void submitBindClasses()} disabled={actionId !== null}>绑定班级</Button>
            </div>

            <div className="border-t pt-4">
              <CurriculumManager courseId={selectedCourse?.id ?? ""} />
            </div>
          </CardContent>
        </Card>
      )}

      {/* 课程列表 */}
      {loading ? (
        <p className="py-10 text-center text-sm text-muted-foreground">加载中...</p>
      ) : filteredCourses.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <BookOpen className="mb-3 size-10 opacity-40" />
          <p className="text-sm">暂无课程，请联系管理员创建课程并分配给您。</p>
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {filteredCourses.map((course) => (
            <Card key={course.id} className="group transition-shadow hover:shadow-md">
              <CardContent className="p-5">
                <div className="flex items-start justify-between">
                  <div className="flex size-10 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
                    <BookOpen className="size-5 text-blue-600 dark:text-blue-400" />
                  </div>
                  <Badge
                    variant={course.status === "ACTIVE" ? "default" : "secondary"}
                    className="text-[10px]"
                  >
                    {course.status === "ACTIVE" ? t("status.published") : t("status.archived")}
                  </Badge>
                </div>
                <h3 className="mt-3 text-sm font-semibold line-clamp-1">{course.name}</h3>
                <p className="mt-1 line-clamp-2 min-h-8 text-xs text-muted-foreground">
                  {course.description || "暂无课程描述"}
                </p>
                <div className="mt-2 flex items-center gap-3 text-xs text-muted-foreground">
                  <span className="flex items-center gap-1"><Users className="size-3" /> {course.studentCount} 人</span>
                  <span className="flex items-center gap-1"><Link2 className="size-3" /> {course.classCount} 个班</span>
                </div>
                <div className="mt-3 flex items-center justify-between border-t pt-3">
                  <span className="text-xs font-mono text-muted-foreground">{course.code ?? course.id}</span>
                  <div className="flex gap-1">
                    <Button variant="ghost" size="icon" className="size-7" onClick={() => void openManagePanel(course)}>
                      <Eye className="size-3.5" />
                    </Button>
                    <Button variant="ghost" size="icon" className="size-7" onClick={() => openEditPanel(course)}>
                      <Edit className="size-3.5" />
                    </Button>
                  </div>
                </div>
              </CardContent>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
}

function Field({
  label,
  value,
  onChange,
  required = false,
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  required?: boolean;
}) {
  return (
    <label className="space-y-1.5">
      <span className="text-xs font-medium text-muted-foreground">
        {label}
        {required && <span className="text-red-600"> *</span>}
      </span>
      <Input value={value} onChange={(event) => onChange(event.target.value)} />
    </label>
  );
}