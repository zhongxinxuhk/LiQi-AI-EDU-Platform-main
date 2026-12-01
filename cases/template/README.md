# 实验案例模板

1. 复制本目录，在 `cases/` 下用英文小写和连字符命名新目录。
2. 把案例数据放入 `data/`，在这里记录数据来源、学习目标、实验步骤、提交要求和预期结果。
3. 从 `case.py` 开始实现。共用镜像将案例目录复制到 `/lab`，以普通用户运行 `python case.py`，并把结果写到标准输出。样例程序输出 `case=template`、`sample_count=3`。
4. 从仓库根目录构建镜像，把 `template` 替换为新目录名，然后断网运行一次。

```sh
docker build --build-arg CASE=template -t lqedu-case-template ./cases
docker run --rm --network none --read-only lqedu-case-template
```

公共镜像提供 Python 标准库。需要第三方库的案例可在自身目录提供锁定依赖的独立 Dockerfile，并在案例说明里记录构建命令。需要保留的学生提交物在平台接入时由平台指定保存路径。
