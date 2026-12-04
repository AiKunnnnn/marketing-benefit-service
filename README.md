# Marketing Benefit Service

本地 Java 教学工程。J-M01 Closure PASS；J-M02-T02 的 Flyway 集成、受控迁移、环境对齐及工程验证已完成，等待最终 Closure Review。
原 `127.0.0.1:13306` 的开发库、测试库均已由 Flyway 管理并处于 V2。后续 T03/T04 尚未实施。

Java 17、Spring Boot 3.5.16、MyBatis Starter 3.0.5、MySQL 8.4.11、Maven Wrapper 3.9.9、单模块、原生 Mapper/XML。
Flyway core/mysql 使用 Boot BOM 管理的 11.7.2；MySQL 8.4 的兼容性升级建议警告保留，未升级或关闭警告。

## 当前能力与记录

POST `/api/v1/coupon-templates` 保留 name-only 草稿创建，201 + Location + id/name；GET `/{id}` 保持200/400/404。
原始name最多100个UTF-16 code units，先校验再strip；U+2003/U+00A0边界、Service守卫、SQL参数绑定和生成键不变。
数据库有十字段和七个CHECK，新增字段暂不进入响应。没有编辑/删除/状态操作/分页、库存或领取接口。

- [架构 AD01～AD06](docs/adr/J-M02-T01.md)、[迁移 AD07～AD15](docs/adr/J-M02-T02.md)、[FIX01](docs/adr/J-M02-T02-B-FIX01.md)。
- [T02 Closure 工程记录](docs/learning/J-M02-T02-Closure.md)；[J-M01历史交接](docs/learning/J-M01-Handoff.md)保持原样。

## 日常环境与账号

| 用途 | 主机端口 | Schema | 业务账号 | 迁移账号 |
| --- | --- | --- | --- | --- |
| 日常开发（默认profile） | 127.0.0.1:13306 | marketing_benefit | marketing_benefit_app | marketing_benefit_migrator |
| 普通业务回归（test profile） | 127.0.0.1:13306 | marketing_benefit_test | marketing_benefit_test | marketing_benefit_test_migrator |

58352等端口是独立隔离验收环境，不是日常开发库。两个原Schema各有 `1/BASELINE/1、2/SQL/1` 历史，不能再次Baseline。
业务权限仅限coupon_template：开发SELECT/INSERT，测试SELECT/INSERT/DELETE；业务账号不管理表结构/迁移历史。
迁移账号只有自己Schema的SELECT/INSERT/UPDATE/CREATE/ALTER/INDEX，没有全局ALL、GRANT OPTION、DROP或跨库权限。

Git忽略的本机`.env`为0600，通过`with-env.sh`显式加载，包含：MYSQL_HOST/PORT、MYSQL_ROOT_PASSWORD、
APP_DB_PASSWORD、TEST_DB_PASSWORD、APP_MIGRATION_PASSWORD、TEST_MIGRATION_PASSWORD、DB_SERVER_UUID。
密码不打印或提交。DB_SERVER_UUID须来自独立确认的目标；修改.env不会创建账号、轮换密码或更新已有容器环境。
`with-env.sh`仅source可信的本地文件，支持显式`--env-file path`，不会自动选择隔离库。
四类JDBC连接采用`connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`，MigrationGuard核查实际UTC会话和身份。

## 日常启动

当前本机数据库容器已应用新版Compose：固定8.4.11、原持久化Volume、迁移账号SELECT1健康检查、移除旧schema.sql挂载。
需要启动已配置的本机数据库时：

```sh
./scripts/with-env.sh docker compose up -d --no-deps --pull never --wait mysql
./scripts/with-env.sh ./mvnw spring-boot:run
```

默认HTTP为127.0.0.1:8080，连接开发Schema。原来使用隔离库的旧应用不会自动重载.env；
在其运行终端正常Ctrl+C后再启动，不要直接结束未知进程。第二个应用可显式选择空闲端口：

```sh
./scripts/with-env.sh ./mvnw spring-boot:run   -Dspring-boot.run.arguments="--spring.profiles.active=test --server.port=18080"
```

构建好的JAR也可通过`./scripts/with-env.sh java -jar target/marketing-benefit-service-0.0.1-SNAPSHOT.jar`启动。
健康检查只代表基础设施就绪；业务就绪还需检查Spring日志、Flyway状态及GET接口。
Compose配置发生变化需要重建时，先进入备份和维护窗口评审流程，不把日常启动当作无条件重建授权。

## 普通业务回归与打包

在原测试库仅选择这四个已验收类：

```sh
./scripts/with-env.sh ./mvnw -B -ntp   -Dtest=MarketingBenefitServiceApplicationTests,CouponTemplateHttpTests,CouponTemplateMapperTests,CouponTemplateServiceTests test
```

