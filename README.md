<p align="center">
  <img src="docs/assets/brand/forge-ai-lab.png" width="380" alt="FORGE AI LAB · LiQi AI 实训平台" />
</p>

<h1 align="center">砺器 AI 实训平台</h1>
<p align="center">LiQi AI EDU Platform · 面向高校 AI 教学、实验与算力调度的一体化平台</p>

<p align="center">
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-0f766e" />
  <img alt="Spring Boot 4.2" src="https://img.shields.io/badge/Spring%20Boot-4.2-6db33f" />
  <img alt="Next.js 16" src="https://img.shields.io/badge/Next.js-16-000000" />
  <img alt="Source-Available" src="https://img.shields.io/badge/License-Source--Available%201.1-0ea5e9" />
</p>

> **来源与署名（不得移除）**
>
> - 项目：LiQi AI 实训平台（砺器 / LiQi-AI-EDU-Platform）
> - 原始仓库：<https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main>
> - 开发者 / 维护者：XU ZHONGXIN
> - 版权人：海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究院
> - 研发合作：海口希灵赛斯网络科技有限责任公司、通用人工智能安全研究院、海南软件职业技术学院
> - 联系方式：mail@sec.hn.cn
> - 许可：[LiQi AI EDU Platform Source-Available License 1.1](./LICENSE)

> **许可性质**
>
> 本仓库属于**源码公开（source-available）**，不是 OSI 定义的开源项目。源码用于技术交流、学习参考与成果展示；**允许高校等教育机构在机构内部用于非盈利教学、实验与科研**，但**禁止商业用途、对外服务、再分发与换皮套用**。任何部署都必须在每个前端页面持续、显著地展示原始仓库与作者信息，不得以白色字体、透明色、移出视口、折叠页脚等方式隐藏。完整条款以 [LICENSE](./LICENSE) 为准。

## 目录

