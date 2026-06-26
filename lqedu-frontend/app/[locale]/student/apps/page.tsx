import { setRequestLocale } from "next-intl/server";
import { AppsContent } from "./apps-content";

type Props = { params: Promise<{ locale: string }> };

export default async function AppsPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <AppsContent />;
}
