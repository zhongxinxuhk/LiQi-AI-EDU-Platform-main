# FORGE AI LAB 砺器 · 人工智能实验室 · 微服务化技术设计（TD）

| 项 | 值 |
|---|---|
| 文档编号 | LQEDU-TD-2026-001 |
| 版本 | v1.4（通用 OAuth2 身份源适配器） |
| 状态 | **修订稿**；v1.0 已签署基线仍有效，评审通过后冻结 |
| 适用范围 | `lqedu-platform`（新增微服务工程）、`lqedu-console-web`（新增控制台）、`lqedu-frontend`（改造）、`lqeduBack`（拆分来源） |
| 依据 | `docs/开发进度评估与分布式演进计划.md`、`docs/砺器专利_混合GPU弹性调度`、2026-12-01 需求确认 |
| 作者 | SCNet 架构助手（受 XU ZHONGXIN 委托） |
| 关联分支 | `feat/oauth2-idp-authenticators` |

## 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v0.1 | 2026-12-01 | 初稿：三面拆分、SQLite 底座、Provider SPI |
| v0.2 | 2026-12-01 | 增补底座注册与监控边界 |
| **v1.0** | 2026-12-01 | 增补四类数据库接入、主备复制、自动迁移、中间件接入、后台任务引擎、vCenter 风格控制台；冻结实施方案与验收编号 |
| **v1.0-signed** | 2026-12-01 | **签署生效**；D1–D5 决议见 §14.2；P0 进入实施（`feat/platform-bootstrap`） |
| **v1.1** | 2026-12-02 | IAM 登录模型改为“组织 → 身份源 → 账号”；新增组织/域名/身份源表、优先级与默认登录规则、`external_identity` 组织维度唯一键迁移方案，新增 ACR-35…37 |
| **v1.2** | 2026-12-03 | 补充 IAM 启动时从控制台恢复主备数据源、内部令牌接口、启动时序与控制台不可用兜底规则 |
| **v1.3** | 2026-12-03 | 身份供应商改为“渠道目录 + 组织自助凭据”：控制台只维护内置渠道默认 URL，新增 GitHub/Gitee/抖音/支付宝/魔搭社区；组织通过 IAM 注册并维护应用 ID/密钥 |
| **v1.4** | 2026-12-03 | 新增 `GITHUB`/`GITEE`/`DOUYIN`/`ALIPAY`/`MODELSCOPE` 通用 OAuth2 授权码适配器与契约测试；支付宝使用 RSA2 签名 gateway 请求 |

---

## 目录

