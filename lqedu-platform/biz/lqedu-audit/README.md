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
