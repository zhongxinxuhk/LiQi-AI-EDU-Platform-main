import { setRequestLocale } from "next-intl/server";
import { MessageDetailContent } from "./message-detail";

type Props = { params: Promise<{ locale: string; id: string }> };

export default async function Page({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <MessageDetailContent />;
}
