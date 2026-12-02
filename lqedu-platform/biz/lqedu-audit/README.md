# lqedu-audit

> 业务控制面 · 审计 ｜ 端口 `8084` ｜ 依据 TD §4.1 / §7.1

## 用途

审计事件的写入、查询与导出。所有服务通过它落审计，保证「谁在何时对什么做了什么」可追溯。

## 职责边界

**负责**

- 登录/操作审计写入
- 分页查询与合规导出
- 事件类型与保留策略

**不负责**

- 业务实体本身
- 告警判定（属底座监控）

## 数据存储

日志库（ClickHouse 可选）或业务库 audit schema；未配置日志库时落本地 schema（TD §5.3.9）

## 依赖

- lqedu-common
- MQ（异步消费）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl biz/lqedu-audit spring-boot:run
```

IDEA：运行配置 `lqedu-audit`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

代码已迁入，编译通过；日志库切换待 P2。

## 代码来源

lqeduBack 的 audit 包（9 个文件）、Flyway V4


## 审计事件链路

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

- outbox 与业务同事务，保证“业务落库 ⇒ 事件必发”。
- 消费端使用 `processed_event` 去重，失败进入重试与补偿任务。
- 审计库独立 schema；业务服务不得直接读写审计表。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Spring JDBC | 数据库访问（Spring Framework） | https://github.com/spring-projects/spring-framework |
| PostgreSQL JDBC Driver | PostgreSQL 驱动 | https://github.com/pgjdbc/pgjdbc |
| Spring Boot Test | 单元 / 集成测试（test scope） | https://github.com/spring-projects/spring-boot |

以上仅列直接依赖，不展开 Maven 传递依赖。
