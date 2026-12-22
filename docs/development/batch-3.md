# Batch 3 · 可验证的后端规范和标杆模块

本地验收规格 · 原始标签 `ready-for-agent`。状态与续接入口见 [README](README.md)。

## 问题和方案

能跑的 CRUD 并不能防止越层依赖、SQL 散落和权限失效。用 system 用户管理演示规范实现，以 ArchUnit、Mapper/XML 配对、真实 HTTP/数据库/Redis 测试证明红线；提供后续开发可遵循的 [后端规则](../../backend/AGENTS.md)。沿用 Batch 2 认证，按 [ADR 0005](../adr/0005-user-lifecycle.md) 管理账号生命周期。

## 用户故事与可执行验收场景

1. 作为管理员，我要筛选和分页。Given 用户名与启用条件，When 分页查询，Then SQL 在 XML 中完成过滤、排序和分页，返回精确的字符串 ID、total 与数字页码，排除已删除账号。
2. 作为管理员，我要创建和查看账号。Given 合法输入，When 创建后查询详情，Then 账号可登录，返回 VO 不含密码、哈希或 Entity；同名冲突 409，输入错误 400，资源不存在 404。
3. 作为授权者，我要原子调整角色。Given admin，When 提交有效角色，Then 下一请求看到新权限；无效角色时整笔写入回滚。Given 非 admin，When 越权分配或清空角色，Then 403，不改变已有权限。
4. 作为操作者，我要防止自锁。Given 本人，When 停用、删除自己或移除自己的管理员角色，Then 拒绝变更。
5. 作为管理员，我要撤销访问。Given 有会话，When 禁用或逻辑删除，Then 旧令牌失效；启用不能恢复旧令牌。删除后不能登录、查改或复用用户名。
6. 作为审计人员，我要关联写操作。Given 成功或失败的业务写入，When 异步记录，Then 带操作者、操作、结果和相同 TraceId，不保存请求体、口令或令牌；线程复用时上下文不串。
7. 作为维护者，我要控制重复写入和过载。Given 重复的幂等键或请求超限，When 执行受保护写操作，Then 服务端分别返回 409 或 429，未重复写入；无权限请求仍由后端拒绝。
8. 作为维护者，我要证明门禁有效。Given 故意违规的隔离用例，When 执行规则，Then 命中对应违规而非误报。正常源码、XML、迁移、契约与既有测试必须同时通过。

## 接口与验证边界

基路径 `/api/v1/system/users`；下表权限省略 `system:user:`。签名、必填性和状态码以 [生成契约](../../contracts/openapi.json) 和 MockMvc 断言核对，禁止手写第二套字段定义。

| 动作 | 相对路径 | 权限 |
| --- | --- | --- |
| GET 分页 | 根 | list |
| GET 详情 | `/{id}` | query |
| POST 新增 | 根 | add |
| PUT 修改 | `/{id}` | edit |
| PATCH 启停 | `/{id}/status` | status |
| DELETE 逻辑删除 | `/{id}` | delete |
| GET 角色选项 | `/role-options` | query 且角色含 admin |

`/api/v1/auth/me` 增加 `roles`。新增返回字符串 ID，编辑、启停、删除返回布尔值。分页默认第 1 页、20 条，每页最多 200 条，按 ID 倒序，用户名按字面子串筛选。新增密码按 UTF-8 计 12–72 字节。

- 新增时，有新增权限的操作者省略 `roleIds` 或传 `[]` 均创建无角色账号。只有 admin 可以提交非空角色数组。
- 编辑时，省略 `roleIds` 保留原角色。只有 admin 可以提交数组，`[]` 表示清空，非空数组表示替换。非 admin 提交任何数组（含 `[]`）返回 403，也不能修改、停用或删除管理员。本人保护规则仍适用。见 [授权测试](../../backend/boot/src/test/java/com/example/admin/UserManagementTest.java)。

