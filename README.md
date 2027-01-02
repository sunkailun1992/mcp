# MCP 服务说明

`mcp` 是 Kellen 微服务群中的 MCP 三方系统接入服务，负责承接 AI 工具目录、三方系统 connector、受控工具调用、调用审计、Nacos AI Registry MCP Server 自动发布和 AgentCard 发布。

当前项目保留 Java 微服务基础工程、统一异常处理、DDL 入口、Nacos profile、AI 编码规范和最小 MCP 工具接口；真实三方系统 connector 需要按业务系统逐步接入。

## 启动入口

主应用类为 `com.kellen.McpApplication`，IDE 可直接运行该类。Gradle `bootRun` 与可执行 JAR 的入口由 `springBoot.mainClass` 统一指定；仍使用 `./gradlew bootRun` 或 `java -jar build/libs/mcp.jar`，工作目录保持为当前服务仓库根目录。

## 技术基线

- Java 21
- Spring Boot 4.1.3
- Spring Cloud 2025.1.5
- Spring Cloud Alibaba 2025.1.0.0
- Nacos Client 3.2.2（服务端 3.3.0；AI Registry SDK 迁移到 3.3.0 需另行验证）
- Nacos AI Registry / MCP Server / A2A AgentCard
- Seata Server 2.7.0
- Seata Client 2.6.0
- MyBatis-Plus
- 公共能力依赖 `com:utils`
- RPC 契约依赖 `com:rpc-api`
- 测试框架统一使用 JUnit 5

## 服务职责

当前服务定位为 MCP 工具接入中心，后续新增业务时优先围绕以下边界展开：

- MCP 工具目录和工具启停。
- 三方系统 connector 适配。
- 工具调用权限、租户隔离、限流、重试、熔断和审计。
- Nacos AI Registry MCP Server 自动发布，让 Nacos MCP 管理可发现当前服务和工具清单。
- Nacos AI Registry AgentCard 发布，让 `ai` / `ai-agent` 可发现 MCP 工具入口。
- 管理后台配置接口，供 `admin-web` 做三方系统配置、工具启停和调用日志页面。

模型执行、Prompt、具体 Agent 推理不在本服务重复实现，继续由同级 `ai` / `ai-agent` 负责。

公共工具、认证上下文、多租户、统一返回、统一异常、数据权限、MyBatis-Plus 公共配置等能力不在本服务重复实现，统一复用同级 `utils` 项目。

当前先保持一个 `mcp` 微服务模块。后续多个 MCP 功能优先放在本模块内按 `tool`、`connector`、`credential`、`audit`、`job` 分层扩展；只有出现独立部署生命周期、强安全隔离、明显资源瓶颈或完全不同团队边界时，才拆新的 MCP 微服务。

## 鉴权边界

`mcp` 不签发入站 token，不保存三方客户端密钥。第5阶段起入站身份统一由 Keycloak 签发、`com:utils` 的资源服务器校验：只收 RS256，签发方为 Keycloak 域地址（`spring.security.oauth2.resourceserver.jwt.issuer-uri`），受众必须含 `github-mcp`；用户令牌的权限码与活动租户经 user 服务的业务上下文取得（`X-Tenant-Id` 只能选用户所属租户）。本服务不另写鉴权过滤器、HMAC 签名或 nonce 校验。

MCP 对外 HTTP 接入是标准 OAuth 2.0 资源服务器（MCP 授权规范、RFC 9728 受保护资源元数据）：

```text
MCP 客户端 -> /api/mcp 返回 401，WWW-Authenticate 带 resource_metadata
          -> GET /.well-known/oauth-protected-resource[/api/mcp]，authorization_servers 为 Keycloak 签发方
          -> 向 Keycloak 取受众 github-mcp 的访问令牌 -> Authorization: Bearer <token> 调 /api/mcp
```

- 元数据由 Spring Security 7 内置过滤器发布、免认证：`resource` 按取元数据的地址推出（`/.well-known/oauth-protected-resource/api/mcp` 给出 MCP 入口地址，站点级给出站点本身），`authorization_servers` 为签发方（utils 2.0.3 起），`bearer_methods_supported` 为 `header`。
- 401 带 RFC 6750 Bearer 质询与 `resource_metadata`；受众不是 `github-mcp` 的令牌（例如网关转给业务后端、受众 `github-api` 的用户令牌）一律 401。
- 权限码沿用 `mcp:tool:list`（查目录、`initialize`、`tools/list`）与 `mcp:tool:call`（`tools/call`），由 user 服务按角色给出；受众正确但没有权限码返回 403。
- 经网关接入 MCP 客户端暂未开放：网关会话链对元数据路径要求登录，Spring Cloud Gateway 5 未配 `trusted-proxies` 时不向下游加 X-Forwarded 头，元数据会给出 mcp 自身地址；随 MCP 客户端动态注册一起做（Keycloak 官方 MCP 指南），直连 mcp 端口时元数据正确。

MCP 服务只做业务授权补充：

- 当前用户是否有权限查看或调用某个工具。
- 当前租户是否启用某个 connector。
- 工具是否处于启用状态。
- 某次工具调用是否满足参数、数据范围、限流和审计要求。

外部系统应统一配置 gateway 地址，不直接暴露 `user` 或 `mcp` 服务端口。

MCP 主动调用外部系统时如需出站 API Key、OAuth token 或 Webhook secret，应按具体 connector 单独设计配置和存储方案。不要为了预留而新增通用 `mcp-secrets.yaml`。

## 基础设施地址

除 `application-prod.yml` 中连接 Nacos 自身的启动入口外，PostgreSQL、Redis、Seata、Elasticsearch、Kibana、Zipkin 等基础设施地址统一放在 Nacos `reuse-configuration.yaml`。

