import type { Metadata } from "next";
import { Geist_Mono, Inter } from "next/font/google";
import { AntdRegistry } from "@ant-design/nextjs-registry";
import "antd/dist/reset.css";
import "./globals.css";
import "./tokens.css";
import { ThemeProvider } from "@/components/providers/theme-provider";
import { NavigationProgress } from "@/components/navigation/navigation-progress";
import { LicenseAttributionGate } from "@/components/legal/license-attribution-gate";

// 修复：原DM_Sans 不含中文字形，中文全部回退到系统字体。
// 现改为 Inter（拉丁/数字）+ 系统中文字体栈，中文由 PingFang SC / Noto Sans SC 承接。
const inter = Inter({
  variable: "--font-inter",
  subsets: ["latin"],
  weight: ["400", "500", "600", "700"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const metadata: Metadata = {
  title: "FORGE AI LAB 砺器 · 人工智能实验室",
  description: "高校人工智能教学、实验与算力调度平台",
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html
      lang="zh-CN"
      suppressHydrationWarning
      className={`${inter.variable} ${geistMono.variable} h-full antialiased`}
    >
      <head>
        <script
          dangerouslySetInnerHTML={{
            __html: `(function(){try{var t=localStorage.getItem('theme');var d=document.documentElement;if(!t||t==='system'){t=window.matchMedia('(prefers-color-scheme:dark)').matches?'dark':'light'}if(t==='dark')d.classList.add('dark');else d.classList.remove('dark')}catch(e){}})()`,
          }}
        />
      </head>
      <body suppressHydrationWarning className="min-h-full flex flex-col">
        <AntdRegistry>
          <ThemeProvider>
            <NavigationProgress />
            {children}
            <LicenseAttributionGate />
          </ThemeProvider>
        </AntdRegistry>
      </body>
    </html>
  );
}
