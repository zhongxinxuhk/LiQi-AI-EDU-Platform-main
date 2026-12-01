# lqedu-node-agent

> 计算调度面 · 节点代理 ｜ 端口 `9100` ｜ 依据 TD §4.1 / §5.7

## 用途

部署在每台计算节点上的守护进程：上报 CPU/内存/加速卡实时余量，执行容器或虚拟机操作，回传日志流。

## 职责边界

**负责**

- 秒级资源采集与心跳（gRPC 双向流）
- 执行 launch/stop/destroy 指令
- 日志与指标流式回传

**不负责**

- 集群级调度决策
- 镜像构建

## 数据存储

本地文件（日志缓冲、spool）

## 依赖

- lqedu-provisioner（gRPC 长连接）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl compute/lqedu-node-agent spring-boot:run
```

IDEA：运行配置 `lqedu-node-agent`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

空骨架。P6 实施；单节点部署，不参与选主。

## 代码来源

无（新增）
