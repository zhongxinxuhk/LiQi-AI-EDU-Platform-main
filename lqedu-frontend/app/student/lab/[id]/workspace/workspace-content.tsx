"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Alert, Button, Skeleton } from "antd";
import { ToolShell, type ToolShellTool } from "@/components/tools/tool-shell";
import { getTranslations } from "@/lib/static-translations";
import { getLab, getWorkspaceCapability, startWorkspace } from "@/lib/labs/api";
import { getInitialToolKey } from "@/lib/labs/workbench";
import type {
  LabExperiment,
  WorkbenchType,
  WorkspaceCapability,
  WorkspaceSession,
} from "@/lib/labs/types";

/**
 * 实验工作区（第 6 期：真实化，原 mock 会话已删除）。
 *
 * <p>启动前置条件：先取实验详情（面包屑展示）与后端实验环境能力声明；
 * 容器平台未接入（available=false）时直接呈现「实验环境未部署」错误态，
 * 不调用 startWorkspace，也不渲染假的工具外壳。
 */
export default function LabWorkspace({
  labId,
  workbenchType,
}: {
  labId: string;
  workbenchType: WorkbenchType;
}) {
  const t = getTranslations("Student.lab");
  const [lab, setLab] = useState<LabExperiment | null>(null);
  const [capability, setCapability] = useState<WorkspaceCapability | null>(null);
  const [workspace, setWorkspace] = useState<WorkspaceSession | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const bootWorkspace = useCallback(async (showLoading = true) => {
    if (showLoading) {
      setLoading(true);
    }
    setError("");

    try {
      const [labDetail, capabilityState] = await Promise.all([
        getLab(labId),
        getWorkspaceCapability(),
      ]);
      setLab(labDetail);
      setCapability(capabilityState);

      if (!capabilityState.available) {
        setWorkspace(null);
        setError(capabilityState.message ?? t("workspace.notDeployed"));
        return;
      }

      setWorkspace(await startWorkspace(labId, { workbenchType }));
    } catch (err) {
      setWorkspace(null);
      setError(err instanceof Error ? err.message : t("workspace.startFailed"));
    } finally {
      setLoading(false);
    }
  }, [labId, workbenchType, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void bootWorkspace(false);
    }, 0);
    return () => window.clearTimeout(timer);
  }, [bootWorkspace]);

  const tools = useMemo<ToolShellTool[]>(() => workspace?.tools ?? [], [workspace]);

  if (loading && !workspace) {
    return <WorkspaceLoading lab={lab} />;
  }

  if (error && !workspace) {
    const notDeployed = capability !== null && !capability.available;
    return (
      <div className="flex h-dvh items-center justify-center bg-[#fbfaf7] p-6">
        <div className="w-full max-w-xl space-y-4">
          <Alert
            type="error"
            showIcon
            message={notDeployed ? t("workspace.errorTitleNotDeployed") : t("workspace.errorTitleStartFailed")}
            description={error}
          />
          <Button type="primary" onClick={() => void bootWorkspace()}>
            {notDeployed ? t("workspace.recheck") : t("workspace.retryStart")}
          </Button>
        </div>
      </div>
    );
  }

  if (!lab || !workspace) {
    return <WorkspaceLoading lab={lab} />;
  }

  return (
    <ToolShell
      courseName={lab.course}
      taskName={lab.name}
      backHref="/student/lab"
      initialToolKey={getInitialToolKey(workbenchType)}
      tools={tools}
    />
  );
}

function WorkspaceLoading({ lab }: { lab: LabExperiment | null }) {
  const t = getTranslations("Student.lab");
  return (
    <div className="flex h-dvh items-center justify-center bg-[#fbfaf7] p-6">
      <div className="w-full max-w-2xl rounded-lg border border-[#e8ded2] bg-[#fffdfa] p-6">
        <div className="mb-5">
          <p className="text-sm text-[#6f6258]">{lab?.course ?? t("workspace.platformFallback")}</p>
          <h1 className="text-xl font-semibold text-[#2d211b]">
            {lab?.name ?? t("workspace.loadingLabInfo")}
          </h1>
        </div>
        <Skeleton active paragraph={{ rows: 4 }} />
      </div>
    </div>
  );
}
