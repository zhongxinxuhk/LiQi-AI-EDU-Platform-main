import { setRequestLocale } from "next-intl/server";
import { CompetitionContent } from "./competition-content";

type Props = { params: Promise<{ locale: string }> };

export default async function CompetitionPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <CompetitionContent />;
}
