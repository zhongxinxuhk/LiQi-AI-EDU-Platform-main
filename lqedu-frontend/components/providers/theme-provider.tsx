"use client";

import { createContext, useContext, useEffect } from "react";

/**
 * 全站白色主题（2026-10-08 用户指令）。
 *
 * <p>平台统一使用浅色（白色）主题，不再提供深色 / 跟随系统切换：主题与操作系统
 * 偏好（`prefers-color-scheme`）及历史 `localStorage.theme` 一律无关，恒定浅色。
 * `globals.css` 的 `.dark` 变量与深色样式保留但当前不可达（回退成本低）；
 * 任何组件都不应再向 `<html>` 添加 `dark` 类。
 */
type ResolvedTheme = "light";

interface ThemeContextValue {
  theme: ResolvedTheme;
  resolvedTheme: ResolvedTheme;
}

const LIGHT_THEME: ThemeContextValue = { theme: "light", resolvedTheme: "light" };

const ThemeContext = createContext<ThemeContextValue>(LIGHT_THEME);

export function useTheme() {
  return useContext(ThemeContext);
}

export function ThemeProvider({ children }: { children: React.ReactNode }) {
  useEffect(() => {
    document.documentElement.classList.remove("dark");
  }, []);

  return <ThemeContext.Provider value={LIGHT_THEME}>{children}</ThemeContext.Provider>;
}
