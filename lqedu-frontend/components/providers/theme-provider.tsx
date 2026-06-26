"use client";

import { ThemeProvider as NextThemesProvider } from "next-themes";

/**
 * Theme provider wrapper.
 *
 * Note: next-themes v0.4 renders an inline <script> tag inside its component
 * tree to prevent flash-of-wrong-theme (FOUC). React 19 logs a warning for
 * this ("Encountered a script tag while rendering React component"). This is a
 * known cosmetic warning and does NOT affect functionality — the script
 * executes correctly and theme switching works as expected.
 *
 * See: https://github.com/pacocoursey/next-themes/issues/319
 */
export function ThemeProvider({ children }: { children: React.ReactNode }) {
  return (
    <NextThemesProvider
      attribute="class"
      defaultTheme="system"
      enableSystem
      disableTransitionOnChange
    >
      {children}
    </NextThemesProvider>
  );
}
