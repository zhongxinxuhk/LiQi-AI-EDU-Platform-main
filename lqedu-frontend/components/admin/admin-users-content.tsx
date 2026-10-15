"use client";
import { SelectField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useMemo, useState } from "react";
import { getTranslations, type Translator } from "@/lib/static-translations";
import {
  Download,
  Plus,
  Search,
  Snowflake,
  Trash2,
  Unlink2,
  Unlock,
} from "lucide-react";
import { Avatar as AntAvatar, Button as AntButton, Descriptions, Drawer, Empty, Space, Tag } from "antd";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Role = "student" | "teacher" | "admin";
type UserStatus = "ACTIVE" | "FROZEN" | string;

interface AdminUser {
  userId: string;
  username: string;
  roles: Role[];
  status: UserStatus;
  rootAdmin?: boolean;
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
  avatarUrl: string;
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
  avatarUrl: "",
  mobile: "",
  email: "",
  departmentInfo: "",
  identityNumber: "",
  schoolName: "",
  collegeName: "",
  majorName: "",
};

const ROLE_OPTIONS: Array<{ value: Role; labelKey: string }> = [
  { value: "student", labelKey: "roleStudent" },
  { value: "teacher", labelKey: "roleTeacher" },
  { value: "admin", labelKey: "roleAdmin" },
];

const QUERY_TYPES = [
  { value: "all", labelKey: "queryAll" },
  { value: "uuid", labelKey: "queryUuid" },
  { value: "username", labelKey: "queryUsername" },
  { value: "name", labelKey: "queryName" },
  { value: "identityNumber", labelKey: "queryIdentityNumber" },
  { value: "email", labelKey: "queryEmail" },
  { value: "mobile", labelKey: "queryMobile" },
];

const PAGE_SIZE_OPTIONS = [15, 30, 50, 100];

const EXTERNAL_IDENTITY_PROVIDERS = [
  { provider: "feishu", labelKey: "providerFeishu" },
  { provider: "today-campus", labelKey: "providerTodayCampus" },
  { provider: "chaoxing", labelKey: "providerChaoxing" },
];

