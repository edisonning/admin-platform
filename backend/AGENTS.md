# 后端开发约束

批次与授权范围见 [续接入口](../docs/development/README.md)。在 `backend/` 下用 JDK 21 和 Maven Wrapper。新增业务参照 [UserController](modules/src/main/java/com/example/admin/modules/system/controller/UserController.java)、[UserServiceImpl](modules/src/main/java/com/example/admin/modules/system/service/impl/UserServiceImpl.java) 和 [UserMapper.xml](modules/src/main/resources/mapper/system/UserMapper.xml)。

## 依赖和职责

- `common` 仅 JDK。`framework` 负责通用技术能力，需要业务信息时定义接口，由 `modules` 实现。`boot` 只装配、启动和承载跨模块测试，不写业务。见 [ADR 0001](../docs/adr/0001-compile-time-boundaries.md)。
- `com.example.admin.modules.<业务名>` 下按 `controller`、`service`、`service.impl`、`mapper`、`domain.{dto,vo,entity}` 分层。Controller 只校验输入、调用本模块 Service 接口、封装结果。事务和业务判断在 Service；Controller 不接触 Mapper、实现类或 Entity（包括嵌套泛型）。跨业务模块仅用公开 Service 接口和必要 DTO/VO，禁止环依赖。
- MP 仅限 `insert`、`selectById`、`updateById`、`deleteById`。其余 SQL（条件、分页、联表、统计、复杂更新等）放 `modules/src/main/resources/mapper/<业务名>/<接口名>.xml`，namespace 为接口全名，自定义方法与 statement 一一对应，参数用 `#{...}`。禁止 `${...}`、注解 SQL、Wrapper、通用 Service、裸 JDBC 和 SqlSession 旁路。业务缓存只通过 `CacheClient`。
- 结构和种子数据只追加 `modules/src/main/resources/db/migration/V<序号>__<说明>.sql`，不改历史迁移。账号授权、禁用、删除见 [ADR 0005](../docs/adr/0005-user-lifecycle.md)。
- [分层检查](boot/src/test/java/com/example/admin/architecture/Boundaries.java)只允许上述业务层。本模块 Mapper 只供本模块的服务实现类使用，包含 `service` 包中的开发初始化类和 `service.impl` 下的实现。服务接口不能暴露 Mapper，DTO/VO 不能直接或通过泛型、数组依赖 Entity。增加业务层前先补违规反例和合法对照。
- 新迁移使用高于已验收最大版本的整数序号，数字相同的版本不能用前导零区分。验收新迁移时，在 [MapperResources.PUBLISHED](boot/src/test/java/com/example/admin/architecture/MapperResources.java) 末尾按版本追加文件名和原始文件的 SHA-256，保留已有记录。摘要不符时先复核原文件，不重新计算覆盖旧记录。

## HTTP 和安全

- `/api/v1` 返回 `Result<T>`，分页使用 `PageResult<T>`；TraceId 取 `TraceIdFilter.current()`。业务失败抛 `BusinessException`，错误码与 HTTP 状态一致。Long、BigInteger 在 JSON 和 OpenAPI 都是字符串。
- 业务方法直接标 `@SaCheckPermission`，写操作再标 `@OperationLog`。登录只读 Bearer；菜单或前端状态不能替代服务端授权。写保护规则见 [Batch 3](../docs/development/batch-3.md)。审计只传白名单元数据，异步传播并恢复 MDC；不输出令牌、口令、哈希或请求体。

## 交付门禁

- 改行为先在 `boot/src/test` 加可复现失败场景；改规则要有隔离违规反例和合法对照。默认 `./mvnw clean verify` 需要可用的 Docker 引擎，使用独立 Testcontainers；无 Docker 时仅按 [Batch 2](../docs/development/batch-2.md) 使用获准的临时实例。不得连接业务库。
- 接口有意变更才执行 `./mvnw verify -Popenapi-export`，复核 `../contracts/openapi.json` 后再跑普通 `./mvnw clean verify`。不手改生成物、不关闭规则、不删失败用例、不跳过测试。报告运行环境、命令、结果及未验证项。