蒲公英、Tailscale、节点小宝等组网地址变化时，优先只修改公共配置中的基础设施变量，例如：

```yaml
custom:
  infra-host: <INFRA_HOST>
  infra-nacos-addr: ${custom.infra-host}:8848
  infra-postgresql-addr: ${custom.infra-host}:<POSTGRESQL_PORT>
  infra-redis-addr: ${custom.infra-host}:6379
  infra-seata-addr: ${custom.infra-host}:8091
  infra-elasticsearch-addr: ${custom.infra-host}:9200
  infra-elasticsearch-uri: http://${custom.infra-host}:9200
  local-service-host: <LOCAL_SERVICE_HOST>
```

业务配置只引用公共变量，不直接散落基础设施 IP。

## Nacos 配置

`application.yml` 保持服务名、端口和缺省 profile；`application-prod.yml` 保存连接 Nacos 的启动入口、`spring.config.import` 远程配置列表与灰度实例的差别。当前 MCP 加载：

```text
logging.yml
reuse-configuration.yaml
traffic-governance.yaml
actuator.yaml
security-auth.yaml
swagger.yaml
mcp-spring.yaml
mybatis-plus.yaml
redis.yaml
seata.yaml
dubbo.yaml
canary.yaml
```

配置分工：

- `mcp-spring.yaml`：MCP 服务的主/灰度数据源，`mcp.server.registry.*` MCP Server 自动发布，`mcp.agent.registry.*` AgentCard 发布，以及资源服务器的签发方引用、只收 RS256 与受众 `github-mcp`（`spring.security.oauth2.resourceserver.jwt.*`）等非敏感校验策略（issuer、audience、MCP 外部基地址和授权服务器地址）。原 `mcp.yaml` 已合并进来。`external-base-url` 与 `authorization-server` 必须指向外部可访问的 gateway / auth 地址，github-dev 模板用 `${GITHUB_GATEWAY_PUBLIC_URL:http://localhost:7100}`。
- 共享基础设施（`reuse-configuration.yaml`、`mybatis-plus.yaml`、`redis.yaml`、`seata.yaml`、`dubbo.yaml`）和安全与可观测性配置按上面的导入清单加载；旧消息队列、Elasticsearch 与 A2A 共享配置已退役（消息队列已换 RocketMQ），不再导入。

配置边界：

- 放代码：工具名、工具协议方法、接口路径、JSON Schema、权限码、审计字段、connector 类型和服务端防 SSRF 规则。这些属于代码契约，不能只靠 Nacos 临时拼装。
- 放 Nacos：启停开关、connector allowlist、目标系统白名单、超时、重试、限流、服务可达地址、namespace、版本号和是否发布到 AI Registry。
- 放 `user` 数据库或后续管理端：OAuth `client_id`、client secret 哈希、scope、audience、密钥轮换和审计状态。
- 放安全存储或具体 connector 配置：MCP 主动调用外部系统所需的出站 API Key、OAuth token、Webhook secret。不要新增通用 `mcp-secrets.yaml` 预留密钥。

## Nacos AI Registry

`mcp` 启动后可以自动发布两类 AI Registry 元数据：

- `McpServerRegistrar`：发布 MCP Server 到 Nacos **MCP 管理**，默认协议为 Streamable HTTP，endpoint 默认用 `REF` 引用 Nacos 服务发现里的 `mcp` 服务。
- `McpAgentCardRegistrar`：发布 A2A AgentCard 到 Nacos **Agent 管理**，供 `ai` / `ai-agent` 发现工具入口。

默认配置前缀：

```yaml
mcp:
  server:
    registry:
      enabled: false
      server-addr: ${custom.infra-nacos-addr}
      namespace: ${custom.namespace}
      username: ${custom.nacos-username}
      password: ${custom.nacos-password}
      context-path: /nacos
      server-name: mcp
      version: "1.0.2"
      description: Kellen MCP 三方系统工具接入服务
      protocol: mcp-streamable
      export-path: /api/mcp
      endpoint-type: REF
      service-name: mcp
      group-name: ${custom.nacos-group:DEFAULT_GROUP}
      advertise-host: ${custom.local-service-host:}
      advertise-port: 7700
  agent:
    registry:
      enabled: false
      server-addr: ${custom.infra-nacos-addr}
      namespace: ${custom.namespace}
      username: ${custom.nacos-username}
      password: ${custom.nacos-password}
      context-path: /nacos
      advertise-host: ${custom.local-service-host:}
      advertise-port: 7700
      support-tls: false
      protocol-version: "1.0"
      card-version: "1.0.0"
      tenant: ""
      provider-org: Kellen MCP
      agent-name: mcp-tool-agent
```

注意：

- `mcp.server.registry.enabled=false` 和 `mcp.agent.registry.enabled=false` 时不连接 AI Registry，便于本地编译、单元测试和空环境启动。
- MCP Server 默认用 `REF` endpoint，不写死机器 IP；`DIRECT` 只适合无法走 Nacos 服务发现的特殊场景。
- Java 微服务形态优先使用 `mcp-streamable`；不要把本服务配置成截图里的 Stdio 模式。
- `advertise-host` 必须是 `ai` 或 `ai-agent` 所在网络可达的地址；容器部署不要把只能本机访问的 `127.0.0.1` 写入 AgentCard。
- MCP Server 的工具、路径、协议或 endpoint 变化时递增 `mcp.server.registry.version`。
- AgentCard 的路径、技能、描述、协议或可达地址变化时递增 `mcp.agent.registry.card-version`。
- AI Registry 只保存工具发现元数据，不保存三方系统密钥。

