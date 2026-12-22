# Admin Platform

- 续接批次或交付前读 [开发入口](docs/development/README.md) 和当前批次。用户明确验收后才能进入下一批；不代为合并、发布或更改仓库设置。
- 提交前看 [GitHub 门禁](docs/development/github-ci.md)。初始化后只用功能分支提 PR，不直推 `main`。自动合并仅由用户启用的 GitHub 工作流执行；治理、认证授权、数据库或弱化测试的变更须事先单独确认，不能通过拆分、改名或手动启用自动合并规避审查。
- 改 Java、SQL、迁移、认证或审计：按 [后端指南](backend/AGENTS.md)。改页面、浏览器会话、客户端或前端检查：按 [前端指南](frontend/AGENTS.md)。跨端语义见 [术语](GLOSSARY.md) 和 [ADR](docs/adr/)。
- 修改 HTTP 契约：先用后端测试确认行为。经确认后在 `backend/` 运行 `./mvnw clean verify -Popenapi-export`，核对 [契约](contracts/openapi.json) 差异，再运行普通 `./mvnw clean verify`；在 `frontend/` 执行 `npm run api:generate`、`npm run verify`。契约、两份生成物和调用方一起交付，验收时不覆盖快照。
- 最终验收：在根目录运行 `bash scripts/verify-all.sh`，使用 Docker。显式本机隔离选项、失败清理和 CI 见 [全栈验收](docs/development/batch-5.md)。只使用一次性实例；不得接入开发卷或业务库。报告实际命令、结果及未验证项，禁止通过跳过测试或削弱门禁获得绿灯。
