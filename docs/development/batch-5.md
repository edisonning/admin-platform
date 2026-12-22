# Batch 5 · 登录、用户管理与全栈验收

**Batch 5 已由用户本地验收通过。** 验收边界：用户从页面发起操作，Vitest 在 DOM 与 HTTP 传输边界验证组合权限、时序和失败恢复；Playwright 以编译产物、真实服务与独立浏览器会话验证持久化和授权；统一脚本的退出码与资源回收作为工程验收依据。

## 输入与决策

- 仅在 [Batch 4](batch-4.md) 验收后复用现有请求、会话、权限、路由和门禁。按 [ADR 0006](../adr/0006-browser-session-and-proxy.md) 将 `authApi.login` 结果交给 `useSessionStore().setToken`，刷新后重新加载身份和菜单。不重复实现令牌存储、401 处理和回跳白名单。替换 `src/views/login/index.vue` 和 `src/views/system/user/index.vue` 现有路由壳，更新 `tests/shell.test.ts` 的阶段性无表单断言为真实表单验收，保留未授权及会话失效后不渲染私有页面的保护。术语见 [GLOSSARY](../../GLOSSARY.md)，会话依据 [ADR 0002](../adr/0002-server-sessions.md)、[ADR 0004](../adr/0004-single-session.md)。真实依赖与开发启动见 [Batch 2](batch-2.md)。
- 开工时核对[Batch 3](batch-3.md) 的授权与业务规则；接口以最终 [contracts/openapi.json](../../contracts/openapi.json) 为准。先运行 `npm run api:check`，对照生成类型核实分页、状态、角色、校验、错误码和成功响应。缺操作或存在冲突就列明差异并暂停，不能按下表猜字段、伪造权限或私改后端。
- **已选定**：GitHub Actions，目标分支 `main`，必过检查 `verify-all`。默认和 CI 使用 Docker；显式 `--local` 使用临时独立 MySQL 和 Redis，不复用本机服务。远端启用与分支保护仅给建议，不擅自更改仓库设置。

## 交付文件

| 路径 | 交付与边界 |
| --- | --- |
| `frontend/src/views/login/index.vue`、`frontend/tests/shell.test.ts` | 将登录壳接入真实会话，复用已有认证 API，不另建请求客户端 |
| `frontend/src/views/system/user/{index.vue,UserDialog.vue,users.ts}`、`frontend/src/api/system/user.ts`、`frontend/tests/users.test.ts` | 列表、筛选分页、弹窗和页面私有逻辑；接口参数与结果从生成类型推导 |
| `frontend/` 下 `tests/isolated-run.ts`、`e2e/{observe,users.spec}.ts`、`playwright.config.ts`、`scripts/preview.mjs`、`package*.json`、`tsconfig.json`、`knip.json` | Vitest、Playwright、隔离夹具与清理、npm 脚本和锁文件 |
| [统一脚本](../../scripts/verify-all.sh)、[环境所有者](../../scripts/isolated.py)、[GitHub Actions](../../.github/workflows/verify-all.yml) | 根目录单命令全栈验收，CI 复用同一入口 |
| [根指南](../../AGENTS.md)、[前端指南](../../frontend/AGENTS.md) | 根文件只按任务指向前后端指南、共享契约流程、验收入口与批次暂停点；前端文件说明分层、页面私有、请求与生成规则、检查选择、E2E 隔离和排障。核验链接及命令，不复制后端指南 |

## 页面行为与验收场景

**登录**：按契约校验用户名、密码，提交中禁止重复请求。`POST /api/v1/auth/login` 成功后按 Batch 4 策略保存会话，再加载本人和菜单；只回到已授权的站内目标，否则进入首个可用入口或无权页。错误密码统一提示，不泄露账号状态；退出后受保护页不可回退访问。两个独立浏览器上下文登录同一账号，第二次成功后第一次的下一次受保护请求必须 401 并清理；失败登录不得挤掉已有会话。