## 当前接口

OpenAPI 原始文档地址：

```text
http://127.0.0.1:7700/v3/api-docs
```

当前最小 MCP 接口：

```text
POST /api/mcp
GET  /api/mcp/tools
POST /api/mcp/tools/call
GET  /.well-known/oauth-protected-resource
```

`POST /api/mcp` 是 Streamable HTTP MCP JSON-RPC 入口，当前支持：

```text
initialize
tools/list
tools/call
```

权限码建议：

```text
mcp:tool:list
mcp:tool:call
mcp:connector:list
mcp:connector:create
mcp:connector:update
mcp:connector:delete
mcp:audit:list
```

外部客户端配置：

```text
类型: streamableHttp
URL: http://<gateway>/api/mcp
Authorization: Bearer <Keycloak（github-dev 域）签发、受众 github-mcp 的访问令牌>
```

第5阶段起令牌只由 Keycloak 签发（user 的 `/oauth2/token` 已删除）；支持 OAuth 的客户端按受保护资源元数据（`/.well-known/oauth-protected-resource/api/mcp`）发现授权服务器自行取令牌。如果客户端不支持 OAuth 自动换 token，不要配置永久 Bearer；应使用轻量 proxy 保存 `client_id/client_secret` 并自动刷新短期 token。

Controller 必须使用 OpenAPI3 注解：

```java
@Tag(name = "MCP 工具接入", description = "维护 MCP 工具目录和三方系统工具调用入口")
@Operation(summary = "查询 MCP 工具目录", description = "返回当前租户和环境可暴露给 AI 编排层的 MCP 工具元数据")
```

需要鉴权的接口使用：

```java
@PreAuthorize("hasAuthority('mcp:tool:call')")
```

## RESTful 接口约定

新增 Controller 必须优先使用 RESTful 风格：

```text
GET    /mcp/manage/connectors?current=1&size=10
GET    /mcp/manage/connectors/options
GET    /mcp/manage/connectors/{id}
POST   /mcp/manage/connectors
PUT    /mcp/manage/connectors/{id}
DELETE /mcp/manage/connectors/{id}
GET    /mcp/manage/audit-logs?current=1&size=10
```

规则：

- 不使用 `/save`、`/update`、`/remove`、`/select`、`/page` 等动词路径。
- 查询使用 `GET` URL 参数，不给普通查询接口加 `@RequestBody`。
- 分页接口使用 `@GetMapping(params = {"current", "size"})` 表达分页参数存在性。
- `options` 只表示轻量选择项集合，不承接完整管理列表。

## 表结构

当前 MCP 模块还没有业务表，库里只有 Seata AT 的 `undo_log`。表结构只由本服务的 Flyway 迁移维护：

```text
src/main/resources/db/migration/V1__baseline.sql         Seata AT 回滚日志表 undo_log，只在空库执行
src/main/resources/db/migration/V2__drop_ddl_history.sql 删除旧 DDL 方式的执行记录表
```

表结构只由本服务 `src/main/resources/db/migration` 的 Flyway 迁移管理；已提交的迁移文件不修改，改结构只新增 `V<下一个>__<说明>.sql`；新库保持空库，由服务首次启动时的 Flyway 建表，不手工执行任何公共脚本。已有的库由 `baseline-on-migrate` 把版本 1 登记为基线、不执行 V1，再执行 V2 起的迁移。Seata AT 的 `undo_log` 在 `V1__baseline.sql` 里；数据源块固定 `spring.datasource.dynamic.seata: true`，不设总开关；建池时 Seata AT 代理就检查该表，utils 在创建任何 Bean 之前先执行 Flyway 迁移，新空库首次启动即建出该表。

后续新增 MCP 业务表时新增 `V<下一个>__<说明>.sql`，实体继承 utils 的 `TenantEntityBase`，列按 `docs/ai-coding/PROJECT_CODING_SPEC.md` 的公共治理字段补齐；工具目录、connector、凭据索引、token 元数据、调用审计等表字段、Entity、BO、Query、VO、ServiceQuery、ServiceResults 和测试同步补齐。

## 安全边界

- MCP 工具参数不能直接决定服务端访问任意 URL；目标系统和 endpoint 必须来自受控 connector 配置。
- 入站三方鉴权、开放接口签名和 nonce 防重放必须走 `user`，MCP 不保存入站 `clientSecret`。
- 出站三方系统 API key、OAuth token、refresh token、Webhook secret、签名密钥和 Nacos 密码只允许存在 Nacos、环境变量、密钥管理系统或经过批准的加密存储方案中。
- 日志和响应不得输出完整认证头、完整 token、完整 URL 查询串、三方系统敏感原始响应或个人敏感信息。
- 工具调用必须校验当前用户、租户、工具权限、connector 启用状态和数据范围。
- 批量同步、导出、Webhook 回调和 AI 自动调用必须有审计日志和限流。

## AI 编码规范

AI 编码规范入口：

```text
AGENTS.md
docs/ai-coding/README.md
```

阅读顺序：

```text
docs/ai-coding/AI_CODING_GUIDE.md
docs/ai-coding/PROJECT_CODING_SPEC.md
docs/ai-coding/SECURITY_CODING_SPEC.md
docs/ai-coding/NACOS_CONFIG_SPEC.md
docs/ai-coding/examples
```

新增或修改 Java 代码时：

- 类、字段、公开方法和关键业务方法必须补充说明职责、业务含义和边界的注释。
- 方法前优先使用 JavaDoc；复杂逻辑优先使用逻辑块前置说明。
- 关键业务逻辑、认证上下文、租户上下文、权限、Redis、DDL、事务、异常处理、工具调用和返回值组装必须解释为什么这样做，避免机械逐行注释。
- 公共能力先检查同级 `utils`，不要在 MCP 微服务里重复写通用工具类。
- 修改完成后同步更新本 README。

