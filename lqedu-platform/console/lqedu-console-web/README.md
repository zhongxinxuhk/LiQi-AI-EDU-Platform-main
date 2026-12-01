# lqedu-console-web

> 系统底座 · 运维控制台 ｜ 端口 `8088(nginx)` ｜ 依据 TD §8 全章

## 用途

vCenter 风格的运维台：左侧清单树、主区对象摘要与表格、底部最近任务面板。面向平台管理员，不面向师生。

## 职责边界

**负责**

- 数据源/中间件/算力节点的配置与观测
- 任务中心的实时进度与暂停/禁止
- 服务目录与告警
- 审计与密钥轮换

**不负责**

- 教学业务页面（属 lqedu-frontend）
- 业务数据查询

## 数据存储

无（纯前端）

## 依赖

- lqedu-console-api（/api/v1）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl console/lqedu-console-web spring-boot:run
```

IDEA：运行配置 `lqedu-console-web`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

脚手架与主题搭建中；与教学前端物理隔离，独立域名 console.example。

## 代码来源

无（新增，基于 Ant Design Pro）
