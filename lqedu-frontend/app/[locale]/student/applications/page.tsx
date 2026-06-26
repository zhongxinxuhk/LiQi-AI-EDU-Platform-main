import { setRequestLocale } from "next-intl/server";
import { ApplicationsContent } from "./applications-content";

type Props = {
  params: Promise<{ locale: string }>;
};

export default async function ApplicationsPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <ApplicationsContent />;
}
