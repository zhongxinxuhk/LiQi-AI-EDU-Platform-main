"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Archive, Edit, Filter, Plus, Search, Link2, UserPlus, Users } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";

type PanelMode = "create" | "edit" | "teachers" | "classes" | null;

interface AdminCourse {
  id: string;
  schoolId?: string | null;
  code?: string | null;
  name: string;
  description?: string | null;
  status: string;
  teacherCount: number;
  classCount: number;
  studentCount: number;
  teachers?: { userId: string; name: string; roleLabel?: string | null; status: string }[];
  classes?: { classId: string; status: string }[];
}

interface CoursePageResponse {
  items: AdminCourse[];
  total: number;
  page: number;
  pageSize: number;
}

interface CourseFormState {
  code: string;
  name: string;
  description: string;
}

const EMPTY_FORM: CourseFormState = { code: "", name: "", description: "" };

function parseCoursePage(body: unknown, page: number, pageSize: number): CoursePageResponse {
  const response = body as Partial<CoursePageResponse>;
  return {
    items: Array.isArray(response.items) ? response.items : [],
    total: typeof response.total === "number" ? response.total : 0,
    page: typeof response.page === "number" ? response.page : page,
    pageSize: typeof response.pageSize === "number" ? response.pageSize : pageSize,
  };
}

function parseUuidList(value: string) {
  return value
    .split(/[\s,;，；]+/)
    .map((item) => item.trim())
    .filter(Boolean);
}

