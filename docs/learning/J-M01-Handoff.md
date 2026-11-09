# J-M01 Handoff — Final Engineering Verification + Milestone Closure

- 验证日期：2026-11-09，Asia/Shanghai。
- 工程验收状态：**PASS**。具备进入 J-M02 的工程条件；本次未进入或实现 J-M02。
- 仓库：`/Users/shengq/Desktop/marketing-benefit-service`。
- 验证分支：`main`；HEAD：`c6d1c173d88bc5c48f28b7aa661bd36d37cbb834`。
- 开始时 `git status --porcelain=v1` 为空。未修改应用、测试、依赖、配置或历史 ADR；交接仅新增本文档及 Git 忽略的本地验证材料，未执行 commit、push、pull、reset 或 clean。
- 本文记录 T05 的当前工程结论。README、T03/T04 ADR 中“等待 Review”“未进入 T05”等文字属于此前阶段的状态快照，不作为本次验收状态。工程验证不等于对学习者进行知识掌握考核。

## 1. Milestone Goal

完成最小优惠券模板创建与按 ID 查询的完整持久化链路，并以真实 MySQL 测试、独立可执行 JAR、真实 HTTP、SQL 查询和应用重启证明工程可构建、可运行、可移交。

业务链路：HTTP API → Controller → Service → Mapper Interface → Mapper XML → JDBC → MySQL。

验收范围为 J-M01-T01～T04 的最终工程回归和阶段收尾，不包含新业务或依赖升级。

## 2. Architecture Decisions

| 决策 | 实际实现与依据 |
| --- | --- |
| Java 17、Boot 3.5.16、单 Maven Module | `pom.xml:7-22`；无子模块。实际 JAR 的 8 个应用 class 均为 major version 61。 |
| Maven Wrapper 3.9.9 | `.mvn/wrapper/maven-wrapper.properties:3`；Wrapper 自身版本为 3.3.4，实际 Maven 为 3.9.9。 |
| MyBatis Spring Boot Starter 3.0.5 | `pom.xml:34-37`；实际 JAR 内 MyBatis Core 为 3.5.19，二者不是同一版本号。 |
| Controller 仅依赖 Service | `CouponTemplateController.java:22-40`；HTTP DTO 与业务 record 分离。 |
| Service 仅通过 Mapper 持久化 | `CouponTemplateService.java:12-34`；无 Map、AtomicLong 或内存回退。 |
| XML SQL 使用绑定参数 | `CouponTemplateMapper.xml:9-14` 的 `#{name}`、`#{id}`；不拼接用户输入。 |
| 数据库生成主键 | Schema 的 AUTO_INCREMENT；insert 不传 id，`useGeneratedKeys` 将键回填可变 Row，再转为不可变业务 record。 |
| 开发与测试库隔离 | 默认 profile 使用开发账号/库；test profile 使用测试账号/库。运行权限和双向跨库访问拒绝均已核验。 |
| 单一初始化机制 | Docker 首次初始化脚本及共享 DDL；`spring.sql.init.mode=never`；未引入 Flyway。 |

设计历史见 [T01 ADR](../adr/J-M01-T01.md)、[T03 ADR](../adr/J-M01-T03.md)、[T04 ADR](../adr/J-M01-T04.md)。

## 3. Implemented Scope

| 方法与路径 | 实际行为 |
| --- | --- |
| `POST /api/v1/coupon-templates` | 校验原始 name，去除首尾 Java whitespace 后保存，返回 201、Location 和包含数据库生成 id 的 DTO。 |
| `GET /api/v1/coupon-templates/{id}` | 正 long ID 查询；命中返回 200，不存在返回 404，非法 ID 返回 400。 |

`name` 原始长度最多 100 个 UTF-16 code units，不能为空白。U+2003 由既有 Pattern/strip 规则处理；U+00A0 保留。错误响应使用 Spring MVC 默认处理，不冻结错误 JSON 的完整结构。

业务表仅有 `coupon_template(id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, name VARCHAR(100) NOT NULL)`，两库实际均为 InnoDB / utf8mb4 / utf8mb4_0900_ai_ci。

