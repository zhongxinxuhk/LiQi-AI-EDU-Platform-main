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

骨架。P7 落地路由与鉴权；未注册服务禁止发布路由（SYS-1010）。

## 代码来源

无（新增；原 pom 中的 gateway 依赖已声明但零引用）
