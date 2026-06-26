import { setRequestLocale } from "next-intl/server";
import { ScheduleContent } from "./schedule-content";

type Props = { params: Promise<{ locale: string }> };

export default async function SchedulePage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <ScheduleContent />;
}
