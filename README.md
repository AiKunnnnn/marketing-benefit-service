# Marketing Benefit Service

营销权益服务的 Java / Spring Boot 本地教学工程。当前已实现 J-M01-T03 优惠券模板创建与查询，等待最终 Review / Closure，不部署到公网生产环境。

## 技术基线

- Java 17；本次验证使用 SDKMAN! 管理的 Temurin 17.0.8。
- Spring Boot 3.5.16；依赖与构建插件版本由固定的 Spring Boot Parent 管理。
- Maven 3.9.9，使用 Maven Wrapper 3.3.4（only-script）。
- 单 Maven Module，直接依赖为 Spring Web、Validation 与测试 Starter。

T01 冻结决策见 [ADR](docs/adr/J-M01-T01.md)。MyBatis 和 MySQL 尚未接入，无需数据库即可启动。
T03 接口与临时存储决策见 [ADR](docs/adr/J-M01-T03.md)。

## 环境检查

在项目根目录执行，确保 `JAVA_HOME` 指向 Java 17：

```sh
java -version
javac -version
./mvnw -version
```

Wrapper 首次运行需要联网下载 Maven，构建还需要下载依赖。无需预装全局 Maven；项目内统一使用 `./mvnw`。

## 编译、测试与打包

```sh
./mvnw compile
./mvnw test
./mvnw package
```

`package` 默认也会运行测试，并通过 Spring Boot Maven Plugin 生成可执行 JAR：

```text
target/marketing-benefit-service-0.0.1-SNAPSHOT.jar
```

保留 `contextLoads()` 上下文测试；新增 `@SpringBootTest` + MockMvc 测试，验证真实 Controller / Service 的创建、查询、Location、参数校验与错误状态，另有 Service 并发创建测试。测试不依赖固定 ID 或执行顺序。测试报告位于 `target/surefire-reports/`。

## 本地启动与验证

开发时启动：

```sh
./mvnw spring-boot:run
```

或者打包后独立运行（无需 Maven 进程）：

```sh
java -jar target/marketing-benefit-service-0.0.1-SNAPSHOT.jar
```

启动前先用 `lsof -nP -iTCP:8080 -sTCP:LISTEN` 检查端口，不要终止其他进程。

默认仅监听 `127.0.0.1:8080`。日志出现 `Tomcat started` 和 `Started MarketingBenefitServiceApplication` 后，在另一个终端执行（需要 Python 3 从真实响应提取 ID）：

```sh
BASE_URL=http://127.0.0.1:8080
CREATED=$(curl --fail-with-body -sS -D /tmp/marketing-benefit-create.headers \
  -H 'Content-Type: application/json' \
  -d '{"name":"  新人注册优惠券  "}' "$BASE_URL/api/v1/coupon-templates")
cat /tmp/marketing-benefit-create.headers
printf '%s\n' "$CREATED"
TEMPLATE_ID=$(printf '%s' "$CREATED" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
curl -i "$BASE_URL/api/v1/coupon-templates/$TEMPLATE_ID"

# 400：纯空白名称、非法 ID、非法 JSON
curl -i -H 'Content-Type: application/json' -d '{"name":"   "}' "$BASE_URL/api/v1/coupon-templates"
curl -i "$BASE_URL/api/v1/coupon-templates/0"
curl -i -H 'Content-Type: application/json' -d '{' "$BASE_URL/api/v1/coupon-templates"
# 404：合法但不存在的 ID
curl -i "$BASE_URL/api/v1/coupon-templates/9223372036854775807"
```

POST 返回 **201**、`Location: /api/v1/coupon-templates/{id}` 和 `{"id":生成值,"name":"新人注册优惠券"}`；GET 返回 **200** 和相同数据。错误响应不约定统一 JSON 结构。根路径仍返回 **404**。

`name` 在规范化前通过 `@NotBlank` / `@Size(max = 100)` 校验原始值，并用标准 `@Pattern` 要求至少一个非 `javaWhitespace` 字符，避免纯 Unicode 空白通过当前 Validator 的 `@NotBlank` 后被清空；随后 Service 使用 Java `strip()` 去除首尾空白并保存。长度按 Java UTF-16 code unit（`String.length()`）计算，部分补充字符占两个单位。`strip()` 按 `Character.isWhitespace` 处理，包括 U+2003 EM SPACE；U+00A0 不换行空格不属于该集合，会被保留，也可单独作为名称通过当前校验。该 Unicode 边界有测试固定，未实现额外的字符过滤规则。

使用 `Ctrl+C` 停止前台服务。端口被占用时，可显式指定其他本机端口并相应调整验证 URL：

```sh
java -jar target/marketing-benefit-service-0.0.1-SNAPSHOT.jar --server.port=18080
```

先检查临时端口同样未被占用，并将 `BASE_URL` 改为 `http://127.0.0.1:18080`。验证后用 `Ctrl+C` 停止本次启动的进程。

## 当前范围

仅提供优惠券模板 POST / GET、基础校验、Controller → Service 分层和临时内存存储。Service 使用 `AtomicLong` 生成 ID、`ConcurrentHashMap` 存储不可变 record；重启丢失数据并重置 ID，不提供持久化或容量管理。

T04 需要删除内存 Map / ID 计数器，改用 MyBatis + MySQL 持久化和数据库生成 ID，并补充真实 MySQL 集成测试；本次未引入 Mapper / Repository、数据库表或数据源，也未实现发券、库存、领券事务或完整 CRUD。停留在 T03，尚未进行学习知识验收或进入 T04。
