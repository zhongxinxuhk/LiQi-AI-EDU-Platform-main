"use client";

import { useState } from "react";

export function usePersistedPrefs<T extends Record<string, unknown>>(
  storageKey: string,
  defaults: T
): [T, (updater: (prev: T) => T) => void, string | null] {
  const [prefs, setPrefs] = useState<T>(() => {
    if (typeof window === "undefined") return defaults;
    try {
      const raw = localStorage.getItem(storageKey);
      if (!raw) return defaults;
      return { ...defaults, ...(JSON.parse(raw) as Partial<T>) };
    } catch {
      return defaults;
    }
  });
  const [savedAt, setSavedAt] = useState<string | null>(null);

  const update = (updater: (prev: T) => T) => {
    setPrefs((prev) => {
      const next = updater(prev);
      if (typeof window !== "undefined") {
        try {
          localStorage.setItem(storageKey, JSON.stringify(next));
        } catch {
          // ignore storage quota
        }
      }
      setSavedAt(new Date().toLocaleTimeString("zh-CN", { hour: "2-digit", minute: "2-digit", second: "2-digit" }));
      return next;
    });
  };

  return [prefs, update, savedAt];
}