未实现金额、状态、有效期、库存、领券、发券、分页、更新/删除业务接口、事务编排、Redis、MQ、Security 或 Flyway。测试清理的定向 DELETE 不属于业务删除接口。

## 4. Source Navigation

下表路径相对仓库根目录；行号对应本次验证的 HEAD。

| 链路/职责 | 源码位置 | 阅读重点 |
| --- | --- | --- |
| HTTP API → Controller | [CouponTemplateController.java](../../src/main/java/com/example/marketingbenefit/coupon/controller/CouponTemplateController.java)，19、28、36 行 | API 路径、201 + Location、200/404、正 ID 校验。 |
| Controller → Service | [CouponTemplateService.java](../../src/main/java/com/example/marketingbenefit/coupon/service/CouponTemplateService.java)，18、29 行 | 原始输入守卫、strip、insert、Optional、Row 转模型。 |
| Service → Mapper Interface | [CouponTemplateMapper.java](../../src/main/java/com/example/marketingbenefit/coupon/mapper/CouponTemplateMapper.java)，7、10、12 行 | @Mapper 代理注册、insert、带 @Param 的查询。 |
| Mapper Interface → Mapper XML | [CouponTemplateMapper.xml](../../src/main/resources/mapper/CouponTemplateMapper.xml)，3、9、13 行 | namespace / statement id、安全绑定、生成键回填、resultMap。 |
| Mapper XML → MySQL Schema | [schema.sql](../../docker/mysql/schema.sql)，1 行；[01-init.sh](../../docker/mysql/01-init.sh)，17、22、26 行 | AUTO_INCREMENT、NOT NULL、长度、两库初始化与专属账号授权。 |
| → Integration Tests：HTTP | [CouponTemplateHttpTests.java](../../src/test/java/com/example/marketingbenefit/coupon/CouponTemplateHttpTests.java)，28、39、99、118 行 | 25 项用例；MockMvc 调用真实 Service/Mapper/MySQL，包含直接 SQL 核对。 |
| → Integration Tests：Service | [CouponTemplateServiceTests.java](../../src/test/java/com/example/marketingbenefit/coupon/CouponTemplateServiceTests.java)，16、22、33 行 | 10 项用例；绕过 HTTP 的不变量及实际持久化。 |
| → Integration Tests：Mapper | [CouponTemplateMapperTests.java](../../src/test/java/com/example/marketingbenefit/coupon/CouponTemplateMapperTests.java)，30、50、69、84、91 行 | 7 项用例；实际结构、生成键、参数绑定、约束、跨库拒绝、错误凭据。 |
| → Integration Tests：上下文 | [MarketingBenefitServiceApplicationTests.java](../../src/test/java/com/example/marketingbenefit/MarketingBenefitServiceApplicationTests.java)，6 行 | 1 项上下文用例，继承真实测试库支持。 |
| 测试隔离与精确清理 | [MySqlTestSupport.java](../../src/test/java/com/example/marketingbenefit/MySqlTestSupport.java)，13、21、31、40 行 | test profile、写入前和清理前验证 DATABASE/CURRENT_USER，仅清理跟踪 ID。 |
| Request / Response DTO | [CreateCouponTemplateRequest.java](../../src/main/java/com/example/marketingbenefit/coupon/dto/CreateCouponTemplateRequest.java)，7 行；[CouponTemplateResponse.java](../../src/main/java/com/example/marketingbenefit/coupon/dto/CouponTemplateResponse.java)，3 行 | HTTP 输入校验与输出契约。 |
| 内部模型 / Row | [CouponTemplate.java](../../src/main/java/com/example/marketingbenefit/coupon/model/CouponTemplate.java)，3 行；[CouponTemplateRow.java](../../src/main/java/com/example/marketingbenefit/coupon/model/CouponTemplateRow.java)，4 行 | 不可变业务 record；可变 Row 仅用于映射及键回填，Long 支持未生成状态。 |
| 数据源与环境 | [application.properties](../../src/main/resources/application.properties)，2、5、8 行；[application-test.properties](../../src/main/resources/application-test.properties)，1 行；[compose.yaml](../../compose.yaml)，1 行；[with-env.sh](../../scripts/with-env.sh)，12 行 | 回环监听、两套账号/库、关闭 SQL 自动初始化、项目资源、显式导出本地环境。 |

