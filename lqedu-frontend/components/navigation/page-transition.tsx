"use client";

import { useEffect, useRef, useState } from "react";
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
  const mountedRef = useRef(false);
  const [switching, setSwitching] = useState(false);

  useEffect(() => {
    if (!mountedRef.current) {
      mountedRef.current = true;
      return;
    }

    setSwitching(true);
    const timer = setTimeout(() => setSwitching(false), 420);

    return () => clearTimeout(timer);
  }, [pathname]);

  return (
    <div className={cn("page-transition-shell", switching && "is-switching", className)}>
      <div key={pathname} className="page-transition-frame">
        {children}
      </div>
    </div>
  );
}