## 验证命令

```bash
./gradlew clean compileJava -x test --no-daemon
./gradlew test --no-daemon
bash scripts/check-secrets.sh
```

如果依赖 `utils` 或 `rpc-api` 有调整，先在对应同级项目执行：

```bash
./gradlew publishToMavenLocal
```

## 服务镜像

`ci.yml` 的 `Service Image` 任务调用 utils 的可复用工作流 `service-image.yml`，把这个仓库构建成镜像，并核对镜像配置、证书能不能并入信任库、应用取不到 Nacos 配置时会不会明确失败。推送到 `main` 才发布到 GHCR（`linux/amd64` 与 `linux/arm64`，带物料清单与签名的来源证明），拉取请求和手动触发不发布。标签、按摘要引用和核对签名的办法见 utils 的 `ops/image/README.md`。

同一个镜像可以部署到任意环境，也能当灰度实例跑（部署时给 `APP_ENV=prod,canary`）。引导配置随 jar 进了镜像，所以镜像里带着连 Nacos 的缺省值，其中有应用账号的口令。部署不靠这些缺省值，`APP_ENV`、`GITHUB_NACOS_*` 等变量都在部署时给：服务器上用 utils 的 `ops/compose/services`，Kubernetes 用 utils 的 `ops/k8s/fleet`。

根目录原来的 `Dockerfile` 与 `deploy.sh` 已删除：前者以 root 运行、基础镜像没有锁定摘要，后者找不到 Gradle 的产物，也不会用 HTTPS 探活。

## 通用安全与架构同步

公共安全依赖是 `com:utils`，版本以 `build.gradle` 为准。Actuator 除 health 外要求运行时配置 `security.actuator.token` 并在 `actuatorReq` 请求头提交令牌；缺失或错误令牌一律拒绝。令牌由独立环境配置提供，不写入仓库。隔离的消费者回归测试只装配真实 MVC/Actuator 与安全链，不连接 Nacos、数据库、MQ 或远程服务；它不替代目标环境验收。

请求身份是 utils 资源服务器的认证结果（用户令牌为 `FleetAuthenticationToken`，`SecurityUser` 来自 user 服务的业务上下文），请求结束由 utils 清理；只有令牌无效才返回 Bearer 质询，connector 异常交由原有业务异常链处理。协议 `isError` 跟随工具返回状态，不把拒绝结果标为成功。

MCP Server 与 AgentCard 注册采用制品构建信息加规范化内容摘要生成不可变版本，发布前后核对内容和 latest；基于 namespace/资源的 Redis 锁防止合作实例并发覆盖，旧制品不能夺回 latest。没有构建信息、锁不可用、读回不匹配都停止发布，服务启动保持 fail-soft。Registry 应配置可用 Redis；关闭 Registry 不依赖 Redis 或构建信息。`public-base-url` 可声明受控 HTTP(S) 网关根地址，拒绝凭据、路径、查询和片段，未配置时保留 REF；`transport-protocol` 只接受 HTTP(S)，不与 MCP transport 混用。注册日志仅记录固定原因码或 SDK 数字错误码。

本仓继续只发布现有两个占位工具及对应目录/调用技能；不包含医疗报告、医院连接器、天气或其他来源业务。`1.0.6`（由 `1.0.5` 递增）移除了 dev Nacos 地址的 localhost 回退；未据本机打包推定 Registry 或应用制品已发布。

公共 RPC 契约固定为 `com:rpc-api:2.0.0`（第5阶段删除了旧的会话与开放签名契约）。本服务不签发、不用共享密钥验签任何令牌：访问令牌由 Keycloak 签发，资源服务器按签发方的公钥（JWKS）校验；测试用本机回环上的假签发方现签 RS256 令牌。

## 个人 Maven 坐标边界

个人公共库使用 `com:utils`（版本以 `build.gradle` 为准）与 `com:rpc-api:2.0.0`；同一远端 Aliyun Maven 地址中的公司同名制品属于 `com.kellen` group。制品名仍是 `utils` / `rpc-api`，以完整 groupId:artifactId:version 区分，不能混用公司坐标或覆盖既有版本。Java 包名继续使用 `com.kellen.*`，不随 Maven groupId 改动。

公共库先以明确版本发布 Maven Local 供消费者验证；远端发布和 POM/JAR 校验由公共库流程独立完成。凭据保留在用户私有配置或环境变量中，不写入仓库。`com:utils:1.5.0` 已在远端 metadata 出现，本轮不复用，即使其单文件路径返回404。

## 本机启动与连接配置

缺省 profile 是 `prod`，直接启动就行：`application-prod.yml` 里写着连 Nacos 的地址、命名空间、账号与口令缺省值，连的是现在唯一的一套环境 `github-dev`。IDE 的 working directory、`./gradlew bootRun` 和 `java -jar build/libs/mcp.jar` 的当前目录都用本仓库根目录。

要连别处时用进程环境变量 `GITHUB_NACOS_SERVER_ADDR`、`GITHUB_NACOS_NAMESPACE`、`GITHUB_NACOS_GROUP`、`GITHUB_NACOS_USERNAME`、`GITHUB_NACOS_PASSWORD` 覆盖缺省值，本机、服务器、容器与 Kubernetes 都一样，不再建私有的 `config/application-*.yml`。变量设成空串不算没提供，不报错、也不用缺省值，Nacos 客户端把空地址回落到 `127.0.0.1:8848`、把空命名空间当成 public，所以不要留空的键。控制台使用 `18080`，客户端/SDK 使用 `8848`，SDK gRPC 连接使用 `9848`，不能把控制台端口当客户端地址。

