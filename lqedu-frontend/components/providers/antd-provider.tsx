"use client";
import { App, ConfigProvider, theme } from "antd";
import zhCN from "antd/locale/zh_CN";
import type { ReactNode } from "react";

/** 三端共用 Ant Design token；局部业务页面不得再定义另一套品牌色。 */
export function AntdProvider({ children }: { children: ReactNode }) {
  return <ConfigProvider locale={zhCN} button={{ autoInsertSpace: false }} theme={{
    algorithm: theme.defaultAlgorithm,
    token: { colorPrimary: "#1677ff", borderRadius: 8, fontSize: 14, controlHeight: 36,
      colorBgLayout: "#f5f7fa", colorText: "#1f2937",
      fontFamily: '-apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif' },
    components: { Layout: { headerBg: "#ffffff", siderBg: "#ffffff" },
      Menu: { itemBorderRadius: 6, itemHeight: 42 }, Card: { headerFontSize: 16 },
      Table: { headerBg: "#fafafa" } },
  }}><App className="platform-app">{children}</App></ConfigProvider>;
}
