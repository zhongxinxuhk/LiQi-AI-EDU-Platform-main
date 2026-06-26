import { setRequestLocale } from "next-intl/server";
import CoursesContent from "./courses-content";

type Props = {
  params: Promise<{ locale: string }>;
};

export default async function StudentCoursesPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <CoursesContent />;
}
