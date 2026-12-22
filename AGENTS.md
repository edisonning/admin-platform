# Admin Platform

- 续接批次或交付前读 [开发入口](docs/development/README.md) 和当前批次。用户明确验收后才能进入下一批；不代为合并、发布或更改仓库设置。
- 收到实现、修复或文档修改任务，动手前按 [AI 日常开发流程](docs/development/github-ci.md#ai-日常开发流程) 执行，无需用户重复提醒。默认在任务分支开发并本地验证；在明确授权范围内提交、推送任务分支、创建或更新 PR，跟踪当前提交的 CI，修复后复验。仅在确认已合并后同步 `main` 并安全清理本地任务分支。纯咨询和只读审查不触发写操作。
- 不在 `main` 上开发或直推。治理、认证授权、数据库或可能弱化测试的改动先单独确认，走人工审查；不拆分、改名或手动开启自动合并来规避审查。普通 PR 仅由用户启用的 GitHub 工作流自动合并。
- 改 Java、SQL、迁移、认证或审计：按 [后端指南](backend/AGENTS.md)。改页面、浏览器会话、客户端或前端检查：按 [前端指南](frontend/AGENTS.md)。跨端语义见 [术语](GLOSSARY.md) 和 [ADR](docs/adr/)。
- 修改 HTTP 契约：先用后端测试确认行为。经确认后在 `backend/` 运行 `./mvnw clean verify -Popenapi-export`，核对 [契约](contracts/openapi.json) 差异，再运行普通 `./mvnw clean verify`；在 `frontend/` 执行 `npm run api:generate`、`npm run verify`。契约、两份生成物和调用方一起交付，验收时不覆盖快照。
- 最终验收：在根目录运行 `bash scripts/verify-all.sh`，使用 Docker。显式本机隔离选项、失败清理和 CI 见 [全栈验收](docs/development/batch-5.md)。只使用一次性实例；不得接入开发卷或业务库。报告实际命令、结果及未验证项，禁止通过跳过测试或削弱门禁获得绿灯。
