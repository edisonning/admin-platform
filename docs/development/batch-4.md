# Batch 4 · 前端底座与工程门禁

**Batch 4 已由用户本地验收通过。** 本批只交付可运行的前端壳、认证基础设施与门禁；登录表单、用户管理业务和全栈验收留给 [Batch 5](batch-5.md)。

## 开工核对

- 按 [术语](../../GLOSSARY.md)、[会话](../adr/0002-server-sessions.md)、[单端登录](../adr/0004-single-session.md) 和 [前端检查](../adr/0003-frontend-checks.md) 实施。联调启动见 [Batch 2](batch-2.md)。核对[Batch 3](batch-3.md) 与最终 [共享契约](../../contracts/openapi.json)。用普通 `./mvnw clean verify` 确认 Batch 3 契约没有漂移，检查 12 个操作（9 个路径），包括 7 个用户管理操作。HTTP 定义以用户验收后的契约为准；缺接口或与业务规则冲突时列出差异并暂停，不手补类型或改后端。
- **已确认**：[ADR 0006](../adr/0006-browser-session-and-proxy.md) 规定 `sessionStorage` 保留标签页内登录态，刷新后重新鉴权；生产 Nginx 同域转发 `/api/`。依赖不兼容时先给兼容性证据和备选，不能降级 ESLint、强制安装或关规则。

## 验收边界 · ready-for-agent

1. 开发者需要及早发现契约与分层错误。给定正常应用和隔离副本，运行下方正式门禁，正常配置应通过，违规副本必须以具体规则或类型诊断失败，不能因环境错误误判。
2. 用户需要安全恢复身份。给定刷新、换号、晚到响应等场景，用 Vitest 从请求接口、Pinia 和真实内存路由观察结果；在 HTTP 传输边界替换远端响应，不模拟被测模块内部实现。
3. 运维需要可部署的壳。构建后核对资源与服务路径；用浏览器从开发地址检查未登录深链、回跳和真实后端健康请求。完整表单与 Playwright 在下一批验收。

## 交付文件（相对 `frontend/`）

1. `package.json`、`package-lock.json`、`index.html`、`tsconfig*.json`、`vite.config.ts`、`.env.dev`、`.env.prod`、`src/main.ts`、`src/App.vue`：记录可复现的 Node/npm 版本，用 npm 锁定 Vue 3、Vite、TypeScript strict、Pinia、Element Plus、Vue Router。组件使用 Composition API 与 `<script setup lang="ts">`。`dev` 显式用 `--mode dev`，`build` 用 `--mode prod`；开发代理 `/api` 到本地后端，保留 `/api/v1`，生产按已确认入口部署，不依赖 Vite 开发代理。客户端环境变量不得包含秘密。
2. `src/api/generated/openapi.d.ts`、`src/api/auth.ts`、`src/utils/request.ts`、`scripts/` 下契约检查：实现下述类型与请求边界。
3. `src/router/`、`src/stores/`、`src/layouts/`、`src/views/`、按钮权限实现及相应 Vitest 测试：交付导航、内容区、退出入口、登录与用户管理的非业务路由壳、拒绝访问及未找到页。不得用假身份或默认授权绕过守卫。
4. `eslint.config.mjs`、`knip.json`、`scripts/check-sources.mjs`、`tests/checks/run.mjs`、`tests/{request,session,shell}.test.ts`。Vitest 配置在 `vite.config.ts`。违规文件仅写入临时副本并清理。
5. `vue-env.d.ts` 为普通 TypeScript 工具提供 SFC 模块声明，实际模板由 `vue-tsc` 严格检查；`src/api/health.ts`、`src/style.css`、`public/{mark,layers}.svg` 提供健康检查和登录壳资源。根 `.gitignore` 已更新；新增 [ADR 0006](../adr/0006-browser-session-and-proxy.md)，更新本文件及续接入口，无后端或共享契约变更。

## 契约与请求边界

