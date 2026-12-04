# lqedu-provisioner

> 计算调度面 · 供给器 ｜ 端口 `8091` ｜ 依据 TD §6.4

## 用途

把调度决策变成真实环境：调用 ComputeProvider 拉起容器/虚拟机、预热镜像、挂载存储、回收产物、保存检查点。

## 职责边界

**负责**

- Provider SPI 的实现调度（Docker / OpenStack / PVE / Slurm）
- 环境启动与幂等销毁
- 镜像预热与产物回传 S3
- 工作区会话对外 API（迁移自 workspace 包）

**不负责**

- 放置决策（属 scheduler）
- 镜像仓库本身（Harbor/Glance 由底座登记）

## 数据存储

- 工作区会话：`lab_workspace_session`
- 工作区运行态：`provisioner.workspace_runtime`（Flyway 独立 schema，记录实例、端点、错误和 TTL）

## 依赖

- Docker Engine / Docker CLI（当前 Docker provider）
- lqedu-iam（仅复用用户查询仓库，不装载 IAM 的 SecurityConfig / Controller）
- lqedu-node-agent（后续 gRPC 下发）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl compute/lqedu-provisioner spring-boot:run
```

IDEA：运行配置 `lqedu-provisioner`（已随仓库提供，Spring Boot 类型，支持 Debug）。

本地 Docker Desktop 没有 gVisor 时，需覆盖运行时：

```bash
LQEDU_GVISOR_RUNTIME=none \
LQEDU_WORKSPACE_IMAGE=jupyter/base-notebook:latest \
./mvnw -pl compute/lqedu-provisioner spring-boot:run
```

镜像必须提前预热；启动时只做容器创建与健康检查，不拉镜像。

## 配置

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `LQEDU_PROVISIONER_ENABLED` | `true` | 是否允许创建真实环境 |
| `LQEDU_DOCKER_COMMAND` | `docker` | Docker CLI 命令 |
| `LQEDU_DOCKER_POOL_ID` | `docker-local` | 资源池标识 |
| `LQEDU_WORKSPACE_IMAGE` | `jupyter/base-notebook:latest` | 工作区镜像 |
| `LQEDU_GVISOR_RUNTIME` | 空 | 生产填 `runsc`；本地填 `none` |
| `LQEDU_WORKSPACE_CPU_CORES` | `2` | 容器 CPU 限额 |
| `LQEDU_WORKSPACE_MEMORY_MB` | `4096` | 容器内存限额 |
| `LQEDU_WORKSPACE_STARTUP_TIMEOUT` | `PT30S` | 等待 Jupyter 就绪的上限 |
| `LQEDU_WORKSPACE_SESSION_TTL` | `PT4H` | 工作区 TTL |
| `LQEDU_WORKSPACE_REAP_INTERVAL_MS` | `30000` | TTL 扫描间隔 |
| `LQEDU_PROVISIONER_ADMIN_USERNAME` | `admin` | 供网关/内部调用使用的 Basic 用户 |
| `LQEDU_PROVISIONER_ADMIN_PASSWORD` | `admin` | 生产必须覆盖 |

## API

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/workspaces/start` | 幂等启动；返回会话、真实 Jupyter 代理地址与 TTL |
| `DELETE` | `/api/workspaces/{sessionId}` | 幂等销毁；重复调用仍返回 `204` |
| `GET/POST/...` | `/api/workspaces/{sessionId}/proxy/jupyter/**` | 原样转发 Jupyter HTTP 请求 |
| `WebSocket` | `/api/workspaces/{sessionId}/proxy/jupyter/api/kernels/*/channels` | 转发二进制内核通道 |

容器只绑定 `127.0.0.1` 的随机端口；浏览器统一通过 provisioner 反向代理访问，不直接暴露容器端口。

## 当前状态

P6 的 Docker 供给链路已落地（ACR-25/26）：

- `POST /start` 调用 Docker provider 拉起真实 Jupyter 容器，实测 1–2 秒完成，返回 `RUNNING`。
- Jupyter HTTP 页面与 `/api/status` 经 provisioner 代理返回 `200`。
- 内核 WebSocket 使用 `v1.kernel.websocket.jupyter.org` 二进制协议，经代理完成 `kernel_info_reply`。
- `workspace_runtime` 到期后，调度回收任务销毁容器并把会话/运行态置为 `STOPPED`。
- `DELETE` 两次均返回 `204`；容器已不存在时按 attemptId 定位并忽略删除错误。

尚未接入：scheduler 的 `LaunchSpec` 事件消费、node-agent gRPC 下发、S3 产物回传。当前 Docker provider 直接运行在 provisioner 主机。

## 环境供给流程

```mermaid
sequenceDiagram
  autonumber
  participant SCH as lqedu-scheduler
  participant PROV as lqedu-provisioner
  participant SPI as Docker Provider
  participant DOCKER as Docker Engine
  participant RT as Jupyter 容器
  participant S3 as S3 / MinIO

  SCH->>PROV: 放置决策 + LaunchSpec
  PROV->>SPI: launch(attemptId, basePath)
  SPI->>DOCKER: docker run（仅回环随机端口）
  DOCKER->>RT: 启动 Jupyter
  SPI->>RT: 轮询 /api/status（上限 30s）
  PROV->>DOCKER: docker port / 运行态落库
  PROV-->>SCH: RUNNING / 失败
  RT-->>PROV: HTTP / WebSocket 内核通道
  PROV->>S3: 产物 / 检查点回传（后续）
```

- 上层不得出现 `if (provider == OPENSTACK)`；新增算力类型只扩展 SPI。
- 启动、停止、销毁必须幂等；重复指令不得重复创建资源。
- 工作区会话默认 TTL `PT4H`，到期回收并回传产物。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Spring gRPC | 与环境供给服务通信，`spring-boot-starter-grpc-server` | https://github.com/spring-projects/spring-grpc |
| Spring WebSocket | Jupyter 内核通道双向转发，`spring-boot-starter-websocket` | https://github.com/spring-projects/spring-framework |
| Spring JDBC | 数据库访问（Spring Framework） | https://github.com/spring-projects/spring-framework |
| Flyway | `provisioner` schema 迁移 | https://github.com/flyway/flyway |
| PostgreSQL JDBC | 运行态持久化 | https://github.com/pgjdbc/pgjdbc |
| Spring Boot Test / H2 | 单元测试 | https://github.com/spring-projects/spring-boot |

以上仅列直接依赖，不展开 Maven 传递依赖。
