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

P6 已完成作业受理、DB 队列状态机、节点资源视图与放置决策（TD §6.1 / §6.3 / §6.5）：

- `POST /api/scheduler/jobs` 只落库并进入 `QUEUED`，同事务写 `job.submitted` outbox，返回 `jobId`，不等待供给。
- `POST /api/scheduler/queue/claim` 按优先级 + 先入先出领取；先做放置决策，再写 `node_id/pool_id`、租约并转 `PLACED`。
- 放置评分：`Score = 0.45·U + 0.25·(1−F) + 0.20·A − 0.10·R`（教学），科研训练使用 `(0.40, 0.30, 0.10, 0.20)`。
- 没有新鲜 READY 节点或 CPU/内存/GPU 不足时返回 `409`，作业保持 `QUEUED`。
- `POST /api/scheduler/nodes/heartbeat` 接收节点资源心跳；默认 30 秒未心跳视为过期，不参与放置。
- `GET /api/scheduler/resource-view`、`/resource-view/{nodeId}` 返回资源视图与 `fresh/free*`。
- `GET /api/scheduler/jobs/{id}/placement` 返回最近一次放置决策及完整候选明细。
- `POST /api/scheduler/jobs/{id}/transitions` 严格按状态机迁移；非法迁移返回 `409` 与 `SYS-1009`。
- `POST /api/scheduler/jobs/{id}/cancel` 取消排队/放置中的作业。
- 租约过期由 `@Scheduled` 每 30 秒扫描，`PLACED/PROVISIONING` 自动回到 `QUEUED` 并清空节点。

运行态落 PG `sched.job`、`sched.job_event`、`sched.job_outbox`、`sched.resource_view`、`sched.placement_decision`；迁移由 `SchedulerFlywayConfig` 启动时执行。

测试：

```bash
./mvnw -pl compute/lqedu-scheduler -am \
  -Dtest=JobStateMachineTest,SchedulerJobApiTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

## 代码来源

无（新增）


## 计算架构

```mermaid
flowchart TB
  J["作业提交<br/>type / greq / mreq / dest / prio / deadline"] --> Q["调度队列<br/>SUBMITTED → QUEUED"]
  Q --> KV["算力当量视图 κ<br/>算力 / 显存 / 带宽"]
  KV --> SCORE["适配得分<br/>U 利用率 · F 碎片 · A 亲和 · R 风险"]
  POLICY["策略与权重<br/>sys_schedule_param<br/>版本化 / 可回滚"] -.->|"权重"| SCORE
  SCORE --> RES["资源决策<br/>预约 / 借用 / 抢占"]
  RES --> PLACE["放置决策<br/>PLACED + 决策明细"]
  PLACE --> PROV["环境供给<br/>PROVISIONING"]
  PROV --> NODE["节点代理<br/>心跳 / 余量 / 指令 / 日志"]
  NODE --> RUN["运行环境<br/>Docker + gVisor / OpenStack / PVE / Slurm"]
  RUN --> FB["反馈校正<br/>启动时延 / 排队 / 利用率"]
  FB -.->|"权重回写"| SCORE
```

算力当量与适配得分：

```text
κi = α·(Ci/C0) + β·(Mi/M0) + γ·(Bi/B0)      α + β + γ = 1
Score(t,n) = w1·U + w2·(1−F) + w3·A − w4·R   w1+w2+w3+w4 = 1
```

## 作业生命周期

```mermaid
stateDiagram-v2
  [*] --> SUBMITTED
  SUBMITTED --> QUEUED
  QUEUED --> PLACED
  PLACED --> PROVISIONING
  PROVISIONING --> RUNNING
  RUNNING --> PAUSED
  PAUSED --> RUNNING
  RUNNING --> FINISHING
  FINISHING --> SUCCEEDED
  QUEUED --> CANCELED
  PLACED --> CANCELED
  PROVISIONING --> FAILED
  RUNNING --> FAILED
  RUNNING --> PREEMPTED
  PREEMPTED --> QUEUED
  SUCCEEDED --> [*]
  FAILED --> [*]
  CANCELED --> [*]
```

- 提交只落库 + 发 `job.submitted`，返回 `jobId`，不阻塞等待供给。
- 调度面重启后从 `sched.job` 恢复队列；`PREEMPTED` 从 `checkpoint` 恢复。
- 运行态存 PG `sched`，秒级心跳存 Redis，检查点存 S3。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Spring gRPC | 调度服务 gRPC 接口，`spring-boot-starter-grpc-server` | https://github.com/spring-projects/spring-grpc |

以上仅列直接依赖，不展开 Maven 传递依赖。
