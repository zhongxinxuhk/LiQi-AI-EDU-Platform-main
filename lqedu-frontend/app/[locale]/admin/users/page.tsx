import { setRequestLocale } from "next-intl/server";
import { AdminUsersContent } from "@/components/admin/admin-users-content";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminUsersPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <AdminUsersContent />;
}
