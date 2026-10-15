"use client";
import { SelectField, TextareaField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useMemo, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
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
  const t = getTranslations("Admin.courses");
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
        throw new Error(body.message ?? t("loadFailed"));
      }
      const pageResponse = parseCoursePage(body, page, pageSize);
      setCourses(pageResponse.items);
      setTotal(pageResponse.total);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [page, pageSize, query, statusFilter, t]);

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
        throw new Error(body.message ?? t("saveFailed"));
      }
      setSuccess(t(panelMode === "create" ? "created" : "updated"));
      setPanelMode(null);
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("saveFailed"));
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
        throw new Error(body.message ?? t("saveRelationFailed"));
      }
      setSuccess(t(panelMode === "teachers" ? "teachersUpdated" : "classesBound"));
      setPanelMode(null);
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("saveRelationFailed"));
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
        throw new Error(body.message ?? t("archiveFailed"));
      }
      setSuccess(t("archived"));
      await loadCourses();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("archiveFailed"));
    } finally {
      setActionId(null);
    }
  }

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2" onClick={openCreatePanel}>
          <Plus className="size-4" /> {t("createCourse")}
        </Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: t("statTotal"), value: stats.total, color: "text-blue-600" },
          { label: t("statTeachers"), value: stats.teachers, color: "text-purple-600" },
          { label: t("statClasses"), value: stats.classes, color: "text-green-600" },
          { label: t("statStudents"), value: stats.students, color: "text-slate-600" },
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
            placeholder={t("searchPlaceholder")}
            className="h-9 pl-9"
          />
        </div>
        <SelectField
          value={statusFilter}
          onChange={(event) => {
            setPage(1);
            setStatusFilter(event.target.value);
          }}
          className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
        >
          <option value="">{t("allStatuses")}</option>
          <option value="ACTIVE">{t("statusActive")}</option>
          <option value="ARCHIVED">{t("statusArchived")}</option>
        </SelectField>
        <Button variant="outline" size="sm" className="gap-1" onClick={() => void loadCourses()}>
          <Filter className="size-3" /> {t("filter")}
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
                  {panelMode === "create" && t("createCourse")}
                  {panelMode === "edit" && t("editTitle", { name: selectedCourse?.name ?? "" })}
                  {panelMode === "teachers" && t("assignTeachersTitle", { name: selectedCourse?.name ?? "" })}
                  {panelMode === "classes" && t("bindClassesTitle", { name: selectedCourse?.name ?? "" })}
                </h2>
                <p className="text-xs text-muted-foreground">
                  {panelMode === "create" && t("hintCreate")}
                  {panelMode === "edit" && t("hintEdit")}
                  {(panelMode === "teachers" || panelMode === "classes") && t("hintRelation")}
                </p>
              </div>
              <Button variant="ghost" onClick={() => setPanelMode(null)}>{t("close")}</Button>
            </div>

            {(panelMode === "create" || panelMode === "edit") && (
              <div className="grid gap-3 md:grid-cols-3">
                <Field label={t("fieldCode")} value={form.code} onChange={(value) => patchForm("code", value)} />
                <Field label={t("fieldName")} value={form.name} onChange={(value) => patchForm("name", value)} required />
                <Field label={t("fieldDescription")} value={form.description} onChange={(value) => patchForm("description", value)} />
              </div>
            )}

            {panelMode === "create" && (
              <label className="space-y-1.5 block">
                <span className="text-xs font-medium text-muted-foreground">{t("teacherUuidList")}</span>
                <TextareaField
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
                  {panelMode === "teachers" ? t("teacherUuidList") : t("classUuidList")}
                </span>
                <TextareaField
                  value={memberText}
                  onChange={(event) => setMemberText(event.target.value)}
                  className="min-h-28 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                  placeholder="00000000-0000-0000-0000-000000000001"
                />
              </label>
            )}

            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => setPanelMode(null)}>{t("cancel")}</Button>
              {(panelMode === "create" || panelMode === "edit") && (
                <Button onClick={() => void submitCourse()} disabled={actionId !== null}>{t("saveCourse")}</Button>
              )}
              {(panelMode === "teachers" || panelMode === "classes") && (
                <Button onClick={() => void submitRelation()} disabled={actionId !== null}>{t("saveBinding")}</Button>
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
                  <th className="px-4 py-3">{t("tableCourse")}</th>
                  <th className="px-4 py-3">{t("tableDescription")}</th>
                  <th className="px-4 py-3">{t("tableTeachers")}</th>
                  <th className="px-4 py-3">{t("tableClasses")}</th>
                  <th className="px-4 py-3">{t("tableStudents")}</th>
                  <th className="px-4 py-3">{t("tableStatus")}</th>
                  <th className="px-4 py-3">{t("tableActions")}</th>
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
                        {item.status === "ACTIVE" ? t("statusActive") : t("statusArchived")}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex gap-1">
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openEditPanel(item)} title={t("actionEdit")}>
                          <Edit className="size-3.5" />
                        </Button>
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openRelationPanel(item, "teachers")} title={t("actionAssignTeachers")}>
                          <UserPlus className="size-3.5" />
                        </Button>
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openRelationPanel(item, "classes")} title={t("actionBindClasses")}>
                          <Link2 className="size-3.5" />
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          className="size-7 text-destructive"
                          disabled={item.status !== "ACTIVE" || actionId === item.id}
                          onClick={() => void archiveCourse(item)}
                          title={t("actionArchive")}
                        >
                          <Archive className="size-3.5" />
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
                {!loading && courses.length === 0 && (
                  <tr>
                    <td colSpan={7} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("empty")}</td>
                  </tr>
                )}
                {loading && (
                  <tr>
                    <td colSpan={7} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("loading")}</td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <div className="flex flex-col gap-3 border-t px-4 py-3 text-sm text-muted-foreground sm:flex-row sm:items-center sm:justify-between">
            <span>{t("pagerSummary", { total, page, totalPages })}</span>
            <div className="flex gap-2">
              <Button variant="outline" size="sm" disabled={page <= 1 || loading} onClick={() => setPage((current) => Math.max(current - 1, 1))}>
                {t("prevPage")}
              </Button>
              <Button variant="outline" size="sm" disabled={page >= totalPages || loading} onClick={() => setPage((current) => current + 1)}>
                {t("nextPage")}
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
