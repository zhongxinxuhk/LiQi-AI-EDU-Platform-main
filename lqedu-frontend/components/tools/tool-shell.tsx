"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Badge, Button, ConfigProvider, Result, Skeleton, Tabs, Tooltip } from "antd";
import type { BadgeProps, TabsProps } from "antd";
import { ArrowLeft, Expand, Minimize2, RefreshCw } from "lucide-react";
import { Link } from "@/lib/navigation";
import styles from "./tool-shell.module.css";

type ToolStatusTone = "success" | "processing" | "warning" | "error" | "default";

export interface ToolShellResource {
  label: string;
  value: string;
  tone?: ToolStatusTone;
}

export interface ToolShellTool {
  key: string;
  label: string;
  title: string;
  src: string;
  healthcheckUrl?: string;
  timeoutMs?: number;
  statusLabel: string;
  statusTone?: ToolStatusTone;
  resources?: ToolShellResource[];
}

export interface ToolShellProps {
  logoText?: string;
  courseName: string;
  taskName: string;
  backHref: string;
  tools: ToolShellTool[];
  initialToolKey?: string;
}

type FrameStatus = "loading" | "ready" | "error";

const badgeStatus: Record<ToolStatusTone, BadgeProps["status"]> = {
  success: "success",
  processing: "processing",
  warning: "warning",
  error: "error",
  default: "default",
};

export function ToolShell({
  logoText = "LiQi",
  courseName,
  taskName,
  backHref,
  tools,
  initialToolKey,
}: ToolShellProps) {
  const shellRef = useRef<HTMLDivElement>(null);
  const [activeKey, setActiveKey] = useState(initialToolKey ?? tools[0]?.key);
  const [retryMap, setRetryMap] = useState<Record<string, number>>({});
  const [isFullscreen, setIsFullscreen] = useState(false);

  const resolvedActiveKey = tools.some((tool) => tool.key === activeKey)
    ? activeKey
    : tools[0]?.key;
  const activeTool = useMemo(
    () => tools.find((tool) => tool.key === resolvedActiveKey) ?? tools[0],
    [resolvedActiveKey, tools]
  );

  useEffect(() => {
    const handleFullscreenChange = () => {
      setIsFullscreen(document.fullscreenElement === shellRef.current);
    };

    document.addEventListener("fullscreenchange", handleFullscreenChange);
    return () => document.removeEventListener("fullscreenchange", handleFullscreenChange);
  }, []);

  const tabItems: TabsProps["items"] = tools.map((tool) => ({
    key: tool.key,
    label: tool.label,
  }));

  const retryTool = useCallback((key: string) => {
    setRetryMap((current) => ({
      ...current,
      [key]: (current[key] ?? 0) + 1,
    }));
  }, []);

  const toggleFullscreen = useCallback(async () => {
    if (!shellRef.current) return;

    if (document.fullscreenElement === shellRef.current) {
      await document.exitFullscreen();
      return;
    }

    await shellRef.current.requestFullscreen();
  }, []);

  if (!activeTool) {
    return null;
  }

  return (
    <ConfigProvider
      theme={{
        token: {
          colorPrimary: "#6f2a7e",
          colorSuccess: "#2f7d4f",
          colorWarning: "#a16207",
          colorError: "#b42318",
          colorText: "#2d211b",
          colorTextSecondary: "#6f6258",
          colorBorder: "#e8ded2",
          colorBgContainer: "#fffdfa",
          borderRadius: 6,
          fontFamily: "var(--font-sans), ui-sans-serif, system-ui, sans-serif",
          fontFamilyCode: "var(--font-geist-mono), ui-monospace, SFMono-Regular, monospace",
        },
      }}
    >
      <div ref={shellRef} className={styles.shell}>
        <header className={styles.toolbar}>
          <div className={styles.identity}>
            <div className={styles.logo}>{logoText}</div>
            <div className={styles.breadcrumbs} aria-label="实验路径">
              <span>{courseName}</span>
              <span className={styles.separator}>/</span>
              <span>{taskName}</span>
              <span className={styles.separator}>/</span>
              <strong>{activeTool.title}</strong>
            </div>
          </div>

          <Tabs
            activeKey={activeTool.key}
            className={styles.tabs}
            items={tabItems}
            onChange={setActiveKey}
          />

          <div className={styles.actions}>
            <div className={styles.statusCluster} aria-label="资源状态">
              <Badge status={badgeStatus[activeTool.statusTone ?? "processing"]} text={activeTool.statusLabel} />
              {(activeTool.resources ?? []).map((resource) => (
                <span key={resource.label} className={styles.metric} data-tone={resource.tone ?? "default"}>
                  <span>{resource.label}</span>
                  <strong>{resource.value}</strong>
                </span>
              ))}
            </div>

            <Tooltip title={isFullscreen ? "退出全屏" : "全屏"}>
              <Button
                aria-label={isFullscreen ? "退出全屏" : "全屏"}
                className={styles.iconButton}
                icon={isFullscreen ? <Minimize2 size={15} /> : <Expand size={15} />}
                onClick={toggleFullscreen}
              />
            </Tooltip>

            <Link href={backHref} className={styles.backLink}>
              <ArrowLeft size={15} />
              返回列表
            </Link>
          </div>
        </header>

        <main className={styles.viewport}>
          {tools.map((tool) => (
            <ToolFrame
              key={`${tool.key}-${retryMap[tool.key] ?? 0}`}
              tool={tool}
              active={tool.key === activeTool.key}
              onRetry={() => retryTool(tool.key)}
            />
          ))}
        </main>
      </div>
    </ConfigProvider>
  );
}