灰度实例用 `APP_ENV=prod,canary` 启动：注册名变成 `mcp-canary-<标签>`，不往 Nacos 登记 MCP，没带有效灰度凭据的请求一律拒绝。谁走灰度由 Nacos `canary.yaml` 的名单与比例决定，怎么开关、代码要守什么见 utils 的 `docs/ai-coding/CANARY_SPEC.md`。

除了引导配置里这一组 Nacos 连接（本仓库公开，靠这台 Nacos 只在内网可达），别的凭据只放在部署方的私有输入里（本机私有文件、目标机的环境文件或集群 Secret）。完整约定见 `docs/ai-coding/ENVIRONMENT_CONFIG_SPEC.md`。

## 本批可观测性接入

可观测性自服务版本 `1.2.2` 接入（当时精确消费 `com:utils:1.6.2`，由公共包传递引入轻量 `com:fleet-observability:0.1.2` 的安全 HTTP 终态事件），当前版本与依赖见文末的版本记录。公共制品先完成 Maven Local 验证，再按对应 main 确定提交发布远端；目标环境的实际采集与全链读回单独验收。九服务共享 `actuator.yaml` 暴露 health/info/prometheus；除 health 外仍要求 `actuatorReq` 运维令牌，空值或错误值失败关闭。`logging.yml` 使用 ECS 固定字段白名单，未知 MDC、原始消息、正文和异常不进入采集结果；OTel agent 标准 `trace_id/span_id` 与业务会话 ID 分开。应用指标带固定 application/environment 标签，禁止动态业务 ID。

Admin/Zipkin 模板与三 profile 的 imports 已退役。服务 JVM 的可选 OTel agent 由统一启动入口负责，不通过全局 JAVA_TOOL_OPTIONS 注入 Gradle 或测试。部署时 Java 指标只由 Micrometer Prometheus 提供，OTEL_METRICS_EXPORTER 与 OTEL_LOGS_EXPORTER 均为 none；监控组件、配置发布和实际采集仍须独立验证。回滚须恢复匹配的制品与配置，先恢复旧 dataId 再回退旧消费者，不能用已删除的配置项假装完成回滚。

个人业务 PostgreSQL 迁移基线服务版本为 `1.2.0`，首版公共库为 `com:utils:1.6.0`（传递安全采集库 `com:fleet-observability:0.1.1`）。版本和本机构建通过不代表目标环境已切库，正式迁移与运行态验收另行记录。

个人 Java 服务已移除 XXL-JOB 依赖、执行器配置与演示任务，不再读取 `xxl-job.yaml`。Conductor OSS 作为 NAS 独立服务通过 REST 接入；当前未接入业务 Java 调度接口，不添加 Java 21 SDK 或虚构任务开关。其他环境仍使用的 NAS 容器不由本次个人源码退役处理。

## PostgreSQL 启动修复补丁

服务补丁版本 `1.2.2` 接入 PostgreSQL/Druid 超时单位修复及事务化、失败即拒绝启动的 DDL 执行（当时公共依赖精确固定 `com:utils:1.6.2`，RPC 契约 `com:rpc-api:1.0.7` 与轻量采集库 `com:fleet-observability:0.1.2` 未变），原定连接 3 秒、读取 30 秒预算保持；当前版本与依赖见文末的版本记录。公共制品、Jar 构建、服务器与 IDEA 原生启动须分别验证，修改依赖不代表目标环境已恢复。

本次公共观测补丁通过 `com:utils:1.6.2` 精确传递 `com:fleet-observability:0.1.2`，修复 Servlet Security 在 ERROR 分派中再次拒绝导致终态缺失的问题；认证和错误响应保持。源码与测试通过后，目标进程和追踪/日志联结仍须单独读回验收。

`1.2.4` 为第1阶段底座升级：Java 21、Gradle 9.9.1、Spring Boot 4.0.9、Spring Cloud 2025.1.4、Nacos 服务端 3.3.0（客户端暂保持 3.2.2，见上方技术基线），公共依赖 `com:utils:1.6.6`（传递 `com:fleet-observability:0.1.4`）与 `com:rpc-api:1.0.9`，OTel BOM 1.67.0 对齐 Java agent 2.33.1。业务接口与配置不变；运行环境须为 Java 21。

`1.2.6` 将公共依赖升到 `com:utils:1.6.7`：修复 Dubbo 上下文透传过滤器拿不到 Spring 绑定的灰度与租户配置（提供方误拒全部灰度授权、灰度实例不带授权也放行、自定义租户头名不生效），本服务代码不变。

`1.4.0` 为第5阶段（不兼容）：入站认证换成 Keycloak。删除自写的 `McpOAuthResourceServerFilter`、`McpOAuthResourceServerProperties`、`McpOAuthFilterConfig`、`McpOAuthMetadataController` 与 `McpVerifiedCaller`，改由 `com:utils:2.0.3` 的标准资源服务器校验（RS256、Keycloak 签发方、受众 `github-mcp`），受保护资源元数据（RFC 9728）用 Spring Security 7 内置实现并声明 Keycloak 为授权服务器；三套 profile 不再导入 `security-jwt.yaml`，`com:rpc-api` 升到 `2.0.0`。Nacos `mcp-spring.yaml` 里旧的 `mcp.oauth.resource-server.*` 已无人读取，随第5阶段收尾删除。