## 5. Runtime Verification

### 环境与日志

以下均为本次真实执行结果，各环境命令退出码为 0：

| 命令/项目 | 实测结果 |
| --- | --- |
| `java -version` | Temurin OpenJDK 17.0.8+7，aarch64。 |
| `javac -version` | javac 17.0.8。 |
| `./mvnw -version` | Apache Maven 3.9.9，使用同一 Java 17.0.8。 |
| `docker version` | Client/Engine 29.7.2；Docker Desktop 4.89.0。 |
| `docker compose version` | Docker Compose v5.5.0。 |
| 项目 MySQL | 实际 SELECT VERSION() 为 8.4.11；`marketing-benefit-service-mysql` 已运行且 healthy，直接复用。 |
| 网络与存储 | 宿主 127.0.0.1:13306；项目网络 marketing-benefit-service-network；已有 Volume marketing-benefit-service-mysql-data。未删除或重建资源。 |

本次日志目录：`target/verification/J-M01-T05-20261109-144101/`，为 Git 忽略的本地证据，不随本文档提交：

- `environment.json`：环境命令、输出和逐项退出码。
- `compile.log`、`test.log`、`package.log`、`maven-results.json`：Maven 原始输出及退出码/计数。
- `previous-surefire-reports/`：运行前测试报告备份；`test-surefire-reports/`、`package-surefire-reports/`：两轮报告分别保留。
- `database-before.json`、`database-after-maven.json`、`database-after-runtime.json`：两库 id/name 十六进制快照；比较覆盖原有记录内容，不只是记录数。
- `database-audit.json`：真实数据库版本、账号、DDL、SQL mode、GRANTS。
- `runtime-results.json`：首次 HTTP、SQL、JAR 哈希、进程记录及脚本中断原因。
- `runtime-continuation.json`：同 JAR/同 ID 的续验、重启 GET、停机及最终数据保留结果，状态 PASS。
- `jar-start-1.log`、`jar-start-2.log`、`final-checks.json`：两次启动/优雅停机、最终容器状态和验证进程退出证据。

旧的 `target/verification/` 日志均保留；未运行 clean。后续若清理 target，需要另行保全证据。

### Maven 回归

| 实际命令 | 退出码 | Tests | Failures | Errors | Skipped |
| --- | --- | --- | --- | --- | --- |
| `./mvnw -B -ntp compile` | 0 | 不适用 | 不适用 | 不适用 | 不适用 |
| `./scripts/with-env.sh ./mvnw -B -ntp test` | 0 | 43 | 0 | 0 | 0 |
| `./scripts/with-env.sh ./mvnw -B -ntp package` | 0 | 43 | 0 | 0 | 0 |

43 项由上下文 1、HTTP 25、Service 10、Mapper 7 组成。package 确实再次执行同一套测试，共 86 次测试执行，不是 86 项不同用例。未跳过测试，未修改测试或断言，未以 H2/Mock 数据访问替代 MySQL。MockMvc 只是已有测试的 HTTP 层执行方式；下面的独立 JAR 验证通过真实 TCP HTTP 执行。

### 独立 JAR、真实 HTTP 与 MySQL

- 产物：`target/marketing-benefit-service-0.0.1-SNAPSHOT.jar`。
- SHA-256：`ce188609e4fd56bfe53be247f01bf55c1744ea8a8f801c1c6294c15ad024b575`；重启前再次核对一致。JAR Manifest 为 Boot JarLauncher，Boot 版本 3.5.16；打包的 Mapper XML 与源码字节一致。
- 启动命令：`./scripts/with-env.sh java -jar target/marketing-benefit-service-0.0.1-SNAPSHOT.jar --spring.profiles.active=test --server.port=18080`。
- 启动前检查无监听且可以绑定；两次启动后通过 lsof 核对监听者确为本次启动的 PID。进程 PID 分别为 65088、65200。

