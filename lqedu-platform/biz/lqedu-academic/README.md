# lqedu-academic

> 业务控制面 · 教务 ｜ 端口 `8082` ｜ 依据 TD §4.1 / §7.1

## 用途

组织结构与班级教学关系：学校/院系/专业/班级，班级成员、邀请与加入审批、教师任课关系。

## 职责边界

**负责**

- 组织树维护
- 班级 CRUD 与归档
- 学生邀请、加入审批、成员移除
- 按教师/学生检索班级

**不负责**

- 用户账号与密码（属 lqedu-iam）
- 实验与成绩（属 lqedu-lab）

## 数据存储

业务库 academic schema

## 依赖

- lqedu-common

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl biz/lqedu-academic spring-boot:run
```

IDEA：运行配置 `lqedu-academic`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

代码已迁入，编译通过；独立数据源待 P7。

## 代码来源

lqeduBack 的 academic 包（13 个文件）、Flyway V2


## 领域模型

- 聚合根：学校 → 院系 → 专业 → 班级；班级成员与教师任课关系独立建模。
- 学生通过邀请码或审批加入班级；教师任课关系决定其可见班级与实验范围。
- 只维护组织与教学关系，不保存账号、口令、会话；账号属 `lqedu-iam`。
- 跨服务读取用户信息时按 ID 拉取并本地缓存，不跨 schema JOIN。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Spring JDBC | 数据库访问（Spring Framework） | https://github.com/spring-projects/spring-framework |
| PostgreSQL JDBC Driver | PostgreSQL 驱动 | https://github.com/pgjdbc/pgjdbc |
| Spring Boot Test | 单元 / 集成测试（test scope） | https://github.com/spring-projects/spring-boot |

以上仅列直接依赖，不展开 Maven 传递依赖。
