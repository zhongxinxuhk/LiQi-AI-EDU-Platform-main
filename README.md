<p align="center">
  <img src="docs/assets/brand/forge-ai-lab.png" width="360" alt="FORGE AI LAB 砺器 · 人工智能实验室" />
</p>

<h1 align="center">FORGE AI LAB 砺器 · 人工智能实验室</h1>
<p align="center">高校人工智能教学、实验与算力调度平台</p>

<p align="center">
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-0f766e" />
  <img alt="Spring Boot 4.2" src="https://img.shields.io/badge/Spring%20Boot-4.2-6db33f" />
  <img alt="Next.js 16" src="https://img.shields.io/badge/Next.js-16-000000" />
  <img alt="Source-Available" src="https://img.shields.io/badge/License-Source--Available%201.1-0ea5e9" />
</p>

> 项目：FORGE AI LAB 砺器 · 人工智能实验室
>
> 仓库：[GitHub](https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main) · 开发者：XU ZHONGXIN · 联系：mail@sec.hn.cn
>
> 许可：[FORGE AI LAB Source-Available License 1.1](./LICENSE)

本项目源码公开，允许高校等教育机构在机构内部用于非盈利教学、实验与科研；商业使用、对外服务与再分发需取得书面授权。

## 项目简介

FORGE AI LAB 砺器 · 人工智能实验室面向高校人工智能教学与实验场景，提供学生、教师、管理员三端入口，覆盖课程与班级、实验模板与自动评测、在线实验工作区、算力与镜像资源管理、审计与平台运维。

后端按「业务控制面 / 计算调度面 / 系统底座面」三面分层：业务面负责身份、教务、实验与审计语义；计算面负责作业排队、算力当量、适配放置与环境供给；底座面负责数据源、中间件、任务引擎与服务目录，但**不进入业务数据路径**。

## 主要能力

| 端 / 层 | 能力 |
| --- | --- |
| 学生端 | 课程学习、课表、实验与在线工作区、考试、竞赛、AI 助手、通知、个人资料 |
| 教师端 | 课程与班级管理、实验任务、成绩评分、学习监控、AI 教学工具 |
| 管理端 | 用户与角色、课程 / 实验模板、镜像 / 存储 / 算力资源、监控告警、审计与合规、系统设置 |
| 计算面 | 作业生命周期、κ 算力当量、适配得分、时间窗预约、跨池借用、检查点抢占 |
| 底座面 | 数据源与中间件接入、连通性探测、后台任务引擎、服务目录、健康矩阵与告警 |

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Next.js 16（App Router）、React 19、TypeScript 5、Tailwind CSS v4、Ant Design 6、jose、sm-crypto |
| 后端 | Java 21、Spring Boot 4.2、Spring Cloud Gateway MVC、Spring Security、Spring Data Redis、Spring AMQP、gRPC、Flyway / Liquibase |
| 计算 | Provider SPI（Docker / OpenStack / Proxmox VE / Slurm）、Docker + gVisor、S3 / MinIO 检查点 |
| 数据 | PostgreSQL 16（按服务分 schema）、Redis 7、RabbitMQ 3.13、SQLite `sys.db`（底座配置） |
| 控制台 | Umi Max + Ant Design Pro，独立 SPA，默认端口 `8088` |

## 总体架构

接入层只做 TLS、WAF 与限流；业务请求经网关进入业务 / 计算服务；控制台只管理配置与观测，不承载业务流量。

```mermaid
flowchart TB
  U["浏览器<br/>学生 / 教师 / 管理员"] --> NG["Nginx / SLB<br/>TLS · WAF · 限流"]
  CW["console-web :8088"] --> CAPI["lqedu-console-api :8099<br/>配置 / 任务 / 服务目录 / 监控"]

  subgraph Biz["业务控制面"]
    GW["lqedu-gateway :8080"]
    IAM["lqedu-iam :8081"]
    ACA["lqedu-academic :8082"]
    LAB["lqedu-lab :8083"]
    AUD["lqedu-audit :8084"]
  end

  subgraph Comp["计算调度面"]
    SCH["lqedu-scheduler :8090<br/>gRPC :9090"]
    PROV["lqedu-provisioner :8091"]
    AG["lqedu-node-agent :9100"]
  end

  subgraph Data["数据与基础设施"]
    PG[("PostgreSQL / Kingbase / MySQL")]
    RD[("Redis")]
    MQ[("RabbitMQ")]
    S3[("S3 / MinIO")]
    SYS[("SQLite sys.db")]
  end

  RT["Docker + gVisor / OpenStack / PVE / Slurm"]

  NG --> GW
  GW --> IAM
  GW --> ACA
  GW --> LAB
  GW --> AUD
  GW --> SCH
  SCH --> PROV
  PROV --> AG
  AG --> RT
  IAM --> PG
  ACA --> PG
  LAB --> PG
  AUD --> PG
  SCH --> PG
  SCH --> RD
  IAM -.->|"outbox"| MQ
  LAB -.->|"outbox"| MQ
  MQ --> AUD
  PROV --> S3
  CAPI --> SYS
```

