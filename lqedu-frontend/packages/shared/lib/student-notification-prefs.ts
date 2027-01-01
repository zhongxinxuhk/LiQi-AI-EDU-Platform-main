"use client";

import { useEffect, useRef, useState } from "react";

/**
 * 用户偏好持久化 Hook：直连后端 lqedu-ops (/api/ops/preferences/me)，跨设备持久化至 PostgreSQL。
 */
export function usePersistedPrefs<T extends Record<string, unknown>>(
  prefKey: string,
  defaults: T
): [T, (updater: (prev: T) => T) => void, string | null] {
  const defaultsRef = useRef(defaults);
  const [prefs, setPrefs] = useState<T>(defaults);
  const [savedAt, setSavedAt] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/ops/preferences/me", { cache: "no-store" });
        if (!res.ok) return;
        const map = (await res.json()) as Record<string, string>;
        const raw = map?.[prefKey];
        if (raw && active) {
          const parsed = JSON.parse(raw) as Partial<T>;
          setPrefs({ ...defaultsRef.current, ...parsed });
        }
      } catch {
        // 后端不可达时保留默认配置，不阻断页面展示
      }
    })();
    return () => {
      active = false;
    };
  }, [prefKey]);

  const update = (updater: (prev: T) => T) => {
    setPrefs((prev) => {
      const next = updater(prev);
      void (async () => {
        try {
          const res = await fetch(`/api/ops/preferences/me/${encodeURIComponent(prefKey)}`, {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ value: JSON.stringify(next) }),
          });
          if (res.ok) {
            setSavedAt(
              new Date().toLocaleTimeString("zh-CN", {
                hour: "2-digit",
                minute: "2-digit",
                second: "2-digit",
              })
            );
          }
        } catch {
          // ignore transient network errors
        }
      })();
      return next;
    });
  };

  return [prefs, update, savedAt];
}
