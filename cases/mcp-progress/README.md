# 实验十四　用 MCP 查询实验进度

怎样让客户端只读班级汇总？建议用时 60 分钟。

本实验把[实验十二](../analysis-agent/)的匿名班级汇总做成一个本地只读工具。镜像内的客户端启动独立 Python 服务进程，双方通过标准输入输出交换 JSON-RPC 消息。课堂只用工具能力，资源与提示模板没有注册。无需访问真实教学系统。

从仓库根目录用 PowerShell 运行。

```powershell
docker build --build-arg CASE=mcp-progress -t lqedu-case-mcp-progress ./cases
docker run --rm --network none --read-only lqedu-case-mcp-progress --group A | Out-File -Encoding utf8 class-a.json
docker run --rm --network none --read-only lqedu-case-mcp-progress --group C | Out-File -Encoding utf8 missing.json
```

1. 在 [case.py](case.py) 的 `demo` 中跟踪初始化、就绪通知、工具发现、工具调用。为什么通知没有对应的响应？查看 `tools/list` 给出的参数类型和允许的字段。
2. 用 A 班结果复核提交率。C 符合参数格式，但[汇总文件](data/groups.json)里没有 C 班，返回工具错误。对比未知工具名引发的协议错误。运行时终端上的审计行写入 stderr，提交文件只保留 stdout。
3. 服务只读取固定汇总文件，工具名和返回字段均有白名单。审计行只记录调用类型和结果。识别一个仍需平台负责的边界，例如如何判断某名教师是否能看 A 班。这里没有接入真实账户或授权系统。

### 接入练习

要让自己的 MCP 客户端启动这个工具服务，把启动命令设为 `docker`，参数按下列顺序传入。保留 `-i`，不要分配终端。服务等待客户端发来的单行 JSON 请求，输入流关闭后退出。

```sh
docker run --rm -i --network none --read-only lqedu-case-mcp-progress --stdio
```

服务演示 MCP 2025-11-25 的 stdio 和工具子集。参照官方[初始化流程](https://modelcontextprotocol.io/specification/2025-11-25/basic/lifecycle)、[传输约定](https://modelcontextprotocol.io/specification/2025-11-25/basic/transports)和[工具协议](https://modelcontextprotocol.io/specification/2025-11-25/server/tools)。

### 提交

提交 `class-a.json`、`missing.json` 和 [report.md](../assessment/report-template.md)。画出交互顺序，解释无数据和工具名错误的区别。检查方式见[评测说明](../assessment/)。
