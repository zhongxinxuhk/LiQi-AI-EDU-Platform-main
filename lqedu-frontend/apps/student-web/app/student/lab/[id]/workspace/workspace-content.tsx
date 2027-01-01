"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Alert, Button, Skeleton } from "antd";
import { ToolShell, type ToolShellTool } from "@/components/tools/tool-shell";
import { type LabExperiment, type WorkbenchType } from "@/lib/student-labs";
import type { WorkspaceSession } from "@/lib/workspace";

function getInitialToolKey(workbenchType: WorkbenchType) {
  if (workbenchType === "terminal" || workbenchType === "ai-studio") {
    return "tensorboard";
  }

  return "jupyter";
}

export default function LabWorkspace({
  experiment,
  workbenchType,
}: {
  experiment: LabExperiment;
  workbenchType: WorkbenchType;
}) {
  const [workspace, setWorkspace] = useState<WorkspaceSession | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const startWorkspace = useCallback(async (showLoading = true) => {
    if (showLoading) {
      setLoading(true);
    }
    setError("");

    try {
      const response = await fetch(`/api/labs/${encodeURIComponent(experiment.id)}/workspace/start`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({ workbenchType }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "启动实验工作区失败。");
      }
      setWorkspace(body);
    } catch (err) {
      setError(err instanceof Error ? err.message : "启动实验工作区失败。");
    } finally {
      setLoading(false);
    }
  }, [experiment.id, workbenchType]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void startWorkspace(false);
    }, 0);
    return () => window.clearTimeout(timer);
  }, [startWorkspace]);

  const tools = useMemo<ToolShellTool[]>(() => workspace?.tools ?? [], [workspace]);

  if (loading && !workspace) {
    return <WorkspaceLoading experiment={experiment} />;
  }

  if (error && !workspace) {
    return (
      <div className="flex h-dvh items-center justify-center bg-[#fbfaf7] p-6">
        <div className="w-full max-w-xl space-y-4">
          <Alert
            type="error"
            showIcon
            message="实验工作区启动失败"
            description={error}
          />
          <Button type="primary" onClick={() => void startWorkspace()}>
            重试启动
          </Button>
        </div>
      </div>
    );
  }

  return (
    <ToolShell
      courseName={experiment.course}
      taskName={experiment.name}
      backHref="/student/lab"
      initialToolKey={getInitialToolKey(workbenchType)}
      tools={tools}
    />
  );
}

function WorkspaceLoading({ experiment }: { experiment: LabExperiment }) {
  return (
    <div className="flex h-dvh items-center justify-center bg-[#fbfaf7] p-6">
      <div className="w-full max-w-2xl rounded-lg border border-[#e8ded2] bg-[#fffdfa] p-6">
        <div className="mb-5">
          <p className="text-sm text-[#6f6258]">{experiment.course}</p>
          <h1 className="text-xl font-semibold text-[#2d211b]">{experiment.name}</h1>
        </div>
        <Skeleton active paragraph={{ rows: 4 }} />
      </div>
    </div>
  );
}