`1.4.1` 将 `com:utils` 升到 `2.0.5`，修复业务上下文的 Dubbo 引用：此前 utils 把引用写成资源服务器自动配置里的嵌套配置，本服务主类在 `com.kellen` 包、默认组件扫描覆盖 utils，嵌套配置被提前当作普通配置处理，早于 `@EnableDubbo` 登记引用注解处理器，引用建不出来，所有用户令牌都按“用户不存在”返回 401（2.0.4 改为单独的自动配置，只由 imports 文件加载）；引用与本服务其他 Dubbo 引用一样在启动时不初始化（2.0.5，`init = false`），第一次需要业务上下文的请求才初始化并连接。本服务代码不变。

`1.4.2` 去掉 dev、test、prod 三套配置里 Nacos 账号与口令的默认值（原为 `nacos`，即 Nacos 管理员账号）：`custom.nacos-username`、`custom.nacos-password` 只引用 `GITHUB_NACOS_USERNAME`、`GITHUB_NACOS_PASSWORD`，缺值时启动即失败，不再静默以管理员登录（CWE-1392 默认凭据）；值由私有环境提供（IDEA 的 env 文件、Jar 的 application.properties 或容器同名环境变量）。

`1.4.3` 将 `com:utils` 升到 `2.0.6`：服务没配受众时只收受众含 `github-api` 的令牌（落实“受众默认 github-api”，漏配不再变成不校验受众）；本服务的 Nacos 配置照旧显式写受众，行为不变。

`1.4.4` 将 `com:utils` 升到 `2.0.8`（第 5 阶段推迟的小问题）：令牌有效但 user 里没有该用户时由 401 改 403「账号未开通」，网关 BFF 不再反复重新登录；资源服务器核对令牌的 `user_id` 属于它的 `sub`（OIDC Core §5.7），不一致回 403；`iat` 必须有且不能晚于当前时间 60 秒以上；没有业务上下文提供方时启动失败。测试改用 utils 发布的测试夹具 `FakeIssuer`（`com:utils:2.0.8:test-fixtures`），不再自带副本。

`1.4.5` 跟随 `com:utils` `2.0.9` 的排序字段改名（实体基类 `sorting` 改名 `sort`）：本服务库里没有业务表带这一列，不需要迁移；依赖升到 `2.0.9`，表结构测试的基础列清单与编码规范、示例同步改名。

`1.4.6` 将 `com:utils` 升到 `2.1.0`（修 C0110）：资源服务器经 Dubbo 向 user 取业务上下文时，请求还没到 user 的失败（Triple 连接断开待重连的 UNAVAILABLE、没有可用提供方）按指数退避加抖动重试，不再第一次就回 503；接口、配置与 Dubbo 引用不变。

`1.4.7` 将 `com:utils` 升到 `2.1.1`：全部同步 Dubbo 调用改由调用端统一重试——请求没发出（连接待重连、提供方暂被移出可用列表）时在这次调用的超时内退避重试；提供方声明了幂等的方法，请求发出后的连接类失败也重试，最多 3 次并受重试预算约束；超时与业务异常不重试，2.1.0 的业务上下文查询重试随之去掉。

`1.4.8` 将 `com:utils` 升到 `2.1.2`：关掉 Dubbo 自带的 Spring Security 认证传递，调用方的认证对象与访问令牌不再随 Dubbo 调用出服务；灰度授权在认证之前写入，认证阶段取业务上下文的 Dubbo 调用按灰度路由，本机经网关的请求不再因选不到提供方返回 503；业务上下文缓存按灰度和稳定分开（Redis 键加路由段），灰度核验没通过的请求不经过缓存。本服务代码不变。

`1.4.9` 将 `com:utils` 升到 `2.1.3`：加服务身份与 Dubbo mTLS（设计第一期），缺省 `off`、行为与 2.1.2 相同。Nacos 分组 `FLEET_SECURITY` 的策略改成 `permissive` 或 `strict` 并重启后，本服务用 OpenBao 签发的证书（`spiffe://github-dev/mcp`，24 小时，到期前自动续期）与其他服务做双向 TLS，提供方按策略里的调用方名单放行；私有目录、OpenBao 地址、信任包指纹三个值走 OS 环境变量（`FLEET_SECURITY_IDENTITY_DIRECTORY`、`FLEET_SECURITY_IDENTITY_OPENBAO_URI`、`FLEET_SECURITY_IDENTITY_BUNDLE_SHA256`，见 kellen-workspace `docs/service-environment.md`）。本服务代码不变。

`1.5.0` 将 `com:utils` 升到 `2.1.4`：修 2.1.3 在 `permissive`、`strict` 下拒掉 Dubbo 自己取提供方元数据的调用：元数据引用不带过滤器链，建流时线程上没有期望，2.1.3 按“没有期望”拒绝；2.1.4 起按这次调用自带的接口名用同一规则求期望（框架接口接受信任域内任意身份）。本服务代码不变。版本按 VERSIONING_SPEC 的逢 9 进位从 `1.4.9` 升到 `1.5.0`，不是新的发布线。

`1.5.1` 将 `com:utils` 升到 `2.1.5`：收掉服务身份第一期补审的问题：启动模式不是 `off` 时，服务或引用最终的 filter 配置去掉了身份过滤器就启动失败；不经过滤器链的调用只认 Dubbo 取元数据的 `MetadataService`、`MetadataServiceV2`，其余按“没有期望”拒绝；推送的安全策略按 SPIFFE ID 校验，写错不再中断配置刷新，启动时策略不合法直接启动失败；续期遇到虚拟机错误先记 ERROR，OpenBao 客户端的 HTTP 调试日志会带出凭据时记 WARN。本服务代码不变。

