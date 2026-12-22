# GitHub Free 公开仓库：CI 与自动合并

## 目标与边界

1. 个人开发者在 `edisonning/admin-platform` 提交普通业务 PR 后，GitHub 等 `verify-all` 成功再 Squash，不需要手工点击合并。
2. 仓库所有者保留治理、安全、数据、既有测试等变更的人工决策权。**未识别的改动默认人工处理**，不把 CI 通过当成业务验收或发布授权。
3. 外部贡献者可以运行只读 CI，但其 PR 不进入自动合并。写权限任务只读取默认分支上的策略和 GitHub API 元数据，不执行 PR 代码、不下载 PR 制品。

## 验收场景

- 给定本人从本仓库提交的普通页面 PR，当完整检查通过、main 受保护且提交仍匹配时，只对该提交请求一次 squash。
- 当 PR 包含治理文件、修改已有测试、迁移、认证授权核心或未知路径时，即使 CI 通过也不自动合并。普通变更和敏感变更混合提交同样处理。
- 当 PR 来自 fork、非本人、草稿、已关闭、检查被跳过或提交发生变化时，不发合并请求。GitHub 拒绝合并时报告失败，不重试绕过。

本地运行 `python3 -B scripts/test_auto_merge.py`，用模拟 GitHub API 验证是否调用合并接口、目标 SHA 与方法，不产生真实写入。远端用独立 PR 验证仓库规则和权限。不涉及生产部署或改变现有业务验收范围。

## 仓库所有者首次操作

1. 确认 `gh api user --jq .login` 为 `edisonning`，检查首次提交的文件和作者邮箱。以下命令会把 `main` 历史及文件向所有人公开；仅在已有本地提交、尚无远端时执行：

   ```bash
   gh repo create edisonning/admin-platform --public --source=. --remote=origin --push
   gh run list --workflow verify-all.yml
   ```

2. 在 Actions 查看首次 `Full-stack verification`。先解决失败，确认 `verify-all` 成功。Settings → General → Pull Requests：允许 Squash，开启自动删除分支。**无需启用原生 Allow auto-merge**，不要手工对 PR 排队；这里由独立工作流在成功后按 SHA 请求合并。
3. Settings → Rules → Rulesets → New branch ruleset：设为 Active，目标 `main`，Bypass list 留空。开启 Restrict deletions、Block force pushes、Require a pull request before merging（审批 0）、Require status checks to pass（选择 GitHub Actions 的 `verify-all`）及 Require branches to be up to date before merging。不要把合并工作流设为必过项。本策略查询 Rulesets，而不是旧式 Branch protection。
4. 最后在 Settings → Secrets and variables → Actions → Variables 添加仓库变量 `BUSINESS_AUTO_MERGE=true`。默认关闭；删除变量或设为 `false` 可暂停后续自动合并，另行取消正在执行的合并任务。无需 PAT 或个人密钥。
5. 从最新 `main` 创建一个仅含普通页面改动的 PR，预期 CI 成功后自动 Squash；再用文档改动 PR 确认仍待人工。查看 Actions → Full-stack verification → Summary（`merge-business`） 区分已合并和人工处理。`GITHUB_TOKEN` 完成的合并通常不会重新触发 push 工作流，不能用缺少第二轮 CI 判断合并失败。

## 日常边界

- [策略](../../scripts/auto_merge.py)仅放行指定前端业务路径、非 system 模块的指定 Java 分层和新增的指定测试文件。既有测试修改、重命名、删除、混合改动、超过 300 个文件及其他未知路径一律人工。对新模块扩展白名单也要人工确认。
- 路径不能识别业务语义。涉及授权、数据破坏或门禁的改动，即便位于普通页面中，也要先保持 Draft，交由本人审查；不要让代理持有管理员凭据。要让白名单内的 PR 仍由本人处理，在 Draft 阶段创建并添加 `manual-review` 标签后再转为 Ready，保持标签直到人工合并。已发出的合并请求不能靠补标签撤回。
- `main` 前进后更新分支，重新等待检查。工作流缺失 PR 关联、读取规则失败或 GitHub 拒绝合并时，检查运行日志和分支状态，不授予绕过权限。只有 [只读验收](../../.github/workflows/verify-all.yml) 执行 PR 代码；[写权限任务](../../.github/workflows/auto-merge.yml)使用独立运行器，只检出 PR 基准提交的策略脚本。工作流定义本身仍可被有写权限的账号改动；不要把有权修改工作流的凭据交给不受信任的代理。
