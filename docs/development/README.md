# Admin Platform · 新会话从这里开始

当前进度为 **Batch 6.5 基础能力与契约**。审计 12、13、15、16、18 及 14 的登录校验部分已实现并连续两轮通过本机隔离验收，等待用户验收。用户明确暂不导出 OpenAPI，14 的契约部分待确认。当前未推进下一批。

- [网络与会话恢复](../adr/0006-browser-session-and-proxy.md)区分身份加载中、超时、暂不可用、401 和 403。请求超时为 15 秒，写入不自动重放。登录页按现有后端规则检查 UTF-8 字节上限。[真实浏览器测试](../../frontend/e2e/bfcache.spec.ts)在修复前观察到缓存恢复时旧列表可见，修复后页面进入缓存前卸载应用，恢复时重载并重新鉴权。
- [事务与会话](../adr/0004-single-session.md)统一回滚受检异常，登录、禁用、删除的 Redis 变更推迟到提交成功后。故障测试在事务提交前注入异常，另测撤销中断后重新启用、并发登录与禁用以及命名锁释放。未模拟主库切换或 Redis 实例宕机。
- [初始化测试](../../backend/boot/src/test/java/com/example/admin/BootstrapLifecycleTest.java)在独立测试库验证 prod、两种混合环境顺序、dev 无密码、首次创建及换密码重启。[数据库校验](../../backend/boot/src/test/java/com/example/admin/PersistenceTest.java)核对用户和审计表的列类型、默认值、非空约束等。临时副本中的混合环境误建管理员和逻辑删除列漂移均被拒绝。用户角色数组语义见 [Batch 3](batch-3.md)，标杆模块文件见[后端指南](../../backend/AGENTS.md)。
- **暂缓项**。字符串 ID 仍带数值下限，角色数组唯一性、非空白和密码字节限制尚未完整表达。已验证后端行为并独立复现契约失败。现有契约比对测试保持原样，未启用导出 profile，未修改共享快照及两份前端生成物。用户确认前不导出。

根目录执行 `bash scripts/verify-all.sh` 因 Docker socket 不可用在预检退出 1。独立浏览器缓存下连续执行两次 `bash scripts/verify-all.sh --local` 均退出 0。每轮脚本回归 13 项、后端 94 项、普通契约比对、前端 verify、77 个门禁反例、57 项单测、生产构建、7 项 Playwright 均通过，三类测试报告零跳过。两轮共 16 个阶段目录已回收，16 个分配端口均无监听。未验证 Docker、MySQL 8.4 和远端 CI。

**Batch 6.4 全栈验收（审计 07、10、17）已由用户验收通过。**

- [统一入口](../../scripts/verify-all.sh)执行[验收脚本测试](../../scripts/test_verification.py)。[报告检查](../../scripts/reports.py)核对 Surefire、Vitest、Playwright 本轮 JUnit XML 的关键套件、实际用例及汇总。拒绝跳过、失败、缺失、损坏、空报告和本次构建之前的 Surefire 文件。用例数量可增长。
- [隔离脚本](../../scripts/isolated.py)按本轮进程组清理。验证了组长先退、TERM 中断、子进程延迟退出及拒绝 TERM。macOS 退出瞬间的 EPERM 会有限重试，持续拒绝不会被当成清理成功。脚本自动选择本机可用的子进程区域设置，保留用户系统设置。复验与恢复步骤见 [Batch 5](batch-5.md)。
- 分别在临时副本中给原有 Maven、Vitest、Playwright 测试额外加一个跳过用例，三次验收均按预期退出 1。独立副本的 Bash 入口在 Maven 运行中收到 TERM，等待清理后退出 130，四个分配端口均无监听。

在根目录运行 `bash scripts/verify-all.sh` 因 Docker socket 不可用在预检退出 1。首次本机全栈运行暴露了 macOS 清理时的瞬时权限错误，核对并清理遗留目录后修复了重试逻辑。修复后连续运行两次 `bash scripts/verify-all.sh --local`，均未手工覆盖 LANG，均退出 0。每轮脚本回归 13 项、后端 85 项、契约比对、前端 verify、77 个门禁反例、52 项单测、构建及 6 项 Playwright 通过。三类报告均为零跳过。两轮共 16 个阶段目录均已回收，16 个分配端口均无监听。Docker 和远端 CI 未验证。

**Batch 6.3 前端门禁（审计 03、04、09）已由用户验收通过。**

