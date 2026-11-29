export type LabType = "coding" | "training" | "data";
export type LabStatus = "available" | "inProgress" | "completed" | "expired";
export type WorkbenchType = "jupyter" | "vscode" | "terminal" | "ai-studio";

export interface LabStep {
  title: string;
  description: string;
  estimatedMinutes: number;
  status: "done" | "current" | "pending";
}

export interface LabResource {
  label: string;
  value: string;
}

export interface WorkbenchOption {
  type: WorkbenchType;
  name: string;
  description: string;
  bestFor: string;
  startup: string;
}

export interface LabExperiment {
  id: string;
  name: string;
  type: LabType;
  environment: string;
  deadline: string;
  status: LabStatus;
  course: string;
  progress: number;
  duration: string;
  level: string;
  summary: string;
  objectives: string[];
  tags: string[];
  resources: LabResource[];
  workbenches: WorkbenchOption[];
  steps: LabStep[];
}

export const LAB_EXPERIMENTS: LabExperiment[] = [
  {
    id: "1",
    name: "Python 基础编程练习",
    type: "coding",
    environment: "JupyterLab",
    deadline: "2026-07-15",
    status: "inProgress",
    course: "Python 机器学习",
    progress: 58,
    duration: "90 分钟",
    level: "基础",
    summary: "通过 Notebook 完成变量、控制流、函数和数据结构训练，建立后续 AI 实验所需的 Python 编程基础。",
    objectives: ["掌握 Python 基础语法", "完成 8 个代码单元测试", "提交实验报告和运行截图"],
    tags: ["Python", "Notebook", "自动评测"],
    resources: [
      { label: "CPU", value: "2 vCPU" },
      { label: "内存", value: "4 GB" },
      { label: "存储", value: "10 GB" },
      { label: "镜像", value: "python-ml:3.11" },
    ],
    workbenches: [
      { type: "jupyter", name: "JupyterLab", description: "Notebook、文件、终端一体化，适合逐步运行代码。", bestFor: "交互式编程", startup: "约 12 秒" },
      { type: "vscode", name: "VS Code Web", description: "完整代码编辑器体验，适合多文件工程。", bestFor: "工程化练习", startup: "约 18 秒" },
      { type: "terminal", name: "终端", description: "轻量命令行环境，适合快速运行脚本和检查结果。", bestFor: "命令行训练", startup: "约 6 秒" },
    ],
    steps: [
      { title: "环境检查", description: "确认 Python、pip、Notebook Kernel 正常。", estimatedMinutes: 10, status: "done" },
      { title: "基础语法练习", description: "完成变量、条件、循环和函数练习。", estimatedMinutes: 35, status: "current" },
      { title: "数据结构实训", description: "使用 list、dict、set 处理课程数据。", estimatedMinutes: 30, status: "pending" },
      { title: "提交报告", description: "上传 Notebook 和实验总结。", estimatedMinutes: 15, status: "pending" },
    ],
  },
  {
    id: "2",
    name: "NumPy 数据处理",
    type: "coding",
    environment: "JupyterLab",
    deadline: "2026-06-20",
    status: "completed",
    course: "Python 机器学习",
    progress: 100,
    duration: "120 分钟",
    level: "基础",
    summary: "使用 NumPy 完成数组创建、矩阵运算、广播机制和简单统计分析。",
    objectives: ["理解 ndarray", "完成矩阵运算任务", "提交结果分析"],
    tags: ["NumPy", "数组计算", "数据预处理"],
    resources: [
      { label: "CPU", value: "2 vCPU" },
      { label: "内存", value: "4 GB" },
      { label: "存储", value: "8 GB" },
      { label: "镜像", value: "numpy-lab:latest" },
    ],
    workbenches: [
      { type: "jupyter", name: "JupyterLab", description: "适合逐块运行数组计算过程。", bestFor: "数据处理", startup: "约 10 秒" },
      { type: "terminal", name: "终端", description: "适合复现实验脚本。", bestFor: "脚本复现", startup: "约 6 秒" },
    ],
    steps: [
      { title: "数组基础", description: "创建并索引多维数组。", estimatedMinutes: 25, status: "done" },
      { title: "矩阵计算", description: "完成矩阵乘法和归一化。", estimatedMinutes: 45, status: "done" },
      { title: "统计分析", description: "输出均值、方差和分布结果。", estimatedMinutes: 35, status: "done" },
      { title: "报告归档", description: "实验报告已提交。", estimatedMinutes: 15, status: "done" },
    ],
  },
  {
    id: "3",
    name: "线性回归模型训练",
    type: "training",
    environment: "VS Code Web",
    deadline: "2026-07-20",
    status: "inProgress",
    course: "机器学习基础",
    progress: 42,
    duration: "150 分钟",
    level: "进阶",
    summary: "使用 scikit-learn 构建线性回归模型，完成数据划分、模型训练、误差评估和可视化分析。",
    objectives: ["构建训练/测试集", "训练线性回归模型", "解释 MSE 和 R2 指标"],
    tags: ["scikit-learn", "回归", "模型评估"],
    resources: [
      { label: "CPU", value: "4 vCPU" },
      { label: "内存", value: "8 GB" },
      { label: "存储", value: "20 GB" },
      { label: "镜像", value: "sklearn:1.5" },
    ],
    workbenches: [
      { type: "vscode", name: "VS Code Web", description: "适合多文件训练代码和调试。", bestFor: "模型工程", startup: "约 18 秒" },
      { type: "jupyter", name: "JupyterLab", description: "适合边训练边记录分析过程。", bestFor: "实验记录", startup: "约 12 秒" },
      { type: "terminal", name: "终端", description: "适合运行训练脚本和评测命令。", bestFor: "批量训练", startup: "约 6 秒" },
    ],
    steps: [
      { title: "读取数据集", description: "检查数据字段和缺失值。", estimatedMinutes: 20, status: "done" },
      { title: "训练模型", description: "调整特征并完成模型训练。", estimatedMinutes: 55, status: "current" },
      { title: "评估指标", description: "计算 MSE、MAE、R2。", estimatedMinutes: 35, status: "pending" },
      { title: "可视化报告", description: "输出拟合曲线和实验结论。", estimatedMinutes: 40, status: "pending" },
    ],
  },
  {
    id: "4",
    name: "图像分类 CNN",
    type: "training",
    environment: "JupyterLab",
    deadline: "2026-08-01",
    status: "available",
    course: "深度学习原理与实践",
    progress: 0,
    duration: "180 分钟",
    level: "进阶",
    summary: "基于 PyTorch 搭建 CNN 图像分类模型，完成数据增强、训练、验证和混淆矩阵分析。",
    objectives: ["理解 CNN 基础结构", "完成模型训练", "分析分类错误样本"],
    tags: ["PyTorch", "CNN", "GPU"],
    resources: [
      { label: "GPU", value: "1 x T4" },
      { label: "CPU", value: "8 vCPU" },
      { label: "内存", value: "16 GB" },
      { label: "显存", value: "16 GB" },
    ],
    workbenches: [
      { type: "jupyter", name: "JupyterLab", description: "Notebook 训练和可视化最直观。", bestFor: "深度学习教学", startup: "约 20 秒" },
      { type: "vscode", name: "VS Code Web", description: "适合维护 dataset、model、train 多文件工程。", bestFor: "模型工程", startup: "约 25 秒" },
      { type: "terminal", name: "GPU 终端", description: "适合长训练任务和日志观察。", bestFor: "训练监控", startup: "约 8 秒" },
    ],
    steps: [
      { title: "数据集浏览", description: "查看类别分布和样本质量。", estimatedMinutes: 20, status: "pending" },
      { title: "模型搭建", description: "实现卷积、池化和分类层。", estimatedMinutes: 50, status: "pending" },
      { title: "GPU 训练", description: "运行训练并记录损失曲线。", estimatedMinutes: 80, status: "pending" },
      { title: "结果分析", description: "输出混淆矩阵和错误样本。", estimatedMinutes: 30, status: "pending" },
    ],
  },
  {
    id: "5",
    name: "数据可视化分析",
    type: "data",
    environment: "JupyterLab",
    deadline: "2026-06-18",
    status: "completed",
    course: "数据分析基础",
    progress: 100,
    duration: "100 分钟",
    level: "基础",
    summary: "使用 pandas、matplotlib 和 seaborn 完成数据清洗与可视化分析。",
    objectives: ["清洗 CSV 数据", "绘制关键图表", "提炼分析结论"],
    tags: ["pandas", "可视化", "报告"],
    resources: [
      { label: "CPU", value: "2 vCPU" },
      { label: "内存", value: "4 GB" },
      { label: "存储", value: "12 GB" },
      { label: "数据集", value: "sales.csv" },
    ],
    workbenches: [
      { type: "jupyter", name: "JupyterLab", description: "适合图表和文字分析并排记录。", bestFor: "分析报告", startup: "约 12 秒" },
    ],
    steps: [
      { title: "数据清洗", description: "处理缺失值和异常值。", estimatedMinutes: 30, status: "done" },
      { title: "图表设计", description: "绘制趋势、对比和分布图。", estimatedMinutes: 40, status: "done" },
      { title: "报告提交", description: "实验报告已提交。", estimatedMinutes: 30, status: "done" },
    ],
  },
  {
    id: "6",
    name: "大模型微调实验",
    type: "training",
    environment: "终端",
    deadline: "2026-08-15",
    status: "available",
    course: "大模型应用开发",
    progress: 0,
    duration: "240 分钟",
    level: "高级",
    summary: "使用 LoRA 对开源语言模型进行轻量微调，观察训练损失、评估输出质量并导出适配器。",
    objectives: ["准备指令数据集", "配置 LoRA 参数", "完成微调和推理验证"],
    tags: ["LLM", "LoRA", "GPU"],
    resources: [
      { label: "GPU", value: "1 x A10" },
      { label: "CPU", value: "12 vCPU" },
      { label: "内存", value: "32 GB" },
      { label: "显存", value: "24 GB" },
    ],
    workbenches: [
      { type: "terminal", name: "GPU 终端", description: "适合长任务训练、日志跟踪和模型导出。", bestFor: "大模型训练", startup: "约 10 秒" },
      { type: "ai-studio", name: "AI Studio", description: "提供参数面板、训练日志和推理测试区。", bestFor: "低代码调参", startup: "约 22 秒" },
      { type: "vscode", name: "VS Code Web", description: "适合修改训练脚本和配置文件。", bestFor: "脚本开发", startup: "约 25 秒" },
    ],
    steps: [
      { title: "数据准备", description: "上传并校验指令微调数据。", estimatedMinutes: 35, status: "pending" },
      { title: "参数配置", description: "设置 LoRA rank、学习率和 batch size。", estimatedMinutes: 30, status: "pending" },
      { title: "启动训练", description: "运行训练任务并观察日志。", estimatedMinutes: 140, status: "pending" },
      { title: "推理验证", description: "对比微调前后回答质量。", estimatedMinutes: 35, status: "pending" },
    ],
  },
  {
    id: "7",
    name: "RAG 检索增强",
    type: "coding",
    environment: "VS Code Web",
    deadline: "2026-07-25",
    status: "inProgress",
    course: "大模型应用开发",
    progress: 36,
    duration: "160 分钟",
    level: "进阶",
    summary: "构建文档切分、向量化、召回、重排和问答生成流程，完成一个可测试的 RAG 原型。",
    objectives: ["实现文档切分", "接入向量检索", "测试检索增强问答效果"],
    tags: ["RAG", "向量库", "LLM"],
    resources: [
      { label: "CPU", value: "6 vCPU" },
      { label: "内存", value: "16 GB" },
      { label: "存储", value: "30 GB" },
      { label: "向量库", value: "内置 Milvus" },
    ],
    workbenches: [
      { type: "vscode", name: "VS Code Web", description: "适合维护 RAG 工程代码。", bestFor: "应用开发", startup: "约 20 秒" },
      { type: "ai-studio", name: "AI Studio", description: "可视化调试召回结果和 Prompt。", bestFor: "链路调优", startup: "约 18 秒" },
      { type: "terminal", name: "终端", description: "适合启动 API 服务和调试日志。", bestFor: "服务调试", startup: "约 6 秒" },
    ],
    steps: [
      { title: "文档导入", description: "上传课程知识库资料。", estimatedMinutes: 20, status: "done" },
      { title: "向量化", description: "切分文档并写入向量库。", estimatedMinutes: 45, status: "current" },
      { title: "召回评估", description: "调整 topK 和重排策略。", estimatedMinutes: 45, status: "pending" },
      { title: "问答测试", description: "完成端到端问答效果评估。", estimatedMinutes: 50, status: "pending" },
    ],
  },
  {
    id: "8",
    name: "时序数据预测",
    type: "data",
    environment: "JupyterLab",
    deadline: "2026-06-10",
    status: "expired",
    course: "数据挖掘",
    progress: 18,
    duration: "130 分钟",
    level: "进阶",
    summary: "使用滑动窗口和回归模型完成时序数据预测，分析趋势、季节性和残差。",
    objectives: ["构造时间窗口特征", "训练预测模型", "分析预测误差"],
    tags: ["时间序列", "预测", "特征工程"],
    resources: [
      { label: "CPU", value: "4 vCPU" },
      { label: "内存", value: "8 GB" },
      { label: "存储", value: "16 GB" },
      { label: "数据集", value: "energy.csv" },
    ],
    workbenches: [
      { type: "jupyter", name: "JupyterLab", description: "适合时序图表和过程分析。", bestFor: "数据分析", startup: "约 12 秒" },
    ],
    steps: [
      { title: "数据理解", description: "观察趋势和周期性。", estimatedMinutes: 25, status: "done" },
      { title: "特征构造", description: "构造滑动窗口和滞后特征。", estimatedMinutes: 45, status: "current" },
      { title: "模型预测", description: "训练并评估预测模型。", estimatedMinutes: 40, status: "pending" },
      { title: "提交报告", description: "已超过截止时间。", estimatedMinutes: 20, status: "pending" },
    ],
  },
];

export function getLabExperiment(id: string) {
  return LAB_EXPERIMENTS.find((experiment) => experiment.id === id);
}

export function getDefaultWorkbench(experiment: LabExperiment): WorkbenchType {
  return experiment.workbenches[0]?.type ?? "jupyter";
}