- `npm run api:generate` 用锁定的 `openapi-typescript` 从 `../contracts/openapi.json` 生成并纳入版本管理。同时生成 `src/api/generated/security.ts`，按方法和路径读取 Bearer 策略，仅改安全声明也会触发漂移。`api:check` 用相同参数在临时目录重生成并逐字节比较，缺失或漂移非零退出，不覆盖工作文件，不依赖在线服务。禁止手改生成物、复制 DTO 或另建宽松请求重载。
- 从生成的 `paths` 联动约束路径模板、该路径允许的方法、必填和可选的 path/query/header 参数、JSON body 及各状态响应。调用方只传契约允许的参数，成功值推导为该操作 `Result.data`，不能自指定返回类型。按契约保留字符串 ID、`roleIds` 元素、`total` 和 `expiresIn`，`pageNum`、`pageSize` 为数字；用户写入支持可选 `Idempotency-Key` 请求头，不能自动重放；路径参数编码后替换。错误和网络异常先按 `unknown` 收窄。
- `main.ts` 组装并注入获取令牌、会话失效和错误通知回调；请求层不得导入 store、router、页面或入口。仅对受保护的目标 API 注入 `Authorization: Bearer …`；登录不带旧令牌。按 HTTP 状态和业务码判定成功再解包，失败保留状态、业务码、消息和 `traceId`，无响应单独处理。不记录口令或令牌。
- Vitest 验证：同一会话并发 401 只清理、提示、跳转一次，各请求均失败；旧会话迟到的响应不影响新会话。登录 401 留在表单交给调用方处理；403 保留会话、提示无权及可用的 `traceId`，不重试。覆盖成功解包、业务失败和断网。

## 导航与操作权限

1. 静态公共路由先可用。未登录访问受保护地址转登录，只接受站内安全回跳。已登录首次导航合并并发初始化，调用 `/api/v1/auth/me` 和 `/api/v1/auth/menus`；失败不开放页面。
2. 只将菜单 `routeName` 映射到本地白名单中的固定路径和懒加载组件（核对 `SystemUser` → `/system/user`）。未知项拒绝、重复项去重，不能用服务端字段拼 import 或 URL。动态注册后重新匹配深链一次，空菜单、无权和未知路径有确定落点，不循环跳转。
3. 按钮按 `me.permissions` 精确匹配、默认拒绝且随状态更新；用 `me.roles.includes('admin')` 辅助判断角色授予资格，不按用户名推断；菜单不能代替操作权限。退出调用 `/api/v1/auth/logout`，即使失败也清本地并报告失败；退出、失效、换号均移除动态路由，清空身份、菜单、权限、令牌和初始化状态，丢弃旧异步结果。用 Vitest 覆盖上述守卫分支、刷新策略、换号无残留及权限变化。

## 必过门禁与反例

`verify` 必须串行覆盖 `vue-tsc --noEmit`（含模板）、ESLint 10 Flat Config（`--max-warnings 0`）、Knip、`api:check`；补充依赖图随 lint 执行。检查实际应用项目而非空引用配置。每项反例由 `npm run test:checks` 在隔离副本中用正式配置执行，断言预期规则或诊断及非零退出；配合法样例，防止配置损坏也算通过。

| 检查 | 必须拦截的样例 |
| --- | --- |
| Vue 模板、契约类型 | 模板访问不存在字段；错误路径、方法、漏必填参数、多余 query、错误 body、把字符串 ID 当数字、错误响应赋值 |
| `typescript-eslint` 类型感知规则，覆盖 `.ts` 与 `.vue` 脚本 | 显式及隐式 `any`，不安全赋值、参数、成员访问、调用、返回和断言；`@ts-ignore`、`@ts-nocheck`、无依据的 `@ts-expect-error` 和行内禁用绕过 |
| `eslint-plugin-boundaries` | 限定入口组装，router 可装载布局和页面，页面可用公共组件、store、api，store 可用 api，api 可用请求工具与生成类型；公共组件、工具不得反向引用业务。拦截 store 引 router、api 引 store、页面跨目录引用另一页私有组件或 hooks；别名、相对路径均测 |
| `no-restricted-imports` 加语法和全局访问限制 | 仅 `src/utils/request.ts` 可导入 axios；其他文件直接、子路径、转导出、动态导入或 require 绕过均失败；禁止 `fetch`、`window/globalThis.fetch`、XHR、其他 HTTP 客户端旁路 |
| `import/no-cycle` 加补充依赖图 | 对齐 Vite、TS 与 ESLint 的 `@/` 别名及 `.vue`、`.ts` 解析；补查脚本块、重导出、懒加载等漏边。构造跨 Vue/TS、别名和动态导入的环，输出环路径，解析失败不能静默丢边 |
| Knip、契约漂移 | 未使用文件、导出、依赖及未声明依赖；生成物被改动或缺失。配置真实入口和测试，不整目录豁免应用代码 |

