"use client";
import { SelectField, TextareaField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useMemo, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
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
  const t = getTranslations("Admin.classes");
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
        throw new Error(body.message ?? t("loadFailed"));
      }
      const pageResponse = parseClassPage(body, page, pageSize);
      setClasses(pageResponse.items);
      setTotal(pageResponse.total);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [page, pageSize, query, statusFilter, t]);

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
        throw new Error(body.message ?? t("saveFailed"));
      }
      setSuccess(t(panelMode === "create" ? "created" : "updated"));
      setPanelMode(null);
      await loadClasses();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("saveFailed"));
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
        throw new Error(body.message ?? t("saveMembersFailed"));
      }
      setSuccess(t(panelMode === "students" ? "studentsInvited" : "teachersUpdated"));
      setPanelMode(null);
      await loadClasses();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("saveMembersFailed"));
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
        throw new Error(body.message ?? t("archiveFailed"));
      }
      setSuccess(t("archived"));
      await loadClasses();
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
          <Plus className="size-4" /> {t("createClass")}
        </Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: t("statTotal"), value: stats.total, color: "text-blue-600" },
          { label: t("statActive"), value: stats.active, color: "text-green-600" },
          { label: t("statStudents"), value: stats.students, color: "text-purple-600" },
          { label: t("statPending"), value: stats.pending, color: "text-orange-600" },
          { label: t("statTeachers"), value: stats.teachers, color: "text-slate-600" },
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
        <Button variant="outline" size="sm" className="gap-1" onClick={() => void loadClasses()}>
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
                  {panelMode === "create" && t("createClass")}
                  {panelMode === "edit" && t("editTitle", { name: selectedClass?.name ?? "" })}
                  {panelMode === "students" && t("inviteStudentsTitle", { name: selectedClass?.name ?? "" })}
                  {panelMode === "teachers" && t("assignTeachersTitle", { name: selectedClass?.name ?? "" })}
                </h2>
                <p className="text-xs text-muted-foreground">{t("memberHint")}</p>
              </div>
              <Button variant="ghost" onClick={() => setPanelMode(null)}>{t("close")}</Button>
            </div>

            {(panelMode === "create" || panelMode === "edit") && (
              <div className="grid gap-3 md:grid-cols-4">
                <Field label={t("fieldCode")} value={form.code} onChange={(value) => patchForm("code", value)} />
                <Field label={t("fieldName")} value={form.name} onChange={(value) => patchForm("name", value)} required />
                <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">{t("fieldType")}</span>
                  <SelectField
                    value={form.classType}
                    onChange={(event) => patchForm("classType", event.target.value)}
                    className="h-8 w-full rounded-lg border border-input bg-background px-2.5 text-sm"
                  >
                    <option value="TEACHING">{t("typeTeaching")}</option>
                    <option value="ADMINISTRATIVE">{t("typeAdministrative")}</option>
                  </SelectField>
                </label>
                <Field label={t("fieldGrade")} value={form.gradeYear} onChange={(value) => patchForm("gradeYear", value)} type="number" />
                <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">{t("joinEnabledLabel")}</span>
                  <SelectField
                    value={form.joinEnabled ? "true" : "false"}
                    onChange={(event) => setForm((current) => ({ ...current, joinEnabled: event.target.value === "true" }))}
                    className="h-8 w-full rounded-lg border border-input bg-background px-2.5 text-sm"
                  >
                    <option value="true">{t("joinEnabledOn")}</option>
                    <option value="false">{t("joinEnabledOff")}</option>
                  </SelectField>
                </label>
                <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">{t("joinModeLabel")}</span>
                  <SelectField
                    value={form.joinMode}
                    onChange={(event) => patchForm("joinMode", event.target.value)}
                    className="h-8 w-full rounded-lg border border-input bg-background px-2.5 text-sm"
                  >
                    <option value="TEACHER_APPROVAL">{t("joinModeApproval")}</option>
                    <option value="DIRECT">{t("joinModeDirect")}</option>
                  </SelectField>
                </label>
              </div>
            )}

            {(panelMode === "students" || panelMode === "teachers") && (
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("memberListLabel")}</span>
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
                <Button onClick={() => void submitClass()} disabled={actionId !== null}>{t("saveClass")}</Button>
              )}
              {(panelMode === "students" || panelMode === "teachers") && (
                <Button onClick={() => void submitMembers()} disabled={actionId !== null}>{t(panelMode === "students" ? "sendInvite" : "saveBinding")}</Button>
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
                  <th className="px-4 py-3">{t("tableClass")}</th>
                  <th className="px-4 py-3">{t("tableJoin")}</th>
                  <th className="px-4 py-3">{t("tableType")}</th>
                  <th className="px-4 py-3">{t("tableGrade")}</th>
                  <th className="px-4 py-3">{t("tableStudents")}</th>
                  <th className="px-4 py-3">{t("tablePending")}</th>
                  <th className="px-4 py-3">{t("tableTeachers")}</th>
                  <th className="px-4 py-3">{t("tableStatus")}</th>
                  <th className="px-4 py-3">{t("tableActions")}</th>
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
                      <p>{t("joinCodePrefix")}<span className="font-mono text-foreground">{item.joinCode ?? item.code ?? "-"}</span></p>
                      <p>{item.joinEnabled === false ? t("joinClosed") : item.joinMode === "DIRECT" ? t("joinDirect") : t("joinApproval")}</p>
                    </td>
                    <td className="px-4 py-3 text-sm">{item.classType === "ADMINISTRATIVE" ? t("typeAdministrative") : t("typeTeaching")}</td>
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
                        {item.status === "ACTIVE" ? t("statusActive") : t("statusArchived")}
                      </Badge>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex gap-1">
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openEditPanel(item)} title={t("actionEdit")}>
                          <Edit className="size-3.5" />
                        </Button>
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openMemberPanel(item, "students")} title={t("actionInviteStudents")}>
                          <Users className="size-3.5" />
                        </Button>
                        <Button variant="ghost" size="icon" className="size-7" onClick={() => openMemberPanel(item, "teachers")} title={t("actionAssignTeachers")}>
                          <UserPlus className="size-3.5" />
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          className="size-7 text-destructive"
                          disabled={item.status !== "ACTIVE" || actionId === item.id}
                          onClick={() => void archiveClass(item)}
                          title={t("actionArchive")}
                        >
                          <Archive className="size-3.5" />
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
                {!loading && classes.length === 0 && (
                  <tr>
                    <td colSpan={9} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("empty")}</td>
                  </tr>
                )}
                {loading && (
                  <tr>
                    <td colSpan={9} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("loading")}</td>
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
