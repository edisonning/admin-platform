# 前端开发

在 `frontend/` 执行 npm 命令。环境和门禁见 [Batch 4](../docs/development/batch-4.md)，当前真实登录和用户场景见 [Batch 5](../docs/development/batch-5.md)。

- 新增或修改业务控件按 [ADR 0007](../docs/adr/0007-ui-components.md) 使用 Element Plus，按需导入组件和[样式](src/main.ts)，主题优先用 `--el-*` 变量。列表、筛选、分页参考[用户管理](src/views/system/user/index.vue)，表单弹窗参考 [UserDialog](src/views/system/user/UserDialog.vue)。不要手写仿制控件；官方组件无法满足时，先说明原因并取得人工确认。
- 页面放 `src/views/`，私有组件和 hooks 放本页目录；跨页复用先提取到公共层。页面可以使用 store、api；store 不依赖路由或页面，api 不依赖 store，公共组件和工具不依赖业务。路由白名单在 `src/router/`，全局回调在 `src/main.ts` 注入。分层、循环依赖和路径解析由 `eslint.config.mjs` 检查。类型引用用顶层 `import type`，不用内联 `import('…').T`，后者无法被查环规则识别。
- `scripts/check-sources.mjs` 检查整个 `src/`，包括未引用文件。应用脚本只用 `.ts` 和 `.vue`，Vue 脚本须内联并声明 `lang="ts"`。Vue 模板中禁止 `import()`，懒加载放在 TypeScript 脚本里并使用字面量路径，让分层与循环检查能识别依赖。
- 参照 `src/api/system/user.ts` 从生成类型推导参数，`request` 解包数据。只有 `src/utils/request.ts` 可使用 Axios；不绕过请求层，不复制 DTO、不指定宽松响应类型。ID、角色 ID、总数都是字符串；写请求使用独立幂等键，不自动重放。契约漂移按[根指南](../AGENTS.md)定位，不能手改生成物。
- API 包装函数直接用生成类型声明参数。变量和展开对象可能含额外属性，发送时只选取契约声明的字段，不透传整个对象。契约增加可选字段时同步核对包装函数和 HTTP 传输测试。
- 登录、失效和回跳复用会话 store 与守卫，见 [ADR 0006](../docs/adr/0006-browser-session-and-proxy.md)。菜单控制入口，操作按 `session.can` 精确判断；角色授权和本人保护见 [ADR 0005](../docs/adr/0005-user-lifecycle.md)。
- 先用 DOM 行为和 HTTP 边界写失败测试。`npm run test:unit -- tests/users.test.ts` 可单测单页。提交前执行 `npm run verify`、`npm run test:unit`、`npm run build`；门禁或依赖改动再跑 `npm run test:checks`，检查具体失败诊断，不能关闭规则、删测试或强制安装。
- E2E 只从根目录的隔离脚本启动。排障按阶段查进程就绪、代理和 TraceId；预期负例逐操作核对，不全局忽略 4xx 或控制台错误。不记录令牌、密码或上传原始浏览器录制。清理只针对本次运行标识。