`1.5.2` 将 `com:utils` 升到 `2.1.6`：修 2.1.5 的回归：2.1.5 的身份过滤器守卫把 Dubbo 自己在内部模块导出的 `MetadataService`、`MetadataServiceV2`（Dubbo 固定 `filter=-default`）也拦下了，提供方不导出元数据服务，消费方本地元数据缓存未命中时找不到服务；2.1.6 起守卫只放过内部模块里这两个接口，业务模块里的同名接口与 Dubbo 其他内部服务照常核对。本服务代码不变。

`1.5.3` 将 `com:utils` 升到 `2.1.7`：收掉服务身份第一期推迟的 7 条小问题：建流时连接未就绪（取不到连接、握手没在本次调用剩余时间内完成、握手途中断开）不再算身份拒绝，标“未发出”交给统一重试；injvm 调用按本地放行，引用不是 Triple 协议族（tri、grpc）的远程协议两种模式都拒绝，没写协议的引用限定为 tri,grpc；身份文件换证书刷盘，启动时私钥与证书不配对用 AppRole 重新取证；运行中改用 AppRole 时先核对信任包指纹；换证书刷新连接时保住并发的断线重连。本服务代码不变。

`1.5.4` 将 `com:utils` 升到 `2.2.2`（服务身份第二期：内部 HTTP mTLS）：本服务代码不变。Nacos `FLEET_SECURITY` 策略里 `fleet.security.http.mode` 不是 `off` 时，HTTP 端口（含 Actuator）改 HTTPS、出示本服务证书、要客户端证书但不强制（`client-auth: want`），按策略表的 HTTP 部分核对调用方的 SPIFFE 身份：permissive 只记“本该拒绝”，strict 回 403；原有的访问令牌与运维令牌照旧。启动模式按 JVM 锁定，启动时 off 的 JVM 一直是明文；信任域改读共用键 `fleet.security.trust-domain`。CI 固定到 utils 发布提交 fbe4f86。utils 2.2.2 起身份过滤器挂到每一条安全链，HTTP 启动模式不是 off 时有链缺它就启动失败；内部 HTTP 客户端在 TLS 模式下不按注册中心元数据退回明文。

`1.5.7` 将 `com:utils` 升到 `2.3.0`，Spring Boot 升到 `4.1.3`、Spring Cloud 升到 `2025.1.5`（4.0.x 的免费支持 2026-12-31 结束）：本服务生产代码不变。Boot 4.1 把 OAuth2 资源服务器的自动配置拆成解码器与过滤器链两个类，测试里的类名一换二，行为不变。回滚：退回 `1.5.6`（Boot 4.0.9、utils 2.2.6）。

`1.5.8` 将 `com:utils` 升到 `2.4.0`（S3 兼容存储改用 AWS SDK v2、删除 MinIO，本服务不用对象存储）：生产代码、接口与配置不变。迁移测试移到 `src/integrationTest`，改由 CI 起临时 PostgreSQL 18 容器，不再需要 NAS 上的测试库和 `FLEET_PG_TEST` 开头的环境变量；CI 逐类核对实际执行数，有跳过就失败；本机没有 Docker 时整类跳过。回滚：退回 `1.5.7`（utils 2.3.0），没有数据库变更。

`1.5.9` 将 `com:utils` 升到 `2.5.0`（服务间熔断、并发上限与超时，设计见 kellen-workspace 的 `docs/superpowers/specs/2026-12-15-service-resilience-design.md`）：生产代码不变；借数据库连接最多等 1 秒（`max-wait` 由 3000 改 1000 毫秒，比网关等这次调用的 9 秒短，连接池被占满时本服务先放弃）。新用例 `DataSourcePoolSettingsTest` 用 dynamic-datasource 与 Druid 的自动配置，按本仓库 `application.yml` 建出 master、gray 两个池（懒加载，不连数据库），核对两个池都是 1000 毫秒；连接池参数按约定只写在这里，Nacos `mcp-spring.yaml` 的模板不写，那边若另写会盖过这里。随 utils 生效的：本服务向 user 的出站调用按“目标 + 泳道”有熔断与并发上限（每个目标 50），由 Nacos `traffic-governance.yaml` 的 `fleet.resilience.mode` 控制，没配时是 `off`，改了不用重启。这些出站调用是：业务上下文缓存没命中时，经 Dubbo 取业务上下文（目标是接口全名）；配了信任域（`fleet.security.trust-domain`）且用户上下文模式（`fleet.security.user-context.mode`）不是 `off` 时，取之前先经内部 HTTP 向 user 申请这次请求的事务令牌，并取事务令牌公钥核对 user 签过名的结果（这两种目标都是 `user`，共用一组熔断与并发上限，每次最多 5 秒；失败时 strict 回 503，permissive 退回不带令牌的旧接口）。内部 HTTP 连接超时由 5 秒改 2 秒，取 Keycloak 元数据与公钥连接 2 秒、整次请求 5 秒（原为库缺省的各 30 秒），Redisson 只重发 1 次。user 也升到新版后，它那边的业务异常传到本服务只剩一句固定的话，原始异常按 trace_id 到 user 的日志里查。本服务不对外提供 Dubbo 接口，提供方的并发上限与异常出口整形用不到。对调用方：接口、响应与权限不变。新增与改过的键见 `docs/ai-coding/ENVIRONMENT_CONFIG_SPEC.md`。回滚：退回 `1.5.8`（utils 2.4.0），没有数据库变更；当时 `fleet.resilience.mode` 若是 `enforce`，先切回 `observe` 或 `off` 再退，否则 user 的新版提供方一拒绝（`RESOURCE_EXHAUSTED`），旧版这边反序列化不了，还可能断开整条连接。

