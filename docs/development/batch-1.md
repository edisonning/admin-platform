# Batch 1 · Web 与契约底座

本地验收规格 · 原始标签：`ready-for-agent`

## 问题与方案

在第一个业务接口落地前，先用一个可独立启动的 Web 应用固定响应、追踪、异常和精度规则。构建执行真实 HTTP 边界测试并从生产控制器生成可比较的契约，不依赖数据库或缓存。

## 用户故事

1. 作为维护者，我要分别编译底座与业务，防止误引上层依赖。
2. 作为开发者，我要在没有基础设施的机器上启动一个可执行应用。
3. 作为客户端开发者，我要获得统一的成功、分页与错误结构，避免推断字段。
4. 作为客户端开发者，我要保留超大整数精度，并能按约定解析时间。
5. 作为运维人员，我要按响应中的追踪标识检索日志，且不让请求互相污染。
6. 作为调用者，我要区别无效请求、业务冲突、资源不存在与服务异常，且不接收堆栈。
7. 作为浏览器用户，我需要受信任来源的预检成功，其他来源不被放行。
8. 作为开发者，我要在开发环境查看在线文档，生产环境不公开文档。
9. 作为前端开发者，我要从后端稳定导出与实际 JSON 一致的契约。

## 场景

- Given JDK 21 且无数据库，When 执行完整构建，Then 四个模块通过且只有装配模块生成可执行应用。
- Given 分页中包含超出安全整数范围的 ID，When 客户端读取响应，Then ID 与总数是精确字符串，页码为数字。
- Given 本地日期时间与 UTC 时间，When 序列化，Then 本地时间精确到秒，绝对时间携带 UTC 标记。
- Given 有效或非法的外部追踪标识，When 请求结束，Then 透传或生成安全标识，响应头和响应体一致，线程上下文不泄漏。
- Given 不合法输入、业务异常或服务器异常，When 调用接口，Then 返回匹配的 HTTP 状态和统一错误体，不暴露内部错误。
- Given 不同来源，When 浏览器预检，Then 只有受信任来源获准。
- Given 开发和生产环境，When 访问文档，Then 仅开发环境可加载 UI 与规范。
- Given 后端对外模型，When 校验并重复导出，Then 字段类型和必填性符合实际响应，导出稳定且不含测试控制器。

## 实现与测试决策

遵循 ADR 0001。使用 JUnit Jupiter 与完整应用上下文的 MockMvc 作为主验收边界，原生测试即上述场景的可执行版本。用测试专用控制器覆盖复杂泛型和异常，正式契约只从未装载夹具的上下文导出。补充真实 JAR 启动和浏览器文档加载验收。此工程此前没有测试。

## 本地验收

在仓库根目录执行，要求 JDK 21；首次构建需联网获取 Maven 和依赖。Windows 将 `./mvnw` 换成 `mvnw.cmd`。

```bash
cd backend
./mvnw -v
./mvnw clean verify
./mvnw verify -Popenapi-export
java -jar boot/target/admin-platform.jar --spring.profiles.active=dev
```

- 正常构建会校验 `contracts/openapi.json`，不覆盖仓库文件。只有经过确认的接口变更才执行导出，再审查契约差异并重新运行 `./mvnw clean verify`。
- 控制台应显示 `BUILD SUCCESS`。异常测试会主动触发一次带 `trace-500` 的错误日志。业务模块尚无源码，因此 Maven 可能提示空 JAR，不要为消除提示而加占位类。
- 开发文档：<http://localhost:8080/doc.html>。展开 `health-controller`，应显示唯一的存活检查。JSON：<http://localhost:8080/v3/api-docs>。
- 另开终端运行 `curl -i -H 'X-Trace-Id: local-01' http://localhost:8080/api/v1/health`，应为 200，响应头与 JSON 均含 `local-01`，状态为 `UP`。该接口只表示进程存活，不代表数据库可用。
- 按 Ctrl+C 停止，再去掉 `--spring.profiles.active=dev` 启动，默认使用 `prod`。文档和 API 描述均应返回 404。生产环境允许的跨域来源可通过 `ADMIN_CORS_ALLOWED_ORIGINS` 设置，多个地址以逗号分隔，默认不开放。端口可通过 `SERVER_PORT` 调整。

## 范围外

认证、持久化、缓存、业务模块、异步线程池、完整 ArchUnit 规则与前端均留待后续批次。
