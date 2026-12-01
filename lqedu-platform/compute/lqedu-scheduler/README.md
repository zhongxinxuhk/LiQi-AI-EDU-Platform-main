# lqedu-scheduler

> 计算调度面 · 调度器 ｜ 端口 `8090 / gRPC 9090` ｜ 依据 TD §6 全章

## 用途

平台的大脑：作业受理、排队、算力当量视图、适配得分、放置、预约、借用租约、检查点抢占。直接实现《混合GPU弹性调度》专利的模型。

## 职责边界

**负责**

- 作业生命周期与队列
- κ 当量换算与资源视图
- 适配得分与节点放置
- 时间窗预约、跨池借用、抢占迁移

**不负责**

- 容器/虚拟机的具体创建（属 lqedu-provisioner）
- 调度策略的编辑（属底座，经 Nacos 下发）

## 数据存储

PG sched schema（作业/租约/预约/决策，强一致可回放）+ Redis（秒级心跳）

## 依赖

- lqedu-provisioner（gRPC）
- lqedu-academic（读课表）
- lqedu-iam（校验用户）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl compute/lqedu-scheduler spring-boot:run
```

IDEA：运行配置 `lqedu-scheduler`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

空骨架。P6 实施；调度运行态不得只放 SQLite/Redis。

## 代码来源

无（新增）
