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

## 当前状态

可独立启动（SQLite 自动建库）。数据源/任务 API 于 P1 逐步落地。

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