**用户管理**：入口 `/system/user`。下表是 Batch 3 接口对照，路径相对 `/api/v1/system/users`，权限后缀统一加 `system:user:`。菜单仅决定入口；列表、详情和各按钮独立判权，缺操作权限不发对应请求，服务端仍须拒绝越权调用。用户已确认：列表没有目标管理员标志，不推测角色。受托人有操作权限却不能修改管理员的情况由后端裁决；前端保留原值、表单和无权提示，见 [ADR 0005](../adr/0005-user-lifecycle.md)。

| 方法与相对路径 | 权限后缀 | 可观察结果 |
| --- | --- | --- |
| `GET` 集合 | `list` | 按契约筛选、重置、分页、切换页大小；变更条件回首页，慢响应不覆盖新结果；有加载、空态、失败重试 |
| `GET /{id}` | `query` | 打开详情或需要回填的编辑弹窗时按 ID 加载，不回显密码；缺查询权限不发详情请求 |
| `POST` 集合 | `add` | 新增弹窗按契约校验，成功关闭并刷新；重复用户名错误留在表单 |
| `PUT /{id}` | `edit` | 编辑只提交契约可写字段，不误清角色；弹窗取消、重开、切换记录无残留 |
| `GET /role-options` | `query` 且 `/auth/me` 的 `roles` 包含 `admin` | 不按用户名判断；仅 admin 可分配角色；有资格时加载真实选项并支持回填、多选，按 [ADR 0005](../adr/0005-user-lifecycle.md)，其他有权操作者只能新增无角色用户或修改昵称，不提交角色字段 |
| `PATCH /{id}/status` | `status` | 确认启停，取消不发请求，失败保持真实状态；禁用后旧会话下一请求失效 |
| `DELETE /{id}` | `delete` | 确认逻辑删除，刷新后记录消失，末页空时回退有效页；删除后用户名仍不可复用 |

每次独立写操作生成新的 `Idempotency-Key`（如 UUID），同一次提交复用该键，区分同名 40901、重复 40902、限流 42901，不自动重放；失败显示可用的 `traceId`，不误报成功。角色未编辑时省略 `roleIds`，明确清空时才传 `[]`；新增密码校验 UTF-8 字节数 12–72。用字符串 ID 判断本人：禁止自删、自停、移除自己的 admin 角色。用 Vitest 验证表单边界、组合权限、分页回退、失败恢复与本人保护。不要扩展为角色或菜单管理页面。

## Playwright 真实链路

1. **隔离**：每次运行使用独立的临时 MySQL、Redis 和真实后端，应用迁移后按开发初始化条件创建管理员。为本次运行生成独立资源名、端口、凭据和唯一用户名；受限账号和角色仅在隔离实例以测试夹具建立。禁止接入开发卷、共享库或生产，不能证明隔离就拒绝启动。单端登录的测试分别用独立账号或串行，避免并行互踢。
2. **浏览器**：通过真实页面登录、筛选、翻页、新增、查看、编辑角色、启停、删除，刷新后复查持久化。验证取消不写、本人保护、受限账号按钮不可用、登录失败、退出和单端替换。用同一受限会话对受保护 API 发真实越权请求，断言 403、`traceId` 及数据未变；不得通过添加测试后门、拦截替换响应、mock 或预填假登录态通过。
3. **观测**：导航前监听请求失败、响应、`console` 警告与错误、`pageerror`；单独检查 API 测试请求。逐操作匹配方法、路径、次数、HTTP 状态和业务结果，成功 API 应为 200。只在指定负例精确放行预期 401/403 及其对应浏览器诊断；如验证用户名冲突，按最终契约单独断言该负例。禁止整类忽略 4xx、控制台报错或未匹配请求。非预期外联、资源失败、异常状态、未捕获错误均使测试失败。报告保留脱敏的用例、状态和追踪标识，不上传密码、令牌或含凭据的原始录制。
4. **清理**：成功、失败、可捕获中断均执行清理，只停止本次进程并销毁本次临时实例和卷。逻辑删除不是测试清理。清理失败非零退出，列出残留资源和限定本次资源的恢复步骤。连续两次运行不应有数据污染。

## 全栈入口与本地验收

在 `scripts/verify-all.sh` 中检查 JDK 21、Batch 4 锁定的 Node/npm、Docker 与浏览器依赖。缺依赖明确失败，不静默跳过。脚本应可从干净检出运行，按以下阶段输出实测命令与失败位置：