1. [术语与约定](#1-术语与约定)
2. [目标、非目标与约束](#2-目标非目标与约束)
3. [总体架构](#3-总体架构)
4. [服务清单与边界](#4-服务清单与边界)
5. [系统底座设计](#5-系统底座设计)
6. [计算调度面设计](#6-计算调度面设计)
7. [业务控制面设计](#7-业务控制面设计)
8. [控制台设计（vCenter 风格）](#8-控制台设计vcenter-风格)
9. [接口设计](#9-接口设计)
10. [数据模型](#10-数据模型)
11. [非功能设计](#11-非功能设计)
12. [部署与运维](#12-部署与运维)
13. [实施计划与验收](#13-实施计划与验收)
14. [风险与开放决策](#14-风险与开放决策)
15. [开发执行约定](#15-开发执行约定)
16. [附录](#16-附录)

---

## 1. 术语与约定

| 术语 | 定义 |
|---|---|
| **业务控制面**（business plane） | 承载教学业务的服务集合：认证、教务、实验定义、评分、审计 |
| **计算调度面**（compute plane） | 作业受理、排队、放置、租约、抢占、环境供给 |
| **系统底座面**（console plane） | 配置、数据源、基础设施接入、任务编排、注册台账、监控聚合、控制台 |
| **数据路径** | 一次用户请求在运行期必须经过的链路。底座**不在**数据路径上 |
| **治理路径** | 配置变更、注册、告警等低频控制链路 |
| **逻辑数据源** | 平台视角的一个数据源（如"业务库"），绑定一种引擎与一组主备节点 |
| **物理节点** | 逻辑数据源下的一台具体数据库实例，`PRIMARY` 或 `STANDBY` |
| **算力当量 UCE** | 专利定义的统一算力计量单位，见 §6.2 |
| **ACR** | Acceptance Criteria，验收条目，编号 `ACR-n`，见 §13 |

**约定**

- 所有时间戳存 **ISO-8601 UTC 文本**（`2026-12-01T06:30:00Z`），展示层转本地时区。
- 所有主键为 **UUIDv7 文本**（36 字符），不用自增，避免跨库迁移时冲突。
- `sys_*` 前缀表属底座；业务表落各服务 schema，底座**禁止**读写业务表。
- SQL 中的 `?` 为参数占位符，禁止字符串拼接。

---

## 2. 目标、非目标与约束

### 2.1 目标

| # | 目标 | 可验证结果 |
|---|---|---|
| G1 | 业务控制面与计算调度面物理分离 | 停止计算面，已登录用户的教务查询不受影响 |
| G2 | 底座零外部数据库依赖 | 仅凭一个 jar + 一个 `sys.db` 文件即可启动 |
| G3 | 底座可接入 PostgreSQL / KingbaseES / MySQL / ClickHouse | 四类库均能"新增 → 测试 → 启用 → 建表 → 读写" |
| G4 | 主备拓扑可配置、可观测 | 控制台可见主备角色、复制状态、延迟秒数 |
| G5 | 数据源可启用/禁用、切换受控 | 未走工单的切换在 API 层被拒绝（`SYS-1003`） |
| G6 | ClickHouse 仅作日志库且可选 | 未配置时日志落各服务自身 schema，功能不降级 |
| G7 | 数据源变更后自动迁移 | 变更单提交后自动生成迁移任务并执行，可暂停/续跑 |
| G8 | 中间件统一接入 | Redis / RabbitMQ / OpenStack / PVE / S3 五类均在控制台可注册、可测连通；按中间件、算力节点、对象存储分页呈现 |
| G9 | 平台级后台任务 | 任务异步执行，支持 排队/开始/暂停/继续/禁止，重启后可恢复 |
| G10 | 控制台为 vCenter 式运维台 | 清单树 + 对象摘要 + 底部最近任务，高信息密度 |

### 2.2 非目标（本版明确不做）

| 不做 | 原因 |
|---|---|
| 自研数据库复制协议 / 自动选主 | 复制由数据库自身完成；选主交给 Patroni/Orchestrator；自研必然数据损坏 |
| 跨库 ORM 抽象层 | 底座只做"配置 + 连通性 + 迁移编排"，业务 SQL 由各服务自负 |
| 用 SQLite 存指标、日志、调度运行态 | 单写者 + 高频写 = 全平台卡死 |
| 自研服务注册中心替代 Nacos | 数据路径单点，见 §5.7 |
| 控制台实现进程启停 | 交给 systemd / Docker / K8s |
| 底座做 Grafana 的替代品 | 时序可视化复用 Grafana，控制台只做"治理视图" |
| 兼容 KingbaseES 的 Oracle 模式 | 只支持 PG 兼容模式，Oracle 模式差异过大，明确不承诺 |

### 2.3 约束

| # | 约束 | 影响 |
|---|---|---|
| C1 | JDK 17+（现网 JDK 21） | 可用 records / virtual threads |
| C2 | Spring Boot 4.1 + Spring Cloud 2025.1.2 | 版本矩阵已锁定，升级须走 §15.2 |
| C3 | 底座单实例（SQLite 单写者） | 高可用用"冷备 + 分钟级 RTO"，不做多活 |
| C4 | 构建需联网或私服（`sqlite-jdbc`、`clickhouse-jdbc`、`kingbase8` 未在内网缓存） | P0 必须先验证依赖可获取，否则全线阻塞 |
| C5 | 生产凭据不得入库明文 | 全部走 `sys_secret` SM4-GCM |
| C6 | 不推倒重写 | `lqeduBack` 作为 `lqedu-iam` 的代码来源逐步剥离 |

---

## 3. 总体架构

### 3.1 三面分层

```text
┌────────────────────────────────────────────────────────────────────────────┐
│接入层   Nginx / SLB    TLS · WAF · 限流 · 双域名                           │
└────────────────────────────────────────────────────────────────────────────┘
        │ edu.example                        │ console.example
        ▼                                    ▼
┌───────────────────────────────────┐  ┌─────────────────────────────────────┐
│① 业务控制面 business plane        │  │③ 系统底座面 console plane           │
│  lqedu-iam        :8081           │  │  lqedu-console-api   :8099          │
│  lqedu-academic   :8082           │  │  ├ config    数据源/中间件          │
│  lqedu-lab        :8083           │  │  ├ task      后台任务引擎           │
│  lqedu-audit      :8084           │  │  ├ registry  服务目录               │
│数据：PG / Kingbase / MySQL        │  │  └ observe   健康/告警/SLO          │
└───────────────────────────────────┘  │存储：SQLite sys.db（唯一）          │
                                       └─────────────────────────────────────┘
        │ 事件(MQ) / 同步(HTTP)               │ 配置下发（Nacos + 快照）
        ▼                                    │
┌────────────────────────────────────────────────────────────────────────────┐
│② 计算调度面 compute plane                                                  │
│  lqedu-scheduler    :8090 / gRPC 9090                                      │
│  lqedu-provisioner  :8091                                                  │
│  lqedu-node-agent   :9100（每节点）                                        │
│数据：PG sched schema + Redis                                               │
└────────────────────────────────────────────────────────────────────────────┘
        ▼
  Docker+gVisor │ OpenStack │ Proxmox VE │ Slurm
```

### 3.2 三条不可逾越的红线

| 红线 | 判定方式 |
|---|---|
| **R1 底座不在数据路径** | 停 `lqedu-console-api`，业务互调、网关路由、已运行实验全部不受影响（ACR-24） |
| **R2 服务不共享库表** | 代码审查：任一服务的 Repository 不得出现其他服务 schema 前缀 |
| **R3 SQLite 只存配置与任务** | 代码审查：`sys_*` 中不得出现时序点、日志正文、作业运行态 |

### 3.3 部署拓扑

| 形态 | 适用 | 规格 | 组成 |
|---|---|---|---|
| **单机（P1–P5）** | 开发 / 试点 | 16C / 32G / 500G SSD | 8 进程 + PG + Redis + RabbitMQ + MinIO（compose） |
| **标准（P6+）** | 院系生产 | 3 节点 / 每节点 16C32G | 业务与调度 2 副本；底座单实例 + 冷备 |
| **大规模（>2000 并发容器）** | 校级 | 独立 K8s | 重新评估调度层承载，见 §14 |

---

## 4. 服务清单与边界

### 4.1 服务表

| 服务 | 端口 | 职责 | 独占存储 | 上游 | 拆分阶段 |
|---|---|---|---|---|---|
| `lqedu-gateway` | 8080 | 路由、JWT 校验、限流、审计埋点 | 无（Redis 限流桶） | Nginx | P7 |
| `lqedu-iam` | 8081 | 组织身份源、登录挑战、SM2、会话、角色、飞书/企微/CAS/OIDC/SAML/LDAP、SMTP | 业务库 `iam` | gateway | P7 |
| `lqedu-academic` | 8082 | 学校/院系/专业/班级/成员/审批 | 业务库 `academic` | gateway | P7 |
| `lqedu-lab` | 8083 | 实验模板、评测用例、成绩 | 业务库 `lab` | gateway | P7 |
| `lqedu-audit` | 8084 | 审计写入/查询/导出 | 日志库 或 业务库 `audit` | gateway + MQ | P7 |
| `lqedu-scheduler` | 8090 / 9090 | 作业受理、队列、放置、预约、借用、抢占 | PG `sched` + Redis | gateway + MQ | P6 |
| `lqedu-provisioner` | 8091 | 环境供给、镜像预热、产物回收 | 无（幂等 + 事件） | scheduler | P6 |
| `lqedu-node-agent` | 9100 | 节点资源采集、容器/VM 执行、日志流 | 本地文件 | provisioner | P6 |
| `lqedu-console-api` | 8099 | 配置、数据源、中间件、任务、注册、监控、组织与身份源、通知、审计 | **SQLite `sys.db`** | console-web | **P1** |
| `lqedu-console-web` | 8088(nginx) | 运维控制台 SPA | 无 | — | **P4** |

### 4.2 依赖规则

```text
gateway        → 任意业务/计算服务（仅 HTTP）
console-api    → 无业务数据依赖；只读 Nacos/数据库/中间件管理接口，并向 iam 推送组织/域名快照；渠道目录只存控制台
scheduler      → provisioner(gRPC), academic(REST 读课表), iam(REST 校验用户)
provisioner    → node-agent(gRPC), provider SPI
iam/academic/lab → 仅 common
audit          → 消费 MQ（单向）
```

禁止：`iam → academic`、`academic → scheduler`、任何 `→ console-api`（业务**不得**在运行期反向依赖底座）。

例外：控制台保存组织/域名时，`console-api → iam` 单向推送组织/域名快照（控制面写入，不是业务运行期调用）；渠道目录只存控制台，组织登录应用凭据由组织通过 IAM 自助接口写入，不经过控制台。控制台只读查询 IAM 账号用于展示，不参与业务运行期调用。`iam` 持久化后独立完成授权与登录，运行期不回调 `console-api`。

### 4.3 通信选型

| 场景 | 选型 | 理由 |
|---|---|---|
| 用户请求 | REST/JSON over gateway | 简单、可缓存、易排障 |
| 业务事件（作业提交、评分完成） | RabbitMQ Stream | 已有依赖、支持重放 |
| 调度 ↔ 节点代理 | **gRPC 双向流** | 秒级心跳 + 日志流，轮询成本过高 |
| 配置下发 | Nacos 配置 + 本地快照兜底 | 底座宕机仍可启动 |
| 强一致单库内 | 本地事务 | 不引入分布式事务 |

---

## 5. 系统底座设计

### 5.1 职责边界

| 做 | 不做 |
|---|---|
| 数据源/中间件/节点的注册与配置 | 承载业务流量 |
| 连通性测试、健康探测、复制延迟采集 | 实现数据库复制协议 |
| 变更工单、审批、审计 | 自动选主（对接 Patroni） |
| 后台任务编排（迁移、预热、备份） | 通用工作流引擎（不引 Temporal/Flowable） |
| 服务目录（契约级注册）、漂移检测 | 运行时服务发现（归 Nacos） |
| 告警规则编辑、事件归并、SLO | 时序存储（归 Prometheus） |

### 5.2 SQLite 系统配置库

#### 5.2.1 文件与目录

```text
/var/lib/lqedu/
├── sys.db                 # 主库，0600
├── sys.db-wal             # WAL，0600
├── sys.db-shm
├── snapshot/              # 下发快照，只读，业务服务读取
│   └── datasource.json
└── backup/
    └── sys-20261201T060000Z.db
```

- 目录 `0700`，文件 `0600`，属主为运行账号。
- **禁止**放在 NFS / SMB / 容器 overlay 上（WAL 锁失效 → 数据损坏）。
- 容器部署时挂载**本地卷**，不用网络卷。

#### 5.2.2 连接参数

```properties
spring.datasource.url=jdbc:sqlite:/var/lib/lqedu/sys.db?journal_mode=WAL&synchronous=NORMAL&busy_timeout=5000&foreign_keys=on&auto_vacuum=INCREMENTAL
spring.datasource.hikari.maximum-pool-size=1
spring.datasource.hikari.connection-timeout=5000
# 只读池（报表/列表查询）：url 追加 &mode=ro，maximum-pool-size=4
lqedu.sqlite.readonly-url=jdbc:sqlite:file:/var/lib/lqedu/sys.db?mode=ro&immutable=0
```

| PRAGMA | 值 | 理由 |
|---|---|---|
| `journal_mode` | WAL | 读写并发 |
| `synchronous` | NORMAL | 断电最多丢最后一个事务，配置场景可接受 |
| `busy_timeout` | 5000ms | 避免瞬时锁冲突直接报错 |
| `foreign_keys` | on | 引用完整性 |
| `auto_vacuum` | INCREMENTAL | 健康表滚动删除后回收空间 |

#### 5.2.3 迁移工具选型（已决）

| 对象 | 工具 | 理由 |
|---|---|---|
| 底座 `sys.db` | **Liquibase**（`spring-boot-starter-liquibase`） | 官方支持 SQLite；changelog 与方言解耦；避免 Flyway 10+ 对 SQLite 支持的不确定性 |
| 业务服务 schema | **Flyway**（现状保留） | PG/MySQL 成熟；Kingbase 走 PG 兼容模式需 PoC（§14-R4） |
| 跨库数据搬迁 | **自研 `lqedu-migrator`**（分页 + checkpoint + checksum） | 数据量小（当前业务表近乎为空），不引 DataX/Debezium |

**启动性能**：`SchemaMigrationRunner` 对 master changelog 与 `db/changelog/sql/*.sql` 计算 SHA-256 指纹，存于 `sys_setting.schema.changelog.sha`；指纹未变且 `DATABASECHANGELOG` 非空时跳过 Liquibase。首次启动或 changelog 变更仍执行完整迁移，回滚窗口不变。

**SQLite DDL 约束**（影响所有后续变更）：

1. 不支持 `ALTER TABLE ... ADD CONSTRAINT` → 约束必须建表时写全，后续只能靠应用层校验。
2. 不支持 `ALTER COLUMN TYPE` → 变更类型须"建新表 → 拷数据 → 改名"。
3. 无原生 `BOOLEAN` → 用 `INTEGER 0/1` + `CHECK (x IN (0,1))`。
4. 无原生 `TIMESTAMP` → 用 `TEXT` + `CHECK (x LIKE '____-__-__T__:__:__%')`。
5. 每个 changelog 必须**向后兼容一个版本**（回滚窗口）。

#### 5.2.4 备份与恢复

| 项 | 方案 |
|---|---|
| 在线备份 | 每 6h `VACUUM INTO '/var/lib/lqedu/backup/sys-<ts>.db'`（不锁库、结果一致） |
| 异地复制 | Litestream → S3/MinIO（可选，RPO ≤ 10s） |
| 保留 | 本地 7 份，异地 30 份 |
| 恢复 | 停服务 → 替换文件 → 起服务 → `PRAGMA integrity_check` |
| RTO / RPO | ≤ 5 min / ≤ 6h（无 Litestream）；≤ 10s（有 Litestream） |

### 5.3 数据源管理

#### 5.3.1 模型

```text
逻辑数据源 sys_datasource（1）
   ├── engine = POSTGRESQL | KINGBASE | MYSQL | CLICKHOUSE
   ├── role   = BUSINESS | LOG | SCHED | OBSERVABILITY
   ├── 物理节点 sys_datasource_node（N）
   │      ├── role = PRIMARY | STANDBY
   │      ├── enabled 0/1
   │      └── weight（读权重）
   └── 绑定 sys_datasource_binding（N）
          └── service_code + schema_name + read_write_split
```

**"同一数据源可选择接入不同数据库"的准确语义**：一个**逻辑数据源**在创建时选定一种引擎，此后引擎不可变更（要换引擎 = 新建逻辑数据源 + 迁移 + 切绑定）。不同逻辑数据源可以是不同引擎；同一服务的不同用途（业务/日志）可绑不同逻辑数据源。

#### 5.3.2 支持矩阵

| 能力 | PostgreSQL | KingbaseES | MySQL | ClickHouse |
|---|---|---|---|---|
| 作业务库 | ✅ | ✅（PG 兼容模式） | ✅ | ❌ |
| 作日志库 | ✅ | ✅ | ✅ | ✅（**唯一用途**） |
| 主备复制（只读观测） | `pg_stat_replication` | `sys_stat_replication` | `SHOW REPLICA STATUS` | `system.replicas` |
| 读写分离 | ✅ 驱动级 | ✅ | ✅ | ❌ |
| 自动建表 | ✅ | ✅ | ✅ | ✅ |
| 事务 | ✅ | ✅ | ✅ | ❌（不承诺） |
| JDBC 驱动 | `org.postgresql:postgresql` | **`cn.com.kingbase:kingbase8`**（已验证存在于 Maven Central，最新 `9.0.1.jre7`） | `com.mysql:mysql-connector-j` | `com.clickhouse:clickhouse-jdbc` |
| 默认端口 | 5432 | 54321 | 3306 | 8123(HTTP) / 9000(native) |
| 版本下限 | 18 | V8R6 | 5.7 | 23.8 |

#### 5.3.3 方言适配（`Dialect` SPI）

```java
public interface Dialect {
    Engine engine();
    String quote(String identifier);          // "x" / `x`
    String limitClause(String sql, int n);    // LIMIT n / LIMIT n
    String upsert(String table, List<String> keys, List<String> cols); // ON CONFLICT / ON DUPLICATE KEY
    String currentTimestamp();                 // now() / CURRENT_TIMESTAMP
    String jsonType();                         // jsonb / json / String
    String booleanType();                      // boolean / tinyint(1)
    String uuidType();                         // uuid / char(36)
    String probeSql();                         // SELECT 1
    String replicationLagSql();                // 见 5.3.5
}
```

**边界**：`Dialect` 只服务底座自身的探测、迁移编排与元数据读取。业务服务自行决定 ORM/SQL，**不共享**该 SPI 的业务语义。

#### 5.3.4 连接与凭据

- 密码 / API Token / AccessKey 一律存 `sys_secret`，SM4-GCM。
- 密文格式：`v1:<keyVersion>:<base64(nonce|ct|tag)>`，nonce 12B 随机，AAD = `datasourceId + field`。
- 列表接口返回 `****`，**无**"查看明文"入口。
- 密钥来源：`sys_setting` 的 `console.secret.key`（首启生成，SM4-GCM 封装连接口令）；每个服务独立环境变量文件，不存放数据库/中间件连接信息。轮换见 §11.1。
- 连接池参数（`pool_min/pool_max/timeout`）存逻辑数据源，由 consuming 服务自行建立连接池——**底座不代理连接**。

#### 5.3.5 主备复制（只配置与观测，不实现协议）

| 引擎 | 复制机制 | 底座动作 |
|---|---|---|
| PostgreSQL | 物理流复制（`wal_level=replica`） | 生成 `primary_conninfo` 模板；读 `pg_stat_replication.replay_lag` |
| KingbaseES | 物理流复制（同 PG 机制） | 同上，视图为 `sys_stat_replication` |
| MySQL | binlog ROW + GTID，可选半同步 | 生成 `CHANGE REPLICATION SOURCE TO` 模板；读 `Seconds_Behind_Source` |
| ClickHouse | `ReplicatedMergeTree` + Keeper | 校验表引擎；读 `system.replicas.absolute_delay` |

**明确边界**：

1. 底座**不执行** `pg_basebackup`、不写 `CHANGE REPLICATION SOURCE`。它生成脚本与参数，由 DBA 在目标库执行后回填结果。原因：这些操作不可逆，且需要数据库侧权限。
2. 自动故障转移**不在底座**。底座对接外部组件（Patroni REST `/switchover`、Orchestrator API），只做"触发 + 记录 + 通知"。
3. 底座提供**读流量切换**：更新 `sys_datasource_node.weight` 并下发快照，业务服务的读写分离路由器按权重选备库。写流量切换必须人工确认（`SYS-1006`）。

#### 5.3.6 启用 / 禁用

| 层级 | 语义 | 影响 |
|---|---|---|
| 逻辑数据源 `enabled=0` | 整体停用 | 拒绝新建绑定；已绑定服务保持最后快照可用 |
| 物理节点 `enabled=0` | 单节点下线 | 从读权重池移除；若为 `PRIMARY` 且存在 `STANDBY`，则阻止（`SYS-1005`） |
| 维护模式 `maintenance=1` | 计划内维护 | 控制台黄条提示；不触发告警 |

禁用的**前置校验**：存在运行中迁移任务 → 拒绝（`SYS-1004`）；存在业务绑定 → 需二次确认并记录原因。

#### 5.3.7 业务库锁定（"确定后不能随意切换"）

```text
DRAFT ──启用──▶ ACTIVE ──锁定──▶ ACTIVE(locked=1)
                   │                    │
                   └──禁用──▶ DISABLED ◀┘
```

| 规则 | 实现 |
|---|---|
| 锁定后禁止直接 PUT 修改连接信息 | 仅允许走变更工单 `sys_datasource_change` |
| 工单需双人审批 | 提交人 ≠ 审批人；审批人需 `PLATFORM_APPROVER` 角色 |
| 切换冷却期 | 切换成功后 72h 内禁止再次切换（可配置） |
| 切换窗口 | 默认仅允许 00:00–06:00（可配置），窗口外需 `force=true` + 二级审批 |
| 全部动作留痕 | `sys_operation_log` 记录 before/after JSON |

#### 5.3.8 自动迁移（"设置后就自动迁移"）

**触发条件**：数据源绑定新建、主备角色变更、引擎目标库切换、ClickHouse 日志库首次启用。

**执行链**（作为后台任务，可暂停/续跑）：

```text
① 预检  版本/字符集/时区/权限/磁盘余量/网络连通
② 快照  源库 schema 导出（表/列/索引/约束）→ 存 MinIO
③ 差异  源 vs 目标 schema diff → 生成迁移计划（DDL + DML 分批）
④ 预演  影子 schema 执行 DDL，校验语法与类型映射
⑤ 执行  按表分批（每批 5000 行），断点存 sys_task_checkpoint
⑥ 校验  行数 + 抽样 checksum（每表 1000 行 md5）
⑦ 切流  更新绑定 → 下发快照 → 优雅关闭旧池
⑧ 观察  30 分钟错误率/延迟对比，超阈值自动回滚绑定
```

**类型映射表**（跨库迁移的唯一权威）：

| 逻辑类型 | PG / Kingbase | MySQL | ClickHouse |
|---|---|---|---|
| UUID | `uuid` | `char(36)` | `UUID` |
| 字符串(短) | `varchar(n)` | `varchar(n)` | `String` |
| 字符串(长) | `text` | `longtext` | `String` |
| 整数 | `integer` / `bigint` | `int` / `bigint` | `Int32` / `Int64` |
| 布尔 | `boolean` | `tinyint(1)` | `UInt8` |
| 时间戳 | `timestamptz` | `datetime(6)` | `DateTime64(3)` |
| 日期 | `date` | `date` | `Date` |
| JSON | `jsonb` | `json` | `String`（`JSON` 类型仅 24.8+） |
| 二进制 | `bytea` | `longblob` | `String` |
| 金额 | `numeric(18,4)` | `decimal(18,4)` | `Decimal(18,4)` |
| 自增 | `generated by default as identity` | `auto_increment` | 不支持（用 UUIDv7） |

**不可自动迁移的情形**（必须人工）：存储过程/触发器/自定义函数、`tsvector` 全文索引、PG 分区表 → MySQL 分区、`jsonb` 路径索引、外键循环依赖。

#### 5.3.9 ClickHouse 作为可选日志库

| 场景 | 行为 |
|---|---|
| 未配置 CH | `LogSink = LOCAL`，日志写各服务自身 schema 的 `log_event` 表（PG/MySQL 均可） |
| 配置 CH | `LogSink = CLICKHOUSE`，异步批量写入 |
| CH 不可用 | 降级到本地文件缓冲（`/var/log/lqedu/spill/*.jsonl`），恢复后回灌；**不丢日志** |

**表结构**（自动创建）：

```sql
CREATE TABLE IF NOT EXISTS lqedu_log.event
(
  ts          DateTime64(3),
  level       LowCardinality(String),
  service     LowCardinality(String),
  instance    String,
  trace_id    String,
  span_id     String,
  user_id     String,
  action      String,
  message     String,
  attrs       String
)
ENGINE = MergeTree
PARTITION BY toYYYYMMDD(ts)
ORDER BY (service, ts)
TTL ts + INTERVAL 90 DAY;
```

写入参数：`async_insert=1`、`wait_for_async_insert=0`、批量 1000–10000 行或 1s 刷一次。

**硬约束**：ClickHouse 不得承载任何业务查询；若业务代码出现对 CH 的 `SELECT`（除运维排障），代码审查拒绝。

### 5.4 中间件与基础设施接入

统一抽象 `sys_infra`，`kind` 枚举。控制台按资源域分页：中间件（`REDIS` / `RABBITMQ`）、算力节点（`OPENSTACK` / `PVE`）、对象存储（`S3`），共用同一注册与探测能力：

| kind | 用途 | 关键参数 | 探活方式 |
|---|---|---|---|
| `REDIS` | 会话、缓存、限流、心跳 | host/port/db/tls/集群模式 | `AUTH`（配置口令时）+ `PING` |
| `RABBITMQ` | 业务事件、任务通知 | host/port/vhost/stream 开关 | AMQP 0-9-1 SASL 握手（校验用户名/口令/vhost） |
| `OPENSTACK` | 计算供给（Nova 等） | Keystone endpoint、region、项目名/域名、用户名口令或 application credential | `POST /v3/auth/tokens` 校验凭据并检查 `X-Subject-Token` |
| `PVE` | 计算供给（Proxmox VE） | `https://host:8006`、节点/集群、API Token ID/Secret | `GET /api2/json/version` 校验 PVE API Token |
| `S3` | 实验模板文件/压缩包、检查点、备份 | endpoint、bucket、region、path-style、AK/SK | `ListBuckets` |

**对象存储独立页面**：S3 的 endpoint、AK/SK、bucket/region 在“对象存储”页维护，不混入中间件列表。

**S3 对象布局**（bucket `lqedu-artifacts`）：

```text
templates/{labId}/{version}/{fileName}      实验模板与压缩包
sessions/{sessionId}/workspace/…            学生工作区产物
checkpoints/{jobId}/{attemptId}/{n}.tar     抢占检查点
backup/sysdb/{ts}.db                        底座备份
migration/{taskId}/schema.json              迁移快照
```

**PVE 接入要点**：API Token 认证头 `Authorization: PVEAPIToken=<user>@<realm>!<tokenid>=<secret>`；创建 VM 用 `POST /nodes/{node}/qemu`；模板用 `POST /nodes/{node}/qemu/{vmid}/template`；云初始化用 `cloudinit` 盘。**不引** Proxmox 的集群文件系统假设。

### 5.5 后台任务引擎

#### 5.5.1 为什么不用 MQ 做任务队列

MQ 适合"事件分发"，不适合"可查询、可暂停、可恢复、有进度"的运维任务。底座任务用 **DB 队列**（SQLite `sys_task`），单实例 + 租约锁即可；MQ 只用于向业务侧广播"任务状态变更"。

#### 5.5.2 状态机

```text
QUEUED ──start──▶ RUNNING ──成功──▶ SUCCEEDED
  ▲                  │
  │                  ├──失败──▶ FAILED ──retry──▶ QUEUED
  │                  │
  │                  └──pause──▶ PAUSED
  │                                │
  └────────resume──────────────────┘

任意非终态 ──block──▶ BLOCKED ──解除──▶ QUEUED
任意非终态 ──cancel─▶ CANCELED（不可恢复）
```

| 动作 | 允许的源状态 | 结果 | 说明 |
|---|---|---|---|
| 开始 `start` | QUEUED | RUNNING | 跳过排队，立即占用并发额度 |
| 暂停 `pause` | RUNNING | PAUSED | **协作式**：在分片/批次边界检查 `pauseRequested`，不 `Thread.suspend` |
| 继续 `resume` | PAUSED | QUEUED | 重新入队，保留 checkpoint |
| 禁止 `block` | QUEUED/RUNNING/PAUSED | BLOCKED | 保留现场；RUNNING 时先落到最近检查点再停 |
| 取消 `cancel` | QUEUED/RUNNING/PAUSED/BLOCKED | CANCELED | 不可恢复；RUNNING 时先请求协作式中止 |
| 重试 `retry` | FAILED | QUEUED | `attempts < max_attempts` |

#### 5.5.3 执行模型

```java
public interface PlatformTask {
    String type();                       // MIGRATE_DATASOURCE / BACKUP_SYSDB / PROBE_NODES …
    boolean pausable();                  // 是否支持协作式暂停
    void execute(TaskContext ctx) throws Exception;  // ctx.checkpoint() 内检查暂停/取消
}
```

- 并发度：按队列（`sys_task_queue.concurrency`）控制；默认 `default=2`、`migration=1`、`probe=4`。
- 租约：`lease_owner` + `lease_until`（默认 60s，心跳续租）。进程崩溃后租约过期，任务回到 QUEUED，从 checkpoint 续跑。
- 幂等：每个任务 `idempotency_key` 唯一；重复提交返回已有任务。
- 超时：`timeout_seconds` 到点转 FAILED 并记录现场。

#### 5.5.4 进度与推送

`progress_current / progress_total` + `message`；控制台通过 **SSE**（`/api/v1/tasks/stream`）订阅，断线自动重连并用 `Last-Event-ID` 补齐。

### 5.6 认证与权限（底座独立）

| 项 | 方案 |
|---|---|
| 账号 | `sys_admin`（与业务 `app_user` 完全隔离） |
| 密码 | SM3-PBKDF2（国密，120k 次迭代，随机盐） |
| 二因子 | 内网控制台不启用 TOTP；口令经 SM2 加密传输，服务端不落明文 |
| 会话 | HS256 JWT（8h，Bearer；控制台仅内网可达） |
| RBAC | `PLATFORM_ADMIN` / `PLATFORM_OPERATOR` / `PLATFORM_APPROVER` / `PLATFORM_VIEWER` |
| 登录防护 | 5 次失败锁 15min；IP 白名单可选 |
| 网络 | 控制台仅内网/跳板可达；不暴露公网 |

> 不复用业务 IAM 的原因：业务库故障时运维必须仍能进控制台。这是"底座不依赖业务"的最后一块拼图。

### 5.7 注册与监控（承接 v0.2）

**注册三级**：业务应用 → 服务（契约）→ 实例（运行态）。

| 层级 | 权威源 | 底座动作 |
|---|---|---|
| 应用/服务 | **底座 SQLite** | 权威；manifest 由 `lqedu-common` starter 上报 |
| 实例 | **Nacos** | 订阅变更，物化到 `sys_service_instance`；**不做服务发现** |

**监控四段**：采集（Micrometer/OTel）→ 存储（Prometheus/Loki/Tempo）→ 判定（Alertmanager）→ 呈现（控制台）。

**健康双通道**：

```text
被动：Nacos 实例变更 ──┐
                     ├─▶ 内存滑窗 ──每分钟聚合──▶ sys_health_minute (SQLite, 保留 7 天)
主动：GET /actuator/health/liveness (15s) ──┘
```

**治理闭环**：服务未在 `sys_service` 注册 → 底座拒绝为其发布网关路由（`SYS-1010`）。

---

## 6. 计算调度面设计

### 6.1 领域模型（对齐专利）

| 专利概念 | 落地表（PG `sched` schema） |
|---|---|
| 负载特征 F | `job`（type/greq/mreq/dest/prio/interruptible/image_id/deadline） |
| 算力当量视图 | `resource_view`（由节点上报聚合，Redis 缓存） |
| 兼容性矩阵 | `image_compat`（image_id × accelerator_model_id × 结论） |
| 适配得分 | 内存计算，不落表；`placement_decision` 记录得分明细用于复盘 |
| 算力池 | `pool` |
| 借用租约 | `lease`（borrower/target/expire_at/return_condition） |
| 时间窗预约 | `reservation`（pool/time_window/uce/image_set/lock_level） |
| 抢占与恢复 | `preempt_record` + `checkpoint` |
| 反馈校正 | `feedback`（启动时延/排队时长/预估偏差/利用率/抢占次数） |

### 6.2 算力当量

第 i 种型号加速卡的当量系数：

```text
κi = α·(Ci/C0) + β·(Mi/M0) + γ·(Bi/B0)      α+β+γ=1
```

- `Ci/Mi/Bi`：半精度稠密算力 / 显存容量 / 显存带宽；`C0/M0/B0` 为基准型号。
- 系数按任务类别分组标定（教学实验 `(0.5,0.3,0.2)`、科研训练 `(0.3,0.5,0.2)`）。
- 存储：`sys_accelerator_model.kappa_json`（底座配置）+ `sched.pool` 引用。

### 6.3 适配得分

```text
Score(t,n) = w1·U(t,n) + w2·(1 − F(t,n)) + w3·A(t,n) − w4·R(t,n)
w1+w2+w3+w4 = 1
```

- 教学实验类默认 `(0.45, 0.25, 0.20, 0.10)`；科研训练类 `(0.40, 0.30, 0.10, 0.20)`。
- 权重来自 `sys_schedule_param`（带版本，可回滚）。

### 6.4 Provider SPI

```java
public interface ComputeProvider {
    ProviderType type();                       // DOCKER | OPENSTACK | PVE | SLURM
    ResourceView inventory(PoolRef pool);
    List<NodeSnapshot> nodes();
    LaunchResult launch(LaunchSpec spec);      // 幂等键 attemptId
    void stop(InstanceRef ref);
    void destroy(InstanceRef ref);
    Endpoint expose(InstanceRef ref);
    void drain(NodeRef ref);
    List<ImageRef> images();
    ProviderHealth health();
}
```

**抽象失败信号**：上层出现 `if (provider == OPENSTACK)`。一旦出现，改 SPI，不加分支。

### 6.5 作业生命周期

```text
SUBMITTED → QUEUED → PLACED → PROVISIONING → RUNNING → (PAUSED) → FINISHING → SUCCEEDED
                 │        │           │            │
                 │        │           └──失败──────▶ FAILED
                 │        └──抢占─────────────────▶ PREEMPTED → QUEUED
                 └──取消─────────────────────────▶ CANCELED
```

- 提交只落库 + 发 `job.submitted`，返回 `jobId`（不阻塞等待供给）。
- 调度面重启后从 `sched.job` 恢复队列；`PREEMPTED` 任务从 `checkpoint` 恢复。

### 6.6 运行态存储

| 数据 | 位置 | 理由 |
|---|---|---|
| 作业/租约/预约/决策记录 | PG `sched` schema | 必须能对账、能回放 |
| 节点秒级余量、心跳 | Redis（TTL 30s） | 高频、可丢 |
| 检查点文件 | S3 | 大对象 |
| 调度策略 | 底座 SQLite → Nacos | 低频、需版本化 |

### 6.7 OpenStack Provider

#### 6.7.1 组件映射

| 平台概念 | OpenStack 对应 | 实现要点 |
|---|---|---|
| 算力池 | Availability Zone + host aggregate | 教学 / 科研 / 国产 分 AZ 隔离 |
| 计算节点 | Nova compute host | `GET /os-hypervisors/detail` 同步；`state` 映射 `ENABLED/DRAINING` |
| 加速卡 | PCI passthrough alias + Placement trait | 需在 `nova-compute` 配 `pci_passthrough_whitelist`；平台侧**只读**，不修改宿主配置 |
| 资源视图 | **Placement API**（inventory / usages / traits） | 算力当量视图的数据源；openstack4j 不覆盖，自写 REST 客户端（接口简单） |
| 实验镜像 | Glance image（qcow2） | image metadata 写 `lqedu:runtime_version`、`lqedu:driver_stack`，供兼容矩阵使用 |
| 工作区实例 | Nova server | metadata 写 `lqedu:session_id/lab_id/user_id`，用于对账与孤儿回收 |
| 持久卷 | Cinder volume | 学生数据卷独立生命周期，实例销毁不删卷（除非显式要求） |
| 网络策略 | Neutron security group（+ FWaaS 出网白名单） | 课堂默认禁外网，考试禁全部出网 |
| 配额 | Nova / Cinder quota per project | 学院/班级 → project 映射；超配额前置拒绝 |
| 认证 | **Keystone application credential** | 禁止用户名密码；凭据存 `sys_secret` |
| 计量 | node-agent 自采为主 | Ceilometer 粒度粗（分钟级），不满足秒级计量 |

#### 6.7.2 关键约束

| 约束 | 说明 |
|---|---|
| 版本 | OpenStack 2023.1（Antelope）及以上；旧版本需单独验证 Placement trait |
| GPU | 必须已完成 PCI passthrough 与 flavor extra_specs 配置，否则 `launch` 直接失败并返回明确原因 |
| 镜像 | 仅支持 qcow2；raw 需转换后再导入 Glance |
| 网络 | 采用 provider network + 内网直连；**不使用** floating IP（统一走 provisioner 反向代理，收敛攻击面） |
| 超时 | Nova `create` 默认 180s；超时视为失败并触发补偿删除（幂等） |
| 幂等 | `launch` 以 `attemptId` 作为 server name 前缀 + metadata，重放时先按 metadata 查既有实例 |

#### 6.7.3 依赖

`org.pacesys:openstack4j`（Keystone v3 / Nova / Neutron / Cinder / Glance 全覆盖）+ 自写 Placement 客户端（`RestClient` + Keystone token 刷新）。

### 6.8 Proxmox VE Provider

| 能力 | API | 说明 |
|---|---|---|
| 认证 | API Token：`Authorization: PVEAPIToken=<user>@<realm>!<id>=<secret>` | 不用 ticket + CSRF，避免会话过期问题 |
| 节点 | `GET /nodes` | `status` 映射节点状态；`GET /nodes/{node}/status` 取 CPU/内存 |
| 模板 | `POST /nodes/{node}/qemu/{vmid}/template` | 模板 ID 存 `sys_image` |
| 创建 | `POST /nodes/{node}/qemu`（`clone` 参数） | 链接克隆优先，节省空间；完整克隆用于考试隔离 |
| 初始化 | `cloudinit` 盘 + `ciuser`/`cipassword`/`sshkeys` | 学生工作区注入一次性密钥 |
| 启停 | `POST /nodes/{node}/qemu/{vmid}/status/{start\|stop\|shutdown}` | `shutdown` 优先，超时后 `stop` |
| 销毁 | `DELETE /nodes/{node}/qemu/{vmid}` | 幂等：404 视为成功 |
| 快照 | `POST /nodes/{node}/qemu/{vmid}/snapshot` | 用于实验"重置环境" |
| 存储 | `GET /nodes/{node}/storage` | 映射为平台的存储池；用于模板与磁盘 |

**约束**：PVE 单集群节点数 ≤ 32；不做跨集群迁移；`qm` 直连宿主机的能力**不启用**（只走 API）。

---

## 7. 业务控制面设计

### 7.1 拆分边界

按**业务域**拆，不按技术层拆：

| 服务 | 聚合根 | 不包含 |
|---|---|---|
| `lqedu-iam` | 组织（登录租户）、用户、角色、身份源、会话 | 教学组织（学校/院系/班级，属 academic）、班级成员关系 |
| `lqedu-academic` | 学校/院系/专业/班级、成员、审批 | 登录组织、账号、外部身份（属 iam） |
| `lqedu-lab` | 实验模板、评测用例、提交、成绩 | 容器生命周期（属 compute） |
| `lqedu-audit` | 审计事件 | 业务实体 |

### 7.2 数据归属

- 每服务独占 schema，**禁止跨 schema JOIN**。
- `lqedu-iam` 独占登录组织、账号、外部身份、角色与会话；`lqedu-academic` 只存教学组织与成员关系，不得存登录凭据或外部身份。
- 需要跨域数据时：REST 拉取 + 本地缓存（Caffeine，TTL 60s），或订阅事件维护只读副本。
- 事件用 **outbox 表**（同库同事务写入），由独立 relay 投递 MQ，保证"业务落库 ⇒ 事件必发"。

### 7.3 一致性

- 强一致仅限单服务内事务。
- 跨服务：最终一致 + 幂等消费（`processed_event` 表去重）+ 补偿任务。
- **不引入 Seata**。

### 7.4 组织、身份源与账号（组织 → 身份源 → 账号）

IAM 的登录模型分三层：组织是登录租户，身份源是组织下的一种登录方式，账号是 IAM 独占的落库结果。控制台只维护第三方登录的**渠道目录**（默认接口 URL、扫码入口、默认 scope），组织注册后通过 IAM 维护自己的应用 ID/密钥；`lqedu-iam` 负责运行期认证与账号写入。

#### 7.4.1 领域模型

- **组织（Organization）**：登录租户/合作组织。稳定标识 `code`（如 `hnu`），保存名称、简称、统一社会信用代码、状态；域名单独存 `organization_domain`，用于邮箱/账号发现。这里的组织是“登录归属”，不是教务的学校/院系/专业/班级；后者仍归 `lqedu-academic`，两者通过稳定 `organization_code`（对应 `edu_school.code`）关联，禁止跨 schema JOIN。
- **登录渠道（Channel）**：平台内置的第三方登录供应商目录，控制台只维护渠道级默认信息：`code`、名称、协议、授权/Token/用户信息 URL、扫码登录 URL、默认 scope、启停状态。内置 `FEISHU`、`GITHUB`、`GITEE`、`DOUYIN`、`ALIPAY`、`MODELSCOPE`；渠道目录不保存任何组织的应用 ID 或密钥。
- **身份源（IdP）**：组织下的一种登录方式，`type` 取渠道编码（`FEISHU`、`WECOM`、`GITHUB`、`GITEE`、`DOUYIN`、`ALIPAY`、`MODELSCOPE`、`CAS`、`OIDC`、`SAML`、`LDAP` 等）；同一组织可有多个身份源，同一类型也可有多个（如飞书主应用/备用应用）。每个身份源保存该组织自己的应用 ID、密钥密文、协议参数、优先级、是否默认、启用状态；`config_json` 只放协议参数和属性/角色映射，不放密钥。
- **账号（Account）**：`lqedu-iam` 独占的业务账号，包括全局用户 `app_user`、组织成员关系 `iam_user_org`、外部身份 `external_identity`、组织角色。控制台不保存业务账号；其他服务只引用 `userId`/`organizationId`。
- `type` 选择运行期适配器；`mode` 区分 `REDIRECT`（飞书/通用 OAuth2/CAS/OIDC/SAML）和 `FORM`（LDAP），供登录页决定交互方式。CAS 不是 OAuth：CAS 适配器校验 ticket，OIDC/SAML 分别校验 nonce/签名，不能复用同一回调实现。

#### 7.4.2 配置面与运行面

- 控制台是**组织/域名与渠道目录**的主数据源：`sys_organization`、`sys_organization_domain`、`sys_idp_channel`。控制台不再新增或编辑组织应用凭据；历史 `sys_org_idp` 仅兼容保留。
- 控制台保存组织/域名后，将组织/域名快照推送到 IAM `PUT /api/admin/iam/organizations`；推送失败标记“同步失败（待重试）”，可手动重试，IAM 保留上一次成功快照。
- 组织通过 IAM `POST /api/admin/iam/organizations/register` 注册，随后用 `PUT /api/admin/iam/organizations/{organization}/idps/{type}` 维护所选渠道的 `client_id`、`client_secret`、协议参数和默认/优先级；`GET .../idps` 只返回配置摘要，不返回密钥。控制台页面不提供应用 ID/密钥入口。
- 推送地址由 `lqedu.iam.admin-url`（默认 `http://127.0.0.1:8081`）配置，管理凭据由 `LQEDU_IAM_ADMIN_USERNAME` / `LQEDU_IAM_ADMIN_PASSWORD` 注入，使用 Basic 认证；凭据只存在于服务端环境，不下发前端。
- IAM 保存运行期快照：`iam_organization`、`iam_organization_domain`、`iam_org_idp`、`iam_org_sync`；登录只读 IAM，不回调控制台。
- 组织/身份源采用软停用，不级联删除账号和外部身份；有账号引用的组织禁止物理删除，`code` 不复用。
- 密钥：控制台 SM4-GCM 加密；IAM 使用独立密钥或 KMS 加密后存 `secret_cipher`，禁止明文落库。生产环境推送走 HTTPS/mTLS，禁止在 URL、日志、错误信息中出现明文密钥。

**IAM 数据源启动恢复**

数据源分配沿用“控制台主数据、IAM 运行期快照”的单向模型：控制台 `sys_datasource_binding` 保存 IAM 的 PRIMARY/STANDBY 绑定，IAM 只维护运行期连接池，不反向修改控制台。

- **内部令牌接口**：控制台提供 `GET /api/internal/services/iam/datasources`，只允许 `serviceCode=iam`，返回当前启用的主备绑定、引擎、地址、库名、用户名和密码。`AuthFilter` 对 `/api/internal/**` 不校验用户会话，改用请求头 `X-LQEdu-Internal-Token`；令牌由 `lqedu.console.internal-token` 配置，生产必须用 `LQEDU_CONSOLE_INTERNAL_TOKEN` 覆盖默认值，控制台与 IAM 两端一致。响应含连接凭据，禁止下发前端，生产必须限制在内网或 HTTPS/mTLS 链路，且不得写入日志。
- **启动时序**：
  1. IAM 先以 `LQEDU_DB_URL` 建立默认数据源并执行 Flyway；该库只作为控制台不可用时的兜底，不再假设它一定是当前主库。
  2. Spring 容器启动完成后，`IamDatasourceRestoreRunner` 按 `lqedu.console.base-url` 请求上述接口，携带内部令牌；最多 3 次，间隔 750ms，连接/读取超时分别为 1s/3s。
  3. 控制台校验令牌并返回 IAM 已启用绑定；IAM 校验角色唯一、最多一主一备，引擎仅允许 `POSTGRESQL`/`KINGBASE`。
  4. `IamDatasourceProvisioner.restore` 只重建用户链路连接池并安装 `PRIMARY` 为当前数据源，不重复建表、不迁移、不写业务数据；启动恢复不触发控制台注册任务。
  5. 登录、用户、角色、外部身份等用户数据查询经 `IamUserDataSource` 走恢复后的主库；组织、身份源、SMTP、飞书配置仍走启动默认库，避免整库切换后配置“消失”。
  6. 主库连接失败时在同一把锁内切备库；备库恢复后不自动回切，下一次控制台分配变更或下一次启动恢复再指向新主库。
- **控制台不可用兜底**：控制台不可达、返回 401/5xx、超时、尚未分配或响应格式非法时，IAM 记录告警并保留 `LQEDU_DB_URL` 启动库，不因控制台故障而启动失败。连接池初始化不 fail-fast（`initializationFailTimeout=-1`）；主库暂不可达时启动仍完成，首次取连接失败后再切备库；主备都不可用时登录返回明确错误，不能伪装成功。控制台恢复后 IAM 不会自动轮询分配，需控制台重新推送或 IAM 重启时再次拉取。

#### 7.4.3 优先级、默认登录与组织发现

- `priority` 越小越靠前；`is_default` 标记组织默认登录方式。
- 不变量：组织存在启用身份源时，必须有且仅有一个启用中的默认身份源；控制台表单和 IAM 快照校验共同保证。部分唯一索引见 §10.2/§10.3。
- 禁用默认身份源时必须先指定新的默认；IAM 收到无默认快照时按 `priority, id` 取第一个启用项兜底并记录告警，不静默改变用户已选择的入口。
- 登录页从 IAM 读取组织与启用身份源（不含密钥），按默认、优先级排序；用户选择组织后进入默认身份源，也可展开“其他登录方式”。
- 组织发现：邮箱/账号域名精确匹配 `organization_domain`，同一域名只能归属一个组织；未命中时要求用户选择组织，不使用通配符或宽泛后缀匹配。
- 直接入口可带 `orgCode` + `idpId`，绕过默认推荐；默认只影响推荐，不是认证降级链。认证失败不得自动切换身份源。
- 登录请求把 `orgCode`、`idpId`、`redirectUri`、`state` 透传到 IAM；state 仍由教学前端 HttpOnly cookie 校验，回调不得只凭 query 参数信任组织/身份源。

#### 7.4.4 登录与账号落库

1. 前端/网关确定 `orgCode`、`idpId`，生成 state 并写 HttpOnly cookie。
2. IAM 通过 `IdpAuthenticator` 适配器生成授权地址或校验表单凭据；回调按协议校验 state/nonce/PKCE、SAML 签名、CAS ticket 一次性。
3. 以 `(organization_id, idp_id, external_subject_id)` 查找 `external_identity`；命中则复用用户，未命中创建 `app_user` 并写 `iam_user_org`。
4. 角色映射按组织和身份源配置执行，返回 `userId + activeOrganizationId + roles`；同一用户多组织时，会话必须带 `activeOrganizationId`，角色按组织隔离。
5. 审计记录组织、身份源、结果；不记录密钥、断言明文或完整 token。

- 禁止仅凭邮箱自动绑定已有账号；只有身份源返回“已验证邮箱”且域名属于该组织时，才允许自动关联，否则新建账号或转人工绑定。
- 本地密码账号的 `username` 需按组织命名空间生成（如 `{org.code}_{local}`），或改为 `(organization_id, username)` 唯一；外部身份认证不依赖 `username`。

#### 7.4.5 兼容与迁移

- 现有 `sys_iam_channel`、`iam_feishu_app`、`iam_feishu_app_sync` 作为迁移来源保留一个版本，不再新增功能；新代码只读写 `sys_org_idp` / `iam_org_idp`。
- `iam_idp_provider_config` 只保留迁移期单应用兜底；`feishu_identity` 迁移到 `external_identity` 后停止写入，禁止双写。
- `external_identity` 的组织/身份源维度唯一键迁移见 §10.3.1；必须先回填 `organization_id/idp_id`，再建新唯一索引并删除旧唯一约束；迁移期间保留旧列，回滚依赖迁移前备份/旧版本。
- 迁移顺序：控制台组织/身份源表 → IAM 组织/身份源快照 → `external_identity` 回填 → 登录适配器切到 `idpId` → 旧表只读 → 删除旧表。

#### 7.4.6 接口边界

- 控制台配置 API：`/api/v1/organizations`、`/api/v1/organizations/{id}/domains`（含 `/{domainId}`）、`/api/v1/organizations/sync`、`/api/v1/iam/login-channels`（摘要见 §9.2）；历史 `/api/v1/organizations/{id}/idps` 仅兼容保留。
- IAM 登录 API：`GET /api/auth/organizations`（组织与启用身份源，不含密钥）、`GET /api/auth/organizations/resolve?email=`（域名发现）、`POST /api/auth/authorize`（`orgCode` + `idpId`）、`POST /api/auth/callback`（协议回调）。
- IAM 管理 API：`GET/PUT /api/admin/iam/organizations` 接收控制台组织/域名快照；`POST /api/admin/iam/organizations/register` 注册组织；`GET/PUT /api/admin/iam/organizations/{organization}/idps/{type}` 由组织维护应用凭据；`GET /api/admin/iam/organizations/{id}/accounts` 提供只读账号列表。
- 控制台渠道目录 API：`GET/POST /api/v1/iam/login-channels`、`PUT/DELETE /api/v1/iam/login-channels/{id}`；只接受渠道默认 URL/scope，不接受应用凭据字段。
- 兼容期保留旧 `/api/v1/iam/channels` 与 `/api/auth/feishu/*`，但只做转发/只读；新前端不再传 `appId`，统一传 `orgCode` + `idpId`。

---

## 8. 控制台设计（vCenter 风格）

### 8.1 信息架构

参照 vCenter 的四区布局，**不复刻像素**，复刻信息组织方式：

```text
┌────────────────────────────────────────────────────────────────────────────────────┐
│ 资源管理与服务调度控制台    [全局搜索…………]        ▲ 任务 3    ● 告警 1    admin ▾            │
├────────────────────┬───────────────────────────────────────────────────────────────┤
│ 清单树  264px      │ 面包屑：平台 / 数据源 / lqedu-biz-pg    [操作 ▾]              │
│                    │ 页签：  摘要 │ 监控 │ 配置 │ 权限 │ 任务 │ 事件               │
│ ▾ 平台             │                                                               │
│   ▾ 数据源         │ 节点表格（ProTable，行高 32）                                 │
│     ● 业务库       │  角色 │ 主机       │ 端口 │ 版本 │ 延迟 │ 状态                │
│     ● 日志库       │  主   │ 10.0.1.11  │ 5432 │ 16.6 │  —   │ ● 在线              │
│   ▾ 计算资源       │  备   │ 10.0.1.12  │ 5432 │ 16.6 │ 0.3s │ ● 在线              │
│     ● 教学池       │                                                               │
│     ● 科研池       │ 下方：绑定服务 / 变更工单 / 最近告警                          │
│   ▾ 服务目录       │                                                               │
│   ▾ 基础设施       │                                                               │
│   ▾ 任务           │                                                               │
│                    │                                                               │
│ 拖拽范围 200–360px │                                                               │
│                    │ 摘要四象限（2×2，等高）                                       │
│                    │  ┌────────────────────┐  ┌────────────────────┐               │
│                    │  │ 状态       运行中  │  │ 主备      1 主 1 备│               │
│                    │  │ 延迟 P95   12 ms   │  │ 复制延迟   0.3 s   │               │
│                    │  └────────────────────┘  └────────────────────┘               │
│                    │  ┌────────────────────┐  ┌────────────────────┐               │
│                    │  │ 容量       42/500GB│  │ 最近任务   迁移 62%│               │
│                    │  │ 连接数     18/200  │  │ 备份       06:00   │               │
│                    │  └────────────────────┘  └────────────────────┘               │
├────────────────────────────────────────────────────────────────────────────────────┤
│ 最近任务 ▾  迁移 lqedu-biz → mysql 62% [暂停]  │  备份 sys.db 完成   160px 可折叠  │
└────────────────────────────────────────────────────────────────────────────────────┘
```

### 8.2 布局规则

| 区域 | 尺寸 | 行为 |
|---|---|---|
| 顶栏 | 56px，深色 `#1B2A38` | 固定，不随滚动 |
| 清单树 | 264px，可拖拽 200–360 | 记住宽度（localStorage） |
| 主区 | 自适应 | 对象页签 + 内容 |
| 最近任务 | 160px，可折叠 | 默认展开；有运行任务时标题闪烁 |
| 面包屑 | 主区上方 32px | `平台 / 数据源 / lqedu-biz-pg` |

### 8.3 设计 Token

| Token | 值 | 用途 |
|---|---|---|
| `colorPrimary` | `#0F7AC7` | 主按钮、选中态、链接 |
| `colorHeaderBg` | `#1B2A38` | 顶栏、清单树标题 |
| `colorSiderBg` | `#F7F9FB` | 清单树背景 |
| `colorBgLayout` | `#F2F5F8` | 内容区背景 |
| `colorBorder` | `#DCE3EA` | 分割线、表格边框 |
| `colorSuccess` | `#2E7D32` | 在线、成功 |
| `colorWarning` | `#ED6C02` | 延迟、维护 |
| `colorError` | `#C62828` | 故障、失败 |
| `colorText` | `#1F2933` | 正文 |
| `colorTextSecondary` | `#5B6B7B` | 次要信息 |
| `fontSize` | 13px | 高密度 |
| `controlHeight` | 28px | 紧凑控件 |
| `tableRowHeight` | 32px | 行高 |
| `borderRadius` | 2px | 直角感，贴近 vCenter |

**状态表达统一**：小圆点 ● + 文字，不用大面积色块。故障时行背景 `#FDECEA`。

### 8.4 页面清单

| 编号 | 一级 | 页面 | 关键能力 |
|---|---|---|---|
| UI-01 | 概览 | 平台总览 | 组件健康、服务项/中间件/数据库/算力节点状态、最新 5 条任务状态 |
| UI-02 | 数据源 | 列表 | 数据库类型/角色/状态/绑定数；新增/编辑四列横向表单，角色与状态中文展示（启用绿、禁用/连接断开红），保存后自动测试连接（携带库名/用户名/口令走 JDBC 并执行 SELECT 1），测试连接按钮位于确定左侧 |
| UI-03 | 数据源 | 新增向导 | 步骤：引擎 → 连接 → 测试 → 主备 → 池参数 → 绑定 → 确认 |
| UI-04 | 数据源 | 详情-摘要 | 四象限卡片 + 节点表 |
| UI-05 | 数据源 | 详情-监控 | 连通性/延迟/QPS 曲线（嵌 Grafana 面板或轻量自绘） |
| UI-06 | 数据源 | 主备复制 | 复制拓扑图、延迟、脚本生成、切换申请 |
| UI-07 | 数据源 | 变更工单 | 提交/审批/执行/回滚，双人签署 |
| UI-08 | 数据源 | 迁移任务 | 进度、暂停、续跑、校验结果 |
| UI-09 | 基础设施 | 中间件 | Redis / RabbitMQ 新增/编辑/删除、协议探测（Redis AUTH+SELECT+PING、RabbitMQ AMQP 握手）、启用/禁用；Redis 库号、RabbitMQ Vhost 均为普通输入，不要求 JSON |
| UI-10 | 计算资源 | 算力节点 | 注册 OpenStack / PVE、编辑、协议探测（Keystone token / PVE API Token）、启用/禁用；OpenStack 项目名/域名、PVE 节点/集群均为普通输入，不要求 JSON |
| UI-10a | 存储资源 | 对象存储 | 注册 AWS S3、AK/SK 加密存储、存储桶名称/区域为普通输入（不要求 JSON）、ListBuckets 探测、启用/禁用 |
| UI-11 | 计算资源 | 算力池 | 池策略、预留、借用阈值 |
| UI-12 | 计算资源 | 加速卡型号 | κ 系数标定 |
| UI-13 | 服务目录 | 服务/实例/依赖/漂移 | 契约 diff、拓扑 |
| UI-13a | 服务目录 | 服务项 | 固定 11 项、预置协议/端口、仅填主机地址、保存即探测、15s 健康监控；单屏展示不滚动 |
| UI-13b | IAM | 登录渠道目录 | 控制台 `/iam` 只维护渠道：飞书、GitHub、Gitee、抖音、支付宝、魔搭社区内置默认授权/Token/用户信息 URL、扫码登录 URL、默认 scope、排序与启停；支持新增自定义渠道、编辑内置渠道默认信息；不提供组织应用 ID/密钥入口，组织注册后通过 IAM 自助维护；业务账号由 IAM 落库，控制台只读展示 |
| UI-13c | 通知 | 通知管理 | 飞书 WebHook / SMTP 邮件服务新增、编辑、删除；分配服务可多选、应用场景可分；同一服务绑定两个以上邮件账号时自动组成邮件资源池，汇总每日额度与剩余额度，按优先级选用 |
| UI-14 | 任务 | 任务中心 | 全页任务中心（统计、状态筛选、搜索、最近 100 条）+ 底部可拖拽面板、2s 轮询、右侧详情抽屉（ID/类型/名称/内容/耗时/进度） |
| UI-15 | 任务 | 队列配置 | 并发度、启用/暂停队列 |
| UI-16 | 告警 | 规则/事件/SLO | 规则编辑、ACK、静默 |
| UI-17 | 审计 | 操作日志 | 最近 300 条只追加记录；统计/搜索/对象类型筛选；详情展示操作人、来源 IP、请求 ID 与 before/after 字段差异；覆盖 IAM、通知、中间件、数据源、服务地址写操作 |
| UI-18 | 系统 | 账号/角色/密钥轮换/备份恢复 | 口令轮换、密钥版本 |

### 8.5 交互规范

| 场景 | 规范 |
|---|---|
| 对象操作 | 顶部"操作 ▾"下拉 + 行右键菜单，二者同源（同一份 action 定义） |
| 危险操作 | 输入对象名二次确认 + 记录原因（必填） |
| 长任务 | 立即返回任务 ID，右下角 toast + 底部任务面板跟踪 |
| 表单校验 | 前端即时校验 + 后端权威校验；错误定位到字段 |
| 空态 | 说明"为什么空" + 主操作按钮，不放插画 |
| 加载 | 骨架屏（表格 5 行），不用居中 spinner |
| 快捷键 | `/` 聚焦搜索，`g d` 跳数据源，`g t` 跳任务 |
| 路由切换 | 异步路由未加载完时在右侧内容区显示 Spin（Umi Suspense fallback），加载完成立即移除；不覆盖侧栏/顶栏，不设置人为延时 |

### 8.6 技术实现

| 项 | 选型 |
|---|---|
| 框架 | Ant Design Pro v6（umi max，SPA） |
| 组件 | `ProLayout`（`layout="mix"` + 深色顶栏）、`ProTable`、`ProForm`、`ProCard`、`ProDescriptions`、`Tree` |
| 主题 | `ConfigProvider` + 上述 token；禁用默认圆角与阴影 |
| 图表 | `@ant-design/charts`（轻量场景）；复杂曲线嵌 Grafana iframe（同源代理 + 只读 token） |
| 状态 | umi `model`（轻量）；不引 Redux |
| 请求 | 统一 `request` 拦截器：错误码 → 中文；401 → 刷新或登录；注入 `X-Request-Id` |
| 实时 | SSE（`EventSource`），失败退化为 5s 轮询 |
| 构建 | `umi build` → 静态资源 → Nginx |
| 兼容性门禁 | **Pro v6 × antd 6 需在 P4 首日冒烟**；不兼容则锁 `antd 5.x + pro-components 2.x` |

**与教学前端隔离**：`lqedu-console-web` 独立仓库目录、独立构建、独立域名，**不复用** `lqedu-frontend` 的组件与样式。

---

## 9. 接口设计

### 9.1 约定

- 基址 `/api/v1`，JSON，`snake_case` 字段。
- 统一响应：`{ "code": "OK", "data": {...}, "request_id": "..." }`；错误：`{ "code": "SYS-1003", "message": "...", "details": {...} }`。
- 分页：`?page=1&size=20&sort=created_at,desc`，响应含 `total`。
- 幂等：`Idempotency-Key` 头（写操作必需）。
- 并发：`If-Match: <version>`（乐观锁，`sys_*` 表带 `version` 列）。

### 9.2 底座 API 摘要

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/POST | `/datasources` | 列表 / 创建 |
| GET/PUT/DELETE | `/datasources/{id}` | 详情 / 修改（锁定时拒绝）/ 删除（需无绑定） |
| POST | `/datasources/{id}/test` | 提交 DATASOURCE_PROBE 任务，真实 JDBC 探测并回写延迟/版本 |
| POST | `/datasources/{id}/enable` \| `/disable` | 启用/禁用 |
| POST | `/datasources/{id}/lock` \| `/unlock` | 锁定/解锁（需审批角色） |
| GET/POST | `/datasources/{id}/nodes` | 物理节点列表 / 新增 |
| PUT/DELETE | `/datasources/{id}/nodes/{nodeId}` | 修改（角色变更走工单）/ 删除 |
| GET/POST | `/datasources/{id}/replication` | 复制配置查询 / 生成脚本 |
| POST | `/datasources/{id}/failover` | 主备切换（写流量，需双人） |
| GET/POST | `/datasources/{id}/bindings` | 服务绑定列表 / 新增 |
| POST | `/datasources/{id}/changes` | 提交变更工单 |
| POST | `/changes/{id}/approve` \| `/reject` \| `/execute` | 审批 / 驳回 / 执行 |
| GET/POST | `/infra` | 中间件注册 |
| POST | `/infra/{id}/test` | 连通性测试 |
| GET/POST | `/middleware` | 中间件列表 / 新增（连接信息存库，不进环境变量） |
| PUT/DELETE | `/middleware/{id}` | 修改 / 删除 |
| POST | `/middleware/{id}/probe` | 协议级探测：Redis AUTH+SELECT+PING、RabbitMQ AMQP 握手、S3 ListBuckets、OpenStack Keystone token、PVE API Token |
| GET | `/services` | 固定 11 项服务目录（含端口/协议/健康状态） |
| PUT | `/services/{code}` | 配置主机地址（域名/主机名/IPv4），保存后自动发起探测 |
| POST | `/services/{code}/test` | 同步测试连通性，返回版本与时延 |
| GET/POST | `/tasks` | 任务列表 / 创建 |
| GET | `/tasks/{id}` | 任务详情（进度、载荷、结果） |
| POST | `/tasks/service-probe/{serviceId}` | 发起服务连通性探测 |
| POST | `/tasks/{id}/start` \| `/pause` \| `/resume` \| `/block` \| `/cancel` \| `/retry` | 任务动作 |
| GET | `/tasks/stream` | SSE 进度流 |
| GET/PUT | `/queues/{code}` | 队列配置（并发、启用、暂停） |
| GET/POST | `/services`、`/services/{code}/manifest` | 服务目录 / 上报 |
| GET | `/health/matrix` | 健康矩阵 |
| GET/POST | `/alerts/rules`、`/alerts/events` | 告警 |
| GET | `/audit` | 操作日志 |
| GET/POST | `/organizations` | 登录组织列表 / 新增 |
| GET/PUT/DELETE | `/organizations/{id}` | 组织详情 / 修改 / 停用（有账号引用时禁止物理删除） |
| GET/POST | `/organizations/{id}/domains` | 组织域名列表 / 新增 |
| PUT/DELETE | `/organizations/{id}/domains/{domainId}` | 修改 / 删除域名 |
| GET/POST | `/iam/login-channels` | 第三方登录渠道目录（仅默认 URL/scope） |
| PUT/DELETE | `/iam/login-channels/{id}` | 修改 / 删除自定义渠道；内置渠道只可停用 |
| GET/POST | `/organizations/{id}/idps` | 历史身份源接口（兼容只读/迁移，不再作为新入口） |
| POST | `/organizations/sync` | 推送组织/域名快照到 IAM |
| GET | `/organizations/{id}/accounts` | 组织账号只读列表（IAM 运行期数据，控制台不落库） |
| POST | `/admin/login` | 登录 |
| GET | `/admin/me`、`/admin/permissions` | 当前身份 |

### 9.3 错误码

| 码 | HTTP | 含义 | 处理建议 |
|---|---|---|---|
| `SYS-1001` | 502 | 数据库连接失败 | 展示驱动原始错误（脱敏密码） |
| `SYS-1002` | 500 | 凭据解密失败 | 检查 `LQEDU_MASTER_KEY` 与 keyVersion |
| `SYS-1003` | 409 | 数据源已锁定 | 走变更工单 |
| `SYS-1004` | 409 | 存在运行中迁移任务 | 等待或暂停任务 |
| `SYS-1005` | 409 | 主备角色冲突 | 先降级/提升备库 |
| `SYS-1006` | 409 | 写流量切换需人工确认 | 提交 `force=true` + 二级审批 |
| `SYS-1007` | 409 | 引擎不支持该操作 | 查 §5.3.2 矩阵 |
| `SYS-1008` | 400 | 冷却期内禁止切换 | 等待冷却期结束 |
| `SYS-1009` | 409 | 任务状态非法转换 | 刷新任务状态 |
| `SYS-1010` | 403 | 服务未注册，禁止发布路由 | 先注册 manifest |
| `SYS-1011` | 429 | 登录失败次数超限 | 等待锁定解除 |
| `SYS-1012` | 409 | SQLite 忙（写锁冲突） | 重试（客户端指数退避） |

---

## 10. 数据模型

### 10.1 SQLite 表清单

| 表 | 用途 | 预估行数 | 保留 |
|---|---|---|---|
| `sys_admin` | 底座账号 | < 50 | 永久 |
| `sys_admin_role` | 角色 | < 200 | 永久 |
| `sys_secret` | 密文凭据 | < 500 | 永久 |
| `sys_datasource` | 逻辑数据源 | < 50 | 永久 |
| `sys_datasource_node` | 物理节点 | < 200 | 永久 |
| `sys_datasource_binding` | 服务绑定 | < 200 | 永久 |
| `sys_replication` | 复制配置与状态 | < 100 | 永久 |
| `sys_datasource_change` | 变更工单 | 千级 | 3 年 |
| `sys_infra` | 中间件注册 | < 100 | 永久 |
| `sys_task_queue` | 队列定义 | < 20 | 永久 |
| `sys_task` | 后台任务 | 万级/年 | 1 年 |
| `sys_task_event` | 任务状态流水 | 十万级/年 | 90 天 |
| `sys_task_checkpoint` | 断点 | 千级 | 任务结束后清理 |
| `sys_business_app` | 业务应用 | < 20 | 永久 |
| `sys_service` | 服务契约 | < 50 | 永久 |
| `sys_service_instance` | 实例 | < 500 | 永久 |
| `sys_service_dependency` | 依赖 | < 300 | 永久 |
| `sys_health_minute` | 健康分钟聚合 | 200 万/7 天 | 7 天，按天分表 |
| `sys_route` | 网关路由 | < 200 | 永久 |
| `sys_alert_rule` / `sys_alert_event` | 告警 | 万级 | 90 天 |
| `sys_slo` | SLO 定义 | < 100 | 永久 |
| `sys_operation_log` | 审计 | 十万级/年 | 180 天 |
| `sys_organization` | 登录组织/租户 | < 200 | 永久 |
| `sys_organization_domain` | 组织域名（登录发现） | < 500 | 永久 |
| `sys_idp_channel` | 第三方登录渠道目录（默认 URL/scope，无应用凭据） | < 100 | 永久 |
| `sys_org_idp` | **legacy** 组织身份源/登录方式（兼容迁移，只读） | < 500 | 迁移完成后删除 |
| `sys_iam_channel` | **legacy** IAM 渠道（迁移来源，只读） | < 200 | 迁移完成后删除 |
| `sys_notify_channel` | 通知渠道 | < 500 | 永久 |
| `sys_notify_binding` | 通知渠道与服务绑定 | < 500 | 永久 |
| `sys_setting` | 键值配置 | < 200 | 永久 |

### 10.2 核心 DDL

```sql
-- ============ 账号与密钥 ============
CREATE TABLE sys_admin (
  id            TEXT PRIMARY KEY,
  username      TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,               -- argon2id
  totp_secret   TEXT,                        -- 预留：二因子未启用
  enabled       INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  locked_until  TEXT,
  failed_count  INTEGER NOT NULL DEFAULT 0,
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL,
  version       INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE sys_admin_role (
  admin_id TEXT NOT NULL REFERENCES sys_admin(id) ON DELETE CASCADE,
  role     TEXT NOT NULL,                    -- PLATFORM_ADMIN/OPERATOR/APPROVER/VIEWER
  PRIMARY KEY (admin_id, role)
);

CREATE TABLE sys_secret (
  id          TEXT PRIMARY KEY,
  cipher_text TEXT NOT NULL,                 -- v1:<kv>:<b64(nonce|ct|tag)>
  key_version INTEGER NOT NULL,
  aad         TEXT NOT NULL,                 -- <entityId>:<field>
  created_at  TEXT NOT NULL,
  rotated_at  TEXT
);

-- ============ 数据源 ============
CREATE TABLE sys_datasource (
  id             TEXT PRIMARY KEY,
  name           TEXT NOT NULL UNIQUE,
  role           TEXT NOT NULL CHECK (role IN ('BUSINESS','LOG','SCHED','OBSERVABILITY')),
  engine         TEXT NOT NULL CHECK (engine IN ('POSTGRESQL','KINGBASE','MYSQL','CLICKHOUSE')),
  state          TEXT NOT NULL DEFAULT 'DRAFT'
                 CHECK (state IN ('DRAFT','ACTIVE','DISABLED','FAULT','MAINTENANCE')),
  locked         INTEGER NOT NULL DEFAULT 0 CHECK (locked IN (0,1)),
  locked_at      TEXT,
  locked_by      TEXT,
  lock_reason    TEXT,
  default_schema TEXT,
  pool_min       INTEGER NOT NULL DEFAULT 2,
  pool_max       INTEGER NOT NULL DEFAULT 20,
  pool_timeout_ms INTEGER NOT NULL DEFAULT 5000,
  read_write_split INTEGER NOT NULL DEFAULT 0 CHECK (read_write_split IN (0,1)),
  charset        TEXT,
  timezone       TEXT NOT NULL DEFAULT 'Asia/Shanghai',
  last_tested_at TEXT,
  last_test_ok   INTEGER,
  last_test_note TEXT,
  created_by     TEXT NOT NULL,
  created_at     TEXT NOT NULL,
  updated_at     TEXT NOT NULL,
  version        INTEGER NOT NULL DEFAULT 0,
  CHECK (engine <> 'CLICKHOUSE' OR role = 'LOG')
);

CREATE TABLE sys_datasource_node (
  id            TEXT PRIMARY KEY,
  datasource_id TEXT NOT NULL REFERENCES sys_datasource(id) ON DELETE CASCADE,
  role          TEXT NOT NULL CHECK (role IN ('PRIMARY','STANDBY')),
  host          TEXT NOT NULL,
  port          INTEGER NOT NULL,
  database_name TEXT NOT NULL,
  username      TEXT NOT NULL,
  secret_id     TEXT NOT NULL REFERENCES sys_secret(id),
  extra_params  TEXT,                        -- sslmode / connectTimeout 等
  weight        INTEGER NOT NULL DEFAULT 100,
  enabled       INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state         TEXT NOT NULL DEFAULT 'UNKNOWN'
                CHECK (state IN ('UNKNOWN','UP','DOWN','MAINTENANCE')),
  lag_seconds   REAL,
  last_seen_at  TEXT,
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL,
  version       INTEGER NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_ds_node_primary ON sys_datasource_node(datasource_id)
  WHERE role = 'PRIMARY' AND enabled = 1;

CREATE TABLE sys_datasource_binding (
  id            TEXT PRIMARY KEY,
  datasource_id TEXT NOT NULL REFERENCES sys_datasource(id) ON DELETE RESTRICT,
  service_code  TEXT NOT NULL,
  schema_name   TEXT NOT NULL,
  read_write_split INTEGER NOT NULL DEFAULT 0,
  created_at    TEXT NOT NULL,
  UNIQUE (service_code, datasource_id)
);

CREATE TABLE sys_replication (
  id            TEXT PRIMARY KEY,
  datasource_id TEXT NOT NULL REFERENCES sys_datasource(id) ON DELETE CASCADE,
  mode          TEXT NOT NULL CHECK (mode IN ('NATIVE_STREAMING','GTID','REPLICATED_TABLE','EXTERNAL_PATRONI')),
  config_json   TEXT NOT NULL,
  script_text   TEXT,                        -- 生成给 DBA 执行的脚本
  state         TEXT NOT NULL DEFAULT 'UNKNOWN'
                CHECK (state IN ('UNKNOWN','HEALTHY','LAGGING','BROKEN')),
  lag_seconds   REAL,
  checked_at    TEXT,
  updated_at    TEXT NOT NULL
);

-- ============ 变更工单 ============
CREATE TABLE sys_datasource_change (
  id             TEXT PRIMARY KEY,
  datasource_id  TEXT NOT NULL REFERENCES sys_datasource(id),
  kind           TEXT NOT NULL
                 CHECK (kind IN ('SWITCH_ENGINE','ADD_STANDBY','PROMOTE','MIGRATE','PARAM')),
  from_snapshot  TEXT,                       -- JSON
  to_snapshot    TEXT,                       -- JSON
  plan_json      TEXT,
  state          TEXT NOT NULL DEFAULT 'PENDING'
                 CHECK (state IN ('PENDING','APPROVED','REJECTED','RUNNING','DONE','FAILED','ROLLED_BACK')),
  requested_by   TEXT NOT NULL,
  approved_by    TEXT,
  reason         TEXT NOT NULL,
  cooldown_until TEXT,
  created_at     TEXT NOT NULL,
  approved_at    TEXT,
  executed_at    TEXT,
  finished_at    TEXT
);

-- ============ 基础设施 ============
CREATE TABLE sys_infra (
  id            TEXT PRIMARY KEY,
  kind          TEXT NOT NULL CHECK (kind IN ('REDIS','RABBITMQ','OPENSTACK','PVE','S3')),
  name          TEXT NOT NULL UNIQUE,
  endpoint      TEXT NOT NULL,
  params_json   TEXT,                        -- Redis db、RabbitMQ vhost、S3 bucket/region、path_style 等
  username      TEXT,
  secret_id     TEXT REFERENCES sys_secret(id),
  verify_tls    INTEGER NOT NULL DEFAULT 1 CHECK (verify_tls IN (0,1)),
  enabled       INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state         TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK (state IN ('UNKNOWN','UP','DOWN')),
  last_checked_at TEXT,
  last_note     TEXT,
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL,
  version       INTEGER NOT NULL DEFAULT 0
);

-- ============ 任务引擎 ============
CREATE TABLE sys_task_queue (
  code        TEXT PRIMARY KEY,
  concurrency INTEGER NOT NULL DEFAULT 2,
  enabled     INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  paused      INTEGER NOT NULL DEFAULT 0 CHECK (paused IN (0,1)),
  updated_at  TEXT NOT NULL
);

CREATE TABLE sys_task (
  id               TEXT PRIMARY KEY,
  queue_code       TEXT NOT NULL REFERENCES sys_task_queue(code),
  type             TEXT NOT NULL,
  state            TEXT NOT NULL DEFAULT 'QUEUED'
                   CHECK (state IN ('QUEUED','RUNNING','PAUSED','BLOCKED','SUCCEEDED','FAILED','CANCELED')),
  priority         INTEGER NOT NULL DEFAULT 100,
  payload_json     TEXT,
  idempotency_key  TEXT UNIQUE,
  progress_current INTEGER NOT NULL DEFAULT 0,
  progress_total   INTEGER NOT NULL DEFAULT 0,
  message          TEXT,
  attempts         INTEGER NOT NULL DEFAULT 0,
  max_attempts     INTEGER NOT NULL DEFAULT 3,
  timeout_seconds  INTEGER NOT NULL DEFAULT 3600,
  pause_requested  INTEGER NOT NULL DEFAULT 0 CHECK (pause_requested IN (0,1)),
  cancel_requested INTEGER NOT NULL DEFAULT 0 CHECK (cancel_requested IN (0,1)),
  lease_owner      TEXT,
  lease_until      TEXT,
  scheduled_at     TEXT NOT NULL,
  started_at       TEXT,
  finished_at      TEXT,
  error_detail     TEXT,
  created_by       TEXT,
  created_at       TEXT NOT NULL,
  updated_at       TEXT NOT NULL
);
CREATE INDEX ix_task_dispatch ON sys_task(state, queue_code, priority, scheduled_at);

CREATE TABLE sys_task_checkpoint (
  task_id    TEXT NOT NULL REFERENCES sys_task(id) ON DELETE CASCADE,
  seq        INTEGER NOT NULL,
  cursor_json TEXT NOT NULL,
  created_at TEXT NOT NULL,
  PRIMARY KEY (task_id, seq)
);

CREATE TABLE sys_task_event (
  id         TEXT PRIMARY KEY,
  task_id    TEXT NOT NULL REFERENCES sys_task(id) ON DELETE CASCADE,
  from_state TEXT,
  to_state   TEXT NOT NULL,
  actor      TEXT,
  message    TEXT,
  at         TEXT NOT NULL
);

-- ============ 服务目录与监控 ============
CREATE TABLE sys_business_app (
  id         TEXT PRIMARY KEY,
  code       TEXT NOT NULL UNIQUE,
  name       TEXT NOT NULL,
  owner      TEXT,
  tier       TEXT,
  quota_json TEXT,
  enabled    INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  created_at TEXT NOT NULL
);

CREATE TABLE sys_service (
  id           TEXT PRIMARY KEY,
  app_id       TEXT NOT NULL REFERENCES sys_business_app(id),
  code         TEXT NOT NULL UNIQUE,
  name         TEXT NOT NULL,
  domain       TEXT,
  tier         TEXT,
  owner        TEXT,
  git_sha      TEXT,
  build_time   TEXT,
  api_prefix   TEXT,
  openapi_url  TEXT,
  health_url   TEXT,
  metrics_url  TEXT,
  event_topics TEXT,
  manifest_json TEXT,
  drift_state  TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK (drift_state IN ('UNKNOWN','IN_SYNC','DRIFT')),
  lifecycle    TEXT NOT NULL DEFAULT 'ACTIVE'
               CHECK (lifecycle IN ('ACTIVE','BETA','DEPRECATED','RETIRED')),
  registered_at TEXT,
  updated_at   TEXT NOT NULL
);

CREATE TABLE sys_service_instance (
  id           TEXT PRIMARY KEY,
  service_id   TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  instance_key TEXT NOT NULL,
  host         TEXT,
  port         INTEGER,
  zone         TEXT,
  version      TEXT,
  nacos_group  TEXT,
  started_at   TEXT,
  last_seen_at TEXT,
  state        TEXT NOT NULL DEFAULT 'UP' CHECK (state IN ('UP','DOWN','DRAINING')),
  UNIQUE (service_id, instance_key)
);

CREATE TABLE sys_health_minute (
  service_id   TEXT NOT NULL,
  instance_key TEXT NOT NULL,
  minute       TEXT NOT NULL,
  probes       INTEGER NOT NULL,
  failures     INTEGER NOT NULL,
  p95_latency_ms INTEGER,
  PRIMARY KEY (service_id, instance_key, minute)
);

CREATE TABLE sys_route (
  id             TEXT PRIMARY KEY,
  service_code   TEXT NOT NULL,
  path_pattern   TEXT NOT NULL,
  strip_prefix   INTEGER NOT NULL DEFAULT 1,
  auth_required  INTEGER NOT NULL DEFAULT 1,
  rate_limit_qps INTEGER,
  weight_json    TEXT,
  enabled        INTEGER NOT NULL DEFAULT 1,
  updated_at     TEXT NOT NULL
);

CREATE TABLE sys_operation_log (
  id          TEXT PRIMARY KEY,
  actor       TEXT NOT NULL,
  action      TEXT NOT NULL,
  target_type TEXT NOT NULL,
  target_id   TEXT,
  before_json TEXT,
  after_json  TEXT,
  ip          TEXT,
  request_id  TEXT,
  created_at  TEXT NOT NULL
);
CREATE INDEX ix_oplog_time ON sys_operation_log(created_at);

-- 组织主数据（控制台配置面）
CREATE TABLE sys_organization (
  id                          TEXT PRIMARY KEY,
  code                        TEXT NOT NULL UNIQUE,
  name                        TEXT NOT NULL,
  short_name                  TEXT,
  unified_social_credit_code  TEXT UNIQUE,
  status                      TEXT NOT NULL DEFAULT 'ACTIVE'
                              CHECK (status IN ('ACTIVE','DISABLED','PENDING')),
  created_at                  TEXT NOT NULL,
  updated_at                  TEXT NOT NULL,
  version                     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE sys_organization_domain (
  id              TEXT PRIMARY KEY,
  organization_id TEXT NOT NULL REFERENCES sys_organization(id) ON DELETE CASCADE,
  domain          TEXT NOT NULL UNIQUE,
  is_primary      INTEGER NOT NULL DEFAULT 0 CHECK (is_primary IN (0,1)),
  created_at      TEXT NOT NULL
);
CREATE INDEX ix_sys_organization_domain_org
  ON sys_organization_domain(organization_id);

CREATE TABLE sys_org_idp (
  id              TEXT PRIMARY KEY,
  organization_id TEXT NOT NULL REFERENCES sys_organization(id) ON DELETE CASCADE,
  name            TEXT NOT NULL,
  type            TEXT NOT NULL
                  CHECK (type IN ('FEISHU','WECOM','TODAY_CAMPUS','CAS','OAUTH2','OIDC','SAML','LDAP',
                    'GITHUB','GITEE','DOUYIN','ALIPAY','MODELSCOPE')),
  mode            TEXT NOT NULL DEFAULT 'REDIRECT'
                  CHECK (mode IN ('REDIRECT','FORM')),
  endpoint        TEXT,
  client_id       TEXT,
  secret_cipher   TEXT,
  config_json     TEXT,
  priority        INTEGER NOT NULL DEFAULT 100 CHECK (priority >= 0),
  is_default      INTEGER NOT NULL DEFAULT 0 CHECK (is_default IN (0,1)),
  enabled         INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state           TEXT NOT NULL DEFAULT 'UNKNOWN'
                  CHECK (state IN ('UNKNOWN','READY','DISABLED')),
  sync_state      TEXT NOT NULL DEFAULT 'PENDING'
                  CHECK (sync_state IN ('PENDING','SYNCED','FAILED')),
  sync_note       TEXT,
  synced_at       TEXT,
  last_note       TEXT,
  last_checked_at TEXT,
  created_at      TEXT NOT NULL,
  updated_at      TEXT NOT NULL,
  version         INTEGER NOT NULL DEFAULT 0,
  UNIQUE (organization_id, name)
);
CREATE INDEX ix_sys_org_idp_org_priority
  ON sys_org_idp(organization_id, priority, id);
CREATE UNIQUE INDEX uk_sys_org_idp_default
  ON sys_org_idp(organization_id)
  WHERE is_default = 1 AND enabled = 1;

CREATE TABLE sys_idp_channel (
  id                TEXT PRIMARY KEY,
  code              TEXT NOT NULL UNIQUE,
  name              TEXT NOT NULL,
  protocol          TEXT NOT NULL
                    CHECK (protocol IN ('FEISHU','OAUTH2','OIDC','CAS','SAML','LDAP')),
  authorization_url TEXT,
  token_url         TEXT,
  userinfo_url      TEXT,
  qr_login_url      TEXT,
  scopes            TEXT,
  icon              TEXT,
  description       TEXT,
  sort_order        INTEGER NOT NULL DEFAULT 100 CHECK (sort_order >= 0),
  enabled           INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  builtin           INTEGER NOT NULL DEFAULT 0 CHECK (builtin IN (0,1)),
  created_at        TEXT NOT NULL,
  updated_at        TEXT NOT NULL,
  version           INTEGER NOT NULL DEFAULT 0
);

-- legacy：sys_iam_channel 仅作为迁移来源保留一个版本，新代码不再写入

CREATE TABLE sys_notify_channel (
  id                   TEXT PRIMARY KEY,
  name                 TEXT NOT NULL UNIQUE,
  type                 TEXT NOT NULL CHECK (type IN ('FEISHU_WEBHOOK','EMAIL')),
  scene                TEXT NOT NULL DEFAULT 'GENERAL',
  enabled              INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  webhook_cipher       TEXT,
  smtp_host            TEXT,
  smtp_port            INTEGER,
  smtp_username        TEXT,
  smtp_password_cipher TEXT,
  from_address         TEXT,
  from_name            TEXT,
  ssl_enabled          INTEGER NOT NULL DEFAULT 1 CHECK (ssl_enabled IN (0,1)),
  starttls_enabled     INTEGER NOT NULL DEFAULT 0 CHECK (starttls_enabled IN (0,1)),
  daily_limit          INTEGER NOT NULL DEFAULT 400,
  sent_today           INTEGER NOT NULL DEFAULT 0,
  priority             INTEGER NOT NULL DEFAULT 100,
  state                TEXT NOT NULL DEFAULT 'READY'
                       CHECK (state IN ('UNKNOWN','READY','DISABLED')),
  last_note            TEXT,
  last_checked_at      TEXT,
  created_at           TEXT NOT NULL,
  updated_at           TEXT NOT NULL,
  version              INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE sys_notify_binding (
  id         TEXT PRIMARY KEY,
  channel_id TEXT NOT NULL REFERENCES sys_notify_channel(id) ON DELETE CASCADE,
  service_id TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  created_at TEXT NOT NULL,
  UNIQUE (channel_id, service_id)
);
CREATE INDEX ix_notify_binding_service ON sys_notify_binding(service_id);
```

> 省略 `sys_alert_rule` / `sys_alert_event` / `sys_slo` / `sys_setting` / `sys_service_dependency` 的完整列定义，字段见 §10.1 与 §5.7，P4 落地时补齐。

### 10.3 业务库 schema

| 服务 | schema | 主要表（按域迁移；组织/身份源为新增） |
|---|---|---|
| `lqedu-iam` | `iam` | `app_user`、`app_user_role`、`iam_user_org`、`iam_user_org_role`、`iam_organization`、`iam_organization_domain`、`iam_org_idp`、`iam_org_sync`、`external_identity`、`app_user_profile`、`iam_smtp_mail_config`、`iam_email_verification_code`；legacy：`iam_idp_provider_config`、`iam_feishu_app`、`iam_feishu_app_sync`、`feishu_identity` |
| `lqedu-academic` | `academic` | `edu_school`、`edu_department`、`edu_major`、`edu_class`、`edu_user_org`、`edu_class_student`、`edu_class_teacher` |
| `lqedu-lab` | `lab` | 新增：`lab_template`、`lab_submission`、`lab_score` |
| `lqedu-audit` | `audit` | `audit_log` |
| `lqedu-scheduler` | `sched` | 新增：`job`、`pool`、`lease`、`reservation`、`placement_decision`、`checkpoint`、`feedback` |

> `edu_user_org` 是教学组织成员关系，不是 IAM 登录组织成员；登录归属以 `iam_user_org` 为准。

组织与身份源快照（`lqedu-iam`）：

```sql
CREATE TABLE iam_organization (
  id                         UUID PRIMARY KEY,
  channel_id                 VARCHAR(160) UNIQUE,   -- 控制台 sys_organization.id
  code                       VARCHAR(80) NOT NULL UNIQUE,
  name                       VARCHAR(200) NOT NULL,
  short_name                 VARCHAR(120),
  unified_social_credit_code VARCHAR(64) UNIQUE,
  status                     VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                             CHECK (status IN ('ACTIVE','DISABLED','PENDING')),
  created_at                 TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at                 TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE iam_organization_domain (
  id              UUID PRIMARY KEY,
  organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
  domain          VARCHAR(255) NOT NULL UNIQUE,
  is_primary      BOOLEAN NOT NULL DEFAULT FALSE,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX ix_iam_organization_domain_org
  ON iam_organization_domain(organization_id);

CREATE TABLE iam_org_idp (
  id              UUID PRIMARY KEY,
  organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
  channel_id      VARCHAR(160) UNIQUE,             -- 控制台 sys_org_idp.id
  name            VARCHAR(160) NOT NULL,
  type            VARCHAR(32) NOT NULL
                  CHECK (type IN ('FEISHU','WECOM','TODAY_CAMPUS','CAS','OAUTH2','OIDC','SAML','LDAP',
                    'GITHUB','GITEE','DOUYIN','ALIPAY','MODELSCOPE')),
  mode            VARCHAR(16) NOT NULL DEFAULT 'REDIRECT'
                  CHECK (mode IN ('REDIRECT','FORM')),
  endpoint        TEXT,
  client_id       VARCHAR(200),
  secret_cipher   TEXT,
  config_json     JSONB,
  priority        SMALLINT NOT NULL DEFAULT 100 CHECK (priority >= 0),
  is_default      BOOLEAN NOT NULL DEFAULT FALSE,
  enabled         BOOLEAN NOT NULL DEFAULT TRUE,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (organization_id, name)
);

CREATE INDEX ix_iam_org_idp_org_priority
  ON iam_org_idp(organization_id, priority, id);
CREATE UNIQUE INDEX uk_iam_org_idp_default
  ON iam_org_idp(organization_id)
  WHERE is_default AND enabled;

CREATE TABLE iam_org_sync (
  id        SMALLINT PRIMARY KEY CHECK (id = 1),
  synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE iam_user_org (
  user_id         UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
  organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE RESTRICT,
  member_no       VARCHAR(120),
  status          VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                  CHECK (status IN ('ACTIVE','DISABLED','PENDING')),
  joined_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, organization_id)
);

CREATE TABLE iam_user_org_role (
  user_id         UUID NOT NULL,
  organization_id UUID NOT NULL,
  role            VARCHAR(32) NOT NULL,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, organization_id, role),
  FOREIGN KEY (user_id, organization_id)
    REFERENCES iam_user_org(user_id, organization_id) ON DELETE CASCADE
);
```

#### 10.3.1 external_identity 唯一键迁移

**现状**

- `external_identity` 的唯一约束是 `(provider, external_subject_id)`；另有 `(provider, provider_user_id)`、`(provider, open_id)`、`(provider, union_id)` 三个部分唯一索引。`provider` 只有接入类型，没有组织和身份源实例维度。
- `feishu_identity` 以 `user_id`、`open_id` 唯一，是飞书专用旧表。
- `iam_feishu_app` 以 `channel_id` 对应旧控制台 `sys_iam_channel.id`，`organization` 仍是文本。

**目标**

- `external_identity.organization_id`、`external_identity.idp_id` 非空。
- 唯一键改为 `(organization_id, idp_id, external_subject_id)`；`provider_user_id`/`open_id`/`union_id` 若仍需唯一，唯一键也必须带 `organization_id`、`idp_id`。
- `provider` 仍保留接入类型（`feishu`/`cas`/`oidc`/…），仅用于适配器路由和审计。

**迁移步骤**

1. 从 `iam_feishu_app.organization` 去重生成 `iam_organization`；名称规范化为小写 `code`，冲突时人工确认，不自动合并；按 `channel_id`/`app_id` 生成 `iam_org_idp(type=FEISHU)`。
2. 回填 `feishu_identity`：按 `open_id`/`tenant_key` 找到飞书 IdP，写 `external_identity(provider='feishu', idp_id, organization_id, external_subject_id=open_id)`，保留原 `user_id`。
3. 回填现有 `external_identity`：`provider='feishu'` 按应用/open_id 映射；`today-campus`、CAS 等按配置或租户映射到组织；无法确认的记录写 NULL 并进入“待确认组织”清单，不删除；未清零前不收紧非空。
4. 由回填结果生成 `iam_user_org`：按 `(user_id, organization_id)` 去重；无组织的历史账号进入 `PENDING` 清单。
5. 校验：`organization_id`/`idp_id` 无非空缺口；`(organization_id, idp_id, external_subject_id)` 无重复；若重复，保留最早绑定并输出冲突清单，禁止静默删除；每个用户至少一个组织，或明确标记为平台账号。
6. 建新唯一索引 `uk_external_identity_org_idp_subject` 及新的按组织/身份源部分唯一索引，再删除旧唯一约束和 `uk_external_identity_provider_user_id`、`uk_external_identity_provider_open_id`、`uk_external_identity_provider_union_id`（名称以实际库为准）；旧列保留一个版本用于回滚。
7. 切换读写：新登录只写 `external_identity`；`feishu_identity` 只读；迁移验收后删除。

```sql
ALTER TABLE external_identity ADD COLUMN organization_id UUID;
ALTER TABLE external_identity ADD COLUMN idp_id UUID;

-- 回填、校验完成后再收紧非空并建新索引；旧唯一约束最后删除
ALTER TABLE external_identity ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE external_identity ALTER COLUMN idp_id SET NOT NULL;
CREATE UNIQUE INDEX uk_external_identity_org_idp_subject
  ON external_identity (organization_id, idp_id, external_subject_id);

-- 如旧代码依赖 open_id/union_id/provider_user_id 唯一，按新维度重建；否则可省略
CREATE UNIQUE INDEX uk_external_identity_org_idp_provider_user_id
  ON external_identity (organization_id, idp_id, provider_user_id)
  WHERE provider_user_id IS NOT NULL;
CREATE UNIQUE INDEX uk_external_identity_org_idp_open_id
  ON external_identity (organization_id, idp_id, open_id)
  WHERE open_id IS NOT NULL;
CREATE UNIQUE INDEX uk_external_identity_org_idp_union_id
  ON external_identity (organization_id, idp_id, union_id)
  WHERE union_id IS NOT NULL;

-- 旧索引在新索引与数据校验通过后删除
DROP INDEX IF EXISTS uk_external_identity_provider_user_id;
DROP INDEX IF EXISTS uk_external_identity_provider_open_id;
DROP INDEX IF EXISTS uk_external_identity_provider_union_id;
ALTER TABLE external_identity
  DROP CONSTRAINT IF EXISTS external_identity_provider_external_subject_id_key;
```

**回滚与旧配置**

- 迁移前保留旧唯一约束和旧列；回填脚本幂等；新索引独立命名；回填失败或校验不通过时不切换读写，IAM 继续使用旧快照。切换后旧唯一约束及三个旧部分唯一索引删除，旧列保留一个版本；回滚依赖迁移前备份/旧版本。
- `iam_idp_provider_config` 只映射到一个默认组织/默认身份源，迁移完成后停止读取。
- `iam_feishu_app` / `iam_feishu_app_sync` 迁移到 `iam_org_idp` / `iam_org_sync` 后只读，确认无调用后删除。
- 本地密码账号的 `username` 目前全局唯一；多组织迁移时需改写为 `{org.code}_{local}`，或改为 `(organization_id, username)` 唯一。外部身份认证不依赖 `username`。

#### 10.3.2 控制台旧渠道迁移

1. `sys_iam_channel` 每行转为一个 `sys_org_idp`：保留 `type`、`endpoint`、`client_id`、`secret_cipher`、`enabled`、`state`；`organization` 文本按规范化 `code` 归并到 `sys_organization`，同组织多行生成多身份源，空值归入待确认组织。
2. `priority` 按原 `id`/`created_at` 排序赋值；默认身份源取原启用渠道中排序最前的一个，同优先级或类型混合时进入人工确认，不自动猜测。
3. 组织域名从既有账号邮箱/组织资料回填，统一小写；无域名不阻塞建组织，但登录发现只能手选组织。
4. 旧表保持只读一个版本；控制台新页面只写 `sys_organization`/`sys_org_idp`；先推送 IAM 并完成登录验证，再停用旧渠道接口。

---

## 11. 非功能设计

### 11.1 安全

| 项 | 措施 |
|---|---|
| 凭据存储 | SM4-GCM，AAD 绑定实体，密文格式带 keyVersion |
| 密钥轮换 | 新增 keyVersion → 后台任务重加密 → 旧版本保留 90 天 → 废弃 |
| 传输 | 控制台强制 TLS；数据库连接默认 `sslmode=require`（可关，但控制台标红） |
| 认证 | 独立账号 + SM3-PBKDF2；5 次锁 15min |
| 授权 | RBAC + 资源级（数据源按角色可见） |
| 审计 | 全部写操作记录 before/after；审计表只追加 |
| 文件权限 | `sys.db` 0600，目录 0700；备份加密后上传 S3 |
| 脱敏 | 日志与错误信息中密码字段一律 `***`；JDBC URL 中的口令剥离 |
| 依赖 | 禁止在 `application.properties` 写明文凭据（延续现有规范） |

### 11.2 容量与性能

| 指标 | 目标 | 依据 |
|---|---|---|
| 控制台 API P95 | < 200ms | 配置量小，SQLite 本地读 |
| 数据源测试连接 | < 3s | 含 TCP + 认证 + `SELECT 1` |
| 健康探测 | 15s/实例，200 实例 → 13 QPS 探测 | 并发池 16 |
| SQLite 写事务 | < 10/s | 单写者上限；超过则改批量 |
| 任务调度延迟 | < 2s | 轮询 1s |
| 迁移吞吐 | > 5000 行/s（同网段同构库） | 批处理 5000 行 |
| 控制台首屏 | < 1.5s（内网） | 代码分割 + 骨架屏 |

**SQLite 写放大控制**：

1. 探测结果先进内存滑窗，仅落分钟聚合。
2. 任务进度节流：进度变化 > 1% 或 > 2s 才写。
3. 审计日志批量写（每 200ms 或 50 条）。
4. `sys_health_minute` 按天分表，滚动 `DROP TABLE`。

### 11.3 高可用与降级

| 组件 | 故障表现 | 降级策略 |
|---|---|---|
| 底座 (console-api) | 控制台不可用 | 业务/调度用本地快照继续；告警由 Alertmanager 继续；**不影响数据路径** |
| SQLite 文件损坏 | 底座不可用 | 从最近备份恢复（RTO ≤ 5min） |
| 业务库主库 | 业务不可用 | 读走备库；写暂停并页面提示；不自动提升 |
| 日志库 (CH) | 日志延迟 | 本地 spill 文件缓冲，恢复后回灌 |
| Nacos | 服务发现失效 | 客户端本地缓存 + 静态配置兜底 |
| 调度面 | 新实验无法启动 | 已运行实验不受影响；作业留在队列 |
| S3 | 模板下载失败 | 本地 LRU 缓存（最近 20 个模板） |

### 11.4 可观测性

| 维度 | 方案 |
|---|---|
| 指标 | Micrometer → `/actuator/prometheus`，统一标签 `service/instance/pool` |
| 日志 | JSON 结构化；`trace_id` 贯穿；LogSink 可切 |
| 链路 | OTel → Tempo；采样率 10%（错误全采） |
| 告警 | 规则在底座编辑 → Prometheus rules → Alertmanager → webhook 回底座归并 |
| 业务指标 | 作业排队时长、启动时延、GPU 利用率、迁移成功率 |

---

## 12. 部署与运维

### 12.1 目录布局

```text
/opt/lqedu/
├── bin/            lqedu-console-api.jar, lqedu-gateway.jar, …
├── conf/           application-<profile>.yml（无凭据）
├── lib/            可选外部 jar（kingbase8 等）
├── data/           sys.db, snapshot/, backup/
├── logs/
└── web/            console-web 静态资源
```

### 12.2 端口分配

| 端口 | 服务 | 暴露范围 |
|---|---|---|
| 443/80 | Nginx | 公网（仅 443） |
| 8080 | gateway | 127.0.0.1 |
| 8081–8084 | 业务服务 | 内网 |
| 8090/9090 | scheduler | 内网 |
| 8091 | provisioner | 内网 |
| 8099 | console-api | 内网 + 白名单 |
| 9100 | node-agent | 计算节点内网 |
| 5432/54321/3306/8123 | 数据库 | 仅应用网段 |

### 12.3 启动顺序

```text
PG/Redis/RabbitMQ/MinIO → console-api → Nacos → gateway → 业务服务 → scheduler → provisioner → node-agent
```

底座**不阻塞**业务启动：业务读本地快照，5s 内拿不到底座就用快照并打 WARN。

### 12.4 升级与回滚

| 对象 | 策略 |
|---|---|
| 底座 jar | 蓝绿（备用目录 + 切软链）；`sys.db` 迁移必须向后兼容一版 |
| 业务服务 | 滚动重启（网关摘流 → 停 → 起 → 健康检查 → 挂流） |
| 控制台静态资源 | 版本目录 + 切软链，保留上一版 |
| SQLite schema | Liquibase changelog，回滚脚本随包提供 |

---

## 13. 实施计划与验收

### 13.1 阶段计划

| 阶段 | 内容 | 人日 | 依赖 | 关键交付 |
|---|---|---|---|---|
| **P0** | 骨架与门禁：分支、父 POM、模块骨架、CI（编译+测试）、依赖可达性验证 | 3 | — | `mvn -q verify` 绿；10 个模块可打包 |
| **P1** | 底座内核：SQLite + Liquibase + 密钥 + 数据源 CRUD + 4 引擎连通性 + 主备模型 + 锁定 + 审计 | 10 | P0 | ACR-1…6 |
| **P2** | 数据源高级：复制配置与延迟、变更工单、自动迁移、CH 日志库、LogSink | 10 | P1 | ACR-7…11 |
| **P3** | 基础设施接入 + 任务引擎：Redis/RabbitMQ/OpenStack/PVE/S3；任务状态机、暂停/续跑、SSE | 8 | P1 | ACR-12…16 |
| **P4** | 控制台 vCenter 风格：脚手架、Token、清单树、摘要、ProTable、最近任务、18 个页面 | 12 | P1–P3 | ACR-17…21 |
| **P5** | 注册与监控：三级注册、健康双通道、服务目录、告警规则、SLO | 8 | P1 | ACR-22…24 |
| **P6** | 计算面：scheduler + provisioner + node-agent + Docker provider | 15 | P1、P3 | ACR-25…28 |
| **P7** | 业务域拆分 + 网关 + Nacos + 链路追踪 | 15 | P1、P4 | ACR-29…31、35…37 |
| **P8** | OpenStack + PVE provider、算力当量/借用/预约/抢占 | 12 | P6 | ACR-32…34 |

**合计 93 人日**。单人串行约 19 周；双人并行（底座线 / 计算线）约 11–12 周。

### 13.2 验收条目（ACR）

| 编号 | 验收标准（必须可观测） | 阶段 |
|---|---|---|
| ACR-1 | 仅 `java -jar` + 空目录即可启动底座，自动建 `sys.db`；无 PG 依赖 | P1 |
| ACR-2 | 四类库各建一个逻辑数据源，"测试连接"返回版本/时区/延迟；错误信息脱敏 | P1 |
| ACR-3 | 主备两节点配置成功；主库唯一性约束生效（第二个 PRIMARY 被拒 `SYS-1005`） | P1 |
| ACR-4 | 锁定后的数据源 PUT 被拒 `SYS-1003`；解锁需 APPROVER 角色 | P1 |
| ACR-5 | 禁用 PRIMARY 节点被拒；禁用 STANDBY 后读权重移除 | P1 |
| ACR-6 | 所有写操作在 `sys_operation_log` 有 before/after；密码字段已脱敏 | P1 |
| ACR-7 | 生成 PG/MySQL 复制配置脚本；回填后延迟数值实时更新 | P2 |
| ACR-8 | 变更工单：提交人 ≠ 审批人；未审批执行返回 403 | P2 |
| ACR-9 | 切换引擎触发自动迁移任务；暂停后重启服务可从 checkpoint 续跑 | P2 |
| ACR-10 | 迁移完成校验：行数一致 + 抽样 checksum 一致，否则任务 FAILED 且绑定未切换 | P2 |
| ACR-11 | 未配置 CH 时日志落业务库 `log_event`；配置后落 CH；CH 断开产生 spill 文件并可回灌 | P2 |
| ACR-12 | Redis/RabbitMQ/OpenStack/PVE/S3 五类均可注册、测试、启用/禁用 | P3 |
| ACR-13 | S3 上传实验模板压缩包 → 控制台可列出、可生成预签名下载链接 | P3 |
| ACR-14 | 任务状态机：排队→开始→暂停→继续→禁止→取消，非法转换返回 `SYS-1009` | P3 |
| ACR-15 | 杀死底座进程后重启，RUNNING 任务在租约过期后自动回到 QUEUED 并续跑 | P3 |
| ACR-16 | 控制台 SSE 实时显示进度；断线重连用 Last-Event-ID 补齐 | P3 |
| ACR-17 | 控制台布局：56px 深色顶栏 + 264px 清单树 + 底部任务面板；表格行高 32 | P4 |
| ACR-18 | 18 个页面全部可访问；ProTable 分页/排序/筛选对接真实 API | P4 |
| ACR-19 | 新增数据源向导 7 步可完成并落库；任一步失败不产生半成品 | P4 |
| ACR-20 | 危险操作需输入对象名确认；原因必填并入审计 | P4 |
| ACR-21 | 首屏 < 1.5s（内网），无布局抖动 | P4 |
| ACR-22 | 服务启动 15s 内出现在目录；未上报 manifest 标记 `DRIFT` | P5 |
| ACR-23 | 停一个实例，30s 内健康矩阵变红（双通道任一即可） | P5 |
| ACR-24 | **停 console-api，业务互调/网关路由/已运行实验全部不受影响** | P5 |
| ACR-25 | 学生点"开始实验"→ 真实容器 30s 内可用 → 代理直达 Jupyter | P6 |
| ACR-26 | TTL 到期自动回收；手动销毁幂等 | P6 |
| ACR-27 | 杀 provisioner，作业状态不丢，重启后可重放 | P6 |
| ACR-28 | 单节点 50 并发工作区，放置决策 P95 < 500ms | P6 |
| ACR-29 | 停 `lqedu-iam`，教务查询仍可用（故障隔离） | P7 |
| ACR-30 | 网关鉴权失败率 0；未注册服务无法发布路由 `SYS-1010` | P7 |
| ACR-31 | 一次实验启动可在 Tempo 串起 ≥ 5 个服务的 trace | P7 |
| ACR-32 | 注册 OpenStack AZ → 资源视图出现 GPU 当量 → 作业落到该 AZ | P8 |
| ACR-33 | 借用租约到期自动归还；归还前产物已同步 S3 | P8 |
| ACR-34 | 注册 PVE 节点 → 可创建 VM 模板实例 → 可销毁 | P8 |
| ACR-35 | 组织下多身份源按优先级展示，默认唯一；停用默认必须重选；同步失败可重试 | P7 |
| ACR-36 | 同一外部用户在不同组织登录时，外部身份与角色按组织隔离、不串号；会话带 `activeOrganizationId` | P7 |
| ACR-37 | `external_identity` 旧数据全部回填或进入待确认清单；新唯一索引生效，旧列保留可回滚 | P7 |
| ACR-38 | 控制台 `/iam` 仅展示渠道目录（飞书/GitHub/Gitee/抖音/支付宝/魔搭社区），无应用 ID/密钥输入；组织通过 IAM 注册后自助维护凭据，密钥不回显 | P7 |
| ACR-39 | GitHub/Gitee/抖音/支付宝/魔搭社区可通过 `orgCode + idpId` 完成授权码回调；支付宝 gateway 请求使用 RSA2 签名，用户信息不落 access_token | P7 |

### 13.3 里程碑判定

| 里程碑 | 判定 |
|---|---|
| M1 底座可用 | ACR-1…6 全绿 |
| M2 数据源可运营 | ACR-7…11 全绿 |
| M3 运维台可用 | ACR-12…21 全绿 |
| M4 平台可治理 | ACR-22…24 全绿 |
| M5 计算面可用 | ACR-25…28 全绿 |
| M6 完成拆分 | ACR-29…31、35…39 全绿 |
| M7 异构算力 | ACR-32…34 全绿 |

---

## 14. 风险与开放决策

### 14.1 风险登记

| 编号 | 风险 | 概率 | 影响 | 缓解 |
|---|---|---|---|---|
| R1 | 依赖不可获取 | 中 | 阻塞 P0 | **2026-12-01 已实测**：`sqlite-jdbc`、`clickhouse-jdbc`、`mysql-connector-j` 的 Maven Central 元数据均返回 200；内网无缓存，首次构建需联网或私服 |
| R2 | Kingbase 驱动坐标错误导致无法解析 | **已消除** | — | **已实测**：正确坐标为 `cn.com.kingbase:kingbase8`（`com.kingbase8:kingbase8` 不存在，返回 404）；版本 `9.0.1.jre7` 可用 |
| R3 | Ant Design Pro v6 × antd 6 不兼容 | 中 | 阻塞 P4 | 首日冒烟；退 `antd 5 + pro-components 2` |
| R4 | Kingbase 下 Flyway 识别不出方言 | 中 | 阻塞 P7 | 自定义 `DatabaseType`；或该服务改用 Liquibase |
| R5 | 自动迁移在大表上超时/锁表 | 中 | 数据风险 | 分批 + 限流 + 仅窗口期执行 + 预演 |
| R6 | SQLite 写并发瓶颈 | 低 | 控制台卡顿 | 批量写 + 单写池 + 分钟聚合 |
| R7 | 底座单点 | 中 | 运维不可用 | 冷备 + Litestream + 5min RTO |
| R8 | 一次性拆分过大导致长期不可交付 | 高 | 项目风险 | 严格按 P1→P8；每阶段独立可上线 |
| R9 | 现状测试几乎为零，拆分后无法回归 | 高 | 质量风险 | P0 先补契约测试，覆盖现有 6 个 Controller |

### 14.2 开放决策（2026-12-01 已签署，按本文建议默认值执行）

| 编号 | 决策点 | 选项 | 决议 | 依据 |
|---|---|---|---|---|
| D1 | 自动迁移的默认停机窗口 | A. 在线双写 B. 窗口期停写 | **B：窗口期停写** | 本文建议 |
| D2 | 底座默认是否强制 TLS 连数据库 | A. 强制 B. 可选但标红 | **B：可选，控制台标红** | 本文建议 |
| D3 | 控制台是否内嵌 Grafana | A. iframe B. 自绘轻量图 | **B：自绘轻量图** | 本文建议 |
| D4 | PVE 与 OpenStack 优先级 | A. PVE 先 B. OpenStack 先 | **B：OpenStack 先** | 本文 §13 ACR-32 先于 ACR-34 的执行顺序 |
| D5 | 业务库首选引擎 | PG / Kingbase / MySQL | **Kingbase 优先；PoC 不通则回退 PostgreSQL** | 本文建议（信创合规） |

> D4、D5 本文未给唯一建议值，上表按**本文自身顺序**取值（D4 取验收编号顺序，D5 取建议句首项）。若与预期不符，只需改本表一行并同步 ACR 顺序，不影响已完成的 P0。

---

## 15. 开发执行约定

### 15.1 文档即合同

1. 本文评审通过并签署后冻结为 v1.1；v1.0 基线继续有效。任何实现与文档冲突，**以实现为准之前必须先改文档**。
2. 每个提交的 message 必须带章节锚点，例如：
   `feat(console-api): 数据源连通性测试 [TD-5.3.4]`
3. 每个 PR 描述必须列出"覆盖的 ACR 编号"与"未覆盖项及原因"。
4. 目录与章节对应：

   | 代码 | 文档 |
   |---|---|
   | `console-api/.../datasource/**` | §5.3 |
   | `console-api/.../infra/**` | §5.4 |
   | `console-api/.../task/**` | §5.5 |
   | `console-api/.../registry/**` | §5.7 |
   | `console-web/src/pages/**` | §8.4 |
   | `scheduler/**` | §6 |
   | `biz/**` | §7 |

### 15.2 文档变更流程

```text
提出（Issue，标注 TD-章节）
  → 影响分析（涉及哪些 ACR / 已实现代码）
  → 评审（≥1 名非提出者）
  → 版本 +0.1（小改）或 +1.0（破坏性）
  → 更新 §0 变更记录
  → 同步更新代码与测试
```

### 15.3 完成定义（DoD）

| 项 | 要求 |
|---|---|
| 编译 | `./mvnw -q -DskipTests package` 退出码 0 |
| 测试 | `./mvnw -q verify` 退出码 0；新增代码行覆盖 ≥ 60%，核心状态机 ≥ 80% |
| 迁移 | Liquibase changelog 可在空库与旧库两条路径上升级成功 |
| 文档 | 对应 ACR 已勾选；未完成项显式标注 |
| 分支 | 一个问题一条分支；`--no-ff` 合并；**push 需单独授权** |

### 15.4 本轮之后的第一步

P0 的第一个动作（需你确认后执行）：

```bash
git switch -c feat/platform-bootstrap
# 创建 lqedu-platform 父 POM 与 10 个模块骨架
# 验证 sqlite-jdbc / clickhouse-jdbc / cn.com.kingbase:kingbase8 / liquibase 可解析
# 补现有 6 个 Controller 的契约测试基线
```

---

## 16. 附录

### 16.1 现有资产盘点（拆分基线）

| 项 | 实测 |
|---|---|
| Java 文件 | 87 |
| `@RestController` | 6（Iam、Academic、Workspace、Audit、MiddlewareHealth 等） |
| 业务表 | 19（Flyway V1–V6） |
| 测试文件 | 1（覆盖率实质为 0） |
| 前端页面 | Next.js 49 个 page.tsx，仅 1 个真实取数 |
| 已有依赖 | `spring-cloud-starter-gateway-server-webmvc`（零引用）、`spring-boot-starter-grpc-server`、RabbitMQ Stream、Redis |

### 16.2 端口与域名

| 域名 | 用途 | 后端 |
|---|---|---|
| `edu.example` | 教学三端 | `lqedu-frontend` + `lqedu-gateway` |
| `console.example` | 运维控制台 | `lqedu-console-web` + `lqedu-console-api` |

### 16.3 术语对照（vCenter → 本平台）

| vCenter | 本平台 |
|---|---|
| Inventory（清单树） | 数据源 / 计算资源 / 服务目录 / 基础设施 |
| Summary（摘要） | 对象摘要四象限 |
| Recent Tasks | 底部任务面板 |
| Alarms | 告警中心 |
| Datastore | S3 / 存储池 |
| Cluster / Host | 算力池 / 计算节点 |
| VM | 工作区实例 |

---

**签署栏**

| 角色 | 姓名 | 日期 | 签署 |
|---|---|---|---|
| 产品/需求 | XU ZHONGXIN | 2026-12-01 | 已签署（对话确认，D1–D5 按建议默认值） |
| 架构 | — | 2026-12-01 | 随 v1.0 冻结 |
| 开发负责人 | — | | 待指派 |

> 签署后本文进入 §15 的执行约束：实现与文档冲突时，先改文档再改代码。