## 交付实测

- Node 24.24.0、npm 11.21.3，锁文件安装成功。Vue 3.5.48、Vite 8.4.4、Pinia 4.1.1、Vue Router 5.7.6、Element Plus 2.14.10、ESLint 10.17.0、Knip 6.57.0。`eslint-plugin-import` 2.32.0 的 peer 范围只到 ESLint 9，采用支持 10 的 `eslint-plugin-import-x` 4.20.4，规则仍注册为 `import/no-cycle`。`openapi-typescript` 7.13.0 要求 TS 5.x，使用 5.9.3。未使用强制安装或关闭规则。Element Plus 按组件导入，补齐 Web Bluetooth 与 Temporal 的类型依赖，不跳过声明检查。
- `npm ci`、`npm run verify`、`npm run test:checks`、`npm run test:unit`、`npm run build` 成功。33 项 Vitest 通过。反例先验证正常副本，再核对 59 个拒绝条件：类型与模板 12、ESLint 37 加行内禁用 1、依赖图 2、Knip 4、契约 3。`npm ci` 对可选依赖 `fsevents` 的安装脚本给出未授权提示，没有批准额外脚本，安装和测试成功。
- 后端普通 `clean verify -Dit.services=local` 在专用 MySQL / Redis 上 61 项通过，契约与 Batch 3 快照字节一致。Docker 不可用，本次未运行 Testcontainers。浏览器分别通过 Vite 和本地临时 Nginx 1.31.7 访问 `/system/user`，均转到 `/login?redirect=/system/user`；点击「检查服务连接」，真实 JAR 的 `/api/v1/health` 返回 200，页面显示「服务连接正常」，无控制台错误。构建产物未发现开发代理地址或所查密钥配置名。未部署到外部服务器。
- 实际登录、业务表单、操作按钮及完整 Playwright 验收属 Batch 5。当前的会话与按钮权限通过 `useSessionStore().can(code)`、路由和传输边界单测验证，不能以登录壳的健康检查代替真实登录。

## 本地验收与暂停

使用上述 Node/npm 版本，在仓库根目录执行：

```bash
cd frontend
npm ci
npm run verify
npm run test:checks
npm run test:unit
npm run build
npm run dev
```

前五条 npm 命令不要求启动后端。联调时另开终端按 [Batch 2](batch-2.md) 启动后端，访问 <http://127.0.0.1:5173/system/user>。核对上述跳转和健康检查结果，按 Ctrl+C 停止开发服务。

生产由 Nginx 托管 `dist/`。以下片段放入已有 HTTPS `server` 块，`root` 指向部署后的 `dist/`。`proxy_pass` 不带尾斜杠，以保留 `/api/v1`；本地实测使用回环地址和临时端口，不改系统配置。

```nginx
location /api/ { proxy_pass http://127.0.0.1:8080; }
location / { try_files $uri $uri/ /index.html; }
```

交付实际新增、修改、删除文件清单，环境版本、实测命令和结果、失败或未跑项、用户可复现步骤和预期、剩余决策。失败先修复重跑；环境阻塞明确报告，不宣称通过。**本批暂停点已由用户确认通过，可进入 Batch 5。**
