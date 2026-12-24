# AI 教学实验包

这十二个实验使用模拟数据，适合已学过 Python 基本语法的学生。建议先从清洗数据开始，用分类和回归验证模型，再研究无标签数据，完成教学楼用电预测后，再探索神经网络、文本分类和知识库检索。最后用注意力、引用核验和工具调用三个实验学习大模型应用原理。合计建议用时 570 分钟。

| 实验指导书 | 课程任务及建议分级 | 数据来源 | 要回答的问题 | 用时 |
| --- | --- | --- | --- | --- |
| [数据预处理](data-preprocessing/) | 编程基础 · L1 验证 | [11 条传感器记录](data-preprocessing/data/sensors.csv) | 改变去重顺序会怎样影响填充值？ | 25 分钟 |
| [KNN 分类与评估](knn-classification/) | 机器学习基础 · L2 应用 | [固定种子生成 200 条样本](knn-classification/case.py) | 标准化后，哪一类的误判减少得更多？ | 35 分钟 |
| [线性回归预测耗电量](linear-regression/) | 机器学习基础 · L2 应用 | [20 条设备运行记录](linear-regression/data/energy.csv) | 异常值会怎样影响斜率和测试误差？ | 30 分钟 |
| [K-means 聚类](kmeans-clustering/) | 无监督学习 · L2 应用 | [15 个二维坐标](kmeans-clustering/data/measurements.csv) | 多分一组能否让分组更易解释？ | 35 分钟 |
| [PCA 降维](pca-reduction/) | 特征工程 · L2 应用 | [8 个包裹的体积和质量](pca-reduction/data/parcels.csv) | 为什么保留更多方差，体积估计反而更差？ | 35 分钟 |
| [时序数据预测](time-series-forecast/) | 数据挖掘 · L3 综合项目 | [42 天的教学楼用电量](time-series-forecast/data/energy.csv) | 怎样用过去的数据选模型，再逐日验证？ | 130 分钟 |
| [神经网络学习异或](neural-xor/) | 深度学习入门 · L2 应用 | 4 组异或输入 | 多训练几轮能纠正哪一条预测？ | 40 分钟 |
| [校园工单文本分类](text-classification/) | 自然语言处理 · L2 应用 | 16 条模拟工单 | 去掉主题词后，分类还可靠吗？ | 45 分钟 |
| [RAG 知识库检索评估](rag-retrieval/) | 大模型应用 · L2 应用 | 5 段模拟课程说明和 5 个问题 | 扩大候选范围会怎样改变召回和排序？ | 45 分钟 |
| [因果注意力](causal-attention/) | 大模型原理 · L1 验证 | 4 个二维向量 | 后续词能改变当前位置的输出吗？ | 40 分钟 |
| [RAG 引用核验](rag-citations/) | 大模型应用 · L2 应用 | [实验九候选及新增问题](rag-citations/data/candidates.json) | 哪些候选能支持答案？ | 50 分钟 |
| [数据分析助手](analysis-agent/) | Agent 工作流 · L3 综合 | [10 条提交记录](analysis-agent/data/progress.csv) | 怎样依据中间结果决定调用下一个工具或停止？ | 60 分钟 |

课程安排参考《有关建设下一代人工智能实训平台》第 5.4、5.5、5.7、8.3.3 节。教师可以选实验二或三做基础验证，选实验四、五做综合应用，使用实验六考查结构化数据建模、选参和误差分析。实验十至十二对应第 5.5.1、5.5.3、5.5.4 节，均在 CPU 上离线运行。实验十一使用原文抽取，实验十二使用规则规划，无需模型密钥。分级和用时供试教调整。

## 开课前检查

所有实验共用 [Dockerfile](Dockerfile)，使用 Linux 容器、CPU 和 Python 3.12 标准库。镜像名为 `lqedu-case-<目录名>`，构建参数 `CASE` 对应本目录下的实验目录名。初次构建需要能获取基础镜像，运行时使用普通用户、断网和只读文件系统。程序从 `/lab/data/` 读取随镜像分发的 CSV，KNN 在内存生成数据，异或输入写在代码中，检索读取 `/lab/data/library.json`。需要替换 CSV 时，可以把同名文件只读挂载到容器内的对应路径。

从仓库根目录执行以下命令，需本机安装 Python 3.8 以上版本和 Docker。脚本逐个构建实验和评测镜像，验证 25 份结果，临时修改的数据只保存在临时目录中。

```sh
python cases/verify.py
python -B -m unittest discover -s cases/tests -v
```

第二条命令在本机检查退化数据、时间顺序和错误提交等边界情况。学生按各实验指导书运行，提交结果和[实验报告](assessment/report-template.md)。教师按[评测说明](assessment/)核对数值、复核过程、记录反馈。

当前实验在本地 Docker 中独立运行，尚未连接平台的在线工作区和成绩系统。新增实验从[案例模板](template/)开始。