export function AdminCoursesContent() {
  const [courses, setCourses] = useState<AdminCourse[]>([]);
  const [query, setQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [pageSize] = useState(20);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [panelMode, setPanelMode] = useState<PanelMode>(null);
  const [selectedCourse, setSelectedCourse] = useState<AdminCourse | null>(null);
  const [form, setForm] = useState<CourseFormState>(EMPTY_FORM);
  const [memberText, setMemberText] = useState("");
  const [actionId, setActionId] = useState<string | null>(null);

  const totalPages = Math.max(Math.ceil(total / pageSize), 1);
  const stats = useMemo(
    () => ({
      total,
      teachers: courses.reduce((sum, item) => sum + item.teacherCount, 0),
      classes: courses.reduce((sum, item) => sum + item.classCount, 0),
      students: courses.reduce((sum, item) => sum + item.studentCount, 0),
    }),
    [courses, total]
  );

  const loadCourses = useCallback(async () => {
    setLoading(true);
    setError("");
    const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) });
    if (query.trim()) params.set("q", query.trim());
    if (statusFilter) params.set("status", statusFilter);
    try {
      const response = await fetch(`/api/admin/courses?${params.toString()}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取课程列表失败。");
      }
      const pageResponse = parseCoursePage(body, page, pageSize);
      setCourses(pageResponse.items);
      setTotal(pageResponse.total);
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取课程列表失败。");
    } finally {
      setLoading(false);
    }
  }, [page, pageSize, query, statusFilter]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadCourses();
    }, 150);
    return () => window.clearTimeout(timer);
  }, [loadCourses]);

  function patchForm(field: keyof CourseFormState, value: string) {
    setForm((current) => ({ ...current, [field]: value }));
  }

  function openCreatePanel() {
    setPanelMode("create");
    setSelectedCourse(null);
    setForm(EMPTY_FORM);
    setMemberText("");
    setError("");
    setSuccess("");
  }

  function openEditPanel(item: AdminCourse) {
    setPanelMode("edit");
    setSelectedCourse(item);
    setForm({ code: item.code ?? "", name: item.name, description: item.description ?? "" });
    setMemberText("");
    setError("");
    setSuccess("");
  }

  function openRelationPanel(item: AdminCourse, mode: "teachers" | "classes") {
    setPanelMode(mode);
    setSelectedCourse(item);
    setMemberText("");
    setError("");
    setSuccess("");
  }

  async function submitCourse() {
    setActionId(panelMode === "create" ? "create" : selectedCourse?.id ?? null);
    setError("");
    setSuccess("");
    try {
      const payload = {
        code: form.code.trim() || null,
        name: form.name.trim(),
        description: form.description.trim() || null,
        ...(panelMode === "create"
          ? {
              teacherIds: parseUuidList(memberText),
              classIds: [],
            }
          : {}),
      };
      const response = await fetch(
        panelMode === "create" ? "/api/admin/courses" : `/api/admin/courses/${selectedCourse?.id}`,
        {
          method: panelMode === "create" ? "POST" : "PUT",
          credentials: "include",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload),
        }
      );
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存课程失败。");
      }
      setSuccess(panelMode === "create" ? "课程已创建。" : "课程已更新。");
      setPanelMode(null);
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存课程失败。");
    } finally {
      setActionId(null);
    }
  }

  async function submitRelation() {
    if (!selectedCourse || (panelMode !== "teachers" && panelMode !== "classes")) return;
    const ids = parseUuidList(memberText);
    setActionId(selectedCourse.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(
        `/api/admin/courses/${selectedCourse.id}/${panelMode}`,
        {
          method: "POST",
          credentials: "include",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(
            panelMode === "teachers" ? { userIds: ids } : { classIds: ids }
          ),
        }
      );
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存课程关系失败。");
      }
      setSuccess(panelMode === "teachers" ? "课程教师已更新。" : "课程班级已绑定。");
      setPanelMode(null);
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存课程关系失败。");
    } finally {
      setActionId(null);
    }
  }

  async function archiveCourse(item: AdminCourse) {
    setActionId(item.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/courses/${item.id}/archive`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "归档课程失败。");
      }
      setSuccess("课程已归档。");
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "归档课程失败。");
    } finally {
      setActionId(null);
    }
  }

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">课程管理</h1>
          <p className="text-sm text-muted-foreground">
            创建课程并绑定教师与班级，学生通过所属班级自动获得课程授权。
          </p>
        </div>
        <Button className="gap-2" onClick={openCreatePanel}>
          <Plus className="size-4" /> 新增课程
        </Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: "课程总数", value: stats.total, color: "text-blue-600" },
          { label: "当前页教师绑定", value: stats.teachers, color: "text-purple-600" },
          { label: "当前页班级绑定", value: stats.classes, color: "text-green-600" },
          { label: "当前页学生覆盖", value: stats.students, color: "text-slate-600" },
        ].map((stat) => (
          <Card key={stat.label}>
            <CardContent className="p-4 text-center">
              <p className={`text-2xl font-bold ${stat.color}`}>{loading ? "-" : stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      <div className="grid gap-3 lg:grid-cols-[1fr_160px_auto]">
        <div className="relative">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={query}
            onChange={(event) => {
              setPage(1);
              setQuery(event.target.value);
            }}
            placeholder="搜索课程名称或编码"
            className="h-9 pl-9"
          />
        </div>
        <select
          value={statusFilter}
          onChange={(event) => {
            setPage(1);
            setStatusFilter(event.target.value);
          }}
          className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
        >
          <option value="">全部状态</option>
          <option value="ACTIVE">有效</option>
          <option value="ARCHIVED">已归档</option>
        </select>
        <Button variant="outline" size="sm" className="gap-1" onClick={() => void loadCourses()}>
          <Filter className="size-3" /> 筛选
        </Button>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {panelMode && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold">
                  {panelMode === "create" && "新增课程"}
                  {panelMode === "edit" && `编辑课程：${selectedCourse?.name}`}
                  {panelMode === "teachers" && `分配教师：${selectedCourse?.name}`}
                  {panelMode === "classes" && `绑定班级：${selectedCourse?.name}`}
                </h2>
                <p className="text-xs text-muted-foreground">
                  {panelMode === "create" && "教师 UUID 文本框可留空；课程创建后可在列表中继续绑定教师与班级。"}
                  {panelMode === "edit" && "修改课程基础信息。"}
                  {(panelMode === "teachers" || panelMode === "classes") && "请从用户/班级管理中复制 UUID 后粘贴于此，支持多个（空格、逗号或分号分隔）。"}
                </p>
              </div>
              <Button variant="ghost" onClick={() => setPanelMode(null)}>关闭</Button>
            </div>

            {(panelMode === "create" || panelMode === "edit") && (
              <div className="grid gap-3 md:grid-cols-3">
                <Field label="课程编码" value={form.code} onChange={(value) => patchForm("code", value)} />
                <Field label="课程名称" value={form.name} onChange={(value) => patchForm("name", value)} required />
                <Field label="课程描述" value={form.description} onChange={(value) => patchForm("description", value)} />
              </div>
            )}

            {panelMode === "create" && (
              <label className="space-y-1.5 block">
                <span className="text-xs font-medium text-muted-foreground">教师 UUID 列表</span>
                <textarea
                  value={memberText}
                  onChange={(event) => setMemberText(event.target.value)}
                  className="min-h-20 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                  placeholder="00000000-0000-0000-0000-000000000001"
                />
              </label>
            )}

            {(panelMode === "teachers" || panelMode === "classes") && (
              <label className="space-y-1.5 block">
                <span className="text-xs font-medium text-muted-foreground">
                  {panelMode === "teachers" ? "教师" : "班级"} UUID 列表
                </span>
                <textarea
                  value={memberText}
                  onChange={(event) => setMemberText(event.target.value)}
                  className="min-h-28 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                  placeholder="00000000-0000-0000-0000-000000000001"
                />
              </label>
            )}

            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => setPanelMode(null)}>取消</Button>
              {(panelMode === "create" || panelMode === "edit") && (
                <Button onClick={() => void submitCourse()} disabled={actionId !== null}>保存课程</Button>
              )}
              {(panelMode === "teachers" || panelMode === "classes") && (
                <Button onClick={() => void submitRelation()} disabled={actionId !== null}>保存绑定</Button>
              )}
            </div>
          </CardContent>
        </Card>
      )}

      <Card>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full">
              <thead>
                <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                  <th className="px-4 py-3">课程</th>
                  <th className="px-4 py-3">描述</th>
                  <th className="px-4 py-3">教师</th>
                  <th className="px-4 py-3">班级</th>
                  <th className="px-4 py-3">学生</th>
                  <th className="px-4 py-3">状态</th>
                  <th className="px-4 py-3">操作</th>
                </tr>
              </thead>
              <tbody>
                {courses.map((item) => (
                  <tr key={item.id} className="border-b transition-colors hover:bg-accent/50">
                    <td className="px-4 py-3">
                      <p className="text-sm font-medium">{item.name}</p>
                      <p className="mt-1 text-xs font-mono text-muted-foreground">{item.code || item.id}</p>
                    </td>
                    <td className="px-4 py-3 max-w-56 truncate text-xs text-muted-foreground" title={item.description ?? ""}>
                      {item.description || "-"}
                    </td>
                    <td className="px-4 py-3">
                      <Badge variant="secondary" className="gap-1 text-[11px]">
                        <UserPlus className="size-3" /> {item.teacherCount}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <Badge variant="secondary" className="gap-1 text-[11px]">
                        <Link2 className="size-3" /> {item.classCount}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <Badge variant="outline" className="gap-1 text-[11px]">
                        <Users className="size-3" /> {item.studentCount}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <Badge variant={item.status === "ACTIVE" ? "default" : "secondary"} className="text-[11px]">
                        {item.status === "ACTIVE" ? "有效" : "已归档"}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex gap-1">
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openEditPanel(item)} title="编辑课程">
                          <Edit className="size-3.5" />
                        </Button>
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openRelationPanel(item, "teachers")} title="分配教师">
                          <UserPlus className="size-3.5" />
                        </Button>
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openRelationPanel(item, "classes")} title="绑定班级">
                          <Link2 className="size-3.5" />
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          className="size-7 text-destructive"
                          disabled={item.status !== "ACTIVE" || actionId === item.id}
                          onClick={() => void archiveCourse(item)}
                          title="归档课程"
                        >
                          <Archive className="size-3.5" />
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
                {!loading && courses.length === 0 && (
                  <tr>
                    <td colSpan={7} className="px-4 py-8 text-center text-sm text-muted-foreground">暂无课程数据</td>
                  </tr>
                )}
                {loading && (
                  <tr>
                    <td colSpan={7} className="px-4 py-8 text-center text-sm text-muted-foreground">加载中...</td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <div className="flex flex-col gap-3 border-t px-4 py-3 text-sm text-muted-foreground sm:flex-row sm:items-center sm:justify-between">
            <span>共 {total} 条，当前第 {page} / {totalPages} 页</span>
            <div className="flex gap-2">
              <Button variant="outline" size="sm" disabled={page <= 1 || loading} onClick={() => setPage((current) => Math.max(current - 1, 1))}>
                上一页
              </Button>
              <Button variant="outline" size="sm" disabled={page >= totalPages || loading} onClick={() => setPage((current) => current + 1)}>
                下一页
              </Button>
            </div>
          </div>
        </CardContent>
      </Card>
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