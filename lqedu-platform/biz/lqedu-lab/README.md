# lqedu-lab

> 业务控制面 · 实验 ｜ 端口 `8083` ｜ 依据 TD §7.1

## 用途

实验教学域：实验模板、评测用例、学生提交与成绩。它是「实验是什么」的定义方，不负责「容器怎么跑」。

## 职责边界

**负责**

- 实验模板与版本
- 评测用例与自动评分
- 提交记录与成绩

**不负责**

- 容器/虚拟机生命周期（属计算调度面）
- 镜像与算力池（属底座配置）

## 数据存储

业务库 lab schema

## 依赖

- lqedu-scheduler（提交作业，异步）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl biz/lqedu-lab spring-boot:run
```

IDEA：运行配置 `lqedu-lab`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

空骨架。原仓库无对应实现，P6/P7 新增。

## 代码来源

无（新增）


## 实验服务逻辑

```mermaid
sequenceDiagram
  autonumber
  participant S as 学生端
  participant LAB as lqedu-lab
  participant SCH as lqedu-scheduler
  participant PROV as lqedu-provisioner
  participant AG as lqedu-node-agent
  participant RT as 运行环境
  participant AUD as lqedu-audit

  S->>LAB: 提交实验 / 评测
  LAB->>SCH: 创建作业（镜像 / 资源 / 时限）
  SCH->>PROV: 放置决策 + 启动指令
  PROV->>AG: gRPC 下发 launch
  AG->>RT: 创建容器 / 虚拟机
  RT-->>AG: 启动结果 + 日志流
  AG-->>PROV: 状态与心跳
  PROV-->>SCH: RUNNING / 失败
  SCH-->>LAB: 作业状态事件
  LAB->>AUD: 记录实验审计
  LAB-->>S: 工作区地址 / 评测结果
```

- `lqedu-lab` 定义“实验是什么”：模板、版本、评测用例、提交与成绩。
- 不创建容器或虚拟机；运行环境由计算面负责，实验服务只消费作业状态事件。
- 评测在隔离环境执行，结果与日志回传后写入 `lab` schema。
- 工作区地址由 `lqedu-provisioner` 提供，默认会话 TTL `PT4H`。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

当前构建文件只声明 Web MVC、Actuator 与 `lqedu-common`，没有额外直接引入数据库驱动或消息客户端；接入后在本节补充。