`1.6.0` 去掉 dev、test、prod 三套配置里 Nacos 地址的默认值（原为开发环境 Nacos 的私网地址，公开仓库不该带）：`custom.nacos-ip` 先读 `GITHUB_NACOS_DEV_SERVER_ADDR`、再读 `GITHUB_NACOS_SERVER_ADDR`，两者都缺时启动即失败（Nacos 配置解析报 `illegal URI: http://${GITHUB_NACOS_SERVER_ADDR}/…`），不再静默连到写在仓库里的地址；值由私有引导文件 `config/application-dev.*`、托管启动的 application.properties 或同名环境变量提供。生产代码与接口不变。回滚：退回 `1.5.9`（熔断限流那一版，仍带默认地址）。

`1.7.0` 环境由部署时给：三个 profile 的 Nacos 地址只读 `GITHUB_NACOS_SERVER_ADDR`，命名空间（也就是环境名）只读 `GITHUB_NACOS_NAMESPACE`，都不带默认值，仓库里不再写环境名；`GITHUB_NACOS_DEV_SERVER_ADDR`、`GITHUB_NACOS_DEV_NAMESPACE` 不再读，升级前先把私有引导文件或进程环境里的键名改过来、补上命名空间。同一份制品靠这组变量部署到任意环境：开发机用私有引导文件，服务器与容器用进程环境变量，Kubernetes 用 values 与 Secret。`com:utils` 升到 `2.6.0`（`com:fleet-identity` `1.3.0`：可以用 Kubernetes 服务账号令牌向 OpenBao 取证；策略文件可放行没有证书的存活、就绪探针，缺省关），同一版起 Nacos 里的地址与端口只写在共享地址表 `reuse-configuration.yaml` 一份里，换服务器只改它，生产代码与接口不变。回滚：退回 `1.6.0`（utils `2.5.0`）并把键名改回去（utils 的配置校验脚本只认新键名，各仓库与 utils 一起退），没有数据库变更。

`1.7.1` Nacos 连接信息写回引导配置（维护者 2026-12-25 定）：dev、test、prod 三个 profile 的 `custom.nacos-ip`、`custom.namespace`、`custom.nacos-username`、`custom.nacos-password` 改成 `${变量:缺省值}`，拉下代码、选好 profile 就能连上，不再靠开发机上的私有文件。每个 profile 只连自己的环境：dev 连 `github-dev`、test 连 `github-test`、prod 连 `github-prod`，账号是该环境的应用账号 `<环境名>-app`；dev 与 test 带口令缺省值，生产环境还没有建、prod 的口令仍由部署给。同名变量 `GITHUB_NACOS_SERVER_ADDR`、`GITHUB_NACOS_NAMESPACE`、`GITHUB_NACOS_USERNAME`、`GITHUB_NACOS_PASSWORD` 照旧可以覆盖（OS 环境变量优先于私有引导文件，私有引导文件优先于缺省值），服务器、容器与 Kubernetes 的部署方式不变。本仓库公开，写进来的地址与口令随之公开，靠的是这台 Nacos 只在内网可达；换地址或口令时 9 个服务一起改，utils 的配置校验会点名漏改的服务。生产代码与接口不变，不需要改私有文件，也不需要为这一版重启。回滚：退回 `1.7.0`（utils 的配置校验脚本只认新写法，各仓库与 utils 一起退），没有数据库变更。

`1.7.2` 跟 `com:utils:2.6.1`（`fleet-identity` 1.3.1）：1.3.0 取证书续期抖动用的随机算法在 `jdk.random` 模块里，只带 JRE 的镜像没有这个模块，服务在容器里一启动就失败；1.3.1 改用 `java.util.Random`。开发机跑完整 JDK，行为不变。镜像由 utils 的可复用流水线构建，见“服务镜像”一节。生产代码与接口不变，不需要改私有文件，也不需要为这一版重启。回滚：退回 `1.7.1`（它做成的 JRE 镜像起不来），没有数据库变更。

`1.8.0` 只有一份环境配置，按名单和比例走灰度（维护者 2026-12-26 定；`com:utils` 升到 `2.7.0`）：引导配置只剩 `application.yml` 与 `application-prod.yml`，缺省 profile 就是 `prod`；`application-dev.yml`、`application-test.yml` 删除，再写 `APP_ENV=dev` 或 `test` 会启动失败。连的还是原来 dev 那一套环境，四项缺省值与覆盖用的变量不变；私有引导文件 `config/application-dev.yml` 不再需要，移走。不给 `APP_ENV` 起的是正常实例，灰度实例用 `APP_ENV=prod,canary`；谁走灰度由 Nacos `canary.yaml` 决定，改了不用重启。开发机专用的那一套本机灰度（Nacos `local-canary.yaml`）去掉。本服务代码不变；灰度实例不往 Nacos 登记 MCP。上线前先发布 Nacos 的 `canary.yaml` 与 `traffic-governance.yaml`。回滚：退回 `1.7.2`，移走的私有引导文件放回去；没有数据库变更。

`1.8.1` 跟 `com:utils:2.7.1`：Dubbo 升到 3.3.8，消费端的 TLS 上下文由 utils 直接交给 Dubbo，两处过渡补丁随之撤掉。本服务代码、接口与配置不变，没有数据库变更；新旧版本能混着跑。回滚：退回 `1.8.0`。

`1.8.2` 跟 `com:utils:2.7.2`：响应已经开始输出以后才出错的，不再当成处理完了：由 utils 自动装上的 `CommittedResponseExceptionResolver` 断开连接、记一条错误，调用方会报错，看得出没收全；对方自己断开的只记 DEBUG。还没开始输出的不变。本服务代码、接口与配置不变，没有数据库变更；新旧版本能混着跑。回滚：退回 `1.8.1`。
