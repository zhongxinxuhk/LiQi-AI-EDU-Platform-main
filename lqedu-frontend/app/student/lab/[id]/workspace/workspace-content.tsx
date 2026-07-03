"use client";

import { ToolShell, type ToolShellTool } from "@/components/tools/tool-shell";
import { type LabExperiment, type WorkbenchType } from "@/lib/student-labs";

const TOOL_PROXY_PATHS = {
  jupyter: process.env.NEXT_PUBLIC_JUPYTERLAB_PATH ?? "/tools/jupyter/lab",
  jupyterHealth: process.env.NEXT_PUBLIC_JUPYTERLAB_HEALTH_PATH ?? "/tools/jupyter/api/status",
  mlflow: process.env.NEXT_PUBLIC_MLFLOW_PATH ?? "/tools/mlflow/",
  mlflowHealth: process.env.NEXT_PUBLIC_MLFLOW_HEALTH_PATH ?? "/tools/mlflow/health",
  tensorboard: process.env.NEXT_PUBLIC_TENSORBOARD_PATH ?? "/tools/tensorboard/",
  tensorboardHealth: process.env.NEXT_PUBLIC_TENSORBOARD_HEALTH_PATH ?? "/tools/tensorboard/",
};

function withExperimentContext(url: string, experiment: LabExperiment) {
  const separator = url.includes("?") ? "&" : "?";
  return `${url}${separator}experimentId=${encodeURIComponent(experiment.id)}`;
}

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
  // Cloudflare/Vercel 反向代理需要把三个工具统一转成同源路径，并移除或放宽
  // X-Frame-Options / Content-Security-Policy frame-ancestors，否则浏览器会拒绝 iframe 嵌入。
  const tools: ToolShellTool[] = [
    {
      key: "jupyter",
      label: "Notebook 编程",
      title: "JupyterLab",
      src: withExperimentContext(TOOL_PROXY_PATHS.jupyter, experiment),
      healthcheckUrl: TOOL_PROXY_PATHS.jupyterHealth,
      timeoutMs: 18000,
      statusLabel: "Kernel 运行中",
      statusTone: "processing",
      resources: [
        { label: "CPU", value: experiment.resources.find((item) => item.label === "CPU")?.value ?? "2 vCPU" },
        { label: "MEM", value: experiment.resources.find((item) => item.label === "内存")?.value ?? "4 GB" },
      ],
    },
    {
      key: "mlflow",
      label: "实验跟踪",
      title: "MLflow",
      src: withExperimentContext(TOOL_PROXY_PATHS.mlflow, experiment),
      healthcheckUrl: TOOL_PROXY_PATHS.mlflowHealth,
      timeoutMs: 15000,
      statusLabel: "Tracking 就绪",
      statusTone: "success",
      resources: [
        { label: "RUNS", value: "12" },
        { label: "MODEL", value: "v3" },
      ],
    },
    {
      key: "tensorboard",
      label: "训练可视化",
      title: "TensorBoard",
      src: withExperimentContext(TOOL_PROXY_PATHS.tensorboard, experiment),
      healthcheckUrl: TOOL_PROXY_PATHS.tensorboardHealth,
      timeoutMs: 15000,
      statusLabel: "训练日志同步中",
      statusTone: "warning",
      resources: [
        { label: "GPU", value: experiment.resources.find((item) => item.label === "GPU")?.value ? "42%" : "N/A", tone: "warning" },
        { label: "STEP", value: "1.2k" },
      ],
    },
  ];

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