共43项，使用真实MySQL；MySqlTestSupport在写入/清理前核对Schema和账号，仅删除本次跟踪ID。
在原环境打包时同样显式选择这四类，将上述命令最后的`test`改为`package`，不添加Skip。
不要在正式目标直接执行不带选择器的全量test/package：迁移测试类含仅允许隔离实例执行的主动拒绝/故障探测。
IsolatedDatabaseTestGuard保持启用；正式权限审查使用只读SHOW GRANTS和元数据，不运行CREATE forbidden_probe等探测。

## 独立隔离环境全量验收

当前保留的fresh/legacy context及.env在Git忽略的`target/verification/J-M02-T02-B/`，对应独立容器/端口/Volume/凭据。
每条路径有原43项加36项迁移/安全测试，合计79项；可复验test、package、启动/重启及精确历史/fixture保留。
README/Closure文档更新改变完整指纹；不要覆盖或伪用已验收的FIX01封存记录。为现行版本另存新封存再传给现有入口：

```sh
python3 -B - <<'PY'
import json, runpy, tempfile
from pathlib import Path
verification = runpy.run_path('scripts/verify-isolated.py', run_name='isolated_verification')
seal = Path(tempfile.mkdtemp(prefix='isolated-acceptance-', dir='target/verification')) / 'source-freeze.json'
seal.write_text(json.dumps(verification['source_fingerprint'](), indent=2))
for route in ('fresh', 'legacy'):
    verification['regression'](route, seal)
PY
```

此命令仅用于已保留且可核验归属的两个隔离context；结果写入现有隔离证据根的新序号目录，不覆盖历史记录。
普通/优化模式的只读模拟保护测试：`python3 -B scripts/test_verify_isolated.py`、`python3 -B -O scripts/test_verify_isolated.py`。
新checkout首次制备隔离环境时，先构建引导JAR，再分别运行`python3 -B scripts/verify-isolated.py fresh`和`legacy`；
引导可用`./mvnw -B -ntp -DskipTests package`，它不算验收。当前context已存在时不要重复制备或删除数据来重跑。

## 全新空库流程

这适用于另行确认的新目标，不对现有V2库重复执行：

1. 使用固定8.4.11镜像、独立凭据及新Volume；`init-local-env.sh`仅在无.env时独占创建文件，不覆盖现有配置。
2. 01-init.sh首次只创建Schema、账号和迁移权限；迁移账号SELECT1通过基础设施健康检查。
3. 独立确认真实Server UUID，更新目标配置；应用业务账号此时只有USAGE。
4. 受控CLI分别执行dev/test migrate，空库按V1→V2执行，不Baseline。
5. 目标内运行已挂载的grant-business.sh，授予原J-M01业务表权限；再正常启动应用。

Flyway独占业务结构，Spring SQL init=never；已有Volume不会重新运行首次初始化，禁止手工重跑以“修复”结构。

## 显式迁移与备份

已配置的原V2库可只读校验：

```sh
./scripts/with-env.sh ./scripts/migrate.sh dev validate
./scripts/with-env.sh ./scripts/migrate.sh test validate
```

CLI使用打包JAR中的MigrationCli/PropertiesLauncher及同一组SQL，无额外Maven插件/生命周期绑定。
MigrationGuard先检查固定Schema/账号策略、实际迁移与业务连接、端点/UUID/版本/UTC、安全配置和基线状态。
baseline-on-migrate=false、validate-on-migrate=true、clean-disabled=true。现有V2库不再次Baseline；不运行repair/clean或改历史。
今后有新版本迁移或容器配置调整，须先确认目标/维护窗口、备份完整结构数据与账号恢复信息，并在独立实例验证恢复。
V1/C备份与V2/D备份分别保留于本机受保护目录，目录0700/文件0600；不进入Git或Review Bundle，不自动清理。
不使用down -v、volume rm、system prune，保持原持久化Volume和UUID；不扩大业务权限或轮换密码来绕过初始化时序。

## 已接受限制

Flyway11.7.2对MySQL8.4保留兼容性警告；当前本机已实测，不外推为厂商全面支持保证。
多语句DDL不能保证整次事务回滚；失败停止并保留现场，以备份评审恢复，不自动repair或破坏性回退。
DATETIME(6)采用UTC语义，存量审计时间是迁移时间，不是真实历史时间；未来更新将显式维护updated_at/version。
本机JDBC TLS/公钥选项、无认证HTTP仍属于教学限制；不作为公网部署基线。
当前数据库DRAFT允许部分规则，ONLINE/OFFLINE必须完整；过期、状态转换、编辑、删除、分页等属于后续Task。
