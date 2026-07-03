"use client";

import { usePathname } from "@/lib/navigation";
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
