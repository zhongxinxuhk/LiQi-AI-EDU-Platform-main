# lqedu-iam

> 业务控制面 · 认证 ｜ 端口 `8081` ｜ 依据 TD §4.1 / §7.1

## 用途

统一身份与访问管理：密码登录、注册、SM2 登录挑战、会话签发、角色、飞书/GitHub/Gitee/抖音/支付宝/魔搭社区/今日校园/CAS/OIDC/SAML/LDAP 身份源、SMTP 发信配置。

## 职责边界

**负责**

- 用户、角色、身份提供商、会话
- 登录挑战与密码策略
- 外部身份绑定（飞书 / GitHub / Gitee / 抖音 / 支付宝 / 魔搭社区 / 今日校园 / CAS / OIDC / SAML / LDAP）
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

## 数据源启动恢复（TD §7.4.2）

IAM 的登录/用户链路使用运行期主备数据源：控制台保存 PRIMARY/STANDBY 分配，IAM 只维护运行期连接池，不反向修改控制台。

启动流程：

1. IAM 先按 `LQEDU_DB_URL` 建立默认数据源并执行 Flyway；该库只作为控制台不可用时的兜底。
2. 容器启动完成后，`IamDatasourceRestoreRunner` 请求控制台 `GET /api/internal/services/iam/datasources`，携带 `X-LQEdu-Internal-Token`；最多 3 次，间隔 750ms，连接/读取超时 1s/3s。
3. `IamDatasourceProvisioner.restore` 校验主备角色与引擎后，只重建用户链路连接池并切到 PRIMARY，不建表、不迁移、不写业务数据。
4. 登录、用户、角色、外部身份等用户数据查询经 `IamUserDataSource` 走新主库；组织、身份源、SMTP、飞书配置仍走启动默认库。
5. 主库连接失败自动切备库；备库恢复后不自动回切，下一次控制台分配变更或下一次启动恢复再指向新主库。
6. 控制台不可达、返回 401/5xx、超时、尚未分配或响应格式非法时，IAM 记录告警并保留 `LQEDU_DB_URL` 启动库，不因控制台故障而启动失败。

部署配置：

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `LQEDU_DB_URL` | `jdbc:postgresql://127.0.0.1:7432/lqedu_main` | 启动默认库；控制台不可用时的兜底库 |
| `LQEDU_CONSOLE_BASE_URL` | `http://127.0.0.1:8099` | 控制台 API 地址 |
| `LQEDU_CONSOLE_INTERNAL_TOKEN` | 开发默认值（生产必须覆盖） | 内部接口令牌；控制台与 IAM 必须配置同一个值 |
| `LQEDU_IAM_RESTORE_DATASOURCES` | `true` | 是否在启动时拉取并恢复控制台分配；设为 `false` 可关闭 |

> 内部接口会返回数据源连接凭据，禁止下发前端或写入日志；生产环境应通过 HTTPS/mTLS 或内网 ACL 限制访问，并轮换 `LQEDU_CONSOLE_INTERNAL_TOKEN`。

## 当前状态

代码已迁入并编译通过；已接入 IAM 运行期主备数据源、分配自检与启动恢复（TD §7.4.2）。数据库流复制、自动切换与防脑裂仍由 PostgreSQL/KingbaseES 的 HA 能力负责。

## 代码来源

lqeduBack 的 iam 包（49 个文件）、config/SecurityConfig 与 WebConfig、Flyway V1/V3/V5/V6


## 认证流程

```mermaid
sequenceDiagram
  autonumber
  participant U as 用户浏览器
  participant FE as Next.js 前端
  participant GW as lqedu-gateway
  participant IAM as lqedu-iam
  participant DB as PostgreSQL iam
  participant AUD as lqedu-audit

  U->>FE: 打开登录页
  FE->>GW: GET /api/auth/challenge
  GW->>IAM: 转发挑战请求
  IAM->>DB: 读取用户与密钥版本
  IAM-->>FE: challengeId + SM2 公钥
  U->>FE: 输入账号与口令
  FE->>FE: SM2 加密口令 + 时间戳
  FE->>GW: POST /api/auth/login
  GW->>IAM: 校验挑战 / 解密 / 校验密码
  IAM->>DB: 校验用户 / 创建会话
  IAM-->>FE: 会话 Cookie + 角色
  IAM-->>AUD: 登录审计事件
  FE-->>U: 跳转角色首页
```