1. 在 `backend/` 运行 `./mvnw clean verify`，由普通构建核对共享契约，漂移即失败；验收脚本不得重新导出覆盖契约。
2. 在 `frontend/` 运行 `npm ci`、`npm run verify`、`npm run test:checks`、`npm run test:unit`、`npm run build`；准备锁定版本的 Playwright Chromium，列明平台依赖安装步骤。
3. 启动隔离全栈并限时等待健康检查，运行 `npm run test:e2e`，任何阶段失败均保留失败状态并清理。CI 对合并请求运行同一脚本；建议目标分支要求检查通过、审查通过、禁止直接推送与强推，明确区分已运行和待管理员启用。

验收使用 JDK 21、Node 24.24.0、npm 11.21.3、Python 3.9+ 标准库和 Bash。默认路径要求本机 Docker 引擎，不自动回退。锁定 `@playwright/test` 1.66.1，脚本安装 Chromium Headless Shell 和同一版本的完整 Chromium。Linux 系统库首次安装可运行 `(cd frontend && npm ci && ./node_modules/.bin/playwright install-deps chromium)`，需系统安装权限。

原浏览器套件继续使用 Headless Shell。[BFCache 专项](../../frontend/e2e/bfcache.spec.ts)使用完整 Chromium，显式启用浏览器前进后退缓存。临时预览服务仅在 `/system/user?bfcache=1` 对同一份编译后的 index.html 使用 `private, no-cache`，其余导航及接口沿用原策略。断言必须实际观察到 `pageshow.persisted`，普通回退重载不能算作命中。完整 Chromium 对 index.html 声明的站点图标使用 other 类型，仅允许同源、无查询参数的 GET /mark.svg，并继续检查状态码。

默认验收在仓库根目录执行：

```bash
docker info
bash scripts/verify-all.sh
bash scripts/verify-all.sh
```

本机明确不使用 Docker 时，需独立的 MySQL 8 服务端与客户端、Redis 8 服务端可执行文件，非 root 运行。`mysql`、`redis-server` 在 PATH；`mysqld` 在 PATH 或 `/usr/local/mysql/bin/mysqld`。不复用任何现有库。可选 `MAVEN_USER_HOME` 指向独立缓存目录（含 `wrapper/`、`repository/`）。统一验收只使用缓存，不读取用户 Maven `settings.xml`，显式停用导出 profile，阻止外部 Spring/Flyway 配置覆盖隔离环境。首次构建需能访问 Maven Central。

```bash
bash scripts/verify-all.sh --local
bash scripts/verify-all.sh --local
```

两次均应退出 0，输出 `verify-all passed`。当前用例规模以[开发入口](README.md)为准。指定负例以外的 API 必须 200。每轮分开创建后端测试和浏览器环境，成功或失败均应看到相应运行 ID 的 `cleaned`。Docker 浏览器环境使用随机标签和 tmpfs，本机模式使用临时数据目录和随机端口。若清理报错，先核对提示中的本次进程组、容器标签 `admin.run=<本次ID>` 与临时目录，确认归属后按提示处理，不执行全局清理。强杀或断电无法保证执行退出钩子。

### Batch 6.4 验收规则

- 预检后先执行 `python3 -B scripts/test_verification.py`，验证报告、进程组清理和区域设置。用例临时目录中的模拟命令仅用于测试验收脚本。正式构建和 E2E 仍执行原有命令。
- [报告检查](../../scripts/reports.py)同时要求命令成功、关键套件存在、各套件有用例、报告计数与明细相符，失败、错误或跳过均会中止验收。后端只接受本轮 clean verify 产生的 Surefire XML。Vitest 和 Playwright 的 JUnit XML 写入本轮私有目录，校验后随目录清理，不上传原始日志。新增用例不需要修改总数，新增关键套件或移动文件时同步复核套件清单。仅运行单个测试工具不能代替统一入口的报告校验。
- 本机继承的 LANG 无效或为空时，脚本依次探测 C.UTF-8、en_US.UTF-8 和 C，并打印选中的值。仅调整本轮子进程环境。如需单独复验，执行 `LANG=invalid_LOCALE_for_probe bash scripts/verify-all.sh --local`，无需更改系统设置。
- [隔离脚本](../../scripts/isolated.py)为各阶段命令和本机服务分别创建进程组。组长退出后继续检查同组子进程，TERM 后最多等待 12 秒，必要时发送 KILL 并再等 5 秒。持续权限拒绝、归属异常或残留会使清理失败。保留现场时，先用 `ps -axo pid,pgid,comm` 核对组号、命令和本轮目录，再处理已确认属于本轮的进程。确认组与容器已不存在后，才可移除该运行 ID 对应的临时目录。

