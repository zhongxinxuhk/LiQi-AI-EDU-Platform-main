"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import {
  Download,
  Edit,
  Filter,
  KeyRound,
  Plus,
  Search,
  Shield,
  Snowflake,
  Unlink2,
  Unlock,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Role = "student" | "teacher" | "admin";
type UserStatus = "ACTIVE" | "FROZEN" | string;
type PanelMode = "create" | "edit" | "roles" | "password" | null;

interface AdminUser {
  userId: string;
  username: string;
  roles: Role[];
  status: UserStatus;
  externalIdentities?: Array<{
    id: string;
    provider: string;
    externalSubjectId?: string | null;
    providerUserId?: string | null;
    openId?: string | null;
    unionId?: string | null;
    tenantKey?: string | null;
    employeeNo?: string | null;
    displayLabel?: string | null;
    status?: string | null;
  }>;
  profile?: {
    displayNameZh?: string | null;
    displayNameEn?: string | null;
    avatarUrl?: string | null;
    mobile?: string | null;
    email?: string | null;
    departmentInfo?: string | null;
    identityNumber?: string | null;
    schoolName?: string | null;
    collegeName?: string | null;
    majorName?: string | null;
    activeIdentityId?: string | null;
  };
}

interface UserPageResponse {
  items: AdminUser[];
  total: number;
  page: number;
  pageSize: number;
}

interface UserFormState {
  username: string;
  password: string;
  displayNameZh: string;
  displayNameEn: string;
  mobile: string;
  email: string;
  departmentInfo: string;
  identityNumber: string;
  schoolName: string;
  collegeName: string;
  majorName: string;
}

const EMPTY_FORM: UserFormState = {
  username: "",
  password: "",
  displayNameZh: "",
  displayNameEn: "",
  mobile: "",
  email: "",
  departmentInfo: "",
  identityNumber: "",
  schoolName: "",
  collegeName: "",
  majorName: "",
};

const ROLE_OPTIONS: Array<{ value: Role; label: string }> = [
  { value: "student", label: "学生" },
  { value: "teacher", label: "教师" },
  { value: "admin", label: "管理员" },
];

function formFromUser(user: AdminUser): UserFormState {
  return {
    username: user.username,
    password: "",
    displayNameZh: user.profile?.displayNameZh ?? "",
    displayNameEn: user.profile?.displayNameEn ?? "",
    mobile: user.profile?.mobile ?? "",
    email: user.profile?.email ?? "",
    departmentInfo: user.profile?.departmentInfo ?? "",
    identityNumber: user.profile?.identityNumber ?? "",
    schoolName: user.profile?.schoolName ?? "",
    collegeName: user.profile?.collegeName ?? "",
    majorName: user.profile?.majorName ?? "",
  };
}

function nullable(value: string) {
  const cleaned = value.trim();
  return cleaned.length > 0 ? cleaned : null;
}

function parseUserPage(body: unknown, page: number, pageSize: number): UserPageResponse {
  if (Array.isArray(body)) {
    return { items: body as AdminUser[], total: body.length, page, pageSize };
  }
  const response = body as Partial<UserPageResponse>;
  return {
    items: Array.isArray(response.items) ? response.items : [],
    total: typeof response.total === "number" ? response.total : 0,
    page: typeof response.page === "number" ? response.page : page,
    pageSize: typeof response.pageSize === "number" ? response.pageSize : pageSize,
  };
}