function formFromUser(user: AdminUser): UserFormState {
  return {
    username: user.username,
    password: "",
    displayNameZh: user.profile?.displayNameZh ?? "",
    displayNameEn: user.profile?.displayNameEn ?? "",
    avatarUrl: user.profile?.avatarUrl ?? "",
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

function displayName(user: AdminUser) {
  return user.profile?.displayNameZh || user.profile?.displayNameEn || "-";
}

function avatarText(user: AdminUser | null, t: Translator) {
  if (!user) return t("avatarNew");
  const name = user.profile?.displayNameZh || user.profile?.displayNameEn || user.username;
  return name.slice(0, 2).toUpperCase();
}

function drawerTitle(form: UserFormState, t: Translator) {
  return form.displayNameZh || form.displayNameEn || form.username || t("unnamedUser");
}

function providerLabel(provider: string | null | undefined, displayLabel: string | null | undefined, t: Translator) {
  if (displayLabel) return displayLabel;
  if (provider === "feishu") return t("providerFeishu");
  if (provider === "chaoxing") return t("providerChaoxing");
  if (provider === "today-campus") return t("providerTodayCampus");
  return provider ?? t("externalIdentity");
}

function organizationLine(form: UserFormState) {
  return [form.schoolName, form.collegeName, form.majorName].filter(Boolean).join(" / ") || "-";
}

function identitySubject(identity: NonNullable<AdminUser["externalIdentities"]>[number]) {
  return identity.openId ?? identity.providerUserId ?? identity.externalSubjectId ?? identity.unionId ?? "-";
}

function isRootAdmin(user: AdminUser | null | undefined) {
  return Boolean(user?.rootAdmin) || user?.userId === "00000000-0000-0000-0000-000000000001" || user?.username === "admin";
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
  const t = getTranslations("Admin.users");
  const [users, setUsers] = useState<AdminUser[]>([]);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [total, setTotal] = useState(0);
  const [query, setQuery] = useState("");
  const [queryType, setQueryType] = useState("all");
  const [unitFilter, setUnitFilter] = useState("");
  const [collegeFilter, setCollegeFilter] = useState("");
  const [majorFilter, setMajorFilter] = useState("");
  const [roleFilter, setRoleFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(15);
  const [loading, setLoading] = useState(true);
  const [actionUserId, setActionUserId] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [drawerMode, setDrawerMode] = useState<"create" | "detail">("detail");
  const [selectedUser, setSelectedUser] = useState<AdminUser | null>(null);
  const [form, setForm] = useState<UserFormState>(EMPTY_FORM);
  const [selectedRoles, setSelectedRoles] = useState<Role[]>(["student"]);
  const [currentUserId, setCurrentUserId] = useState("");

  const totalPages = Math.max(Math.ceil(total / pageSize), 1);
  const allCurrentPageSelected = users.length > 0 && users.every((user) => selectedIds.includes(user.userId));

  const stats = useMemo(() => ({
    total,
    currentPage: users.length,
    selected: selectedIds.length,
  }), [selectedIds.length, total, users.length]);
  const selectedUsers = users.filter((user) => selectedIds.includes(user.userId));
  const selectedHasProtectedUser = selectedUsers.some((user) => user.userId === currentUserId || isRootAdmin(user));
  const selectedUserIsSelf = selectedUser?.userId === currentUserId;
  const selectedUserIsRoot = isRootAdmin(selectedUser);
  const selectedUserDangerActionDisabled = actionUserId !== null || selectedUserIsSelf || selectedUserIsRoot;

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setError("");
    const params = new URLSearchParams({
      page: String(page),
      pageSize: String(pageSize),
    });
    if (query.trim()) params.set("q", query.trim());
    if (queryType && queryType !== "all") params.set("qType", queryType);
    if (unitFilter.trim()) params.set("unit", unitFilter.trim());
    if (collegeFilter.trim()) params.set("collegeName", collegeFilter.trim());
    if (majorFilter.trim()) params.set("majorName", majorFilter.trim());
    if (roleFilter) params.set("role", roleFilter);
    if (statusFilter) params.set("status", statusFilter);

    try {
      const response = await fetch(`/api/admin/iam/users?${params.toString()}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadUsersFailed"));
      }
      const pageResponse = parseUserPage(body, page, pageSize);
      setUsers(pageResponse.items);
      setTotal(pageResponse.total);
      setSelectedIds((current) => current.filter((id) => pageResponse.items.some((user) => user.userId === id)));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadUsersFailed"));
    } finally {
      setLoading(false);
    }
  }, [collegeFilter, majorFilter, page, pageSize, query, queryType, roleFilter, statusFilter, unitFilter, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadUsers();
    }, 150);
    return () => window.clearTimeout(timer);
  }, [loadUsers]);

  useEffect(() => {
    let cancelled = false;
    async function loadCurrentUser() {
      try {
        const response = await fetch("/api/auth/me", {
          cache: "no-store",
          credentials: "include",
        });
        if (!response.ok) return;
        const body = await response.json() as AdminUser;
        if (!cancelled) {
          setCurrentUserId(body.userId);
        }
      } catch {
        if (!cancelled) {
          setCurrentUserId("");
        }
      }
    }
    void loadCurrentUser();
    return () => {
      cancelled = true;
    };
  }, []);

  function resetToFirstPage() {
    if (page !== 1) {
      setPage(1);
    }
  }

  function patchForm(field: keyof UserFormState, value: string) {
    setForm((current) => ({ ...current, [field]: value }));
  }

  function toggleRole(role: Role) {
    if (selectedUserIsRoot && role === "admin" && selectedRoles.includes("admin")) {
      setError(t("cannotRemoveRootAdminRole"));
      return;
    }
    setSelectedRoles((current) => {
      if (current.includes(role)) {
        const next = current.filter((item) => item !== role);
        return next.length > 0 ? next : current;
      }
      return [...current, role];
    });
  }

  function toggleRow(userId: string) {
    setSelectedIds((current) => current.includes(userId)
      ? current.filter((id) => id !== userId)
      : [...current, userId]);
  }

  function toggleCurrentPage() {
    if (allCurrentPageSelected) {
      setSelectedIds((current) => current.filter((id) => !users.some((user) => user.userId === id)));
      return;
    }
    setSelectedIds((current) => Array.from(new Set([...current, ...users.map((user) => user.userId)])));
  }

  function openCreateDrawer() {
    setDrawerMode("create");
    setSelectedUser(null);
    setForm(EMPTY_FORM);
    setSelectedRoles(["student"]);
    setDrawerOpen(true);
    setError("");
    setSuccess("");
  }

  async function openDetailDrawer(userId: string) {
    setDrawerMode("detail");
    setDrawerOpen(true);
    setError("");
    setSuccess("");
    setActionUserId(userId);
    try {
      const response = await fetch(`/api/admin/iam/users/${userId}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadDetailFailed"));
      }
      const user = body as AdminUser;
      setSelectedUser(user);
      setForm(formFromUser(user));
      setSelectedRoles(user.roles.length > 0 ? user.roles : ["student"]);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadDetailFailed"));
    } finally {
      setActionUserId(null);
    }
  }

  function closeDrawer() {
    setDrawerOpen(false);
    setSelectedUser(null);
  }

  async function submitUser() {
    const isCreate = drawerMode === "create";
    setActionUserId(isCreate ? "create" : selectedUser?.userId ?? null);
    setError("");
    setSuccess("");
    try {
      if (!isCreate) {
        await submitRoles(false);
        setSuccess(t("rolesSaved"));
        await loadUsers();
        return;
      }
      const payload = {
        username: form.username.trim(),
        password: form.password,
        roles: selectedRoles,
        displayNameZh: nullable(form.displayNameZh),
        displayNameEn: nullable(form.displayNameEn),
        avatarUrl: nullable(form.avatarUrl),
        mobile: nullable(form.mobile),
        email: nullable(form.email),
        departmentInfo: nullable(form.departmentInfo),
        identityNumber: nullable(form.identityNumber),
        schoolName: nullable(form.schoolName),
        collegeName: nullable(form.collegeName),
        majorName: nullable(form.majorName),
      };
      const response = await fetch(isCreate ? "/api/admin/iam/users" : `/api/admin/iam/users/${selectedUser?.userId}`, {
        method: isCreate ? "POST" : "PUT",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("saveUserFailed"));
      }
      const saved = body as AdminUser;
      setSuccess(t("userCreated"));
      setSelectedUser(saved);
      setForm(formFromUser(saved));
      setDrawerMode("detail");
      setSelectedRoles(saved.roles.length > 0 ? saved.roles : selectedRoles);
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("saveUserFailed"));
    } finally {
      setActionUserId(null);
    }
  }

  async function submitRoles(showMessage = true) {
    if (!selectedUser) return;
    const response = await fetch(`/api/admin/iam/users/${selectedUser.userId}/roles`, {
      method: "PUT",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ roles: selectedRoles }),
    });
    const body = await response.json();
    if (!response.ok) {
      throw new Error(body.message ?? t("updateRolesFailed"));
    }
    const updated = body as AdminUser;
    setSelectedUser(updated);
    setSelectedRoles(updated.roles);
    if (showMessage) {
      setSuccess(t("rolesUpdated"));
      await loadUsers();
    }
  }

  async function updateStatus(user: AdminUser, action: "freeze" | "unfreeze") {
    if (user.userId === currentUserId) {
      setError(action === "freeze" ? t("cannotFreezeSelf") : t("cannotUnfreezeSelf"));
      return;
    }
    if (isRootAdmin(user)) {
      setError(t("cannotToggleRootAdmin"));
      return;
    }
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
        throw new Error(body.message ?? t("actionFailed"));
      }
      const updated = body as AdminUser;
      setSelectedUser(updated);
      setForm(formFromUser(updated));
      setSuccess(action === "freeze" ? t("accountDisabled") : t("accountUnfrozen"));
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("actionFailed"));
    } finally {
      setActionUserId(null);
    }
  }

  async function unbindIdentity(identityId: string) {
    if (!selectedUser) return;
    setActionUserId(identityId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/iam/users/${selectedUser.userId}/external-identities/${identityId}`, {
        method: "DELETE",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("unbindFailed"));
      }
      const updated = body as AdminUser;
      setSelectedUser(updated);
      setSuccess(t("unbindSuccess"));
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("unbindFailed"));
    } finally {
      setActionUserId(null);
    }
  }

  async function deleteUsers(ids: string[]) {
    if (ids.length === 0) return;
    const idSet = new Set(ids);
    const protectedUser = users.find((user) => idSet.has(user.userId) && (user.userId === currentUserId || isRootAdmin(user)));
    if (protectedUser) {
      setError(protectedUser.userId === currentUserId ? t("cannotDeleteSelf") : t("cannotDeleteRootAdmin"));
      return;
    }
    const confirmed = window.confirm(ids.length === 1 ? t("confirmDeleteOne") : t("confirmDeleteMany", { count: ids.length }));
    if (!confirmed) return;
    setActionUserId("delete");
    setError("");
    setSuccess("");
    try {
      const endpoint = ids.length === 1 ? `/api/admin/iam/users/${ids[0]}` : "/api/admin/iam/users";
      const response = await fetch(endpoint, {
        method: "DELETE",
        credentials: "include",
        headers: ids.length > 1 ? { "Content-Type": "application/json" } : undefined,
        body: ids.length > 1 ? JSON.stringify({ userIds: ids }) : undefined,
      });
      if (!response.ok) {
        const body = await response.json().catch(() => ({}));
        throw new Error(body.message ?? t("deleteFailed"));
      }
      setSelectedIds([]);
      setSuccess(ids.length === 1 ? t("userDeleted") : t("usersDeleted"));
      closeDrawer();
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("deleteFailed"));
    } finally {
      setActionUserId(null);
    }
  }

  function exportCurrentPage() {
    const rows = users.map((user) => ({
      userId: user.userId,
      username: user.username,
      name: displayName(user),
      mobile: user.profile?.mobile ?? "",
      email: user.profile?.email ?? "",
    }));
    const header = ["userId", "username", "name", "mobile", "email"];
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
          <p className="text-sm text-muted-foreground">{t("listHint")}</p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button variant="outline" className="gap-2" onClick={exportCurrentPage} disabled={users.length === 0}>
            <Download className="size-4" /> {t("exportCurrentPage")}
          </Button>
          <Button
            variant="destructive"
            className="gap-2"
            onClick={() => void deleteUsers(selectedIds)}
            disabled={selectedIds.length === 0 || actionUserId === "delete" || selectedHasProtectedUser}
            title={selectedHasProtectedUser ? t("deleteSelectedProtected") : undefined}
          >
            <Trash2 className="size-4" /> {t("deleteSelected")}
          </Button>
          <Button className="gap-2" onClick={openCreateDrawer}>
            <Plus className="size-4" /> {t("createUser")}
          </Button>
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-3">
        <Stat label={t("stats.total")} value={stats.total} />
        <Stat label={t("stats.currentPage")} value={stats.currentPage} />
        <Stat label={t("stats.selected")} value={stats.selected} />
      </div>

      <Card>
        <CardContent className="space-y-3 p-4">
          <div className="grid gap-3 lg:grid-cols-[150px_1fr_150px_150px]">
            <SelectField
              value={queryType}
              onChange={(event) => {
                resetToFirstPage();
                setQueryType(event.target.value);
              }}
              className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
            >
              {QUERY_TYPES.map((item) => <option key={item.value} value={item.value}>{t(item.labelKey)}</option>)}
            </SelectField>
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input
                value={query}
                onChange={(event) => {
                  resetToFirstPage();
                  setQuery(event.target.value);
                }}
                placeholder={t("searchPlaceholderFull")}
                className="h-9 pl-9"
              />
            </div>
            <SelectField
              value={roleFilter}
              onChange={(event) => {
                resetToFirstPage();
                setRoleFilter(event.target.value);
              }}
              className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
            >
              <option value="">{t("allRoles")}</option>
              {ROLE_OPTIONS.map((role) => <option key={role.value} value={role.value}>{t(role.labelKey)}</option>)}
            </SelectField>
            <SelectField
              value={statusFilter}
              onChange={(event) => {
                resetToFirstPage();
                setStatusFilter(event.target.value);
              }}
              className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
            >
              <option value="">{t("allStatuses")}</option>
              <option value="ACTIVE">{t("statusActive")}</option>
              <option value="FROZEN">{t("statusFrozen")}</option>
            </SelectField>
          </div>
          <div className="grid gap-3 lg:grid-cols-[1fr_1fr_1fr_130px_auto]">
            <Input
              value={unitFilter}
              onChange={(event) => {
                resetToFirstPage();
                setUnitFilter(event.target.value);
              }}
              placeholder={t("unitPlaceholder")}
              className="h-9"
            />
            <Input
              value={collegeFilter}
              onChange={(event) => {
                resetToFirstPage();
                setCollegeFilter(event.target.value);
              }}
              placeholder={t("collegePlaceholder")}
              className="h-9"
            />
            <Input
              value={majorFilter}
              onChange={(event) => {
                resetToFirstPage();
                setMajorFilter(event.target.value);
              }}
              placeholder={t("majorPlaceholder")}
              className="h-9"
            />
            <SelectField
              value={pageSize}
              onChange={(event) => {
                setPage(1);
                setPageSize(Number(event.target.value));
              }}
              className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
            >
              {PAGE_SIZE_OPTIONS.map((size) => <option key={size} value={size}>{t("pageSizeOption", { size })}</option>)}
            </SelectField>
            <Button variant="outline" onClick={() => void loadUsers()}>{t("refresh")}</Button>
          </div>
        </CardContent>
      </Card>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      <Card>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full">
              <thead>
                <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                  <th className="w-10 px-4 py-3">
                    <input type="checkbox" checked={allCurrentPageSelected} onChange={toggleCurrentPage} aria-label={t("selectCurrentPageAria")} />
                  </th>
                  <th className="px-4 py-3">{t("table.account")}</th>
                  <th className="px-4 py-3">{t("table.name")}</th>
                  <th className="px-4 py-3">{t("table.contact")}</th>
                  <th className="w-28 px-4 py-3">{t("table.detail")}</th>
                </tr>
              </thead>
              <tbody>
                {users.map((user) => (
                  <tr key={user.userId} className="border-b transition-colors hover:bg-accent/50">
                    <td className="px-4 py-3">
                      <input
                        type="checkbox"
                        checked={selectedIds.includes(user.userId)}
                        onChange={() => toggleRow(user.userId)}
                        aria-label={t("selectRowAria", { name: user.username })}
                      />
                    </td>
                    <td className="px-4 py-3">
                      <button className="text-left text-sm font-medium hover:text-primary" onClick={() => void openDetailDrawer(user.userId)}>
                        {user.username}
                      </button>
                      {isRootAdmin(user) && <Tag color="gold" className="ml-2">{t("rootAdminBadge")}</Tag>}
                      {user.userId === currentUserId && <Tag color="blue" className="ml-2">{t("currentAccountBadge")}</Tag>}
                    </td>
                    <td className="px-4 py-3 text-sm">{displayName(user)}</td>
                    <td className="px-4 py-3 text-sm text-muted-foreground">
                      <p>{user.profile?.mobile ?? "-"}</p>
                      <p>{user.profile?.email ?? "-"}</p>
                    </td>
                    <td className="px-4 py-3">
                      <Button variant="outline" size="sm" onClick={() => void openDetailDrawer(user.userId)}>
                        {t("table.detail")}
                      </Button>
                    </td>
                  </tr>
                ))}
                {!loading && users.length === 0 && (
                  <tr>
                    <td colSpan={5} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("empty")}</td>
                  </tr>
                )}
                {loading && (
                  <tr>
                    <td colSpan={5} className="px-4 py-8 text-center text-sm text-muted-foreground">{t("loading")}</td>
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

      <Drawer
        open={drawerOpen}
        onClose={closeDrawer}
        size="min(1180px, calc(100vw - 32px))"
        rootClassName="admin-user-drawer"
        title={drawerMode === "create" ? t("createTitle") : t("detailTitle")}
        extra={(
          <Space size={[8, 8]} wrap>
            {selectedUserIsRoot && <Tag color="gold">{t("rootAdminFull")}</Tag>}
            {selectedUserIsSelf && <Tag color="blue">{t("currentLoginAccount")}</Tag>}
            <Tag color={selectedUser?.status === "ACTIVE" ? "success" : "default"}>{selectedUser?.status === "ACTIVE" ? t("statusActive") : selectedUser ? t("statusDisabled") : t("statusPending")}</Tag>
          </Space>
        )}
        footer={(
          <div className="flex items-center justify-between gap-3">
            <Button
              variant="destructive"
              className="gap-2"
              onClick={() => selectedUser && void deleteUsers([selectedUser.userId])}
              disabled={drawerMode === "create" || !selectedUser || selectedUserDangerActionDisabled}
              title={selectedUserIsSelf ? t("cannotDeleteSelf") : selectedUserIsRoot ? t("cannotDeleteRootAdmin") : undefined}
            >
              <Trash2 className="size-4" /> {t("delete")}
            </Button>
            <div className="flex gap-2">
              <Button variant="outline" onClick={closeDrawer}>{t("cancel")}</Button>
              <Button onClick={() => void submitUser()} disabled={actionUserId !== null}>
                {drawerMode === "create" ? t("createUser") : t("saveRoles")}
              </Button>
            </div>
          </div>
        )}
      >
        <div className="grid gap-4 xl:grid-cols-[300px_minmax(0,1fr)]">
          <aside className="space-y-4">
            <section className="admin-user-profile-panel">
              <AntAvatar
                size={104}
                src={form.avatarUrl || undefined}
                className="admin-user-avatar"
              >
                {drawerMode === "create" ? t("avatarNew") : avatarText(selectedUser, t)}
              </AntAvatar>
              <h3 className="mt-4 text-xl font-semibold">{drawerTitle(form, t)}</h3>
              <p className="mt-1 text-sm font-medium text-muted-foreground">{form.username || t("accountPending")}</p>
              <p className="mt-1 break-all font-mono text-[11px] text-muted-foreground">{selectedUser?.userId ?? t("uuidPending")}</p>
              <div className="mt-4 rounded-lg border border-white/55 bg-white/70 px-3 py-2 text-left shadow-sm dark:border-white/10 dark:bg-white/5">
                <p className="text-[11px] text-muted-foreground">{t("fieldIdentityNumber")}</p>
                <p className="mt-0.5 break-all text-sm font-semibold">{form.identityNumber || "-"}</p>
              </div>
              <div className="mt-4 flex flex-wrap justify-center gap-1.5">
                {selectedUserIsRoot && <Tag color="gold">{t("rootAdminBadge")}</Tag>}
                {selectedRoles.map((role) => {
                  const option = ROLE_OPTIONS.find((item) => item.value === role);
                  return (
                    <Badge key={role} variant={role === "admin" ? "default" : role === "teacher" ? "secondary" : "outline"}>
                      {option ? t(option.labelKey) : role}
                    </Badge>
                  );
                })}
              </div>
            </section>

            {drawerMode === "detail" && selectedUser && (
              <section className="admin-user-side-section">
                <div className="flex items-center justify-between gap-3">
                  <div>
                    <h3 className="text-sm font-semibold">{t("accountControl")}</h3>
                    <p className="text-xs text-muted-foreground">{t("accountControlHint")}</p>
                  </div>
                  <Tag color={selectedUser.status === "ACTIVE" ? "success" : "default"}>
                    {selectedUser.status === "ACTIVE" ? t("accountEnabled") : t("statusDisabled")}
                  </Tag>
                </div>
                <div className="mt-3 flex flex-wrap items-center gap-2">
                  {selectedUser.status === "FROZEN" ? (
                    <AntButton
                      icon={<Unlock className="size-4" />}
                      onClick={() => void updateStatus(selectedUser, "unfreeze")}
                      disabled={selectedUserDangerActionDisabled}
                      title={selectedUserIsSelf ? t("cannotUnfreezeSelf") : selectedUserIsRoot ? t("cannotEnableRootAdmin") : undefined}
                    >
                      {t("enableAccount")}
                    </AntButton>
                  ) : (
                    <AntButton
                      danger
                      icon={<Snowflake className="size-4" />}
                      onClick={() => void updateStatus(selectedUser, "freeze")}
                      disabled={selectedUserDangerActionDisabled}
                      title={selectedUserIsSelf ? t("cannotFreezeSelf") : selectedUserIsRoot ? t("cannotDisableRootAdmin") : undefined}
                    >
                      {t("disableAccount")}
                    </AntButton>
                  )}
                </div>
              </section>
            )}
          </aside>

          <main className="space-y-4">
            {drawerMode === "create" ? (
              <section className="admin-user-content-section">
                <div className="mb-3">
                  <h3 className="text-sm font-semibold">{t("basicInfo")}</h3>
                  <p className="text-xs text-muted-foreground">{t("basicInfoCreateHint")}</p>
                </div>
                <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
                  <Field label={t("fieldAccount")} value={form.username} onChange={(value) => patchForm("username", value)} required />
                  <Field label={t("fieldPassword")} value={form.password} onChange={(value) => patchForm("password", value)} type="password" required />
                  <Field label={t("fieldNameZh")} value={form.displayNameZh} onChange={(value) => patchForm("displayNameZh", value)} />
                  <Field label={t("fieldNameEn")} value={form.displayNameEn} onChange={(value) => patchForm("displayNameEn", value)} />
                  <Field label={t("fieldAvatar")} value={form.avatarUrl} onChange={(value) => patchForm("avatarUrl", value)} />
                  <Field label={t("fieldMobile")} value={form.mobile} onChange={(value) => patchForm("mobile", value)} />
                  <Field label={t("fieldEmail")} value={form.email} onChange={(value) => patchForm("email", value)} />
                  <Field label={t("fieldDepartment")} value={form.departmentInfo} onChange={(value) => patchForm("departmentInfo", value)} />
                  <Field label={t("fieldIdentityNumber")} value={form.identityNumber} onChange={(value) => patchForm("identityNumber", value)} />
                  <Field label={t("fieldSchool")} value={form.schoolName} onChange={(value) => patchForm("schoolName", value)} />
                  <Field label={t("fieldCollege")} value={form.collegeName} onChange={(value) => patchForm("collegeName", value)} />
                  <Field label={t("fieldMajor")} value={form.majorName} onChange={(value) => patchForm("majorName", value)} />
                </div>
              </section>
            ) : (
              <section className="admin-user-content-section">
                <div className="mb-3">
                  <h3 className="text-sm font-semibold">{t("basicInfo")}</h3>
                  <p className="text-xs text-muted-foreground">{t("basicInfoDetailHint")}</p>
                </div>
                <Descriptions
                  bordered
                  column={{ xs: 1, sm: 1, md: 2, xl: 3 }}
                  size="middle"
                  className="admin-user-descriptions"
                >
                  <Descriptions.Item label={t("fieldAccount")}>{form.username || "-"}</Descriptions.Item>
                  <Descriptions.Item label={t("table.name")}>{drawerTitle(form, t)}</Descriptions.Item>
                  <Descriptions.Item label={t("table.contact")}>{[form.mobile, form.email].filter(Boolean).join(" / ") || "-"}</Descriptions.Item>
                  <Descriptions.Item label={t("fieldDepartment")}>{form.departmentInfo || "-"}</Descriptions.Item>
                  <Descriptions.Item label={t("organization")} span={2}>{organizationLine(form)}</Descriptions.Item>
                </Descriptions>
              </section>
            )}

            <section className="admin-user-content-section">
              <h3 className="text-sm font-semibold">{t("rolePermissions")}</h3>
              <p className="mt-1 text-xs text-muted-foreground">{t("rolePermissionsHint")}</p>
              <div className="mt-3">
                <RoleCheckboxes roles={selectedRoles} onToggle={toggleRole} />
              </div>
            </section>

            {drawerMode === "detail" && selectedUser && (
              <section className="admin-user-content-section">
                <h3 className="text-sm font-semibold">{t("externalIdentities")}</h3>
                <div className="mt-3 grid gap-3 lg:grid-cols-3">
                  {EXTERNAL_IDENTITY_PROVIDERS.map((provider) => {
                    const identity = selectedUser.externalIdentities?.find((item) => item.provider === provider.provider && item.status !== "UNBOUND");
                    return (
                      <div key={provider.provider} className="admin-identity-card">
                        <div className="flex items-start justify-between gap-3">
                          <div>
                            <p className="font-medium">{identity ? providerLabel(identity.provider, identity.displayLabel, t) : t(provider.labelKey)}</p>
                            <Tag className="mt-2" color={identity ? "success" : "default"}>{identity ? t("bound") : t("unbound")}</Tag>
                          </div>
                          {identity && (
                            <AntButton
                              danger
                              type="text"
                              icon={<Unlink2 className="size-4" />}
                              onClick={() => void unbindIdentity(identity.id)}
                              disabled={actionUserId !== null}
                            >
                              {t("unbind")}
                            </AntButton>
                          )}
                        </div>
                        {identity ? (
                          <div className="mt-4 space-y-2 text-xs text-muted-foreground">
                            <p className="break-all font-mono">{identitySubject(identity)}</p>
                            <p>{[identity.employeeNo, identity.tenantKey].filter(Boolean).join(" / ") || t("noExtension")}</p>
                          </div>
                        ) : (
                          <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={t("unbound")} className="my-2" />
                        )}
                      </div>
                    );
                  })}
                </div>
                {(selectedUser.externalIdentities ?? []).some((identity) => !EXTERNAL_IDENTITY_PROVIDERS.some((provider) => provider.provider === identity.provider)) && (
                  <div className="mt-3 rounded-lg border border-dashed p-3">
                    <p className="text-xs font-medium text-muted-foreground">{t("otherIdentities")}</p>
                    <Space className="mt-2 flex flex-wrap" size={[8, 8]}>
                      {(selectedUser.externalIdentities ?? [])
                        .filter((identity) => !EXTERNAL_IDENTITY_PROVIDERS.some((provider) => provider.provider === identity.provider))
                        .map((identity) => (
                          <Tag key={identity.id} color={identity.status === "UNBOUND" ? "default" : "blue"}>
                            {t("identityLine", { provider: providerLabel(identity.provider, identity.displayLabel, t), status: identity.status === "UNBOUND" ? t("unbound") : t("bound") })}
                          </Tag>
                        ))}
                    </Space>
                  </div>
                )}
              </section>
            )}
          </main>
        </div>
      </Drawer>
    </div>
  );
}

function Stat({ label, value }: { label: string; value: number }) {
  return (
    <Card>
      <CardContent className="p-4">
        <p className="text-2xl font-bold">{value}</p>
        <p className="text-xs text-muted-foreground">{label}</p>
      </CardContent>
    </Card>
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
  const t = getTranslations("Admin.users");
  return (
    <div className="flex flex-wrap gap-2">
      {ROLE_OPTIONS.map((role) => (
        <label key={role.value} className="inline-flex h-8 items-center gap-2 rounded-lg border border-border px-3 text-sm">
          <input
            type="checkbox"
            checked={roles.includes(role.value)}
            onChange={() => onToggle(role.value)}
            className="size-4"
          />
          {t(role.labelKey)}
        </label>
      ))}
    </div>
  );
}