- 前端只持有 SM2 公钥；服务端校验挑战一次性、时间戳偏移与重放。
- 会话使用 HttpOnly Cookie；网关只做校验与上下文透传。
- 登录成功、失败、锁定、身份源绑定全部写审计。

## 登录渠道与组织自助凭据（TD §7.4.2）

控制台只维护第三方登录的渠道目录（`sys_idp_channel`）：飞书、GitHub、Gitee、抖音、支付宝、魔搭社区内置授权/Token/用户信息地址、扫码入口和默认 scope，不保存组织应用 ID/密钥。

组织通过 IAM 自助接口维护凭据：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/admin/iam/organizations/register` | 注册组织（`code`、`name`、可选域名）；返回 IAM 组织 ID |
| `GET` | `/api/admin/iam/organizations/{organization}/idps` | 组织身份源摘要，不含 `secret_cipher` |
| `PUT` | `/api/admin/iam/organizations/{organization}/idps/{type}` | 按渠道编码写入 `clientId`、`secret`、`config`、优先级/默认/启停 |

`{organization}` 支持 IAM UUID 或组织 `code`；`{type}` 为渠道编码（如 `GITHUB`）。密钥使用 IAM 的 SM4-GCM 密钥加密，更新时 `secret` 留空保留原值。当前接口由 `/api/admin/**` 后台管理员 Basic 认证保护，后续可替换为组织级令牌。

## 身份源适配器

已实现 `IdpAuthenticator`：

| 类型 | 说明 |
| --- | --- |
| `FEISHU` | 飞书 OAuth，按 `orgCode + idpId` 选择组织应用 |
| `GITHUB` | GitHub OAuth App，`read:user user:email` |
| `GITEE` | Gitee OAuth 应用，`user_info` |
| `CHAOXING` | 超星学习通开放平台，`appid` + `secret`（APPKEY），支持 `getUserByTokenNew`/`getUserByTokenFormMooc`/`getUserinfoByTokenV2` 及基础 `access_token` |
| `DOUYIN` | 抖音网站应用，`client_key` + `client_secret`，`user_info` |
| `ALIPAY` | 支付宝网页授权，App ID + PKCS#8 RSA 私钥，`auth_user` |
| `MODELSCOPE` | 魔搭社区 OAuth，`openid profile email` |
| `TODAY_CAMPUS` | 今日校园 OAuth |
| `CAS` | CAS 2.0/3.0，`/login` 跳转、`/serviceValidate` 校验 ticket |
| `OIDC` | OIDC 授权码 + PKCE；校验 ID Token 签名、issuer、audience、nonce |
| `SAML` | SAML 2.0 SP 发起；校验响应/断言签名、Audience、时效、InResponseTo |
| `LDAP` | FORM 模式 simple bind；支持直接 DN 绑定或服务账号检索后绑定 |

CAS 默认从身份源 `endpoint` 推导 `/login` 与 `/serviceValidate`，也可在 `config_json` 中用 `loginUrl`、`validateUrl` 覆盖；`roleAttribute` 指定角色属性（默认 `role`），`teacherRoleValues` / `adminRoleValues` 为逗号分隔的匹配值。CAS 的 `state` 会附加到 `service` 回调地址，供前端 cookie 校验。

五个通用 OAuth2 渠道的默认授权/Token/用户信息地址与控制台渠道目录预置值一致；组织可在 `config_json` 中用 `authorizationUrl`、`tokenUrl`、`userinfoUrl`、`scopes`、`redirectUri` 覆盖，`role`（`STUDENT`/`TEACHER`/`ADMIN`，默认 `STUDENT`）指定新账号角色。应用凭据约定：

- GitHub / Gitee / 魔搭社区：`clientId` 为应用 ID，`secret` 为应用密钥。
- 抖音：`clientId` 填 Client Key，`secret` 填 Client Secret。
- 支付宝：`clientId` 填 App ID，`secret` 填 PKCS#8 RSA 应用私钥（也支持 `config_json.privateKey`）；Token 与用户信息请求均由 IAM 按 `RSA2` 签名后调用 `gateway.do`。

OIDC 默认从 `endpoint`（issuer）读取 `.well-known/openid-configuration`，也可在 `config_json` 中用 `issuer`、`authorizationUrl`、`tokenUrl`、`jwksUrl`、`userinfoUrl` 覆盖；`tokenAuthMethod` 支持 `client_secret_basic` / `client_secret_post`；`scopes` 默认 `openid profile email`。授权时生成 state/nonce/PKCE(S256)，state 只以 SHA-256 哈希落库并一次性消费；回调校验 ID Token 的签名、issuer、audience、nonce 后换取 token，用户信息只用于补充 claims。

SAML 使用 `endpoint` 或 `config_json.ssoUrl` 作为 IdP SSO 地址，`spEntityId`（缺省取 `clientId`）作为 SP Entity ID，`audience` 缺省同 SP Entity ID，`idpEntityId` 用于校验 Issuer，`nameIdFormat` 可覆盖 NameIDPolicy 格式。IdP 公钥用 `certificate`（PEM/DER Base64 证书）或 `publicKey` 配置；不接受响应内 `KeyInfo` 自带的密钥。回调只接受已签名的 Response 或 Assertion，校验签名算法/摘要算法白名单、AudienceRestriction、Conditions 时效、Bearer SubjectConfirmationData 的 `InResponseTo`/`Recipient`/时效，以及响应 Destination 和状态码。`state` 通过 RelayState 透传，AuthnRequest 的 ID 由组织/身份源/state 派生，回调要求断言 `InResponseTo` 与之匹配。属性映射可用 `displayNameAttribute`、`emailAttribute`、`employeeNoAttribute`、`roleAttribute`、`departmentAttribute` 等逗号分隔属性名覆盖。

LDAP 只支持 `FORM` 模式：`POST /api/auth/authorize` 返回 `mode=FORM` 且 `authorizationUrl=null`，登录页收集用户名/口令后调用 `POST /api/auth/callback`，请求体增加 `username`、`password` 字段。两种目录结构二选一：

- 直接绑定：`config_json.userDnPattern=uid={username},ou=people,dc=example,dc=com`，无需 Bind DN。
- 检索后绑定：`endpoint=ldap://host:389`，`clientId`（或 `config_json.bindDn`）为 Bind DN，`secret` 为 Bind 口令，`config_json.userBaseDn` + `config_json.userFilter`（默认 `(uid={username})`）先检索用户 DN，再用用户口令绑定。

可选配置：`startTls`（仅 `ldap://`，与 `ldaps://` 二选一）、`connectTimeoutMs`、`readTimeoutMs`；属性映射用 `subjectAttribute`、`usernameAttribute`、`employeeNoAttribute`、`displayNameAttribute`、`emailAttribute`、`mobileAttribute`、`departmentAttribute`、`roleAttribute`、`identityNumberAttribute`、`schoolNameAttribute`、`collegeNameAttribute`、`majorNameAttribute`；`teacherRoleValues` / `adminRoleValues` 为逗号分隔的匹配值。用户名在拼接 DN/过滤器前分别按 RFC 4514 / RFC 4515 转义；空口令直接拒绝，LDAP 错误统一返回“用户名或密码错误。”，不区分账号不存在与口令错误。

`WECOM` 尚未实现登录适配器，调用会返回 501。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Spring Security | 会话与访问控制 | https://github.com/spring-projects/spring-security |
| Spring JDBC | 数据库访问（Spring Framework） | https://github.com/spring-projects/spring-framework |
| Spring Mail | SMTP 邮件发送（Spring Framework） | https://github.com/spring-projects/spring-framework |
| Bouncy Castle | SM2 / SM4 国密实现，`bcprov-jdk18on` | https://github.com/bcgit/bc-java |
| PostgreSQL JDBC Driver | PostgreSQL 驱动 | https://github.com/pgjdbc/pgjdbc |
| Spring Boot Test | 单元 / 集成测试（test scope） | https://github.com/spring-projects/spring-boot |
| UnboundID LDAP SDK | 内存 LDAP 目录集成测试（test scope） | https://github.com/pingidentity/ldapsdk |

以上仅列直接依赖，不展开 Maven 传递依赖。