- [ESLint](../../frontend/eslint.config.mjs) 拒绝 Vue 模板表达式中的动态导入。同页组件在 TypeScript 脚本中仍能懒加载。[源文件检查](../../frontend/scripts/check-sources.mjs)枚举整个 src，拒绝未纳入检查的 JS/TS 脚本，包括未引用文件。
- [请求类型](../../frontend/src/utils/request.ts)检查调用方对象的键，包括联合类型中单独分支的字段。[用户 API](../../frontend/src/api/system/user.ts) 和[登录 API](../../frontend/src/api/auth.ts)只发送对应接口声明的字段。新增可选字段时按[前端指南](../../frontend/AGENTS.md)核对发送逻辑。
- [隔离反例](../../frontend/tests/checks/run.mjs)保留原 59 项，增加模板 2 项、脚本扩展名 7 项、API 包装函数 8 项。分别在源码副本重放模板反向导入、孤儿 .mts 和查询变量多余字段，修复前 `npm run verify` 均退出 0，修复后依次退出 1、1、2，诊断匹配 vue/no-restricted-syntax、文件路径和 TS2345。同一组[请求测试](../../frontend/tests/request.test.ts)在旧版 10 项通过、2 项失败，修复后 12 项全过。

本批在根目录执行 `bash scripts/verify-all.sh` 因 Docker socket 不可用在预检退出 1。使用独立浏览器缓存执行 `LANG=en_US.UTF-8 bash scripts/verify-all.sh --local` 退出 0。后端 85 项、契约比对、前端 verify、76 个门禁反例、52 项单测、构建和 6 项 Playwright 均通过。两个一次性服务目录已清理，8 个分配端口均无监听。未验证 Docker 路径和远端 CI。

**Batch 6.2 后端架构门禁（审计 05、06）已由用户验收通过。**

- [迁移检查](../../backend/boot/src/test/java/com/example/admin/architecture/MapperResources.java)固定已验收的 V1–V3 文件名、目录和原始字节摘要。新迁移在 modules 的指定目录按更高整数版本追加。验收后按[后端指南](../../backend/AGENTS.md)追加摘要。
- [升级测试](../../backend/boot/src/test/java/com/example/admin/MigrationUpgradeTest.java)在本轮专用空库迁移至 V1，插入账号及角色关联，再升级到当前版本，校验原账号、授权、审计表以及重复执行零迁移。常规空库测试继续独立运行。手工准备临时实例时注意[第二个测试库](batch-2.md)。
- [分层检查](../../backend/boot/src/test/java/com/example/admin/architecture/Boundaries.java)拒绝未知业务层、非法引用 Mapper 和 DTO/VO 引用 Entity。[反例及对照](../../backend/boot/src/test/java/com/example/admin/architecture/ArchitectureTest.java)核对具体违规集合，覆盖嵌套泛型、数组、合法服务实现和跨模块 DTO。
- 独立源码副本复测中，改写 V2、未知层直调 UserMapper、VO 包装 UserEntity 均触发对应生产门禁。合法追加 V4 的副本通过 26 项架构及 XML 测试。另在一次性实例模拟 V2 把旧账号误标为已删除，升级测试在读取原账号时失败。生产迁移及共享契约未改动。

本批在根目录运行 `bash scripts/verify-all.sh`，因 Docker socket 缺失在预检退出 1。使用独立浏览器缓存运行 `LANG=en_US.UTF-8 bash scripts/verify-all.sh --local` 退出 0。后端 85 项（含 23 项 XML 与迁移检查、3 项架构检查和 1 项带数据升级），失败、错误和跳过均为零。契约比对、前端 verify、59 个门禁反例、50 项单测、构建及 6 项 Playwright 均通过。专项测试和全栈验收使用的 5 个临时目录已清理，20 个分配端口均无监听。未验证 Docker 初始化脚本、MySQL 8.4 Testcontainers 和远端 CI。

**Batch 6.1 会话安全（审计 01、11）已由用户验收通过。**

- [登录页](../../frontend/src/views/login/index.vue)在提交时通过[会话 store](../../frontend/src/stores/session.ts)记录本次登录。离页、再次提交、清理或换号后，旧响应不能写令牌、触发导航或显示错误。此处理只丢弃浏览器中的旧结果，不取消已送达服务端的登录。
- 受保护请求的 401 仍由请求层和入口回调统一处理。退出期间若会话已失效或被替换，[布局](../../frontend/src/layouts/AdminLayout.vue)不再提示或跳转。正常退出直接返回登录页，断网退出清理本地会话并提示一次。
- 在 `frontend/` 执行 `npm run test:unit -- tests/shell.test.ts`。同一组 11 项用例在修复前源码副本中有 4 项失败，分别覆盖离页后的成功、清理后的失败、跨账号逆序登录和退出 401。修复后 11 项通过。[浏览器用例](../../frontend/e2e/users.spec.ts)另用两个真实会话验证被替换后主动退出时的提示、回跳地址及新会话可用性。

