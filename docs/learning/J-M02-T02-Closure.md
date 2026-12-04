# J-M02-T02 Closure — Database Migration and Environment Alignment

- 日期：2026-12-04，Asia/Shanghai。
- 状态：T02工程实施与最终验证完成，等待ChatGPT最终验收；不自动进入T03/T04。
- 分支/HEAD：main / fde8644d7e41992e19b2fa445eba7b868d1f4b74；未commit/push。

## 1. Task目标及范围

将原J-M01两字段库受控交给Flyway，扩展冻结模型，保持原POST/GET及技术基线；完成隔离验证、真实目标接管、
备份恢复、容器配置对齐和工程记录。保留Java17、Boot3.5.16、MyBatis Starter3.0.5、MySQL8.4.11、Maven3.9.9、单模块/XML。
不实现CRUD、状态操作、分页、库存、领取，不升级依赖。J-M01历史ADR和Handoff原样保留。

## 2. AD07～AD15最终决策

| AD | 最终实施 |
| --- | --- |
| AD07 | core/mysql均由Boot BOM管理11.7.2，无版本覆盖；保留MySQL8.4兼容性警告 |
| AD08 | 固定db/migration V1复现J-M01、V2扩展；不以IF NOT EXISTS掩盖差异 |
| AD09 | 存量显式Baseline1；空库V1/V2；自动Baseline关闭，校验开启，Clean禁止 |
| AD10 | 十字段、七CHECK；status单列严格bin排序；两时间默认CURRENT_TIMESTAMP(6)，无ON UPDATE；实际UTC会话 |
| AD11 | 基础设施建Schema/账号→迁移→业务表授权；新健康检查不依赖业务表；无旧schema.sql挂载 |
| AD12 | 写入限批准目标；备份独立恢复后变更；失败保留现场，无自动修复/清理 |
| AD13 | 两业务账号原表权限不变；两迁移账号各自Schema六项最小权限 |
| AD14 | 保留Boot自动配置+独立迁移连接；CLI/PropertiesLauncher与最小MigrationStrategy共用实际连接保护 |
| AD15 | J-M02 ADR、FIX01、当前Closure及可追溯运行证据分开；不重写J-M01历史结论 |

详见[架构记录](../adr/J-M02-T01.md)、[迁移决策](../adr/J-M02-T02.md)、[FIX01](../adr/J-M02-T02-B-FIX01.md)。

## 3. 实际源码与核心调用链

业务：Controller→Service→Mapper Interface→XML SQL→JDBC/MySQL；HTTP DTO与Row/业务模型分离。
启动：Boot Flyway自动配置→FlywaySafetyConfiguration.guardedMigration→MigrationGuard.check→Flyway.migrate。
运维：migrate.sh→PropertiesLauncher→MigrationCli→相同Guard→显式baseline/migrate/validate。
Guard固定dev/test身份策略，核对实际DataSource、UUID、版本、UTC和结构；BeforeEach继续保护测试方法及精确清理。
隔离主动探测由IsolatedDatabaseTestGuard与Python显式检查保护，原目标只选普通43项，不绕过Guard。

## 4. T02-A/B/FIX01/C/D实际结果

| 阶段 | 结果与边界 |
| --- | --- |
| A | 只读核对原两库、初始化与依赖；无实施 |
| B | core/mysql、V1/V2、初始化调整、独立账号/迁移保护及隔离演练 |
| FIX01 | 修正SQL/BASELINE共享契约，精确错误码/约束断言、-O保护和最终源码封存；fresh/legacy各test/package79项 |
| C | 原13306先测试后开发Baseline1/V2/validate；V1备份独立恢复；原测试库43项；POST/GET/重启及十字段数据保留 |
| D | 当前V2备份独立恢复，原容器按新版Compose重建；同Image/Volume/UUID/账号/完整数据/历史；再跑43项及两配置启动/重启 |

D开始时发现Navicat原库连接，先暂停；用户确认断开后重新核验维护窗口再继续，未擅自关闭客户端。
D只修改README与本Closure文档，生产Java、测试、POM、工程脚本、配置与V1/V2均与FIX01/T02-C一致。
原容器4c86523b5683→新容器cb973b6e679a，仅替换该MySQL服务；原Volume不变，Server UUID仍22636d95-d8ef-11f1-8ca9-0a724b0f1738。
使用已确认同一不可变镜像补本地mysql:8.4.11标签，Compose --pull never，未替换数据库二进制版本。
新迁移密码环境变量已生效、旧schema.sql挂载移除、grant-business.sh只读挂载、新SELECT1健康检查真实healthy；首次初始化未重跑。

## 5. 79项隔离与43项原库业务回归的证据边界

FIX01历史：fresh/legacy各79项，原43+36迁移/安全；test/package四轮均0失败/错误/跳过，封存后验收。
C历史：原测试库明确四类43项，不运行主动探测类。D本次再执行同四类43项，0失败/错误/跳过；不将历史79算成本次运行。
D未重复79项，因为全部可执行源码/测试/SQL/脚本/工程配置摘要一致；Markdown变化已另记录，不声称全文件指纹仍为FIX01。
普通业务测试使用真实MySQL，原记录全部十字段前后相等，无残留；测试自增67→79，未重置。
开发库始终0条、自增1；D应用检查仅GET和启动/重启，不产生业务记录。