export function AdminUsersContent() {
  const t = useTranslations("Admin.users");
  const [users, setUsers] = useState<AdminUser[]>([]);
  const [total, setTotal] = useState(0);
  const [query, setQuery] = useState("");
  const [roleFilter, setRoleFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize] = useState(20);
  const [loading, setLoading] = useState(true);
  const [actionUserId, setActionUserId] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [panelMode, setPanelMode] = useState<PanelMode>(null);
  const [selectedUser, setSelectedUser] = useState<AdminUser | null>(null);
  const [form, setForm] = useState<UserFormState>(EMPTY_FORM);
  const [selectedRoles, setSelectedRoles] = useState<Role[]>(["student"]);
  const [newPassword, setNewPassword] = useState("");

  const stats = useMemo(() => {
    return {
      total,
      students: users.filter((user) => user.roles.includes("student")).length,
      teachers: users.filter((user) => user.roles.includes("teacher")).length,
      admins: users.filter((user) => user.roles.includes("admin")).length,
    };
  }, [total, users]);

  const totalPages = Math.max(Math.ceil(total / pageSize), 1);

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setError("");
    const params = new URLSearchParams({
      page: String(page),
      pageSize: String(pageSize),
    });
    if (query.trim()) params.set("q", query.trim());
    if (roleFilter) params.set("role", roleFilter);
    if (statusFilter) params.set("status", statusFilter);

    try {
      const response = await fetch(`/api/admin/iam/users?${params.toString()}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取用户列表失败。");
      }
      const pageResponse = parseUserPage(body, page, pageSize);
      setUsers(pageResponse.items);
      setTotal(pageResponse.total);
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取用户列表失败。");
    } finally {
      setLoading(false);
    }
  }, [page, pageSize, query, roleFilter, statusFilter]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadUsers();
    }, 150);
    return () => window.clearTimeout(timer);
  }, [loadUsers]);

  function openCreatePanel() {
    setPanelMode("create");
    setSelectedUser(null);
    setForm(EMPTY_FORM);
    setSelectedRoles(["student"]);
    setNewPassword("");
    setError("");
    setSuccess("");
  }

  function openEditPanel(user: AdminUser) {
    setPanelMode("edit");
    setSelectedUser(user);
    setForm(formFromUser(user));
    setSelectedRoles(user.roles);
    setNewPassword("");
    setError("");
    setSuccess("");
  }

  function openRolesPanel(user: AdminUser) {
    setPanelMode("roles");
    setSelectedUser(user);
    setSelectedRoles(user.roles);
    setError("");
    setSuccess("");
  }

  function openPasswordPanel(user: AdminUser) {
    setPanelMode("password");
    setSelectedUser(user);
    setNewPassword("");
    setError("");
    setSuccess("");
  }

  function patchForm(field: keyof UserFormState, value: string) {
    setForm((current) => ({ ...current, [field]: value }));
  }

  function toggleRole(role: Role) {
    setSelectedRoles((current) => {
      if (current.includes(role)) {
        const next = current.filter((item) => item !== role);
        return next.length > 0 ? next : current;
      }
      return [...current, role];
    });
  }

  async function submitUserForm() {
    setActionUserId(panelMode === "create" ? "create" : selectedUser?.userId ?? null);
    setError("");
    setSuccess("");
    try {
      const payload = {
        username: form.username.trim(),
        password: panelMode === "create" ? form.password : undefined,
        roles: panelMode === "create" ? selectedRoles : undefined,
        displayNameZh: nullable(form.displayNameZh),
        displayNameEn: nullable(form.displayNameEn),
        mobile: nullable(form.mobile),
        email: nullable(form.email),
        departmentInfo: nullable(form.departmentInfo),
        identityNumber: nullable(form.identityNumber),
        schoolName: nullable(form.schoolName),
        collegeName: nullable(form.collegeName),
        majorName: nullable(form.majorName),
      };
      const response = await fetch(panelMode === "create" ? "/api/admin/iam/users" : `/api/admin/iam/users/${selectedUser?.userId}`, {
        method: panelMode === "create" ? "POST" : "PUT",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "保存用户失败。");
      }
      if (panelMode === "create") {
        setPage(1);
      }
      setSuccess(panelMode === "create" ? "用户已创建。" : "用户资料已更新。");
      setPanelMode(null);
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存用户失败。");
    } finally {
      setActionUserId(null);
    }
  }

  async function submitRoles() {
    if (!selectedUser) return;
    setActionUserId(selectedUser.userId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/iam/users/${selectedUser.userId}/roles`, {
        method: "PUT",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ roles: selectedRoles }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "更新角色失败。");
      }
      setSuccess("用户角色已更新。");
      setPanelMode(null);
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : "更新角色失败。");
    } finally {
      setActionUserId(null);
    }
  }

  async function submitPassword() {
    if (!selectedUser) return;
    setActionUserId(selectedUser.userId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/iam/users/${selectedUser.userId}/reset-password`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ password: newPassword }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "重置密码失败。");
      }
      setSuccess("用户密码已重置。");
      setPanelMode(null);
      setNewPassword("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "重置密码失败。");
    } finally {
      setActionUserId(null);
    }
  }

  async function updateStatus(user: AdminUser, action: "freeze" | "unfreeze") {
    setActionUserId(user.userId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/iam/users/${user.userId}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "操作失败。");
      }
      setSuccess(action === "freeze" ? "账号已冻结。" : "账号已解冻。");
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : "操作失败。");
    } finally {
      setActionUserId(null);
    }
  }

  async function unbindIdentity(user: AdminUser, identityId: string) {
    setActionUserId(identityId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/iam/users/${user.userId}/external-identities/${identityId}`, {
        method: "DELETE",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "解绑外部账号失败。");
      }
      setSuccess("外部账号已解绑。");
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : "解绑外部账号失败。");
    } finally {
      setActionUserId(null);
    }
  }

  function exportCurrentPage() {
    const rows = users.map((user) => ({
      userId: user.userId,
      username: user.username,
      roles: user.roles.join("/"),
      status: user.status,
      name: user.profile?.displayNameZh || user.profile?.displayNameEn || "",
      mobile: user.profile?.mobile ?? "",
      email: user.profile?.email ?? "",
      identityNumber: user.profile?.identityNumber ?? "",
      schoolName: user.profile?.schoolName ?? "",
      collegeName: user.profile?.collegeName ?? "",
      majorName: user.profile?.majorName ?? "",
    }));
    const header = Object.keys(rows[0] ?? {
      userId: "",
      username: "",
      roles: "",
      status: "",
      name: "",
      mobile: "",
      email: "",
      identityNumber: "",
      schoolName: "",
      collegeName: "",
      majorName: "",
    });
    const csv = [
      header.join(","),
      ...rows.map((row) => header.map((key) => `"${String(row[key as keyof typeof row] ?? "").replaceAll("\"", "\"\"")}"`).join(",")),
    ].join("\n");
    const blob = new Blob([`\uFEFF${csv}`], { type: "text/csv;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = "lqedu-users.csv";
    anchor.click();
    URL.revokeObjectURL(url);
  }

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button variant="outline" className="gap-2" onClick={exportCurrentPage} disabled={users.length === 0}>
            <Download className="size-4" /> 导出当前页
          </Button>
          <Button className="gap-2" onClick={openCreatePanel}>
            <Plus className="size-4" /> {t("createUser")}
          </Button>
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: t("totalUsers"), value: stats.total, color: "text-blue-600" },
          { label: t("students"), value: stats.students, color: "text-green-600" },
          { label: t("teachers"), value: stats.teachers, color: "text-purple-600" },
          { label: t("admins"), value: stats.admins, color: "text-orange-600" },
        ].map((stat) => (
          <Card key={stat.label}>
            <CardContent className="p-4 text-center">
              <p className={`text-2xl font-bold ${stat.color}`}>{loading ? "-" : stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      <div className="grid gap-3 lg:grid-cols-[1fr_160px_160px_auto]">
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
        <select
          value={roleFilter}
          onChange={(event) => {
            setPage(1);
            setRoleFilter(event.target.value);
          }}
          className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
        >
          <option value="">全部角色</option>
          {ROLE_OPTIONS.map((role) => (
            <option key={role.value} value={role.value}>{role.label}</option>
          ))}
        </select>
        <select
          value={statusFilter}
          onChange={(event) => {
            setPage(1);
            setStatusFilter(event.target.value);
          }}
          className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
        >
          <option value="">全部状态</option>
          <option value="ACTIVE">正常</option>
          <option value="FROZEN">冻结</option>
        </select>
        <Button variant="outline" size="sm" className="gap-1" onClick={() => void loadUsers()}>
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
                  {panelMode === "create" && "新增用户"}
                  {panelMode === "edit" && `编辑用户：${selectedUser?.username}`}
                  {panelMode === "roles" && `调整角色：${selectedUser?.username}`}
                  {panelMode === "password" && `重置密码：${selectedUser?.username}`}
                </h2>
                <p className="text-xs text-muted-foreground">变更会立即写入后端，内测账号请谨慎操作。</p>
              </div>
              <Button variant="ghost" onClick={() => setPanelMode(null)}>关闭</Button>
            </div>

            {(panelMode === "create" || panelMode === "edit") && (
              <div className="grid gap-3 md:grid-cols-3">
                <Field label="账号" value={form.username} onChange={(value) => patchForm("username", value)} required />
                {panelMode === "create" && <Field label="初始密码" value={form.password} onChange={(value) => patchForm("password", value)} type="password" required />}
                <Field label="中文姓名" value={form.displayNameZh} onChange={(value) => patchForm("displayNameZh", value)} />
                <Field label="英文姓名" value={form.displayNameEn} onChange={(value) => patchForm("displayNameEn", value)} />
                <Field label="手机号" value={form.mobile} onChange={(value) => patchForm("mobile", value)} />
                <Field label="邮箱" value={form.email} onChange={(value) => patchForm("email", value)} />
                <Field label="部门信息" value={form.departmentInfo} onChange={(value) => patchForm("departmentInfo", value)} />
                <Field label="学工号" value={form.identityNumber} onChange={(value) => patchForm("identityNumber", value)} />
                <Field label="学校" value={form.schoolName} onChange={(value) => patchForm("schoolName", value)} />
                <Field label="院系" value={form.collegeName} onChange={(value) => patchForm("collegeName", value)} />
                <Field label="专业" value={form.majorName} onChange={(value) => patchForm("majorName", value)} />
              </div>
            )}

            {(panelMode === "create" || panelMode === "roles") && (
              <RoleCheckboxes roles={selectedRoles} onToggle={toggleRole} />
            )}

            {panelMode === "password" && (
              <div className="max-w-sm">
                <Field label="新密码" value={newPassword} onChange={setNewPassword} type="password" required />
              </div>
            )}

            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => setPanelMode(null)}>取消</Button>
              {(panelMode === "create" || panelMode === "edit") && (
                <Button onClick={() => void submitUserForm()} disabled={actionUserId !== null}>
                  保存用户
                </Button>
              )}
              {panelMode === "roles" && (
                <Button onClick={() => void submitRoles()} disabled={actionUserId !== null}>
                  保存角色
                </Button>
              )}
              {panelMode === "password" && (
                <Button onClick={() => void submitPassword()} disabled={actionUserId !== null}>
                  重置密码
                </Button>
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
                  <th className="px-4 py-3">系统 UUID / 账号</th>
                  <th className="px-4 py-3">{t("table.name")}</th>
                  <th className="px-4 py-3">{t("table.role")}</th>
                  <th className="px-4 py-3">{t("table.department")}</th>
                  <th className="px-4 py-3">外部绑定</th>
                  <th className="px-4 py-3">{t("table.status")}</th>
                  <th className="px-4 py-3">联系方式</th>
                  <th className="px-4 py-3">{t("table.actions")}</th>
                </tr>
              </thead>
              <tbody>
                {users.map((user) => {
                  const frozen = user.status === "FROZEN";
                  const name = user.profile?.displayNameZh || user.profile?.displayNameEn || user.username;
                  const boundIdentities = user.externalIdentities?.filter((identity) => identity.status !== "UNBOUND") ?? [];
                  return (
                    <tr key={user.userId} className="border-b transition-colors hover:bg-accent/50">
                      <td className="px-4 py-3 text-xs">
                        <p className="max-w-48 truncate font-mono text-muted-foreground" title={user.userId}>{user.userId}</p>
                        <p className="mt-1 text-sm font-medium">{user.username}</p>
                      </td>
                      <td className="px-4 py-3 text-sm font-medium">{name}</td>
                      <td className="px-4 py-3">
                        <div className="flex flex-wrap gap-1">
                          {user.roles.map((role) => (
                            <Badge key={role} variant={role === "admin" ? "default" : role === "teacher" ? "secondary" : "outline"} className="text-[10px]">
                              {role === "student" ? t("roleStudent") : role === "teacher" ? t("roleTeacher") : t("roleAdmin")}
                            </Badge>
                          ))}
                        </div>
                      </td>
                      <td className="px-4 py-3 text-sm text-muted-foreground">
                        <p className="font-medium text-foreground">{user.profile?.schoolName ?? "-"}</p>
                        <p className="text-xs">{user.profile?.collegeName ?? user.profile?.departmentInfo ?? "-"}</p>
                        <p className="text-xs">{user.profile?.identityNumber ? `学工号：${user.profile.identityNumber}` : "学工号：-"}</p>
                      </td>
                      <td className="px-4 py-3 text-xs text-muted-foreground">
                        {boundIdentities.length > 0 ? (
                          <div className="space-y-2">
                            {boundIdentities.map((identity) => (
                              <div key={identity.id} className="rounded-md border border-border bg-background px-2 py-1.5">
                                <div className="flex items-center justify-between gap-2">
                                  <span className="font-medium text-foreground">{identity.displayLabel || identity.provider}</span>
                                  <Button
                                    variant="ghost"
                                    size="icon"
                                    className="size-6 text-muted-foreground hover:text-destructive"
                                    disabled={actionUserId === identity.id}
                                    onClick={() => void unbindIdentity(user, identity.id)}
                                    title="解绑外部账号"
                                  >
                                    <Unlink2 className="size-3.5" />
                                  </Button>
                                </div>
                                {identity.provider === "feishu" ? (
                                  <div className="mt-1 space-y-0.5 font-mono">
                                    <p>user_id: {identity.providerUserId ?? "-"}</p>
                                    <p>open_id: {identity.openId ?? identity.externalSubjectId ?? "-"}</p>
                                  </div>
                                ) : (
                                  <p className="mt-1 font-mono">{identity.externalSubjectId ?? "-"}</p>
                                )}
                              </div>
                            ))}
                          </div>
                        ) : "-"}
                      </td>
                      <td className="px-4 py-3">
                        <div className="flex items-center gap-1.5">
                          <div className={`size-2 rounded-full ${frozen ? "bg-gray-400" : "bg-green-500"}`} />
                          <span className="text-xs">{frozen ? "已冻结" : t("statusActive")}</span>
                        </div>
                      </td>
                      <td className="px-4 py-3 text-xs text-muted-foreground">
                        <p>{user.profile?.mobile ?? "-"}</p>
                        <p>{user.profile?.email ?? "-"}</p>
                      </td>
                      <td className="px-4 py-3">
                        <div className="flex gap-1">
                          <Button variant="ghost" size="icon" className="size-7" onClick={() => openEditPanel(user)} title="编辑资料">
                            <Edit className="size-3.5" />
                          </Button>
                          <Button variant="ghost" size="icon" className="size-7" onClick={() => openRolesPanel(user)} title="调整角色">
                            <Shield className="size-3.5" />
                          </Button>
                          <Button variant="ghost" size="icon" className="size-7" onClick={() => openPasswordPanel(user)} title="重置密码">
                            <KeyRound className="size-3.5" />
                          </Button>
                          {frozen ? (
                            <Button
                              variant="ghost"
                              size="icon"
                              className="size-7 text-green-700"
                              disabled={actionUserId === user.userId}
                              onClick={() => void updateStatus(user, "unfreeze")}
                              title="解冻账号"
                            >
                              <Unlock className="size-3.5" />
                            </Button>
                          ) : (
                            <Button
                              variant="ghost"
                              size="icon"
                              className="size-7 text-destructive"
                              disabled={actionUserId === user.userId}
                              onClick={() => void updateStatus(user, "freeze")}
                              title="冻结账号"
                            >
                              <Snowflake className="size-3.5" />
                            </Button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
                {!loading && users.length === 0 && (
                  <tr>
                    <td colSpan={8} className="px-4 py-8 text-center text-sm text-muted-foreground">暂无用户数据</td>
                  </tr>
                )}
                {loading && (
                  <tr>
                    <td colSpan={8} className="px-4 py-8 text-center text-sm text-muted-foreground">加载中...</td>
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

function RoleCheckboxes({ roles, onToggle }: { roles: Role[]; onToggle: (role: Role) => void }) {
  return (
    <div className="space-y-2">
      <p className="text-xs font-medium text-muted-foreground">角色</p>
      <div className="flex flex-wrap gap-2">
        {ROLE_OPTIONS.map((role) => (
          <label key={role.value} className="inline-flex h-8 items-center gap-2 rounded-lg border border-border px-3 text-sm">
            <input
              type="checkbox"
              checked={roles.includes(role.value)}
              onChange={() => onToggle(role.value)}
              className="size-4"
            />
            {role.label}
          </label>
        ))}
      </div>
    </div>
  );
}
