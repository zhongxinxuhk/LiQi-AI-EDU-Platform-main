import { Suspense } from "react";
import { UniversityLogin } from "@/components/auth/university-login";
import { getTranslations } from "@/lib/static-translations";

export default function LoginPage() {
  const t = getTranslations("Login.university");
  return (
    <Suspense fallback={null}>
      <UniversityLogin
        title={t("accountTitle")}
        subtitle={t("accountSubtitle")}
        accountPlaceholder={t("accountPlaceholder")}
      />
    </Suspense>
  );
}