原FIX01完整指纹为d4d0de2b0fab80df857c8b840c0ab804a51f01049e810f849e08560734e1e39f，历史记录保留。
D可执行/工程配置（非Markdown）清单摘要：d8ea152e3cbf49bfe644491c90a478ef4d211a33b1b0b12878a097cc9b5451bf，与开始时一致。
README/本文件会改变全文件清单；最终新完整指纹、逐文件清单与Diff摘要见target/verification/J-M02-T02-D/final-source-fingerprint.json和D交付报告。
最终清单在本文落盘后生成，避免把包含本文的哈希自引用；Review Bundle提供同一份可校验记录。

## 6. 当前结构与权限基线

原端点127.0.0.1:13306、MySQL8.4.11、Volume marketing-benefit-service-mysql-data。
两Schema均V2，历史精确1/BASELINE/1、2/SQL/1；coupon_template十字段：id、name、status、discount_amount、threshold_amount、
valid_from、valid_to、created_at、updated_at、version。InnoDB/utf8mb4；name保留0900_ai_ci，status单列0900_bin。
仅业务主键，无提前分页索引。七CHECK覆盖合法状态、金额正值及次序、有效期次序、非草稿完整性、非负version。
created_at/updated_at为DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)，无ON UPDATE；统一UTC存储语义。
开发原0条、测试原5条保留；原记录id/name不变，DRAFT/NULL规则/0版本，C阶段回填时间不代表历史真实创建时间。
开发业务账号SELECT/INSERT，测试业务账号SELECT/INSERT/DELETE，限自己coupon_template；迁移账号限自己Schema的
SELECT/INSERT/UPDATE/CREATE/ALTER/INDEX，无全局ALL、DROP、GRANT OPTION、跨库权限；账号认证和授权在D重建前后未变。
四个实际JDBC身份与+00:00会话、Flyway validate均通过，环境变量实际值不写入文档。

## 7. 已接受限制

Flyway11.7.2/MySQL8.4兼容性警告保留；本机实测不是全面厂商支持保证。多语句DDL可能部分提交，不能整体回滚。
迁移账号看不到完整触发器元数据时需管理员只读审查；本机配置仍是无认证HTTP/TLS教学选项，不是公网生产方案。
早期legacy夹具存在已记录编码痕迹，按实际字节保留，未越界修复。状态/完整性API规则、乐观版本更新与过期校验留后续。
本机原8080用户进程在D检查时PID74892仍使用58352；未停止。用户应在其终端Ctrl+C后按README启动13306正式环境。

## 8. 备份与隔离资源保留

C的V1备份/账号恢复配置与D的当前V2完整备份分开，原V1文件未覆盖；目录0700、文件0600，均不进Git/ZIP。
D备份已恢复至独立容器marketing-benefit-t02d-restore-6143ac02c0c0（端口58399），两库完整结构、十字段、历史、行数和自增一致。
T02-B fresh/legacy/infrastructure/初次失败容器、C恢复实例、D恢复实例及其独立Volume保留，不自动清理。
证据根分别为target/verification/J-M02-T02-B、J-M02-T02-B-FIX01、J-M02-T02-C、J-M02-T02-D；不要先mvn clean丢失本机证据。
后续清理需逐一核对资源名/标签/数据归属并独立确认，不能通过prune或删除原Volume处理。

## 9. T03前置条件

等待ChatGPT对D报告/Bundle最终验收；确认日常应用切换13306、备份保留策略及本机运行环境。
T03继续遵循AD01～AD06，保留原name-only能力、分层、UTC、原业务回归与迁移保护；新需求先分析，不能从本文推断自动实施授权。
本次没有commit/push，也没有启动T03/T04。

## 10. 源码定位清单

- pom.xml、.mvn/wrapper/maven-wrapper.properties：技术/依赖基线。
- src/main/resources/db/migration/V1__create_coupon_template.sql、V2__extend_coupon_template.sql：正式迁移。
- src/main/java/com/example/marketingbenefit/migration/MigrationGuard.java：目标和结构检查。
- 同目录MigrationCli.java、FlywaySafetyConfiguration.java：显式与启动迁移入口。
- scripts/migrate.sh、with-env.sh、verify-isolated.py、test_verify_isolated.py：执行入口与隔离验收。
- compose.yaml、docker/mysql/01-init.sh、grant-business.sh：已对齐基础设施与权限时序。
- src/main/resources/application.properties、application-test.properties：两种连接与UTC。
- src/test/java/com/example/marketingbenefit/MySqlTestSupport.java及coupon下三类测试、上下文测试：普通43项。
- src/test/java/com/example/marketingbenefit/migration下测试与Guard：隔离全量场景，不能在正式目标运行。
- src/main/java/com/example/marketingbenefit/coupon及mapper XML：原POST/GET调用链，T02未扩接口。
