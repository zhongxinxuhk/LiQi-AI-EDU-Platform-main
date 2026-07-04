import type { Metadata } from "next";
import Script from "next/script";
import { Geist, Geist_Mono } from "next/font/google";
import { AntdRegistry } from "@ant-design/nextjs-registry";
import "antd/dist/reset.css";
import "./globals.css";
import { ThemeProvider } from "@/components/providers/theme-provider";
import { NavigationProgress } from "@/components/navigation/navigation-progress";

const geistSans = Geist({
  variable: "--font-sans",
  subsets: ["latin"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const metadata: Metadata = {
  title: "LiQi AI 教育平台",
  description: "面向高校的 AI 教学演示与实训平台",
};

// Anti-flash theme script: runs in <head> during SSR, before React hydrates.
// This is a Server Component — the script is part of the HTML template,
// NOT a React component tree element, so React 19 does not warn about it.
const THEME_INIT_SCRIPT = `(function(){try{var t=localStorage.getItem('theme');var d=document.documentElement;if(!t||t==='system'){t=window.matchMedia('(prefers-color-scheme:dark)').matches?'dark':'light'}if(t==='dark')d.classList.add('dark');else d.classList.remove('dark')}catch(e){}})()`;

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html
      lang="zh-CN"
      suppressHydrationWarning
      className={`${geistSans.variable} ${geistMono.variable} h-full antialiased`}
    >
      <body suppressHydrationWarning className="min-h-full flex flex-col">
        <Script id="theme-init" strategy="beforeInteractive" dangerouslySetInnerHTML={{ __html: THEME_INIT_SCRIPT }} />
        <AntdRegistry>
          <ThemeProvider>
            <NavigationProgress />
            {children}
          </ThemeProvider>
        </AntdRegistry>
      </body>
    </html>
  );
}