function ToolFrame({
  tool,
  active,
  onRetry,
}: {
  tool: ToolShellTool;
  active: boolean;
  onRetry: () => void;
}) {
  const [status, setStatus] = useState<FrameStatus>("loading");
  const [errorReason, setErrorReason] = useState("");

  useEffect(() => {
    let cancelled = false;
    const timeoutMs = tool.timeoutMs ?? 15000;

    const timeout = window.setTimeout(() => {
      if (cancelled) return;
      setStatus((current) => {
        if (current === "ready") return current;
        setErrorReason(`${tool.title} 在 ${Math.round(timeoutMs / 1000)} 秒内未响应，可能仍在启动或代理未连通。`);
        return "error";
      });
    }, timeoutMs);

    if (tool.healthcheckUrl) {
      fetch(tool.healthcheckUrl, { cache: "no-store", credentials: "include" })
        .then((response) => {
          if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
          }
        })
        .catch((error: Error) => {
          if (cancelled) return;
          window.clearTimeout(timeout);
          setErrorReason(`${tool.title} 健康检查失败：${error.message}。请确认反向代理和后端服务已就绪。`);
          setStatus("error");
        });
    }

    return () => {
      cancelled = true;
      window.clearTimeout(timeout);
    };
  }, [tool.healthcheckUrl, tool.timeoutMs, tool.title]);

  return (
    <section className={styles.framePane} data-active={active}>
      {/* If the upstream tool sets X-Frame-Options or frame-ancestors too strictly,
          strip/override those headers at the Vercel/Cloudflare reverse proxy layer. */}
      {/* 实验工具页一律以 sandbox 承载：仅放行脚本 / 同源 / 表单 / 下载，
          不授予 allow-top-navigation / allow-popups / allow-modals，防止代理页
          跳出控制台或劫持顶层窗口；同源代理（BFF /api/workspaces/**）需要
          allow-same-origin 才能携带会话 Cookie。 */}
      <iframe
        src={tool.src}
        title={tool.title}
        className={styles.iframe}
        allow="clipboard-read; clipboard-write; fullscreen"
        sandbox="allow-scripts allow-same-origin allow-forms allow-downloads"
        onLoad={() => setStatus((current) => (current === "error" ? current : "ready"))}
        onError={() => {
          setErrorReason(`${tool.title} 无法加载，请检查服务端口、代理路径和访问权限。`);
          setStatus("error");
        }}
      />

      {active && status === "loading" && (
        <div className={styles.overlay}>
          <div className={styles.loadingPanel}>
            <Skeleton active paragraph={{ rows: 5 }} title={{ width: 220 }} />
          </div>
        </div>
      )}

      {active && status === "error" && (
        <div className={styles.overlay}>
          <Result
            status="warning"
            title={`${tool.title} 暂不可用`}
            subTitle={errorReason}
            extra={
              <Button icon={<RefreshCw size={15} />} onClick={onRetry}>
                重试
              </Button>
            }
          />
        </div>
      )}
    </section>
  );
}
