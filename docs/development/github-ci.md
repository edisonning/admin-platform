# GitHub Free 公开仓库：CI 与自动合并

## 目标与边界

1. 个人开发者在 `edisonning/admin-platform` 提交普通业务 PR 后，GitHub 等 `verify-all` 成功再 Squash，不需要手工点击合并。
2. 仓库所有者保留治理、安全、数据、既有测试等变更的人工决策权。**未识别的改动默认人工处理**，不把 CI 通过当成业务验收或发布授权。
3. 外部贡献者可以运行只读 CI，但其 PR 不进入自动合并。写权限任务只读取默认分支上的策略和 GitHub API 元数据，不执行 PR 代码、不下载 PR 制品。

## AI 日常开发流程

1. **开始任务**：先看 `git status -sb`、当前分支和关联 PR，核对 `origin` 指向本仓库，再 `git fetch origin main`。同一任务续用原分支和 PR；新任务从 `origin/main` 创建独立分支，如 `git switch --no-track -c fix/user-search origin/main`。有无关改动、分支归属不明或本地历史分叉时先停下说明，不覆盖、暂存或重置用户工作。
2. **确定审查方式**：按下方[日常边界](#日常边界)检查整个变更，不能只看最后一次提交。触及治理、认证授权、数据库或可能弱化测试的内容，先说明影响并取得单独确认。范围变化时重新判断；不要把敏感提交推到可能正在自动合并的 Ready PR。
3. **本地验证与提交**：按前后端指南运行相关检查，最终执行 `bash scripts/verify-all.sh`。失败先定位原因；Docker 不可用时明确记录阻塞，不能把局部通过当全栈通过。仅在获准由远端 Docker 验收时继续送检。逐项暂存本任务文件，检查 `git diff --cached` 和 `git diff --cached --check`，排除凭据、无关改动和私人邮箱。按任务授权提交，使用已核实的 GitHub noreply 身份，不改全局配置。
4. **送检**：推送分支和创建 PR 会公开代码。已有明确授权就直接执行，不重复询问；授权不覆盖下一步时停在该步骤前，报告分支、检查结果和待执行操作。只推本任务分支，不强推。用 `gh pr list --head <分支> --base main` 查重；无现有 PR 时用 `gh pr create --base main --head <分支>`，写明改动、风险、验证及未验证项。普通 PR 提交即可能自动合并；人工审查或暂不允许合并时加 `--draft`，不自行转 Ready。
5. **跟踪到结果**：用 `gh pr checks <编号> --watch` 跟踪检查，核对 PR 的 `headRefOid` 与本轮 SHA 一致、`verify-all` 实际成功。失败时查对应运行的 `gh run view <运行号> --log-failed`，在原分支修复、复验、推送并重新跟踪。不要靠重复重跑或放宽门禁解决失败。遇到权限、冲突、外部依赖或需要扩大范围时报告阻塞。会话中断不会由 Actions 唤醒；恢复时先查 PR 和最新运行，不重复提单。
6. **收尾**：用 `gh pr view <编号> --json state,headRefOid,mergeCommit,url` 确认实际状态。待人工、关闭未合并或仍在运行时保留分支，交付 PR 链接和下一步；CI 绿灯不等于合并。只有 `MERGED`、PR 头与本地任务分支尖端一致、工作区干净且仍在该任务分支时，才 `git fetch --prune origin`，确认合并提交在 `origin/main` 历史中，`git switch main` 后 `git merge --ff-only origin/main`。只用 `git branch -d <本次分支>` 清理；Squash 导致安全删除被拒时保留并说明，不用 `-D`。报告合并提交、同步与清理结果，不代为发布或推进下一批。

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
