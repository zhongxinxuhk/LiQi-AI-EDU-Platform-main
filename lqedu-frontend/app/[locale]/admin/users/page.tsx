import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import { Users, Search, Plus, Download, Filter, MoreHorizontal, Edit, Trash2, Shield } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminUsersPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <UsersContent />;
}

const USERS = [
  { id: "2024010001", name: "张明远", role: "student", department: "人工智能学院", status: "active", lastLogin: "2024-06-25 14:30" },
  { id: "2024010015", name: "李小红", role: "student", department: "人工智能学院", status: "active", lastLogin: "2024-06-25 10:15" },
  { id: "T2024001", name: "王教授", role: "teacher", department: "人工智能学院", status: "active", lastLogin: "2024-06-25 09:00" },
  { id: "T2024002", name: "李教授", role: "teacher", department: "计算机学院", status: "active", lastLogin: "2024-06-24 16:45" },
  { id: "A001", name: "系统管理员", role: "admin", department: "信息中心", status: "active", lastLogin: "2024-06-25 08:00" },
  { id: "2024010045", name: "赵思远", role: "student", department: "大数据学院", status: "disabled", lastLogin: "2024-06-10 11:20" },
];

function UsersContent() {
  const t = useTranslations("Admin.users");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" className="gap-2">
            <Download className="size-4" /> {t("import")}
          </Button>
          <Button className="gap-2">
            <Plus className="size-4" /> {t("createUser")}
          </Button>
        </div>
      </div>

      {/* 统计卡片 */}
      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: t("totalUsers"), value: "2,847", color: "text-blue-600" },
          { label: t("students"), value: "2,456", color: "text-green-600" },
          { label: t("teachers"), value: "386", color: "text-purple-600" },
          { label: t("admins"), value: "5", color: "text-orange-600" },
        ].map((stat) => (
          <Card key={stat.label}>
            <CardContent className="p-4 text-center">
              <p className={`text-2xl font-bold ${stat.color}`}>{stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      {/* 搜索与筛选 */}
      <div className="flex gap-3">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder={t("searchPlaceholder")} className="h-9 pl-9" />
        </div>
        <Button variant="outline" size="sm" className="gap-1">
          <Filter className="size-3" /> {t("filter")}
        </Button>
      </div>

      {/* 用户列表 */}
      <Card>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full">
              <thead>
                <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                  <th className="px-4 py-3">{t("table.id")}</th>
                  <th className="px-4 py-3">{t("table.name")}</th>
                  <th className="px-4 py-3">{t("table.role")}</th>
                  <th className="px-4 py-3">{t("table.department")}</th>
                  <th className="px-4 py-3">{t("table.status")}</th>
                  <th className="px-4 py-3">{t("table.lastLogin")}</th>
                  <th className="px-4 py-3">{t("table.actions")}</th>
                </tr>
              </thead>
              <tbody>
                {USERS.map((user) => (
                  <tr key={user.id} className="border-b transition-colors hover:bg-accent/50">
                    <td className="px-4 py-3 text-sm">{user.id}</td>
                    <td className="px-4 py-3 text-sm font-medium">{user.name}</td>
                    <td className="px-4 py-3">
                      <Badge variant={user.role === "admin" ? "default" : user.role === "teacher" ? "secondary" : "outline"} className="text-[10px]">
                        {user.role === "student" ? t("roleStudent") : user.role === "teacher" ? t("roleTeacher") : t("roleAdmin")}
                      </Badge>
                    </td>
                    <td className="px-4 py-3 text-sm text-muted-foreground">{user.department}</td>
                    <td className="px-4 py-3">
                      <div className="flex items-center gap-1.5">
                        <div className={`size-2 rounded-full ${user.status === "active" ? "bg-green-500" : "bg-gray-400"}`} />
                        <span className="text-xs">{user.status === "active" ? t("statusActive") : t("statusDisabled")}</span>
                      </div>
                    </td>
                    <td className="px-4 py-3 text-xs text-muted-foreground">{user.lastLogin}</td>
                    <td className="px-4 py-3">
                      <div className="flex gap-1">
                        <Button variant="ghost" size="icon" className="size-7"><Edit className="size-3.5" /></Button>
                        <Button variant="ghost" size="icon" className="size-7"><Shield className="size-3.5" /></Button>
                        <Button variant="ghost" size="icon" className="size-7 text-destructive"><Trash2 className="size-3.5" /></Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
