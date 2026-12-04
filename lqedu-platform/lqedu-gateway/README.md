# lqedu-gateway

> 接入网关 ｜ 端口 `8080` ｜ 依据 TD §4.1 / §4.3

## 用途

全平台唯一入口。负责路由、JWT 校验、限流、审计埋点，把 edu.example 的请求分发到业务与计算服务。

## 职责边界

**负责**

- 按 sys_route 下发的路由表转发
- 会话校验与上下文透传
- 限流与熔断
- 访问日志埋点

**不负责**

- 业务逻辑
- 数据持久化
- 服务发现本身（用 Nacos，不在网关内自研）

## 数据存储

无（Redis 仅存放限流桶）

## 依赖

- spring-cloud-starter-gateway-server-webmvc
- console-api 下发的路由配置（经 Nacos）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl lqedu-gateway spring-boot:run
```

IDEA：运行配置 `lqedu-gateway`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

已落地本地路由快照与基础转发（ACR-24）：

- 启动时加载 `application.yml` 中的 `routes-map`，请求期不访问 console-api；
- 覆盖 `/api/auth/**`、`/api/admin/iam/**`、`/api/admin/academic/**`、`/api/admin/audit/**`、`/api/workspaces/**`、`/api/scheduler/**` 与底座 `/api/v1/**`；
- 未登记路径直接 404，不会被转发到任意上游；
- `GatewayRouteSnapshotTest` 在无 console-api（也无 scheduler 实例）的测试上下文中验证转发与路径保持；调度路由转发到测试桩，证明只依赖本地快照。

P7 仍待补齐：Nacos 路由下发、未注册服务发布拦截（SYS-1010）、JWT 校验与限流。

## 代码来源

无（新增；原 pom 中的 gateway 依赖已声明但零引用）


## 请求链路

```mermaid
flowchart LR
  U["浏览器 / API 客户端"] --> NG["Nginx / SLB"]
  NG --> GW["lqedu-gateway :8080"]
  GW --> AUTH["JWT / 会话校验"]
  AUTH --> LIMIT["Redis 限流桶"]
  LIMIT --> ROUTE["路由表 sys_route"]
  ROUTE --> SVC["业务 / 计算服务"]
  SVC --> AUD["审计埋点"]
```

- 路由表由 `lqedu-console-api` 下发，经 Nacos + 本地快照兜底；底座不可用时使用快照启动。
- 网关只校验与透传身份上下文，不保存业务会话，不承担业务逻辑。
- 未注册服务禁止发布路由；限流键按租户 / 用户 / 路径维度组合。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Spring Cloud Gateway | 路由与过滤器，`spring-cloud-starter-gateway-server-webmvc` | https://github.com/spring-cloud/spring-cloud-gateway |
| Spring Boot Test | 单元 / 集成测试（test scope） | https://github.com/spring-projects/spring-boot |

以上仅列直接依赖，不展开 Maven 传递依赖。
