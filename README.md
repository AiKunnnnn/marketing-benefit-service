# Marketing Benefit Service

营销权益服务本地教学工程。当前实现 J-M01-T04：HTTP → Controller → Service → MyBatis Mapper → MySQL，等待最终 Review / Closure。

## 技术与范围

Java 17、Spring Boot 3.5.16、Maven Wrapper 3.9.9、MyBatis Spring Boot Starter **3.0.5**、MySQL **8.4**、单 Maven Module。Starter 版本不等于 MyBatis Core 版本；JDBC Driver 由现有 Boot Parent 管理。无 Redis、MQ、Security、Flyway、发券、库存或完整 CRUD。

历史决策：[T01](docs/adr/J-M01-T01.md)、[T03](docs/adr/J-M01-T03.md)；当前决策：[T04](docs/adr/J-M01-T04.md)。T03 内存 Map / AtomicLong 已删除，无隐藏回退。

## 1. 环境与本地凭据

在项目根目录执行：

```sh
java -version
javac -version
./mvnw -version
docker version
docker compose version
./scripts/init-local-env.sh
```

需要 Java 17、Docker Compose、Python 3。初始化脚本以 0600 权限独占创建 Git 忽略的 `.env`，生成三组随机密码，不打印密码、不覆盖已有文件。变量示例见 [.env.example](.env.example)；手动配置时使用 shell 赋值格式，密码至少 16 位且仅含字母、数字、下划线。不要将真实密码提交到 Git。

**Compose 的 `.env` 不会自动传给本机 Java / Maven。所有需要数据库的本机命令均通过 `./scripts/with-env.sh command ...` 执行**：该脚本显式加载并导出仓库根目录的 `.env`，然后执行命令。`.env` 是可信的本地 shell 配置，不应粘贴未知来源的脚本。

| 变量 | 用途 |
| --- | --- |
| MYSQL_HOST | 本机 Java / Maven 连接地址，默认 127.0.0.1 |
| MYSQL_PORT | Compose 宿主端口和 JDBC 端口，默认 13306 |
| MYSQL_ROOT_PASSWORD | 容器首次初始化与人工管理，应用不以 root 连接 |
| APP_DB_PASSWORD | 开发账号 marketing_benefit_app |
| TEST_DB_PASSWORD | 测试账号 marketing_benefit_test |

可在不显示凭据的情况下验证导出：

```sh
./scripts/with-env.sh sh -c 'test -n "$APP_DB_PASSWORD" && test -n "$TEST_DB_PASSWORD" && echo "Database credentials loaded"'
```

## 2. 启动 MySQL 与初始化

启动前检查端口、容器、网络和 Volume 名称：

```sh
lsof -nP -iTCP:13306 -sTCP:LISTEN
docker ps -a --format '{{.Names}}'
docker volume ls
docker network ls
./scripts/with-env.sh docker compose config --quiet
./scripts/with-env.sh docker compose up -d --wait --wait-timeout 120 mysql
./scripts/with-env.sh docker compose ps
```

端口冲突时，在 `.env` 修改 MYSQL_PORT 后再启动；它同时影响 Compose 和 JDBC。发现同名资源时先确认归属，不能直接复用其他项目资源。本项目资源：

- 容器：`marketing-benefit-service-mysql`，使用支持 ARM64 的 `mysql:8.4`。
- 网络：`marketing-benefit-service-network`。
- 持久化 Volume：`marketing-benefit-service-mysql-data`。
- MySQL 仅发布 `127.0.0.1:13306`，不开放到公网。

新 Volume 第一次启动时执行 `docker/mysql/01-init.sh`：创建两个 utf8mb4 Schema，以同一份 `docker/mysql/schema.sql` 创建相同的 `coupon_template` 表，并配置最小权限账号。健康检查要求两个账号都能读取对应表结构。

| 环境 | Schema | 账号 | 表权限 |
| --- | --- | --- | --- |
| 默认开发 | marketing_benefit | marketing_benefit_app | SELECT、INSERT |
| test profile | marketing_benefit_test | marketing_benefit_test | SELECT、INSERT、DELETE（仅供精确清理） |

检查数据库、表与权限（不会打印密码）：

```sh
./scripts/with-env.sh docker compose exec -T mysql sh -c 'MYSQL_PWD="$TEST_DB_PASSWORD" mysql --default-character-set=utf8mb4 -umarketing_benefit_test marketing_benefit_test -e "SELECT VERSION(), DATABASE(), CURRENT_USER(); SHOW CREATE TABLE coupon_template; SHOW GRANTS FOR CURRENT_USER;"'
```

**已有 Volume 不会自动重跑初始化脚本**。可明确、无删除地重复执行初始化：

```sh
./scripts/with-env.sh docker compose exec -T mysql sh /docker-entrypoint-initdb.d/01-init.sh
```

脚本只执行 CREATE IF NOT EXISTS 和精确授权，不清表、不修改已有记录、不重设已有账号密码，也不会自动 ALTER 已有表。修改 DDL 后，先核对实际结构、备份并评审差异，再明确执行必要的 ALTER，同时更新开发和测试结构。不能通过删除 Volume 强制初始化。修改 `.env` 的密码也不会修改 Volume 中已有账号密码，需要单独进行受控的密码轮换。

## 3. 编译、真实 MySQL 测试与打包

```sh
./mvnw compile
./scripts/with-env.sh ./mvnw test
./scripts/with-env.sh ./mvnw package
```

测试必须有健康的真实 MySQL，不使用 H2、Mock Mapper 或内存存储，也不会自动跳过。测试继承的 support 启用 test profile，并在每项测试写入前核对 DATABASE() 和 CURRENT_USER()；只清理该项测试跟踪的 ID。不要用环境变量或命令行覆盖测试 DataSource。开发库不接收测试数据。

