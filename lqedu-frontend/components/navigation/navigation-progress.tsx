"use client";

import { useEffect, useRef, useState } from "react";
import { usePathname } from "@/lib/navigation";
import { onNavigationFeedback } from "@/lib/navigation-feedback";

export function NavigationProgress() {
  const pathname = usePathname();
  const [visible, setVisible] = useState(false);
  const [settling, setSettling] = useState(false);
  const timeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    const clearTimer = () => {
      if (timeoutRef.current) {
        clearTimeout(timeoutRef.current);
        timeoutRef.current = null;
      }
    };

    const start = (event: MouseEvent) => {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
        return;
      }

      const target = event.target as HTMLElement | null;
      const anchor = target?.closest("a[href]") as HTMLAnchorElement | null;
      if (!anchor) return;

      const url = new URL(anchor.href);
      if (url.origin !== window.location.origin) return;
      if (url.hash && url.pathname === window.location.pathname) return;
      if (url.pathname === window.location.pathname && url.search === window.location.search) return;

      clearTimer();
      setSettling(false);
      setVisible(true);
      timeoutRef.current = setTimeout(() => {
        setSettling(true);
        timeoutRef.current = setTimeout(() => setVisible(false), 220);
      }, 5000);
    };

    const finish = () => {
      clearTimer();
      setSettling(true);
      timeoutRef.current = setTimeout(() => setVisible(false), 220);
    };

    const unsubscribe = onNavigationFeedback((detail) => {
      clearTimer();

      if (detail.phase === "done") {
        finish();
        return;
      }

      setSettling(false);
      setVisible(true);
      timeoutRef.current = setTimeout(finish, 6000);
    });

    document.addEventListener("click", start, true);
    return () => {
      document.removeEventListener("click", start, true);
      unsubscribe();
      clearTimer();
    };
  }, []);

  useEffect(() => {
    if (!visible) return;
    if (timeoutRef.current) clearTimeout(timeoutRef.current);
    const frame = requestAnimationFrame(() => {
      setSettling(true);
      timeoutRef.current = setTimeout(() => setVisible(false), 220);
    });

    return () => cancelAnimationFrame(frame);
  }, [pathname, visible]);

  if (!visible) return null;

  return (
    <div
      aria-hidden="true"
      className={settling ? "navigation-progress is-settling" : "navigation-progress"}
    />
  );
}
