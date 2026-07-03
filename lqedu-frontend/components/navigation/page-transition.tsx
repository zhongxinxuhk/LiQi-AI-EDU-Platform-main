"use client";

import { usePathname } from "@/i18n/navigation";
import { cn } from "@/lib/utils";

export function PageTransition({
  children,
  className,
}: {
  children: React.ReactNode;
  className?: string;
}) {
  const pathname = usePathname();

  return (
    <div key={pathname} className={cn("page-transition-shell", className)}>
      {children}
    </div>
  );
}