## 浏览器手工复验

先完成上述构建。根目录执行 `python3 scripts/isolated.py manual --local`（Docker 模式去掉 `--local`）。保持终端运行，访问打印的回环地址，使用 `admin` 或打印的只读账号；密码从提示中的本轮私有文件在本机查看，不复制进日志。按 Ctrl+C 停止，预期退出 130 并销毁临时环境。不要单独执行 `npm run test:e2e` 指向共享服务。

1. 未登录访问 `/system/user` 应转登录，错误密码不透露账号状态。正确登录后回到列表，翻页、改每页条数、筛选和重置；查询 `admin`，本人不可停用、删除或移除管理员角色。
2. 新增唯一用户并分配只读角色；打开详情不显示密码。编辑昵称、多选角色并保存，刷新筛选核对。取消启停不改变状态；确认停用、启用、删除，刷新复查。同名重建提示冲突和 TraceId。
3. 用独立浏览器上下文登录只读账号，能查详情、没有写入口。另一上下文登录同一管理员，首次失败登录不挤掉原会话，成功登录后原页面下一次查询应退回登录。退出后后退或刷新不能显示受保护内容。

## CI 与管理员操作

`main` 的 PR、推送及手动触发均使用 `verify-all`。个人开发采用 [GitHub 门禁](github-ci.md) 的分支保护与自动合并规则，不强制他人审批。

## 交付实测与暂停点

- 本机 macOS arm64、JDK 21.0.1、Maven Wrapper 3.9.12、Node 24.24.0、npm 11.21.3、Python 3.14.5、MySQL 8.0.37、Redis 8.6.1、Playwright 1.66.1 / Chromium Headless Shell 161.0.8219.4。仅使用当次新建的服务和凭据，使用专用 Maven、npm 及浏览器缓存。
- 对同一候选连续执行两次 `bash scripts/verify-all.sh --local`，均退出 0。每次后端 61 项通过（零失败、错误和跳过），契约逐字节一致；前端 `npm ci`、`verify`、`test:checks`（59 项拒绝条件）、`test:unit`（43 项）、`build` 和真实 Playwright（5 项）全部通过。每轮浏览器及配套 API 记录 102 次 200、3 次 401、2 次 403、1 次 409；所有负例均按动作核对业务码与 TraceId。没有未匹配请求或非预期控制台诊断。
- 失败演练：在临时副本中注入必失败的浏览器断言，退出 1；手动环境中断、入口收到 TERM 时退出 130。核对两轮运行及演练，7 个临时目录均已删除，检查的 24 个端口均无监听。额外静态图片请求反例触发 `Unexpected GET request`；无效环境配置被拒绝且无关结果目录保留。`actionlint`、`bash -n` 通过。
- 复核：Standards 和 Spec 均通过，验证和复核使用同一份 168 文件候选清单，SHA-256 `f7eab54b2a06d9756631a8ae5d4feb4325b48e6497b15c958873f275e44a5776`（不含事后写入的本段与续接状态）。本批未修改后端源码、共享契约或生成类型。
- **未验证**：Docker 引擎不可用，默认入口在 `docker info` 预检退出 1，未执行 Testcontainers、Docker 版浏览器环境或远端 Actions。没有启动 Colima，未操作现有业务实例。该机器运行时仅余约 2.3 GiB，拉取镜像前先检查可用空间。

**验收结论**：用户已明确确认 Batch 5 本地验收通过。Batch 0–5 至此全部验收完成，不自动发布、合并或进入下一批。