| 验证 | 实际结果 |
| --- | --- |
| POST 名称首尾带空格 | 201；从真实 JSON 响应获取 ID **53**；Location 为 `/api/v1/coupon-templates/53`；返回已 strip 的名称。 |
| GET `/api/v1/coupon-templates/53` | 200；id/name 与 POST 一致。 |
| 真实 SQL | 测试账号执行 `SELECT id,HEX(name) FROM coupon_template WHERE id = 53`，解码后与响应完全一致。使用 HEX 避免客户端字符显示影响判断。 |
| 空白名称、纯 U+2003 | 均 400。 |
| 非法 JSON `{` | 400。 |
| 非法 ID：0、-1、abc、1.5、9223372036854775808 | 均 400。 |
| 合法不存在 ID：9223372036854775807 | 事先 SELECT COUNT 确认不存在；GET 为 404。 |
| 停止并重启同一 JAR | 首个进程 SIGTERM 优雅停机；同 JAR、同端口再次启动，GET 原 ID 53 为 200，响应完全一致，未再次 POST。 |
| 最终停止 | 两次 Java 退出码均为 143（主动 SIGTERM 的正常结果）；两个 PID 均不再存在，18080 无监听，MySQL 仍 healthy。 |

本次请求名称保存为 `J-M01-T05 最终回归 J-M01-T05-20261109-144101`。开发库始终 0 条，测试库原有 4 条在两轮 Maven 后完全不变；端到端验证后为 5 条，唯一新增行为 ID 53。没有删除原有记录或本次端到端记录。

## 6. Bugs and Debugging

未发现需要修改应用代码的验收阻塞问题，未实施应用修复。

首次验证脚本退出码为 **1**：它已完成创建、GET、SQL 和全部负向 HTTP 用例，并正常停止首个 JAR，但停机后立即执行的 socket bind 断言失败，因而还未进入重启步骤。日志中保留初次状态 BLOCKED，不能将该次脚本声称为一次完整成功。

随后单独检查确认 lsof 无监听，socket 可以绑定；未终止任何未知进程。独立续验使用原 JAR 哈希、原 ID 53 和原端口启动，完成重启 GET、数据快照比较及最终停机，退出码 **0**、结果 PASS。没有修改应用、降低断言或重新创建数据来规避失败。未采集失败瞬间内核连接状态，不把短暂 bind 失败归因为已证实的应用缺陷。

预期的输入错误在应用日志中产生 Spring MVC WARN，并对应 400；不属于构建失败。143 为本次主动 SIGTERM 的退出码，不属于异常崩溃。

## 7. Code Review Findings

| 检查 | 结论与具体依据 |
| --- | --- |
| Controller 不直接访问 Mapper | PASS；Controller 的字段、构造函数及方法只调用 Service，见 Controller 22-40 行。 |
| 无旧内存回退 | PASS；Service 12-34 行只用 Mapper，数据库异常不捕获后转用内存；生产源码无 Map/AtomicLong 存储。 |
| SQL 参数绑定 | PASS；XML 10、14 行为 `#{...}`；Mapper 测试 50-61 行将带引号、DROP TABLE 文本和 emoji 的名称按普通字符串保存并核对。 |
| 数据库 ID 回填 | PASS；Schema 2 行、XML 9-10 行、Row 6/13 行、Service 23-26 行；Mapper 测试核对 insert=1 和真实生成键，独立 HTTP/SELECT 亦一致。 |
| DTO / model / Row 职责 | PASS；Request 负责 HTTP 校验，Response 负责输出；内部 record 提供不可变业务值；可变 Row 承担 JDBC/MyBatis 映射和 Long 生成键回填。 |
| 无 J-M02 越界实现 | PASS；生产仅两个业务接口、两个字段和 insert/findById 两条 Mapper SQL；pom 无 Flyway/Redis/MQ/Security。 |
| 测试清理安全 | PASS；MySqlTestSupport 31-44 行核对数据库/账号后逐个删除跟踪 ID；快照证明原有记录保留。 |

未发现本次范围内的阻塞性代码问题。历史文档阶段状态滞后仅在本文说明，未顺带重写历史 ADR。未执行专门的依赖漏洞扫描、性能测试或生产部署验收，不对这些项目声称通过。

## 8. Core Java Knowledge