在根目录执行 `bash scripts/verify-all.sh` 因 Docker socket 缺失在预检退出 1。按 [Batch 5](batch-5.md) 使用临时 MySQL、Redis 和独立浏览器缓存，`LANG=en_US.UTF-8 bash scripts/verify-all.sh --local` 退出 0。后端 68 项、契约比对、前端 verify、59 个门禁反例、50 项单测、构建、6 项 Playwright 全通过。相同浏览器用例在修复前的独立副本执行时，原 5 项通过，新增用例检测到两个失效提示并失败。验证及对照的 3 个服务目录均已清理，12 个分配端口均无监听。未运行 Docker 路径或远端 CI。

**Batch 6 第一批（审计 02、08）已由用户验收通过。** 全局异常日志保留 ERROR、TraceId 和异常分类，不输出异常消息或原始堆栈；MVC 4xx 按状态映射业务码（含 40501、41501）。`bash scripts/verify-all.sh --local` 连续两轮通过：后端 68 项（原 61 + 新增 7）、前端门禁、43 项单测、构建、5 项 E2E。共享契约和生成物未变。

Batch 0–5 均已由用户本地验收通过。已确认 [sessionStorage 与同域 Nginx 代理](../adr/0006-browser-session-and-proxy.md)。CI 采用 GitHub Actions，目标 `main`，检查名 `verify-all`。初始提交 `a4dd426` 已通过 [远端 Docker 全栈验收](https://github.com/edisonning/admin-platform/actions/runs/50963664158)，`main` 已设保护规则；该次是 push，不验证 PR 自动合并。后续变更遵循 [AI 日常开发流程](github-ci.md#ai-日常开发流程)。见 [Batch 5 验收与复现](batch-5.md)。以用户最新明确的验收消息为准，不把工具日志、旧的后台任务通知或本地绿色测试当成用户确认。

## 切换会话

后续有新需求时可复制：

> 请先读 `docs/development/README.md` 和 `AGENTS.md`，按当前批次和最新明确验收记录继续，沿用已确认的架构和工程门禁。

每批结束更新此页：区分已实现、已实测、用户已验收，注明尚未跑的检查。若用户确认通过，再推进一批。一次只做一批代码。交付应列出改动、命令、实测结果、限制与本地验收步骤。不要依赖旧会话临时目录、进程、账号或聊天记录。不要为通过检查而删除测试或放宽规则。

## 按需阅读

- [Batch 1：Web 与契约](batch-1.md) 是历史快照；数据库接入后的启动方法以 [Batch 2](batch-2.md) 为准。
- [Batch 3：用户管理和强制门禁](batch-3.md)；后端开发另见 [后端规则](../../backend/AGENTS.md)。
- [Batch 4：前端工程和门禁](batch-4.md) 与 [Batch 5：业务闭环与验真](batch-5.md) 均已验收；前端开发另见 [前端规则](../../frontend/AGENTS.md)。
- [术语](../../GLOSSARY.md) 与 [架构决策](../adr/)：模块边界、单端会话、Vue 门禁、初始化与删除、授权语义。
- [共享接口契约](../../contracts/openapi.json) 是前端生成输入；从实际后端导出，不手改。文档描述和契约冲突时先查后端测试与代码，报告差异。

## 工程定位

单仓双工程，根目录下 `backend/` 为 JDK 21 + Maven Wrapper 3.9.12 + Spring Boot 4.2.1 四模块单体，包根 `com.example.admin`。MySQL 8.4、Redis 8.6、Sa-Token 单端 8 小时。开发端口 8080，API 前缀 `/api/v1`。`frontend/` 为 Vue 3 + Vite + TypeScript + Pinia + Element Plus，端口 5173；实测 Node 24.24.0、npm 11.21.3。不要重新询问技术选型。本地已初始化 Git。首次公开接入、个人开发的分支保护及自动合并策略见 [GitHub 门禁](github-ci.md)，远端创建、发布和设置由用户操作。