- [项目简介](#项目简介)
- [核心能力](#核心能力)
- [技术栈](#技术栈)
- [总体架构](#总体架构)
- [服务架构](#服务架构)
- [计算架构](#计算架构)
- [部署架构](#部署架构)
- [关键服务流程](#关键服务流程)
- [目录说明](#目录说明)
- [快速开始](#快速开始)
- [配置说明](#配置说明)
- [生产部署要点](#生产部署要点)
- [常用命令](#常用命令)
- [文档](#文档)
- [研发合作单位](#研发合作单位)
- [许可证与署名](#许可证与署名)
- [贡献约定](#贡献约定)

## 项目简介

砺器 AI 实训平台面向高校人工智能教学与实训场景，提供学生、教师、管理员三端体验，覆盖课程与班级、实验模板与自动评测、在线实验工作区、算力与镜像资源管理、审计合规与平台运维。

平台采用「业务控制面 / 计算调度面 / 系统底座面」三面分层：

- **业务控制面**负责身份、教务、实验与审计等业务语义；
- **计算调度面**负责作业排队、算力当量、适配放置、环境供给与节点执行；
- **系统底座面**负责数据源、中间件、任务引擎、服务目录与健康观测，但**不进入业务数据路径**。

前端为 Next.js 16 三端合一应用，后端为 Java 21 + Spring Boot 4.2 微服务集群，中间件由 Docker Compose 编排；计算面通过 Provider SPI 对接 Docker + gVisor、OpenStack、Proxmox VE 与 Slurm。

## 核心能力

| 端 / 层 | 能力 |
| --- | --- |
| 学生端 | 课程学习、课表、实验与在线工作区、考试、竞赛、AI 助手、通知、个人资料 |
| 教师端 | 课程与班级管理、实验任务、成绩评分、学习监控、AI 教学工具 |
| 管理端 | 用户与角色、课程 / 实验模板、镜像 / 存储 / 算力资源、监控告警、审计与合规、系统设置 |
| 业务控制面 | SM2 登录挑战、会话与角色、组织与班级、实验模板与评测、审计写入与导出 |
| 计算调度面 | 作业生命周期、κ 算力当量、适配得分、时间窗预约、跨池借用、检查点抢占 |
| 系统底座面 | 数据源与中间件接入、连通性探测、后台任务引擎、服务目录、健康矩阵与告警 |
| 基础设施 | PostgreSQL、Redis、RabbitMQ、S3 / MinIO；Docker + gVisor / OpenStack / PVE / Slurm |

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Next.js 16（App Router）、React 19、TypeScript 5、Tailwind CSS v4、Ant Design 6、jose、sm-crypto |
| 后端 | Java 21、Spring Boot 4.2、Spring Cloud Gateway MVC、Spring Security、Spring Data Redis、Spring AMQP、gRPC、Flyway / Liquibase |
| 计算 | Provider SPI（Docker / OpenStack / Proxmox VE / Slurm）、Docker + gVisor、S3 / MinIO 检查点 |
| 数据 | PostgreSQL 16（业务库，按服务分 schema）、Redis 7（会话 / 限流 / 心跳）、RabbitMQ 3.13（事件流）、SQLite `sys.db`（底座配置） |
| 控制台 | Umi Max + Ant Design Pro，独立 SPA，默认端口 `8088` |
| 运维 | Maven Wrapper、Docker Compose、Nginx / SLB、Actuator 健康检查 |

## 总体架构

平台按「接入层 → 三面分层 → 数据与基础设施」组织。业务请求只经过网关进入业务 / 计算服务；控制台只管理配置与观测，不承载业务流量。

```mermaid
flowchart TB
  subgraph Client["客户端"]
    B["浏览器<br/>学生 / 教师 / 管理员"]
    CW["运维控制台<br/>lqedu-console-web :8088"]
  end

  subgraph Edge["接入层"]
    NG["Nginx / SLB<br/>TLS · WAF · 限流 · 双域名"]
  end

  subgraph Business["业务控制面 · business plane"]
    GW["lqedu-gateway :8080<br/>路由 / JWT / 限流 / 审计埋点"]
    IAM["lqedu-iam :8081<br/>身份 / 会话 / 角色 / 身份源"]
    ACA["lqedu-academic :8082<br/>组织 / 班级 / 成员"]
    LAB["lqedu-lab :8083<br/>实验模板 / 评测 / 成绩"]
    AUD["lqedu-audit :8084<br/>审计写入 / 查询 / 导出"]
  end

  subgraph Compute["计算调度面 · compute plane"]
    SCH["lqedu-scheduler :8090<br/>gRPC :9090<br/>队列 / 当量 / 放置 / 预约 / 抢占"]
    PROV["lqedu-provisioner :8091<br/>Provider SPI / 环境供给 / 产物回收"]
    AGENT["lqedu-node-agent :9100<br/>资源采集 / 心跳 / 指令 / 日志流"]
  end

  subgraph Console["系统底座面 · console plane"]
    CAPI["lqedu-console-api :8099<br/>数据源 / 中间件 / 任务 / 服务目录 / 监控"]
    SYS[("SQLite<br/>sys.db")]
  end

  subgraph Infra["数据与基础设施"]
    PG[("PostgreSQL / Kingbase / MySQL<br/>按服务分 schema")]
    REDIS[("Redis<br/>会话 / 限流 / 心跳")]
    MQ[("RabbitMQ Stream<br/>业务事件 / 审计事件")]
    S3[("S3 / MinIO<br/>镜像 / 产物 / 检查点")]
    RUNTIME["运行环境<br/>Docker + gVisor / OpenStack / PVE / Slurm"]
  end

  B --> NG
  CW --> CAPI
  NG --> GW
  GW --> IAM
  GW --> ACA
  GW --> LAB
  GW --> AUD
  GW --> SCH
  SCH --> PROV
  PROV --> AGENT
  AGENT --> RUNTIME
  IAM --> PG
  ACA --> PG
  LAB --> PG
  AUD --> PG
  SCH --> PG
  SCH --> REDIS
  PROV --> S3
  IAM -.->|"outbox 事件"| MQ
  LAB -.->|"outbox 事件"| MQ
  ACA -.->|"outbox 事件"| MQ
  MQ --> AUD
  CAPI --> SYS
  CAPI -.->|"配置下发 / 只读观测"| PG
  CAPI -.->|"配置下发"| REDIS
  CAPI -.->|"IAM 渠道配置"| IAM
```

**三条不可逾越的红线：**

| 红线 | 含义 | 验证方式 |
| --- | --- | --- |
| R1 底座不在数据路径 | 停掉 `lqedu-console-api`，网关路由、业务互调与已运行实验不受影响 | 停底座后回归核心链路 |
| R2 服务不共享库表 | 每个服务独占 schema，禁止跨 schema JOIN | 代码审查 Repository 的 schema 前缀 |
| R3 SQLite 只存配置与任务 | `sys_*` 表不存时序点、日志正文、作业运行态 | 表结构与代码审查 |

## 服务架构

服务之间只通过 HTTP、gRPC 与消息事件协作；业务服务不允许在运行期反向依赖底座。控制台保存 IAM 渠道配置属于控制面单向写入，不是业务运行期调用。

```mermaid
flowchart LR
  subgraph Access["接入与前端"]
    FE["Next.js 前端 :3000"]
    CWEB["Console Web :8088"]
  end

  subgraph Gateway["网关"]
    GW["lqedu-gateway :8080"]
  end

  subgraph Biz["业务控制面"]
    IAM["lqedu-iam :8081"]
    ACA["lqedu-academic :8082"]
    LAB["lqedu-lab :8083"]
    AUD["lqedu-audit :8084"]
  end

  subgraph Comp["计算调度面"]
    SCH["lqedu-scheduler :8090"]
    PROV["lqedu-provisioner :8091"]
    AG["lqedu-node-agent :9100"]
  end

  subgraph Base["系统底座"]
    CAPI["lqedu-console-api :8099"]
  end

  subgraph Data["数据与消息"]
    PG[("PostgreSQL")]
    RD[("Redis")]
    MQ[("RabbitMQ")]
    S3[("S3 / MinIO")]
  end

  FE -->|"HTTPS / REST"| GW
  CWEB -->|"REST"| CAPI
  GW -->|"REST"| IAM
  GW -->|"REST"| ACA
  GW -->|"REST"| LAB
  GW -->|"REST"| AUD
  GW -->|"REST / 提交作业"| SCH
  SCH -->|"gRPC / 启动与停止"| PROV
  PROV -->|"gRPC 双向流"| AG
  IAM --> PG
  ACA --> PG
  LAB --> PG
  AUD --> PG
  SCH --> PG
  SCH --> RD
  PROV --> S3
  IAM -.->|"outbox"| MQ
  ACA -.->|"outbox"| MQ
  LAB -.->|"outbox"| MQ
  MQ --> AUD
  CAPI -->|"配置 / 台账"| PG
  CAPI -.->|"渠道配置下发"| IAM
```

### 服务清单

| 服务 | 端口 | 职责 | 独占存储 | 上游 |
| --- | --- | --- | --- | --- |
| `lqedu-gateway` | 8080 | 路由、JWT 校验、限流、审计埋点 | Redis 限流桶 | Nginx / SLB |
| `lqedu-iam` | 8081 | 登录挑战、SM2、会话、角色、飞书 / 企微、SMTP | 业务库 `iam` | gateway |
| `lqedu-academic` | 8082 | 学校 / 院系 / 专业 / 班级 / 成员 / 审批 | 业务库 `academic` | gateway |
| `lqedu-lab` | 8083 | 实验模板、评测用例、提交与成绩 | 业务库 `lab` | gateway |
| `lqedu-audit` | 8084 | 审计写入、分页查询、合规导出 | 业务库 `audit` | gateway + MQ |
| `lqedu-scheduler` | 8090 / gRPC 9090 | 作业受理、队列、当量视图、放置、预约、借用、抢占 | PG `sched` + Redis | gateway + MQ |
| `lqedu-provisioner` | 8091 | Provider SPI、环境启停、镜像预热、产物回传、工作区会话 | 无（幂等 + 事件） | scheduler |
| `lqedu-node-agent` | 9100 | 节点资源采集、心跳、容器 / VM 执行、日志流 | 本地文件 | provisioner |
| `lqedu-console-api` | 8099 | 数据源、中间件、任务引擎、服务目录、健康告警、IAM 渠道 | SQLite `sys.db` | console-web |
| `lqedu-console-web` | 8088 | 运维控制台 SPA | 无 | — |

### 依赖规则

```text
gateway          → 业务 / 计算服务（仅 HTTP）
console-api      → 只读 Nacos / 数据库 / 中间件管理接口；向 iam 单向推送身份渠道配置
scheduler        → provisioner(gRPC) / academic(REST 读课表) / iam(REST 校验用户)
provisioner      → node-agent(gRPC) / Provider SPI
iam/academic/lab → 仅 common
audit            → 消费 MQ（单向）
```

禁止：`iam → academic`、`academic → scheduler`、任何业务服务在运行期 `→ console-api`。

## 计算架构

计算面直接落地《混合 GPU 弹性调度》专利模型：作业先进入队列，调度器依据算力当量视图计算适配得分，再做放置、预约、跨池借用或检查点抢占；供给器把决策变成真实环境，节点代理持续上报余量与日志。

```mermaid
flowchart TB
  J["作业提交<br/>type / greq / mreq / dest / prio / deadline"]
  Q["调度队列<br/>SUBMITTED → QUEUED"]
  KV["算力当量视图 κ<br/>算力 / 显存 / 带宽"]
  SCORE["适配得分<br/>U 利用率 · F 碎片 · A 亲和 · R 风险"]
  POLICY["策略与权重<br/>sys_schedule_param<br/>版本化 / 可回滚"]
  RES["资源决策<br/>时间窗预约 / 跨池借用 / 检查点抢占"]
  PLACE["放置决策<br/>PLACED + 决策明细"]
  PROV["环境供给<br/>PROVISIONING<br/>镜像预热 / 挂载 / 启动"]
  NODE["节点代理<br/>心跳 / 余量 / 指令 / 日志"]
  RUN["运行环境<br/>Docker + gVisor / OpenStack / PVE / Slurm"]
  CKPT[("检查点<br/>S3 / MinIO")]
  FB["反馈校正<br/>启动时延 / 排队 / 利用率 / 抢占次数"]

  J --> Q
  Q --> KV
  KV --> SCORE
  POLICY -.->|"权重"| SCORE
  SCORE --> RES
  RES --> PLACE
  PLACE --> PROV
  PROV --> NODE
  NODE --> RUN
  RUN --> FB
  FB -.->|"权重回写"| SCORE
  PLACE -.->|"抢占前保存"| CKPT
  CKPT -.->|"恢复作业"| Q
```

**算力当量：**

```text
κi = α·(Ci/C0) + β·(Mi/M0) + γ·(Bi/B0)      α + β + γ = 1
```

- `Ci / Mi / Bi`：半精度稠密算力、显存容量、显存带宽；`C0 / M0 / B0` 为基准型号。
- 教学实验默认 `(0.5, 0.3, 0.2)`，科研训练默认 `(0.3, 0.5, 0.2)`，按任务类别标定。

**适配得分：**

```text
Score(t, n) = w1·U(t, n) + w2·(1 − F(t, n)) + w3·A(t, n) − w4·R(t, n)
w1 + w2 + w3 + w4 = 1
```

- 教学实验默认 `(0.45, 0.25, 0.20, 0.10)`；科研训练默认 `(0.40, 0.30, 0.10, 0.20)`。
- 权重存放在 `sys_schedule_param`，带版本号，可回滚。

**Provider SPI：** Docker / OpenStack / Proxmox VE / Slurm 统一实现 `ComputeProvider`，上层不得出现 `if (provider == OPENSTACK)` 这类分支；新增算力类型只扩展 SPI，不改调度主流程。

## 部署架构

```mermaid
flowchart TB
  subgraph Public["公网 / 校园网"]
    U["用户浏览器"]
    OPS["运维人员"]
  end

  subgraph Edge["接入层 · DMZ"]
    NGX["Nginx / SLB<br/>443 · TLS · WAF · 限流"]
  end

  subgraph App["应用网段"]
    FE["Next.js 前端<br/>:3000"]
    GW["lqedu-gateway<br/>:8080"]
    BIZ["业务服务<br/>:8081 - :8084"]
    SCH["scheduler<br/>:8090 / :9090"]
    PROV["provisioner<br/>:8091"]
    CAPI["console-api<br/>:8099"]
    CWEB["console-web<br/>:8088"]
  end

  subgraph Data["数据网段"]
    PG[("PostgreSQL<br/>:7432")]
    RD[("Redis<br/>:8379")]
    MQ[("RabbitMQ<br/>:7672 / 管理台 :17672")]
    S3[("S3 / MinIO")]
  end

  subgraph Compute["计算网段"]
    N1["计算节点 1<br/>node-agent :9100"]
    N2["计算节点 N<br/>node-agent :9100"]
  end

  U --> NGX
  OPS --> NGX
  NGX --> FE
  NGX --> GW
  NGX --> CWEB
  FE -->|"/api/*"| GW
  GW --> BIZ
  GW --> SCH
  SCH --> PROV
  PROV --> N1
  PROV --> N2
  BIZ --> PG
  SCH --> PG
  SCH --> RD
  BIZ -.->|"事件"| MQ
  MQ -->|"审计事件"| BIZ
  PROV --> S3
  CAPI --> PG
  CWEB --> CAPI
```

**部署形态：**

| 形态 | 适用 | 规格 | 组成 |
| --- | --- | --- | --- |
| 单机 P1–P5 | 开发 / 试点 | 16C / 32G / 500G SSD | 8 个进程 + PG + Redis + RabbitMQ + MinIO（Compose） |
| 标准 P6+ | 院系生产 | 3 节点，每节点 16C32G | 业务与调度 2 副本；底座单实例 + 冷备 |
| 大规模 > 2000 并发容器 | 校级 | 独立 K8s | 重新评估调度层承载与存储带宽 |

**端口分配：**

| 端口 | 服务 | 暴露范围 |
| --- | --- | --- |
| 443 / 80 | Nginx | 公网（仅 443） |
| 3000 | Next.js 前端 | 反向代理 |
| 8080 | gateway | 127.0.0.1 / 内网 |
| 8081–8084 | 业务服务 | 内网 |
| 8090 / 9090 | scheduler | 内网 |
| 8091 | provisioner | 内网 |
| 8099 | console-api | 内网 + 白名单 |
| 8088 | console-web | 内网 + 白名单 |
| 9100 | node-agent | 计算节点内网 |
| 5432 / 7432 / 3306 / 8123 | 数据库 | 仅应用网段 |

## 关键服务流程

### 1. 登录认证流程

```mermaid
sequenceDiagram
  autonumber
  participant U as 用户浏览器
  participant FE as Next.js 前端
  participant GW as lqedu-gateway
  participant IAM as lqedu-iam
  participant DB as PostgreSQL iam
  participant AUD as lqedu-audit

  U->>FE: 打开登录页
  FE->>GW: GET /api/auth/challenge
  GW->>IAM: 转发挑战请求
  IAM->>DB: 读取用户与密钥版本
  IAM-->>FE: challengeId + SM2 公钥
  U->>FE: 输入账号与口令
  FE->>FE: SM2 加密口令 + 时间戳
  FE->>GW: POST /api/auth/login
  GW->>IAM: 校验挑战 / 解密 / 校验密码
  IAM->>DB: 校验用户 / 创建会话
  IAM-->>FE: 会话 Cookie + 角色
  IAM-->>AUD: 登录审计事件
  FE-->>U: 跳转角色首页
```

要点：

- 前端只持有 SM2 公钥，口令在浏览器内加密；服务端校验挑战一次性与时间戳偏移。
- 会话通过 HttpOnly Cookie 承载，网关只做校验与上下文透传，不保存业务会话。
- 登录成功 / 失败 / 锁定均写入审计，供合规查询与告警。

### 2. 实验与作业启动流程

```mermaid
sequenceDiagram
  autonumber
  participant S as 学生端
  participant LAB as lqedu-lab
  participant SCH as lqedu-scheduler
  participant PROV as lqedu-provisioner
  participant AG as lqedu-node-agent
  participant RT as 运行环境
  participant AUD as lqedu-audit

  S->>LAB: 提交实验 / 评测
  LAB->>SCH: 创建作业（镜像 / 资源 / 时限）
  SCH->>SCH: 排队 + 当量视图 + 适配得分
  SCH->>PROV: 放置决策 + 启动指令
  PROV->>AG: gRPC 下发 launch
  AG->>RT: 创建容器 / 虚拟机
  RT-->>AG: 启动结果 + 日志流
  AG-->>PROV: 状态与心跳
  PROV-->>SCH: RUNNING / 失败
  SCH-->>LAB: 作业状态事件
  LAB->>AUD: 记录实验审计
  LAB-->>S: 工作区地址 / 评测结果
```

要点：

- 提交只落库并返回 `jobId`，不阻塞等待环境就绪。
- 环境供给使用幂等键 `attemptId`，重复下发不会重复创建容器。
- 工作区会话默认 TTL 为 `PT4H`，到期回收；产物回传 S3 后释放节点。

### 3. 作业生命周期与抢占

```mermaid
stateDiagram-v2
  [*] --> SUBMITTED
  SUBMITTED --> QUEUED
  QUEUED --> PLACED
  PLACED --> PROVISIONING
  PROVISIONING --> RUNNING
  RUNNING --> PAUSED
  PAUSED --> RUNNING
  RUNNING --> FINISHING
  FINISHING --> SUCCEEDED
  QUEUED --> CANCELED
  PLACED --> CANCELED
  PROVISIONING --> FAILED
  RUNNING --> FAILED
  RUNNING --> PREEMPTED
  PREEMPTED --> QUEUED
  SUCCEEDED --> [*]
  FAILED --> [*]
  CANCELED --> [*]
```

- `PREEMPTED` 作业从检查点恢复后重新入队，不丢失已完成进度。
- 调度面重启后从 `sched.job` 恢复队列；Redis 心跳 TTL 30s，节点失联自动摘除。

### 4. 审计事件流程

```mermaid
sequenceDiagram
  autonumber
  participant BIZ as 业务 / 计算服务
  participant DB as 业务库 outbox
  participant MQ as RabbitMQ Stream
  participant AUD as lqedu-audit
  participant PG as PostgreSQL audit
  participant CW as 控制台

  BIZ->>DB: 业务事务 + outbox 同库写入
  DB-->>MQ: relay 投递事件
  MQ->>AUD: 消费审计事件（幂等）
  AUD->>PG: 写入审计日志
  CW->>AUD: 分页查询 / 导出
  AUD-->>CW: 审计结果
```

要点：

- outbox 与业务同事务，保证「业务落库 ⇒ 事件必发」。
- 消费端用 `processed_event` 去重，失败进入重试与补偿任务。
- 审计库独立 schema，业务服务不得直接读写。

### 5. 控制台数据源探测流程

```mermaid
sequenceDiagram
  autonumber
  participant OPS as 运维人员
  participant CW as console-web
  participant CAPI as console-api
  participant DS as 数据源 / 中间件
  participant SYS as SQLite sys.db

  OPS->>CW: 新增 / 编辑数据源
  CW->>CAPI: POST /api/console/datasources/test
  CAPI->>DS: 建立连接 / 执行探针
  DS-->>CAPI: 延迟 / 版本 / 错误码
  CAPI->>SYS: 保存配置与探测结果
  CAPI-->>CW: 探测结果
  CW-->>OPS: 展示在线 / 离线 / 延迟
```

要点：

- 探针按协议执行，不做“端口通即在线”的误判。
- 底座只管理中间件，不进入业务数据路径；探测失败不阻塞业务启动。
- 变更、启停与工单操作全部写审计。

## 目录说明

```text
.
├── lqedu-frontend/                 Next.js 前端（学生 / 教师 / 管理员三端）
│   ├── app/                        路由与页面
│   ├── components/                 业务组件、布局与 UI
│   │   └── legal/                  许可证署名组件（不可删除 / 隐藏）
│   ├── lib/                        API 封装、鉴权与工具
│   ├── messages/                   中文文案
│   └── public/                     静态资源与研发合作单位 Logo
├── lqedu-platform/                 Spring Boot 多模块后端
│   ├── lqedu-gateway/              统一入口
│   ├── biz/
│   │   ├── lqedu-iam/              身份与访问管理
│   │   ├── lqedu-academic/         教务与组织
│   │   ├── lqedu-lab/              实验与评测
│   │   └── lqedu-audit/            审计
│   ├── compute/
│   │   ├── lqedu-scheduler/        计算调度
│   │   ├── lqedu-provisioner/      环境供给
│   │   └── lqedu-node-agent/       节点代理
│   ├── console/
│   │   ├── lqedu-console-api/      控制台 API
│   │   └── lqedu-console-web/      控制台 SPA（Umi Max）
│   └── lqedu-common/               DTO / 错误码 / 加解密
├── docker/                         本地中间件编排与迁移脚本
├── docs/                           架构、专利、部署与演进文档
│   └── assets/                     项目与研发合作单位 Logo
└── backups/                        数据库备份（不提交敏感数据）
```

## 快速开始

### 环境要求

- Node.js 20.9+ 与 npm
- JDK 21（后端使用 Maven Wrapper）
- Docker 与 Docker Compose v2
- 可选：Nginx / SLB（生产入口）

### 1. 启动中间件

```bash
cd docker
cp .env.example .env
# 按需修改 .env 中的本地凭据
docker compose up -d
docker compose ps
```

默认端口仅绑定 `127.0.0.1`：

| 组件 | 端口 |
| --- | --- |
| PostgreSQL | `7432` |
| Redis | `8379` |
| RabbitMQ | `7672`（管理台 `17672`） |
| MinIO（如启用） | 见 `docker/docker-compose.yml` |

> `docker/.env` 含敏感配置，请勿提交到公开仓库或随分发包外泄。

### 2. 构建并启动后端

```bash
cd lqedu-platform
./mvnw -DskipTests package

# 终端 1：网关
java -jar lqedu-gateway/target/lqedu-gateway-0.0.1-SNAPSHOT-exec.jar

# 终端 2：身份服务
java -jar biz/lqedu-iam/target/lqedu-iam-0.0.1-SNAPSHOT-exec.jar
```

其余服务按同样方式启动，或在 IntelliJ IDEA 中直接运行各模块的 `*Application`。默认端口见[服务清单](#服务清单)。

### 3. 启动前端

```bash
cd lqedu-frontend
npm install
npm run dev
```

打开 <http://localhost:3000>。统一登录入口为 `/login`，登录后按角色进入学生 / 教师 / 管理空间。

### 4. 启动运维控制台

```bash
cd lqedu-platform/console/lqedu-console-web
npm install
npm run dev
```

默认监听 `http://127.0.0.1:8088`（可用 `LQEDU_CONSOLE_WEB_PORT` 覆盖）。

### 5. 首次登录

- 管理员账号、密码与前端会话密钥通过环境变量注入；开发环境默认值仅用于本地，**生产必须修改**。
- 生产环境必须配置 `SESSION_SECRET`、`AUTH_SM2_SEED`、`BACKEND_ADMIN_USERNAME`、`BACKEND_ADMIN_PASSWORD`；缺少时前端拒绝启动。
- 首次上线后立即修改默认管理员密码，并检查审计日志、告警规则与数据源探测结果。

## 配置说明

后端配置分散在各模块的 `src/main/resources/application.yml`，敏感项通过 `LQEDU_*` 环境变量注入：

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `LQEDU_GATEWAY_PORT` | 网关端口 | `8080` |
| `LQEDU_IAM_PORT` / `LQEDU_ACADEMIC_PORT` / `LQEDU_LAB_PORT` / `LQEDU_AUDIT_PORT` | 业务服务端口 | `8081` / `8082` / `8083` / `8084` |
| `LQEDU_SCHEDULER_PORT` / `LQEDU_PROVISIONER_PORT` / `LQEDU_NODE_AGENT_PORT` | 计算面端口 | `8090` / `8091` / `9100` |
| `LQEDU_CONSOLE_PORT` | 控制台 API 端口 | `8099` |
| `LQEDU_DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://127.0.0.1:7432/lqedu_main` |
| `LQEDU_DB_USERNAME` / `LQEDU_DB_PASSWORD` | 数据库账号 | `root` / 空 |
| `LQEDU_FLYWAY_ENABLED` | 是否由服务执行 Flyway | `false` |
| `LQEDU_CORS_ALLOWED_ORIGINS` | 前端跨域白名单 | 本地与 `https://edu.sec.hn.cn` |
| `LQEDU_PUBLIC_URL` / `LQEDU_INTERNAL_URL` | 对外 / 内网地址 | 见各模块配置 |
| `LQEDU_PROVISIONER_ENABLED` | 是否启用环境供给 | `false` |
| `LQEDU_DOCKER_HOST` | Docker Socket | `unix:///var/run/docker.sock` |
| `LQEDU_GVISOR_RUNTIME` | gVisor RuntimeClass | `runsc` |
| `LQEDU_WORKSPACE_SESSION_TTL` | 工作区会话 TTL | `PT4H` |
| `LQEDU_SYS_DB` | 控制台 SQLite 路径 | `./data/sys.db` |
| `LQEDU_ADMIN_USERNAME` / `LQEDU_ADMIN_PASSWORD` | 控制台管理员 | 开发默认值，生产必须修改 |
| `LQEDU_SESSION_SECRET` | 控制台会话密钥 | 开发默认值，生产必须修改 |

前端环境变量见 `lqedu-frontend/.env.example`；生产环境请使用密钥管理服务注入，不要提交真实凭据。

## 生产部署要点

1. **入口**：Nginx / SLB 只暴露 443；`/api/` 与 `/ws/` 反代到网关，静态资源走 Next.js 或 CDN。
2. **网络**：数据库、Redis、RabbitMQ、console-api、console-web 只绑定内网或白名单；计算节点端口仅计算网段可达。
3. **密钥**：修改所有默认密码与会话密钥；SM2 种子、数据库口令、RabbitMQ 口令通过环境变量或密钥管理注入。
4. **构建**：后端 `./mvnw clean package`；前端 `npm run build`；控制台 `npm run build`。产物中必须保留 `LICENSE` 与 README 署名章节。
5. **升级**：按「中间件 → console-api → 网关 → 业务服务 → scheduler → provisioner → node-agent」顺序滚动；回滚使用上一版本镜像与数据库迁移回退脚本。
6. **合规**：确认每个前端页面存在 `data-license-attribution` 节点，且未被主题、CSS、构建脚本隐藏；保留验收截图。
7. **观测**：接入 Actuator 健康检查、RabbitMQ 队列积压、Redis 命中率、调度队列时长与节点心跳；审计日志独立备份。

## 常用命令

```bash
# 后端编译 / 测试 / 门禁
cd lqedu-platform
./mvnw -DskipTests package
./mvnw test
./mvnw verify

# 前端检查 / 构建
cd lqedu-frontend
npm run lint
npm run build

# 控制台构建
cd lqedu-platform/console/lqedu-console-web
npm run build
```

## 文档

- [微服务化技术设计 TD v1.0](./docs/架构/微服务化技术设计-TD-v1.0.md)
- [三端合并前端架构文档](./docs/三端合并前端架构文档.md)
- [前端页面架构设计](./docs/前端页面架构设计.md)
- [内测阶段模块开发实施顺序](./docs/内测阶段模块开发实施顺序.md)
- [后端中间件 Docker 启动文档](./docs/后端中间件Docker启动文档.md)
- [宝塔 Nginx 后端 API 反向代理部署文档](./docs/宝塔Nginx后端API反向代理部署文档.md)
- [开发进度评估与分布式演进计划](./docs/开发进度评估与分布式演进计划.md)
- [混合 GPU 弹性调度专利材料](./docs/砺器专利_混合GPU弹性调度/)

## 研发合作单位

感谢以下单位对本项目的研发合作支持（排名不分先后）：

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/assets/sponsors/xiling-saisi.png" width="240" alt="海口希灵赛斯网络科技有限责任公司" /><br />
      <strong>海口希灵赛斯网络科技有限责任公司</strong>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/sponsors/agisec-labs.png" width="300" alt="通用人工智能安全研究院" /><br />
      <strong>通用人工智能安全研究院</strong>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/sponsors/hncst-dark.png" width="260" alt="海南软件职业技术学院" /><br />
      <strong>海南软件职业技术学院</strong>
    </td>
  </tr>
</table>

## 许可证与署名

本项目采用 **[LiQi AI EDU Platform Source-Available License 1.1](./LICENSE)**（砺器 AI 实训平台源码公开许可协议 1.1）。

| 行为 | 是否允许 |
| --- | --- |
| 阅读、学习、研究源代码 | ✅ 允许 |
| 技术交流、文章 / 演讲 / 课堂展示（注明来源） | ✅ 允许 |
| 个人本地、非商业、非机构运行评估 | ✅ 允许 |
| 高校等教育机构内部非盈利教学 / 实验 / 科研部署 | ✅ 允许（保留署名；不得换皮、对外收费或再分发） |
| 其他机构部署、对外服务、跨机构共享 | ❌ 未经书面授权禁止 |
| 商业使用（收费 SaaS、商业集成、外包、培训等） | ❌ 禁止 |
| 再分发源码、镜像、安装包或衍生作品 | ❌ 未经书面授权禁止 |
| 获授权部署但移除 / 隐藏项目署名 | ❌ 禁止，且构成实质性违约 |

**前端署名是硬性要求。** 获授权部署必须在每一个前端页面持续展示以下信息，且无需滚动、悬停、点击或登录即可看到：

- 项目名称：LiQi AI 实训平台（砺器 / LiQi-AI-EDU-Platform）
- 原始仓库：<https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main>
- 开发者：XU ZHONGXIN
- 版权人：海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究院
- 许可证：LiQi AI EDU Platform Source-Available License 1.1
- 联系方式：mail@sec.hn.cn

不得使用白色字体、透明色、零透明度、移出视口、折叠页脚、图片替代文本、构建时删除 DOM 等方式隐藏署名。参考实现：

- Next.js：`lqedu-frontend/components/legal/license-attribution.tsx`
- 控制台：`lqedu-platform/console/lqedu-console-web/src/components/LicenseAttribution.tsx`

商业授权、对外服务 / 再分发授权与署名豁免咨询：**<mail@sec.hn.cn>**。

### 来源与署名（不得移除）

```text
项目名称：LiQi AI 实训平台（砺器 / LiQi-AI-EDU-Platform）
原始仓库：https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main
开发者：XU ZHONGXIN
版权人：海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究院
研发合作：海口希灵赛斯网络科技有限责任公司、通用人工智能安全研究院、海南软件职业技术学院
联系方式：mail@sec.hn.cn
许可证：LiQi AI EDU Platform Source-Available License 1.1
```

## 贡献约定

- 一个改动对应一个分支，提交前确保 lint / test / build 通过。
- 不提交真实凭据、数据库备份或本地环境文件。
- 提交贡献即表示同意按本项目 LICENSE 授权，并保留来源、开发者与研发合作单位署名。
- 不得提交删除、隐藏或弱化前端署名的改动。

---

Copyright © 2025-2026 海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究院。保留所有权利；除 LICENSE 明确授予的权利外，未经书面许可不得使用。