- 构造函数注入与 `final` 字段：Controller/Service 依赖在实例构建时明确；Spring 为单构造函数提供依赖，无需手动 new Mapper。
- record：Request、Response、内部模型以不同类型表达不同边界；本项目成员为 primitive/String，因此业务值不依赖共享可变实体。
- `long` 与 `Long`：HTTP 和业务输出使用 primitive long；Row 用 Long 表达 insert 前未生成 id 的 null 状态。数据库生成键回填后才能转换业务模型。
- `Optional`：Mapper 的 null 通过 `Optional.ofNullable(...).map(...)` 表达不存在，由 Controller 映射为 404。
- `String.length()` 为 UTF-16 code unit 数；`strip()` 与 `isBlank()` 的 whitespace 规则不同于 `trim()`；本项目明确保留 U+2003、U+00A0 的既有边界。
- 注解的边界：`@Valid`/Jakarta 约束处理 HTTP 输入；Service 显式守卫保护直接 Java 调用；`@Mapper` 创建代理，XML namespace、statement id、参数名负责匹配 SQL。
- JDBC 生成键与映射：数据库自增不承诺连续 ID，测试和 HTTP 必须读取真实生成值，不能假设从 1 开始。
- 异常传播：Mapper 约束异常由框架转换，错误凭据产生真实 SQL 异常；测试证明失败，不通过内存回退伪装成功。

以上为代码可支持的学习要点，并非已完成口头或笔试知识验收的声明。

## 9. Risks and Deferred Work

- 冻结基线保持 Java 17.0.8 / Boot 3.5.16；JDK 补丁维护属于已有 ADR 延后事项，本次未升级，也未进行漏洞扫描。
- 当前配置面向本机教学：HTTP/MySQL 回环绑定，JDBC `useSSL=false`、`allowPublicKeyRetrieval=true`。无身份认证；不将本次本机工程 PASS 外推为公网生产可用。
- `.env` 当前为 0600、被 Git 忽略且未跟踪；开发/测试密码存在且不同，本次未打印密码。with-env.sh 会 source 可信本地 shell 配置，不应用于未知来源文件。
- 真实 GRANTS：开发账号仅开发表 SELECT/INSERT，测试账号仅测试表 SELECT/INSERT/DELETE；两个账号对另一库的 SELECT 均真实失败（mysql 客户端退出码 1、ERROR 1142）。该预期拒绝是隔离通过证据。
- 初始化脚本只 CREATE IF NOT EXISTS 与精确 GRANT，无 DROP/TRUNCATE/DELETE，不覆盖已有密码。已有 Volume 不自动重跑、不自动 ALTER；本次只检查脚本，未重新执行初始化，也未以空 Volume 演练首次部署。
- 测试账号拥有精确清理所需 DELETE 权限，不能由该权限本身保证不误删；现有测试通过数据库/账号校验及 ID 跟踪限制清理，运行前后快照验证已有数据未变。
- AUTO_INCREMENT 因测试创建和清理而推进，ID 空洞为正常现象。端到端验证记录 ID 53 保留，不应在后续任务假设表为空或主键为 1。
- 学习知识验收、生产环境配置、负载/并发及漏洞扫描均不在本次工程验收范围。

## 10. J-M02 Starting Point

J-M01 最小持久化链路具备继续迭代的工程条件。本次在此收尾；不自动启动 J-M02，不新增其业务字段、接口或依赖。

依据已接受的 T01/T04 ADR，后续 J-M02 若实施 Flyway，应先备份并核对两库实际表结构和已有数据，明确已有库 baseline 与首个迁移策略，再在同一次切换中停止挂载本阶段管理业务表的初始化入口/DDL，继续保持 Spring SQL 自动初始化关闭，避免双重管理同一表。账号/数据库运维创建应与业务表迁移职责区分。

下一阶段应保留既有 POST/GET 契约、分层、真实 MySQL 验证和开发/测试隔离；涉及需求变更另行确认。本次未执行上述迁移准备或变更。

**最终结论：PASS。J-M01 工程验收与交接完成，具备进入 J-M02 的工程条件；未自动进入 J-M02，未进行 Git 提交。**
