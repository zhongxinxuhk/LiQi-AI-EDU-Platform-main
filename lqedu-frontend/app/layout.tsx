import type { Metadata } from "next";
import { AntdRegistry } from "@ant-design/nextjs-registry";
import "antd/dist/reset.css";
import "./globals.css";
import "./antd-platform.css";
import { ThemeProvider } from "@/components/providers/theme-provider";
import { AntdProvider } from "@/components/providers/antd-provider";
import { NavigationProgress } from "@/components/navigation/navigation-progress";
import { getTranslations } from "@/lib/static-translations";

const tMetadata = getTranslations("Metadata");

export const metadata: Metadata = {
  title: tMetadata("title"),
  description: tMetadata("description"),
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
      className="h-full antialiased"
    >
      <body suppressHydrationWarning className="min-h-full flex flex-col">
        <AntdRegistry>
          <ThemeProvider>
            <AntdProvider>
              <NavigationProgress />
              {children}
            </AntdProvider>
          </ThemeProvider>
        </AntdRegistry>
      </body>
    </html>
  );
}
