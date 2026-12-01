# lqedu-iam

> 业务控制面 · 认证 ｜ 端口 `8081` ｜ 依据 TD §4.1 / §7.1

## 用途

统一身份与访问管理：密码登录、注册、SM2 登录挑战、会话签发、角色、飞书与企业微信身份源、SMTP 发信配置。

## 职责边界

**负责**

- 用户、角色、身份提供商、会话
- 登录挑战与密码策略
- 外部身份绑定（飞书 / 今日校园）
- SMTP 配置与测试发信

**不负责**

- 班级与成员关系（属 lqedu-academic）
- 审计日志的存储与查询（属 lqedu-audit，本服务只调用写入）

## 数据存储

业务库 iam schema（PostgreSQL / KingbaseES / MySQL）

## 依赖

- lqedu-audit（写审计）
- lqedu-common

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl biz/lqedu-iam spring-boot:run
```

IDEA：运行配置 `lqedu-iam`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

代码已迁入，编译通过；尚未接入独立数据源（P7 拆 schema）。

## 代码来源

lqeduBack 的 iam 包（49 个文件）、config/SecurityConfig 与 WebConfig、Flyway V1/V3/V5/V6
