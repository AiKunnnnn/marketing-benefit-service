# Marketing Benefit Service

营销权益服务的 Java / Spring Boot 本地教学工程。当前仅完成 J-M01-T02 工程骨架，不部署到公网生产环境。

## 技术基线

- Java 17；本次验证使用 SDKMAN! 管理的 Temurin 17.0.8。
- Spring Boot 3.5.16；依赖与构建插件版本由固定的 Spring Boot Parent 管理。
- Maven 3.9.9，使用 Maven Wrapper 3.3.4（only-script）。
- 单 Maven Module，直接依赖仅为 Spring Web 与测试 Starter。

T01 冻结决策见 [ADR](docs/adr/J-M01-T01.md)。MyBatis 和 MySQL 尚未接入，无需数据库即可启动。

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

测试类的 `contextLoads()` 使用 `@SpringBootTest` 加载应用上下文；上下文初始化失败会导致测试失败。测试报告位于 `target/surefire-reports/`。

## 本地启动与验证

开发时启动：

```sh
./mvnw spring-boot:run
```

或者打包后独立运行（无需 Maven 进程）：

```sh
java -jar target/marketing-benefit-service-0.0.1-SNAPSHOT.jar
```

默认仅监听 `127.0.0.1:8080`。日志出现 `Tomcat started` 和 `Started MarketingBenefitServiceApplication` 后，在另一个终端执行：

```sh
curl -i http://127.0.0.1:8080/
```

当前没有自定义 Controller 或业务接口，根路径返回 **HTTP 404** 是预期结果。结合启动日志、HTTP 响应与上下文测试判断启动是否成功。

使用 `Ctrl+C` 停止前台服务。端口被占用时，可显式指定其他本机端口并相应调整验证 URL：

```sh
java -jar target/marketing-benefit-service-0.0.1-SNAPSHOT.jar --server.port=18080
```

## 当前范围

仅提供工程配置、启动入口和基础上下文测试。尚未实现优惠券业务、MyBatis Mapper、数据库表、数据源、Redis 或 Spring Security。
