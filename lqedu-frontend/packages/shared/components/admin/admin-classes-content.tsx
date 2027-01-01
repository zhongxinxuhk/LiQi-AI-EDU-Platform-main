"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Archive, Edit, Filter, Plus, Search, UserPlus, Users } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";

type PanelMode = "create" | "edit" | "students" | "teachers" | null;

interface AcademicClass {
  id: string;
  schoolId?: string | null;
  departmentId?: string | null;
  majorId?: string | null;
  code?: string | null;
  name: string;
  classType: "TEACHING" | "ADMINISTRATIVE" | string;
  gradeYear?: number | null;
  joinCode?: string | null;
  joinEnabled?: boolean | null;
  joinMode?: "DIRECT" | "TEACHER_APPROVAL" | string | null;
  status: "ACTIVE" | "ARCHIVED" | string;
  studentCount: number;
  pendingStudentCount: number;
  teacherCount: number;
}

interface ClassPageResponse {
  items: AcademicClass[];
  total: number;
  page: number;
  pageSize: number;
}

interface ClassFormState {
  code: string;
  name: string;
  classType: string;
  gradeYear: string;
  joinEnabled: boolean;
  joinMode: string;
}

const EMPTY_FORM: ClassFormState = {
  code: "",
  name: "",
  classType: "TEACHING",
  gradeYear: "",
  joinEnabled: true,
  joinMode: "TEACHER_APPROVAL",
};

function parseClassPage(body: unknown, page: number, pageSize: number): ClassPageResponse {
  const response = body as Partial<ClassPageResponse>;
  return {
    items: Array.isArray(response.items) ? response.items : [],
    total: typeof response.total === "number" ? response.total : 0,
    page: typeof response.page === "number" ? response.page : page,
    pageSize: typeof response.pageSize === "number" ? response.pageSize : pageSize,
  };
}

function formFromClass(item: AcademicClass): ClassFormState {
  return {
    code: item.code ?? "",
    name: item.name,
    classType: item.classType || "TEACHING",
    gradeYear: item.gradeYear ? String(item.gradeYear) : "",
    joinEnabled: item.joinEnabled !== false,
    joinMode: item.joinMode || "TEACHER_APPROVAL",
  };
}

function parseUuidList(value: string) {
  return value
    .split(/[\s,;，；]+/)
    .map((item) => item.trim())
    .filter(Boolean);
}