覆盖原有上下文、POST / GET / Location / 400 / 404 / Unicode 边界、直接 Service 调用、Mapper 生成键与查询、SQL 参数绑定、表结构、数据库约束与凭据错误。测试报告在 `target/surefire-reports/`。

## 4. 启动应用与 API 验证

正常开发使用开发库：

```sh
lsof -nP -iTCP:8080 -sTCP:LISTEN
./scripts/with-env.sh ./mvnw spring-boot:run
```

独立 JAR 连接开发库：

```sh
./scripts/with-env.sh java -jar target/marketing-benefit-service-0.0.1-SNAPSHOT.jar
```

默认 HTTP 配置仍为 `127.0.0.1:8080`。端口占用时不要终止其他进程。**以下实测流程使用 test profile 与空闲 18080，确保验证数据仅进入测试库**：

```sh
lsof -nP -iTCP:18080 -sTCP:LISTEN
./scripts/with-env.sh java -jar target/marketing-benefit-service-0.0.1-SNAPSHOT.jar --spring.profiles.active=test --server.port=18080
```

看到 Started 日志后，新开终端回到项目根目录：

```sh
BASE_URL=http://127.0.0.1:18080
CREATED=$(curl --fail-with-body -sS -D /tmp/marketing-benefit-create.headers -H 'Content-Type: application/json' -d '{"name":"  新人注册优惠券  "}' "$BASE_URL/api/v1/coupon-templates")
cat /tmp/marketing-benefit-create.headers
printf '%s\n' "$CREATED"
TEMPLATE_ID=$(printf '%s' "$CREATED" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
curl -i "$BASE_URL/api/v1/coupon-templates/$TEMPLATE_ID"

# 400 / 404
curl -i -H 'Content-Type: application/json' -d '{"name":"   "}' "$BASE_URL/api/v1/coupon-templates"
curl -i "$BASE_URL/api/v1/coupon-templates/0"
curl -i -H 'Content-Type: application/json' -d '{' "$BASE_URL/api/v1/coupon-templates"
curl -i "$BASE_URL/api/v1/coupon-templates/9223372036854775807"
```

POST 预期 201 + `Location: /api/v1/coupon-templates/{id}`，Body 为 id 和规范化的 name。GET 预期 200 且数据相同；错误 JSON 不作统一约定。

直接 SQL 查询同一 ID，证明不是内存返回：

```sh
case "$TEMPLATE_ID" in ''|*[!0-9]*) echo 'Invalid ID';; *)
  ./scripts/with-env.sh docker compose exec -T mysql sh -c 'MYSQL_PWD="$TEST_DB_PASSWORD" mysql --default-character-set=utf8mb4 -umarketing_benefit_test marketing_benefit_test -e "SELECT id, name FROM coupon_template WHERE id = $1"' sh "$TEMPLATE_ID";;
esac
```

在启动终端按 Ctrl+C，重新执行相同的 test profile JAR 启动命令，然后在查询终端再次 GET 上面的 ID，预期仍为 200。保留本次 ID 即可验证应用重启后数据仍存在；不要清空数据库。

## 输入规则与实现边界

原始 name 先经 `@NotBlank`、`@Size(max = 100)` 和匹配 javaWhitespace 的 `@Pattern` 校验，再由 Service 执行 `strip()` 后持久化。长度是 UTF-16 code unit 数，非数据库字符数。U+2003 空白会被移除且不能单独作为名称；U+00A0 不属于 Character.isWhitespace，会保留且允许通过，延续 T03。Service 对直接 Java 调用也检查相同的核心不变量。ID 由 MySQL AUTO_INCREMENT 生成，通过 useGeneratedKeys 回填到可变 Row 后转换为不可变业务 record。

本地 JDBC 关闭 TLS并允许公钥获取，仅用于本机教学容器；不应直接作为公网数据库配置。数据库连接或约束失败会抛出异常，不退回内存。DataSource 按需获取连接，出现 Started 日志不等同于数据库已连通，应结合健康检查、SQL 和 API 判断。

## 排查与安全停止

- 缺少 APP_DB_PASSWORD / TEST_DB_PASSWORD：通过 with-env.sh 执行，检查 `.env` 是否存在。
- Communications link failure：检查 Docker、容器健康状态、MYSQL_HOST / MYSQL_PORT，以及宿主端口绑定。
- Access denied：核对账号和已有 Volume 中的密码，修改 `.env` 不会自动重置已有密码。
- SQL 客户端中文显示问号：指定 `mysql --default-character-set=utf8mb4`，核对客户端字符集，避免误判为数据丢失。
- Unknown database / Table does not exist：查看本项目初始化日志，确认脚本执行与 Schema；不要删除 Volume。
- 接口 404：确认请求命中了新启动的进程；旧 T03 进程不会因编译自动加载新持久化实现。

```sh
./scripts/with-env.sh docker compose logs --tail 80 mysql
# 停止前台 Java：Ctrl+C
# 仅停止本项目 MySQL，保留容器和 Volume：
./scripts/with-env.sh docker compose stop mysql
# 下次重新启动，已有数据保留：
./scripts/with-env.sh docker compose up -d --wait mysql
```

禁止使用 down -v、volume rm 或 system prune 清理数据。

## 下一阶段边界

当前停留在 T04，未执行学习知识验收或进入 T05。T05 的具体内容需另行确认。J-M02 引入 Flyway 前，需要备份并核对已有 Schema、确定 baseline / 首个迁移，在同一次切换中停止挂载本阶段初始化脚本与 DDL，避免两套机制管理同一张表；Spring SQL 自动初始化目前已关闭。