**边界约束：**

- **R1 底座不在数据路径**：停 `console-api`，网关路由、业务互调与已运行实验不受影响。
- **R2 服务不共享库表**：每个服务独占 schema，禁止跨 schema JOIN。
- **R3 SQLite 只存配置与任务**：`sys_*` 不存时序点、日志正文、作业运行态。

各服务的职责边界、数据归属、接口与详细设计，见[服务索引](#服务索引)中的服务 README 与 [微服务化技术设计](./docs/架构/微服务化技术设计-TD-v1.0.md)。

## 实验服务主流程

学生提交实验后，`lqedu-lab` 只负责实验语义与评测，`lqedu-scheduler` 负责资源决策，`lqedu-provisioner` 与 `lqedu-node-agent` 负责把决策变成运行环境。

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

- 提交只落库并返回 `jobId`，不阻塞等待环境就绪。
- 环境供给使用幂等键 `attemptId`，重复下发不会重复创建容器。
- 工作区会话默认 TTL `PT4H`，到期回收；产物回传 S3 后释放节点。
- 作业被抢占时从检查点恢复后重新入队，状态机与恢复细节见 [`lqedu-scheduler`](./lqedu-platform/compute/lqedu-scheduler/README.md)。

## 服务索引

| 服务 | 端口 | 职责 | 详细设计 |
| --- | --- | --- | --- |
| `lqedu-gateway` | 8080 | 路由、JWT 校验、限流、审计埋点 | [README](./lqedu-platform/lqedu-gateway/README.md) |
| `lqedu-iam` | 8081 | 登录挑战、SM2、会话、角色、飞书 / 企微、SMTP | [README](./lqedu-platform/biz/lqedu-iam/README.md) |
| `lqedu-academic` | 8082 | 学校 / 院系 / 专业 / 班级 / 成员 / 审批 | [README](./lqedu-platform/biz/lqedu-academic/README.md) |
| `lqedu-lab` | 8083 | 实验模板、评测用例、提交与成绩 | [README](./lqedu-platform/biz/lqedu-lab/README.md) |
| `lqedu-audit` | 8084 | 审计写入、分页查询、合规导出 | [README](./lqedu-platform/biz/lqedu-audit/README.md) |
| `lqedu-scheduler` | 8090 / 9090 | 作业队列、当量视图、放置、预约、借用、抢占 | [README](./lqedu-platform/compute/lqedu-scheduler/README.md) |
| `lqedu-provisioner` | 8091 | Provider SPI、环境启停、镜像预热、产物回收 | [README](./lqedu-platform/compute/lqedu-provisioner/README.md) |
| `lqedu-node-agent` | 9100 | 资源采集、心跳、容器 / VM 执行、日志流 | [README](./lqedu-platform/compute/lqedu-node-agent/README.md) |
| `lqedu-console-api` | 8099 | 数据源、中间件、任务引擎、服务目录、健康告警 | [README](./lqedu-platform/console/lqedu-console-api/README.md) |
| `lqedu-console-web` | 8088 | 运维控制台 SPA | [README](./lqedu-platform/console/lqedu-console-web/README.md) |
| `lqedu-frontend` | 3000 | 学生 / 教师 / 管理端 Web | [README](./lqedu-frontend/README.md) |

## 快速开始

**环境要求：** Node.js 20.9+、JDK 21、Docker 与 Docker Compose v2。

```bash
# 1. 中间件（PostgreSQL / Redis / RabbitMQ）
cd docker
cp .env.example .env        # 按需修改本地凭据
docker compose up -d

# 2. 后端
cd ../lqedu-platform
./mvnw -DskipTests package
java -jar lqedu-gateway/target/lqedu-gateway-0.1.0-exec.jar
java -jar biz/lqedu-iam/target/lqedu-iam-0.1.0-exec.jar

# 3. 前端
cd ../lqedu-frontend
npm install
npm run dev                 # http://localhost:3000

# 4. 运维控制台
cd ../lqedu-platform/console/lqedu-console-web
npm install
npm run dev                 # http://127.0.0.1:8088
```

其余后端服务按同样方式启动，或在 IntelliJ IDEA 中运行各模块的 `*Application`。统一登录入口为 `/login`；生产环境必须修改默认管理员密码，并配置 `SESSION_SECRET`、`AUTH_SM2_SEED`、`BACKEND_ADMIN_USERNAME`、`BACKEND_ADMIN_PASSWORD`。

## 版本管理

每个服务目录下的 `Version` 文件是版本号的唯一标识；当前统一为 `0.1.0`，并与 Maven `pom.xml`、前端 `package.json`、控制台 `lqedu.console.version` 保持一致。控制台登录页页脚显示的版本号取自 `lqedu-console-api` 的 `/api/v1/ping`，因此与正在运行的服务版本一致。

发布新版本时依次更新：

1. 所有服务目录的 `Version` 文件；
2. `lqedu-platform/pom.xml` 的项目版本及各子模块 `<parent><version>`；
3. 两个前端的 `package.json`、`src/constants/system.ts`、`application.yml`；
4. 执行 `bash scripts/check-version-consistency.sh` 校验一致性。

## 文档

- [微服务化技术设计 TD v1.0](./docs/架构/微服务化技术设计-TD-v1.0.md)
- [三端合并前端架构文档](./docs/三端合并前端架构文档.md)
- [前端页面架构设计](./docs/前端页面架构设计.md)
- [后端中间件 Docker 启动文档](./docs/后端中间件Docker启动文档.md)
- [宝塔 Nginx 后端 API 反向代理部署文档](./docs/宝塔Nginx后端API反向代理部署文档.md)
- [混合 GPU 弹性调度专利材料](./docs/砺器专利_混合GPU弹性调度/)

## 研发合作单位

感谢以下单位对本项目的研发合作支持（排名不分先后）：

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/assets/sponsors/xiling-saisi.png" width="230" alt="海口希灵赛斯网络科技有限责任公司" /><br />
      <strong>海口希灵赛斯网络科技有限责任公司</strong>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/sponsors/agisec-labs.png" width="280" alt="通用人工智能安全研究院" /><br />
      <strong>通用人工智能安全研究院</strong>
    </td>
    <td align="center" width="33%">
      <img src="docs/assets/sponsors/hncst-dark.png" width="250" alt="海南软件职业技术学院" /><br />
      <strong>海南软件职业技术学院</strong>
    </td>
  </tr>
</table>

## 许可证与署名

本项目采用 **[FORGE AI LAB Source-Available License 1.1](./LICENSE)**。

| 行为 | 是否允许 |
| --- | --- |
| 阅读、学习、研究源代码 | ✅ 允许 |
| 技术交流、文章 / 演讲 / 课堂展示（注明来源） | ✅ 允许 |
| 高校等教育机构内部非盈利教学 / 实验 / 科研部署 | ✅ 允许（保留署名；不得改名后另行发布、对外收费或再分发） |
| 商业使用（收费 SaaS、商业集成、外包、培训等） | ❌ 禁止 |
| 其他机构部署、对外服务、跨机构共享 | ❌ 未经书面授权禁止 |
| 再分发源码、镜像、安装包或衍生作品 | ❌ 未经书面授权禁止 |
| 获授权部署但移除 / 隐藏项目署名 | ❌ 禁止，且构成实质性违约 |

前端保留项目名称、原始仓库、开发者、版权人和许可证信息。公开页面与学生端、教师端、管理端在页面底部展示；运维控制台在“系统信息”页集中展示，登录页提供入口，侧边栏保留版本号。

- Next.js：`lqedu-frontend/components/legal/license-attribution.tsx`
- 控制台：`lqedu-platform/console/lqedu-console-web/src/pages/SystemInfo.tsx`

商业授权、对外服务 / 再分发授权与署名豁免咨询：**<mail@sec.hn.cn>**。

## 第三方组件

各服务按实际构建依赖在各自 README 末尾列出主要开源组件与上游仓库。清单只覆盖直接依赖，版本以 `pom.xml`、`package.json` 和锁文件为准；第三方组件仍受其各自许可证约束，本项目许可证不改变这些条件。

## 贡献约定

- 一个改动对应一个分支，提交前确保 lint / test / build 通过。
- 不提交真实凭据、数据库备份或本地环境文件。
- 提交贡献即表示同意按本项目 LICENSE 授权，并保留来源、开发者与研发合作单位署名。

---

Copyright © 2025-2026 海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究院。保留所有权利；除 LICENSE 明确授予的权利外，未经书面许可不得使用。
