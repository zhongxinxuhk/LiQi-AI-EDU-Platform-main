# lqedu-console-api

> 系统底座 · 控制台 API ｜ 端口 `8099` ｜ 依据 TD §5 全章

## 用途

平台的控制面：数据源与中间件注册、连通性测试、主备与复制观测、变更工单、后台任务引擎、服务目录与监控聚合。唯一存储是 SQLite sys.db。

## 职责边界

**负责**

- 数据源 CRUD、主备节点、启用/禁用、锁定与工单
- Redis/RabbitMQ/OpenStack/PVE/S3 接入与测试
- 后台任务（排队/开始/暂停/继续/禁止）
- 服务注册台账、健康矩阵、告警规则

**不负责**

- 承载业务流量
- 实现数据库复制协议或自动选主
- 存时序指标与日志正文

## 数据存储

SQLite sys.db（WAL、单写池、Liquibase 管理），备份 VACUUM INTO + Litestream

## 依赖

- lqedu-common
- 各中间件的管理接口（JDBC / HTTP / S3 API）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl console/lqedu-console-api spring-boot:run
```

IDEA：运行配置 `lqedu-console-api`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## IAM 启动恢复内部接口（TD §7.4.2）

控制台是 IAM 数据源绑定的主数据源：`sys_datasource_binding` 保存 IAM 的 PRIMARY/STANDBY，分配变更后通过 `LQEDU_IAM_ADMIN_URL` 推送到 IAM；IAM 重启时反向从控制台拉取当前绑定，恢复运行期连接池。

### 启动时序

1. IAM 先按 `LQEDU_DB_URL` 建立默认数据源并执行 Flyway；该库只作为控制台不可用时的兜底。
2. IAM 启动完成后请求控制台 `GET /api/internal/services/iam/datasources`，携带 `X-LQEdu-Internal-Token`；最多 3 次，间隔 750ms，连接/读取超时 1s/3s。
3. 控制台 `AuthFilter` 对 `/api/internal/**` 只校验内部令牌，不要求用户 Bearer 会话；令牌缺失或不匹配返回 `401`。
4. 控制台返回当前启用的 IAM 主备绑定、引擎和连接信息；该接口只允许 `serviceCode=iam`。
5. IAM 校验角色/引擎后重建用户链路连接池并切到 PRIMARY。控制台不在登录数据路径上；IAM 恢复失败时保留启动默认库。

### 令牌与地址对应关系

| 方向 | 发起方 | 配置 | 说明 |
| --- | --- | --- | --- |
| 控制台 → IAM | 控制台 | `LQEDU_IAM_ADMIN_URL`、`LQEDU_IAM_ADMIN_USERNAME`、`LQEDU_IAM_ADMIN_PASSWORD` | 分配变更/运行期切换，使用 Basic 认证 |
| IAM → 控制台 | IAM | `LQEDU_CONSOLE_BASE_URL` | 指向控制台 API，默认 `http://127.0.0.1:8099` |
| IAM → 控制台 | IAM | `LQEDU_CONSOLE_INTERNAL_TOKEN` | 必须与控制台的同名变量完全一致 |
| 控制台内部接口 | 控制台 | `LQEDU_CONSOLE_INTERNAL_TOKEN` | 映射 `lqedu.console.internal-token`；生产必须覆盖开发默认值 |
| IAM 启动恢复开关 | IAM | `LQEDU_IAM_RESTORE_DATASOURCES` | 默认 `true`，设为 `false` 关闭启动拉取 |

控制台示例：

```bash
# 与 IAM 使用同一个内部令牌；生产环境替换为随机长令牌
LQEDU_CONSOLE_INTERNAL_TOKEN=replace-with-a-long-random-token
```

```bash
curl -H "X-LQEdu-Internal-Token: $LQEDU_CONSOLE_INTERNAL_TOKEN" \
  http://127.0.0.1:8099/api/internal/services/iam/datasources
```

> 该接口返回数据源连接凭据，禁止下发前端或写入日志。生产环境应限制内网访问，或通过 HTTPS/mTLS 保护；轮换令牌时需同时更新控制台与 IAM 并重启两端。控制台不可达、返回 401/5xx、超时或尚未分配时，IAM 保留 `LQEDU_DB_URL` 启动库，不影响 IAM 启动。

## 第三方登录渠道目录（TD §7.4.2）

控制台 `/iam` 页面只维护登录渠道，不维护组织应用凭据：

- 内置 `FEISHU`、`CHAOXING`、`GITHUB`、`GITEE`、`DOUYIN`、`ALIPAY`、`MODELSCOPE`，预置授权/Token/用户信息 URL、扫码登录 URL 和默认 scope。
- `GET/POST /api/v1/iam/login-channels`、`PUT/DELETE /api/v1/iam/login-channels/{id}` 只接受渠道默认信息；内置渠道不可删除，可停用。
- 组织机构通过 IAM `POST /api/admin/iam/organizations/register` 注册，再用 IAM 组织身份源接口维护自己的 `client_id`/`client_secret`。

## 当前状态

可独立启动（SQLite 自动建库）。已提供 IAM 数据源分配、运行期切换与启动恢复内部接口（TD §7.4.2）。

## 代码来源

lqeduBack 的 infrastructure/middleware（4 个文件）与 controller/MiddlewareHealthController


## 数据源探测流程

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

- 探针按协议执行，不做“端口通即在线”的误判。
- 底座只管理中间件，不进入业务数据路径；探测失败不阻塞业务启动。
- 变更、启停与工单操作全部写审计。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Liquibase | `sys.db` schema 迁移 | https://github.com/liquibase/liquibase |
| Spring JDBC | 数据库访问（Spring Framework） | https://github.com/spring-projects/spring-framework |
| SQLite JDBC Driver | 底座本地 `sys.db` | https://github.com/xerial/sqlite-jdbc |
| PostgreSQL JDBC Driver | PostgreSQL 驱动 | https://github.com/pgjdbc/pgjdbc |
| MySQL Connector/J | MySQL 数据源探针 | https://github.com/mysql/mysql-connector-j |
| ClickHouse JDBC | ClickHouse 数据源探针 | https://github.com/ClickHouse/clickhouse-java |
| RabbitMQ Java Client | RabbitMQ 探针与任务 | https://github.com/rabbitmq/rabbitmq-java-client |
| AWS SDK for Java v2（S3） | 对象存储探针 | https://github.com/aws/aws-sdk-java-v2 |
| Bouncy Castle | 凭据加解密 | https://github.com/bcgit/bc-java |
| Spring Boot Test | 单元 / 集成测试（test scope） | https://github.com/spring-projects/spring-boot |

另：`cn.com.kingbase:kingbase8` 是人大金仓商业 JDBC 驱动，不是开源组件，使用条件以厂商许可为准。

以上仅列直接依赖，不展开 Maven 传递依赖。
