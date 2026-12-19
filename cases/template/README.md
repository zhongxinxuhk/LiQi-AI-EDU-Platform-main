# 实验案例模板

1. 复制本目录，在 `cases/` 下用英文小写和连字符命名新目录。
2. 在指导书中写明课程、任务类型、难度、先修知识、用时和学习目标。把可分发的数据放入 `data/`，记录来源、单位、列名和缺失值处理方式。用程序生成数据时，写出生成方法和随机种子。
3. 从 `case.py` 开始实现。共用镜像将案例目录复制到 `/lab`，以普通用户运行 `python case.py`，并把结果写到标准输出。样例程序输出 `case=template`、`sample_count=3`。
4. 从仓库根目录构建镜像，把 `template` 替换为新目录名，然后断网运行一次。

```sh
docker build --build-arg CASE=template -t lqedu-case-template ./cases
docker run --rm --network none --read-only lqedu-case-template
```

公共镜像提供 Python 标准库。需要第三方库的案例可在自身目录提供锁定依赖的独立 Dockerfile，并在案例说明里记录构建命令。需要保留的学生提交物在平台接入时由平台指定保存路径。

## 试教前验收

写出学生可以独立复现的步骤、每次改变的参数、预期结果和常见错误。每个阶段给出提交文件名和复核问题。综合项目还应明确分工、阶段成果和评价依据。学生可复制[报告模板](../assessment/report-template.md)记录操作和分析。

把案例加入[课程目录](../README.md)和[评测清单](../assessment/)。将核准的数值和字段写入 [expected.json](../assessment/data/expected.json)，在 [verify.py](../verify.py) 的 `RUNS` 中登记每份提交对应的参数。使用自有 Dockerfile 或额外输入时同步调整构建和挂载方式。

从仓库根目录运行 `python cases/verify.py` 核对镜像输出。在 [tests](../tests/) 添加一个会触发典型错误的测试，用 `python -B -m unittest discover -s cases/tests -v` 确认错误能被发现。评测只检查输出值，报告质量和复现过程由教师复核。