业务写接口按账号和操作分别计数，首个请求起 60 秒内默认最多 60 次（`admin.write.max-per-minute`）。可选 `Idempotency-Key` 限 1–64 个 ASCII 字母、数字、下划线或连字符；同一账号、同一操作（不区分目标 ID）在 30 秒内不可复用。重复也计入限流，超限优先返回 429/42901。没传键仍限流，但不做键去重。先占键再执行业务，业务失败不释放，不缓存或重放响应。重复 409/40902 与同名 409/40901 不同。认证、权限和参数校验在业务执行前完成。

审计范围是到达业务方法的成功和失败写入，不含预检、鉴权拒绝、参数拒绝及请求保护拦截。异步队列有界，提交或落库失败会告警，不回滚业务，不保证宕机时零丢失。

沿用完整应用 MockMvc 与独立 MySQL、Redis。ArchUnit 检查生产字节码，XML 校验覆盖资源路径、namespace、方法/statement 双向映射及危险替换；线程池和 Redis 窗口使用独立行为测试。迁移只追加，不重写 V1。Batch 3 不实现前端、角色管理页面、菜单管理或审计查询页面。

## 交付与验收记录

- JDK 21.0.1、Maven Wrapper 3.9.12；显式 `-Dit.services=local`，使用隔离的回环 MySQL 8.0.37、Redis 8.6.1。交付时 Docker 引擎不可用，助手未运行默认 MySQL 8.4 Testcontainers 流程。未启动现有 Colima 或连接既有业务库。
- `./mvnw -Dit.services=local clean verify -Popenapi-export` 及随后普通 `./mvnw -Dit.services=local clean verify` 均为 61 项通过，0 失败、0 错误、0 跳过。两次契约 SHA-256 均为 `e61ed7f5cb5258668c708beb6def569ac682960b374254a8408da2d233df2f53`。共 9 个路径、12 个操作。保留 Batch 2 的全部操作，`CurrentUserVO` 增加必填 `roles`。
- 真实 JAR 在空库顺序迁移 V1、V2、V3，运行时契约与仓库一致。已通过 HTTP 验证 7 个用户操作、同令牌授权更新、禁用及删除撤销、重复提交与同名冲突；核对成功新增、失败自删的审计 TraceId。429 由 MockMvc 结合真实 Redis 验证。
- 回归修复：不同 Spring 测试上下文不可复用 Sa-Token 持有的已停止 Redis 连接；按测试类销毁上下文，仍共享该次独立实例。身份获取失败不得当作审计存储失败放行，专用反例验证 401。生产代码换包逃逸另在临时副本验证构建被拒绝。
- 用户已明确确认本批验收通过。下一步按 [Batch 4](batch-4.md) 确认开工选项。

## 本地验收

依赖环境与隔离测试说明见 [Batch 2](batch-2.md)。在仓库根目录执行：

```bash
docker info
cd backend
./mvnw clean verify
cmp ../contracts/openapi.json boot/target/contract/openapi.json
```

检查 `BUILD SUCCESS`、0 失败、0 错误、0 跳过，`cmp` 应无输出。默认使用 Testcontainers，不必提前启动开发数据库。`ArchitectureTest` 和 `MapperXmlTest` 包含故意违规的隔离样例，样例未被对应规则拦住时构建失败。只有明确修改 API 时才执行 `./mvnw verify -Popenapi-export` 并审查变更，再运行普通 verify；不要用导出命令修复意外漂移。

可选手工验收：按 [Batch 2](batch-2.md) 启动专用开发实例，访问 `http://localhost:8080/doc.html`。仅操作本次创建的测试用户：

1. 管理员登录并查本人、角色选项。新增无角色用户，记录返回的字符串 ID，筛选并查详情。30 秒内以相同键重发新增请求，应为 40902。
2. 新账号登录后查询用户列表应为 403；管理员授予角色后，用新账号原令牌再次查询应成功。管理员尝试自停应为 403。
3. 管理员停用、再启用测试账号，旧令牌仍应为 401。测试账号重新登录后由管理员逻辑删除，再查详情 404，复用用户名 40901。
4. 在专用库按 `trace_id` 核对 `sys_operation_log` 的成功与业务失败结果。删除仅保留历史账号，验证结束后停止专用服务。
