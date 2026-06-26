import { setRequestLocale } from "next-intl/server";
import { ExamContent } from "./exam-content";

type Props = { params: Promise<{ locale: string }> };

export default async function ExamPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <ExamContent />;
}
