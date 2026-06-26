import { setRequestLocale } from "next-intl/server";
import { RobotManageContent } from "./robot-content";

type Props = { params: Promise<{ locale: string }> };

export default async function Page({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <RobotManageContent />;
}