export function AdminClassesContent() {
  const [classes, setClasses] = useState<AcademicClass[]>([]);
  const [query, setQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState("ACTIVE");
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [pageSize] = useState(20);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [panelMode, setPanelMode] = useState<PanelMode>(null);
  const [selectedClass, setSelectedClass] = useState<AcademicClass | null>(null);
  const [form, setForm] = useState<ClassFormState>(EMPTY_FORM);
  const [memberText, setMemberText] = useState("");
  const [actionId, setActionId] = useState<string | null>(null);

  const totalPages = Math.max(Math.ceil(total / pageSize), 1);
  const stats = useMemo(() => {
    return {
      total,
      active: classes.filter((item) => item.status === "ACTIVE").length,
      students: classes.reduce((sum, item) => sum + item.studentCount, 0),
      pending: classes.reduce((sum, item) => sum + item.pendingStudentCount, 0),
      teachers: classes.reduce((sum, item) => sum + item.teacherCount, 0),
    };
  }, [classes, total]);

  const loadClasses = useCallback(async () => {
    setLoading(true);
    setError("");
    const params = new URLSearchParams({
      page: String(page),
      pageSize: String(pageSize),
    });
    if (query.trim()) params.set("q", query.trim());
    if (statusFilter) params.set("status", statusFilter);

    try {
      const response = await fetch(`/api/admin/academic/classes?${params.toString()}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取班级列表失败。");
      }
      const pageResponse = parseClassPage(body, page, pageSize);
      setClasses(pageResponse.items);
      setTotal(pageResponse.total);
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取班级列表失败。");
    } finally {
      setLoading(false);
    }
  }, [page, pageSize, query, statusFilter]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadClasses();
    }, 150);
    return () => window.clearTimeout(timer);
  }, [loadClasses]);

  function patchForm(field: keyof ClassFormState, value: string) {
    setForm((current) => ({ ...current, [field]: value }));
  }

  function openCreatePanel() {
    setPanelMode("create");
    setSelectedClass(null);
    setForm(EMPTY_FORM);
    setMemberText("");
    setError("");
    setSuccess("");
  }

  function openEditPanel(item: AcademicClass) {
    setPanelMode("edit");
    setSelectedClass(item);
    setForm(formFromClass(item));
    setMemberText("");
    setError("");
    setSuccess("");
  }

  function openMemberPanel(item: AcademicClass, mode: "students" | "teachers") {
    setPanelMode(mode);
    setSelectedClass(item);
    setMemberText("");
    setError("");
    setSuccess("");
  }

  async function submitClass() {
    setActionId(panelMode === "create" ? "create" : selectedClass?.id ?? null);
    setError("");
    setSuccess("");
    try {
      const payload = {
        code: form.code.trim() || null,
        name: form.name.trim(),
        classType: form.classType,
        gradeYear: form.gradeYear ? Number(form.gradeYear) : null,
        joinEnabled: form.joinEnabled,
        joinMode: form.joinMode,
      };
      const response = await fetch(panelMode === "create" ? "/api/admin/academic/classes" : `/api/admin/academic/classes/${selectedClass?.id}`, {
        method: panelMode === "create" ? "POST" : "PUT",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存班级失败。");
      }
      setSuccess(panelMode === "create" ? "班级已创建。" : "班级已更新。");
      setPanelMode(null);
      await loadClasses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存班级失败。");
    } finally {
      setActionId(null);
    }
  }

  async function submitMembers() {
    if (!selectedClass || (panelMode !== "students" && panelMode !== "teachers")) return;
    const userIds = parseUuidList(memberText);
    setActionId(selectedClass.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/academic/classes/${selectedClass.id}/${panelMode}`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ userIds }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存班级成员失败。");
      }
      setSuccess(panelMode === "students" ? "学生邀请已发起，待学生确认。" : "班级教师已更新。");
      setPanelMode(null);
      await loadClasses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存班级成员失败。");
    } finally {
      setActionId(null);
    }
  }

  async function archiveClass(item: AcademicClass) {
    setActionId(item.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/academic/classes/${item.id}/archive`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "归档班级失败。");
      }
      setSuccess("班级已归档。");
      await loadClasses();
    } catch (err) {
      setError(err instanceof Error ? err.message : "归档班级失败。");
    } finally {
      setActionId(null);
    }
  }

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">班级管理</h1>
          <p className="text-sm text-muted-foreground">维护教学班、行政班及师生归属关系，为课程授权和学情管理提供基础数据。</p>
        </div>
        <Button className="gap-2" onClick={openCreatePanel}>
          <Plus className="size-4" /> 新增班级
        </Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: "班级总数", value: stats.total, color: "text-blue-600" },
          { label: "当前页有效班级", value: stats.active, color: "text-green-600" },
          { label: "当前页学生绑定", value: stats.students, color: "text-purple-600" },
          { label: "待确认/待审核", value: stats.pending, color: "text-orange-600" },
          { label: "当前页教师绑定", value: stats.teachers, color: "text-slate-600" },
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
            placeholder="搜索班级名称或编码"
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
        <Button variant="outline" size="sm" className="gap-1" onClick={() => void loadClasses()}>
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
                  {panelMode === "create" && "新增班级"}
                  {panelMode === "edit" && `编辑班级：${selectedClass?.name}`}
                  {panelMode === "students" && `邀请学生：${selectedClass?.name}`}
                  {panelMode === "teachers" && `分配教师：${selectedClass?.name}`}
                </h2>
                <p className="text-xs text-muted-foreground">邀请学生请先从用户管理中复制用户 UUID；学生确认后才算正式加入班级。</p>
              </div>
              <Button variant="ghost" onClick={() => setPanelMode(null)}>关闭</Button>
            </div>

            {(panelMode === "create" || panelMode === "edit") && (
              <div className="grid gap-3 md:grid-cols-4">
                <Field label="班级编码" value={form.code} onChange={(value) => patchForm("code", value)} />
                <Field label="班级名称" value={form.name} onChange={(value) => patchForm("name", value)} required />
                <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">班级类型</span>
                  <select
                    value={form.classType}
                    onChange={(event) => patchForm("classType", event.target.value)}
                    className="h-8 w-full rounded-lg border border-input bg-background px-2.5 text-sm"
                  >
                    <option value="TEACHING">教学班</option>
                    <option value="ADMINISTRATIVE">行政班</option>
                  </select>
                </label>
                <Field label="年级" value={form.gradeYear} onChange={(value) => patchForm("gradeYear", value)} type="number" />
                <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">编号加入</span>
                  <select
                    value={form.joinEnabled ? "true" : "false"}
                    onChange={(event) => setForm((current) => ({ ...current, joinEnabled: event.target.value === "true" }))}
                    className="h-8 w-full rounded-lg border border-input bg-background px-2.5 text-sm"
                  >
                    <option value="true">允许学生输入编号加入</option>
                    <option value="false">关闭编号加入</option>
                  </select>
                </label>
                <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">加入流程</span>
                  <select
                    value={form.joinMode}
                    onChange={(event) => patchForm("joinMode", event.target.value)}
                    className="h-8 w-full rounded-lg border border-input bg-background px-2.5 text-sm"
                  >
                    <option value="TEACHER_APPROVAL">学生申请后教师审核</option>
                    <option value="DIRECT">学生输入编号后直接加入</option>
                  </select>
                </label>
              </div>
            )}

            {(panelMode === "students" || panelMode === "teachers") && (
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">用户 UUID 列表</span>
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
                <Button onClick={() => void submitClass()} disabled={actionId !== null}>保存班级</Button>
              )}
              {(panelMode === "students" || panelMode === "teachers") && (
                <Button onClick={() => void submitMembers()} disabled={actionId !== null}>{panelMode === "students" ? "发送邀请" : "保存绑定"}</Button>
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
                  <th className="px-4 py-3">班级</th>
                  <th className="px-4 py-3">入班设置</th>
                  <th className="px-4 py-3">类型</th>
                  <th className="px-4 py-3">年级</th>
                  <th className="px-4 py-3">学生</th>
                  <th className="px-4 py-3">待处理</th>
                  <th className="px-4 py-3">教师</th>
                  <th className="px-4 py-3">状态</th>
                  <th className="px-4 py-3">操作</th>
                </tr>
              </thead>
              <tbody>
                {classes.map((item) => (
                  <tr key={item.id} className="border-b transition-colors hover:bg-accent/50">
                    <td className="px-4 py-3">
                      <p className="text-sm font-medium">{item.name}</p>
                      <p className="mt-1 text-xs font-mono text-muted-foreground">{item.code || item.id}</p>
                    </td>
                    <td className="px-4 py-3 text-xs text-muted-foreground">
                      <p>编号：<span className="font-mono text-foreground">{item.joinCode ?? item.code ?? "-"}</span></p>
                      <p>{item.joinEnabled === false ? "已关闭编号加入" : item.joinMode === "DIRECT" ? "直接加入" : "教师审核"}</p>
                    </td>
                    <td className="px-4 py-3 text-sm">{item.classType === "ADMINISTRATIVE" ? "行政班" : "教学班"}</td>
                    <td className="px-4 py-3 text-sm text-muted-foreground">{item.gradeYear ?? "-"}</td>
                    <td className="px-4 py-3">
                      <Badge variant="outline" className="gap-1 text-[11px]">
                        <Users className="size-3" /> {item.studentCount}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <Badge variant="secondary" className="gap-1 text-[11px]">
                        {item.pendingStudentCount}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <Badge variant="secondary" className="gap-1 text-[11px]">
                        <UserPlus className="size-3" /> {item.teacherCount}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <Badge variant={item.status === "ACTIVE" ? "default" : "secondary"} className="text-[11px]">
                        {item.status === "ACTIVE" ? "有效" : "已归档"}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex gap-1">
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openEditPanel(item)} title="编辑班级">
                          <Edit className="size-3.5" />
                        </Button>
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openMemberPanel(item, "students")} title="邀请学生">
                          <Users className="size-3.5" />
                        </Button>
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openMemberPanel(item, "teachers")} title="分配教师">
                          <UserPlus className="size-3.5" />
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          className="size-7 text-destructive"
                          disabled={item.status !== "ACTIVE" || actionId === item.id}
                          onClick={() => void archiveClass(item)}
                          title="归档班级"
                        >
                          <Archive className="size-3.5" />
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
                {!loading && classes.length === 0 && (
                  <tr>
                    <td colSpan={9} className="px-4 py-8 text-center text-sm text-muted-foreground">暂无班级数据</td>
                  </tr>
                )}
                {loading && (
                  <tr>
                    <td colSpan={9} className="px-4 py-8 text-center text-sm text-muted-foreground">加载中...</td>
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
  type = "text",
  required = false,
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  type?: string;
  required?: boolean;
}) {
  return (
    <label className="space-y-1.5">
      <span className="text-xs font-medium text-muted-foreground">
        {label}
        {required && <span className="text-red-600"> *</span>}
      </span>
      <Input type={type} value={value} onChange={(event) => onChange(event.target.value)} />
    </label>
  );
}
