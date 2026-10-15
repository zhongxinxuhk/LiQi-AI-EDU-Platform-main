"use client";
import { SelectField, TextareaField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import {
  Search,
  Users,
  UserPlus,
  UserX,
  Check,
  X,
  GraduationCap,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface TeacherClass {
  id: string;
  code?: string | null;
  name: string;
  classType?: string | null;
  gradeYear?: number | null;
  status: string;
  studentCount: number;
  pendingStudentCount: number;
  teacherCount: number;
}

interface ClassStudent {
  studentId: string;
  username: string;
  displayNameZh?: string | null;
  identityNumber?: string | null;
  mobile?: string | null;
  accountStatus: string;
  membershipStatus: string;
  requestedAt?: string | null;
}

interface ClassStudentStats {
  memberCount: number;
  pendingCount: number;
  activeAccounts: number;
  frozenAccounts: number;
  neverLoggedIn: number;
}

const EMPTY_STATS: ClassStudentStats = {
  memberCount: 0,
  pendingCount: 0,
  activeAccounts: 0,
  frozenAccounts: 0,
  neverLoggedIn: 0,
};

const ACCOUNT_STATUS_KEYS: Record<string, string> = {
  ACTIVE: "classes.accountStatus.ACTIVE",
  FROZEN: "classes.accountStatus.FROZEN",
};

const MEMBERSHIP_STATUS_KEYS: Record<string, string> = {
  ACTIVE: "classes.membershipStatus.ACTIVE",
  INVITED_PENDING_STUDENT: "classes.membershipStatus.INVITED_PENDING_STUDENT",
  JOIN_PENDING_TEACHER: "classes.membershipStatus.JOIN_PENDING_TEACHER",
  REMOVED: "classes.membershipStatus.REMOVED",
};

function parseUuidList(value: string) {
  return value
    .split(/[\s,;，；]+/)
    .map((item) => item.trim())
    .filter(Boolean);
}

export default function TeacherClassesContent() {
  const t = getTranslations("Teacher");
  const [classes, setClasses] = useState<TeacherClass[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [searchQuery, setSearchQuery] = useState("");

  const [selectedClass, setSelectedClass] = useState<TeacherClass | null>(null);
  const [students, setStudents] = useState<ClassStudent[]>([]);
  const [stats, setStats] = useState<ClassStudentStats>(EMPTY_STATS);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [pageSize] = useState(20);
  const [studentQuery, setStudentQuery] = useState("");
  const [memberFilter, setMemberFilter] = useState("");
  const [studentsLoading, setStudentsLoading] = useState(false);
  const [inviteText, setInviteText] = useState("");
  const [actionId, setActionId] = useState<string | null>(null);

  const loadClasses = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/teacher/classes", {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("classes.loadFailed"));
      }
      setClasses(Array.isArray(body) ? body : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("classes.loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadClasses();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadClasses]);

  const loadStudents = useCallback(async () => {
    if (!selectedClass) return;
    setStudentsLoading(true);
    setError("");
    const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) });
    if (studentQuery.trim()) params.set("q", studentQuery.trim());
    if (memberFilter) params.set("status", memberFilter);
    try {
      const response = await fetch(
        `/api/teacher/classes/${selectedClass.id}/students?${params.toString()}`,
        { cache: "no-store", credentials: "include" }
      );
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("classes.studentsLoadFailed"));
      }
      setStudents(Array.isArray(body.items) ? body.items : []);
      setTotal(typeof body.total === "number" ? body.total : 0);
      setStats(body.stats ?? EMPTY_STATS);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("classes.studentsLoadFailed"));
    } finally {
      setStudentsLoading(false);
    }
  }, [selectedClass, page, pageSize, studentQuery, memberFilter, t]);

  useEffect(() => {
    if (!selectedClass) return;
    const timer = window.setTimeout(() => {
      void loadStudents();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [selectedClass, loadStudents]);

  const totalPages = Math.max(Math.ceil(total / pageSize), 1);
  const filteredClasses = classes.filter((item) => {
    const query = searchQuery.toLowerCase().trim();
    if (!query) return true;
    return (
      item.name.toLowerCase().includes(query) ||
      (item.code ?? "").toLowerCase().includes(query)
    );
  });

  function openClassPanel(item: TeacherClass) {
    setSelectedClass(item);
    setPage(1);
    setStudentQuery("");
    setMemberFilter("");
    setInviteText("");
    setError("");
    setSuccess("");
  }

  function closeClassPanel() {
    setSelectedClass(null);
    setStudents([]);
    setStats(EMPTY_STATS);
    setTotal(0);
    setError("");
    setSuccess("");
  }

  async function inviteStudents() {
    if (!selectedClass) return;
    setActionId(selectedClass.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/classes/${selectedClass.id}/students`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ userIds: parseUuidList(inviteText) }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("classes.inviteFailed"));
      }
      setSuccess(t("classes.inviteSent"));
      setInviteText("");
      await Promise.all([loadStudents(), loadClasses()]);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("classes.inviteFailed"));
    } finally {
      setActionId(null);
    }
  }

  async function removeStudent(studentId: string) {
    if (!selectedClass) return;
    setActionId(studentId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(
        `/api/teacher/classes/${selectedClass.id}/students/${studentId}`,
        { method: "DELETE", credentials: "include" }
      );
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("classes.removeFailed"));
      }
      setSuccess(t("classes.removed"));
      await Promise.all([loadStudents(), loadClasses()]);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("classes.removeFailed"));
    } finally {
      setActionId(null);
    }
  }

  async function reviewJoin(studentId: string, approve: boolean) {
    if (!selectedClass) return;
    setActionId(studentId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(
        `/api/teacher/classes/${selectedClass.id}/students/${studentId}/${approve ? "approve-join" : "reject-join"}`,
        { method: "POST", credentials: "include", headers: { "Content-Type": "application/json" }, body: "{}" }
      );
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("classes.reviewFailed"));
      }
      setSuccess(approve ? t("classes.approved") : t("classes.rejected"));
      await Promise.all([loadStudents(), loadClasses()]);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("classes.reviewFailed"));
    } finally {
      setActionId(null);
    }
  }

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t("classes.title")}</h1>
        <p className="text-sm text-muted-foreground">{t("classes.subtitle")}</p>
      </div>

      {!selectedClass && (
        <div className="relative">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            placeholder={t("classes.searchPlaceholder")}
            className="h-9 pl-9"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
        </div>
      )}

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {selectedClass ? (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold">
                  {selectedClass.name}
                  <span className="ml-2 font-mono text-xs text-muted-foreground">{selectedClass.code ?? selectedClass.id}</span>
                </h2>
                <p className="text-xs text-muted-foreground">
                    {selectedClass.classType === "ADMINISTRATIVE" ? t("classes.classTypeAdministrative") : t("classes.classTypeTeaching")}
                    {selectedClass.gradeYear ? ` · ${t("classes.gradeSuffix", { year: selectedClass.gradeYear })}` : ""}
                </p>
              </div>
                <Button variant="ghost" onClick={closeClassPanel}>{t("classes.close")}</Button>
            </div>

            {/* 班级统计 */}
            <div className="grid gap-3 sm:grid-cols-5">
              {[
                { key: "memberCount", color: "text-blue-600" },
                { key: "pendingCount", color: "text-orange-600" },
                { key: "activeAccounts", color: "text-green-600" },
                { key: "frozenAccounts", color: "text-purple-600" },
                { key: "neverLoggedIn", color: "text-slate-600" },
              ].map((stat) => (
                <Card key={stat.key} className="border">
                  <CardContent className="p-3 text-center">
                    <p className={`text-xl font-bold ${stat.color}`}>
                      {studentsLoading ? "-" : stats[stat.key as keyof ClassStudentStats]}
                    </p>
                    <p className="text-xs text-muted-foreground">{t(`classes.stats.${stat.key}`)}</p>
                  </CardContent>
                </Card>
              ))}
            </div>

            {/* 邀请学生 */}
            <div className="flex flex-col gap-2 sm:flex-row sm:items-end">
              <label className="flex-1 space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("classes.inviteHint")}</span>
                <TextareaField
                  value={inviteText}
                  onChange={(event) => setInviteText(event.target.value)}
                  className="min-h-16 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                  placeholder="00000000-0000-0000-0000-000000000001"
                />
              </label>
              <Button className="gap-2" onClick={() => void inviteStudents()} disabled={actionId !== null}>
                <UserPlus className="size-4" /> {t("classes.sendInvite")}
              </Button>
            </div>

            {/* 学生搜索与筛选 */}
            <div className="grid gap-3 lg:grid-cols-[1fr_200px]">
              <div className="relative">
                <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
                <Input
                  value={studentQuery}
                  onChange={(event) => {
                    setPage(1);
                    setStudentQuery(event.target.value);
                  }}
                    placeholder={t("classes.studentSearchPlaceholder")}
                  className="h-9 pl-9"
                />
              </div>
              <SelectField
                value={memberFilter}
                onChange={(event) => {
                  setPage(1);
                  setMemberFilter(event.target.value);
                }}
                className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
              >
                  <option value="">{t("classes.memberFilterAll")}</option>
                  <option value="ACTIVE">{t("classes.membershipStatus.ACTIVE")}</option>
                  <option value="INVITED_PENDING_STUDENT">{t("classes.membershipStatus.INVITED_PENDING_STUDENT")}</option>
                  <option value="JOIN_PENDING_TEACHER">{t("classes.membershipStatus.JOIN_PENDING_TEACHER")}</option>
              </SelectField>
            </div>

            {/* 学生表格 */}
            <Card>
              <CardContent className="p-0">
                <div className="overflow-x-auto">
                  <table className="w-full">
                    <thead>
                      <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                        <th className="px-4 py-3">{t("classes.studentColumns.name")}</th>
                        <th className="px-4 py-3">{t("classes.studentColumns.username")}</th>
                        <th className="px-4 py-3">{t("classes.studentColumns.identityNumber")}</th>
                        <th className="px-4 py-3">{t("classes.studentColumns.mobile")}</th>
                        <th className="px-4 py-3">{t("classes.studentColumns.accountStatus")}</th>
                        <th className="px-4 py-3">{t("classes.studentColumns.membershipStatus")}</th>
                          <th className="px-4 py-3">{t("classes.actionsColumn")}</th>
                      </tr>
                    </thead>
                    <tbody>
                      {students.map((item) => (
                        <tr key={item.studentId} className="border-b transition-colors hover:bg-accent/50">
                          <td className="px-4 py-3 text-sm font-medium">{item.displayNameZh || "-"}</td>
                          <td className="px-4 py-3 text-sm text-muted-foreground">{item.username}</td>
                          <td className="px-4 py-3 text-sm text-muted-foreground">{item.identityNumber || "-"}</td>
                          <td className="px-4 py-3 text-sm text-muted-foreground">{item.mobile || "-"}</td>
                          <td className="px-4 py-3">
                            <Badge variant={item.accountStatus === "FROZEN" ? "destructive" : "outline"} className="text-[11px]">
                                {ACCOUNT_STATUS_KEYS[item.accountStatus] ? t(ACCOUNT_STATUS_KEYS[item.accountStatus]) : item.accountStatus}
                            </Badge>
                          </td>
                          <td className="px-4 py-3">
                            <Badge
                              variant={item.membershipStatus === "ACTIVE" ? "default" : "secondary"}
                              className="text-[11px]"
                            >
                                {MEMBERSHIP_STATUS_KEYS[item.membershipStatus] ? t(MEMBERSHIP_STATUS_KEYS[item.membershipStatus]) : item.membershipStatus}
                            </Badge>
                          </td>
                          <td className="px-4 py-3">
                            <div className="flex gap-1">
                              {item.membershipStatus === "JOIN_PENDING_TEACHER" && (
                                <>
                                  <Button
                                    variant="ghost"
                                    size="icon"
                                    className="size-7 text-green-600"
                                    disabled={actionId !== null}
                                    onClick={() => void reviewJoin(item.studentId, true)}
                                    title={t("classes.actions.approve")}
                                  >
                                    <Check className="size-3.5" />
                                  </Button>
                                  <Button
                                    variant="ghost"
                                    size="icon"
                                    className="size-7 text-destructive"
                                    disabled={actionId !== null}
                                    onClick={() => void reviewJoin(item.studentId, false)}
                                    title={t("classes.actions.reject")}
                                  >
                                    <X className="size-3.5" />
                                  </Button>
                                </>
                              )}
                              <Button
                                variant="ghost"
                                size="icon"
                                className="size-7 text-destructive"
                                disabled={actionId !== null || item.membershipStatus === "REMOVED"}
                                onClick={() => void removeStudent(item.studentId)}
                                title={t("classes.actions.remove")}
                              >
                                <UserX className="size-3.5" />
                              </Button>
                            </div>
                          </td>
                        </tr>
                      ))}
                      {!studentsLoading && students.length === 0 && (
                        <tr>
                          <td colSpan={7} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("classes.emptyStudents")}</td>
                        </tr>
                      )}
                      {studentsLoading && (
                        <tr>
                          <td colSpan={7} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("classes.loading")}</td>
                        </tr>
                      )}
                    </tbody>
                  </table>
                </div>
                <div className="flex flex-col gap-3 border-t px-4 py-3 text-sm text-muted-foreground sm:flex-row sm:items-center sm:justify-between">
                  <span>{t("classes.pagerSummary", { total, page, totalPages })}</span>
                  <div className="flex gap-2">
                    <Button variant="outline" size="sm" disabled={page <= 1 || studentsLoading} onClick={() => setPage((current) => Math.max(current - 1, 1))}>
                      {t("classes.prevPage")}
                    </Button>
                    <Button variant="outline" size="sm" disabled={page >= totalPages || studentsLoading} onClick={() => setPage((current) => current + 1)}>
                      {t("classes.nextPage")}
                    </Button>
                  </div>
                </div>
              </CardContent>
            </Card>
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {filteredClasses.map((item) => (
            <Card key={item.id} className="transition-shadow hover:shadow-md">
              <CardContent className="p-5">
                <div className="flex items-start justify-between">
                  <div className="flex size-10 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
                    <GraduationCap className="size-5 text-blue-600 dark:text-blue-400" />
                  </div>
                  <Badge variant={item.status === "ACTIVE" ? "default" : "secondary"} className="text-[10px]">
                    {item.status === "ACTIVE" ? t("classes.statusActive") : item.status}
                  </Badge>
                </div>
                <h3 className="mt-3 text-sm font-semibold line-clamp-1">{item.name}</h3>
                <p className="mt-1 font-mono text-xs text-muted-foreground">{item.code ?? item.id}</p>
                <div className="mt-2 flex items-center gap-3 text-xs text-muted-foreground">
                  <span className="flex items-center gap-1">
                    <Users className="size-3" /> {item.studentCount} {t("classes.studentCount")}
                  </span>
                  <span className="flex items-center gap-1">
                    {item.pendingStudentCount} {t("classes.pendingCount")}
                  </span>
                </div>
                <div className="mt-3 border-t pt-3">
                  <Button variant="outline" size="sm" className="w-full" onClick={() => openClassPanel(item)}>
                    {t("classes.manager")}
                  </Button>
                </div>
              </CardContent>
            </Card>
          ))}
          {!loading && filteredClasses.length === 0 && (
            <div className="col-span-full flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
              <Users className="mb-3 size-10 opacity-40" />
              <p className="text-sm">{t("classes.empty")}</p>
            </div>
          )}
          {loading && (
            <div className="col-span-full py-8 text-center text-sm text-muted-foreground">{t("classes.loading")}</div>
          )}
        </div>
      )}
    </div>
  );
}
