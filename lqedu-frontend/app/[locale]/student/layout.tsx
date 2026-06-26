import { setRequestLocale } from "next-intl/server";
import { StudentShell } from "@/components/layouts/student-shell";

type Props = {
  children: React.ReactNode;
  params: Promise<{ locale: string }>;
};

export default async function StudentLayout({ children, params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);

  return (
    <StudentShell>{children}</StudentShell>
  );
}
