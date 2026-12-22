# Batch 2 · 数据库、登录与缓存

本地验收规格 · 原始标签：`ready-for-agent`

## 问题与方案

在 Web 契约上接入可重复迁移的 MySQL、可撤销的 Redis 登录会话与服务端授权，用真实依赖验证数据和权限变化，不依赖前端隐藏入口。

## 用户故事与验收场景

1. 作为维护者，我要可重复建库：Given 空库，When 启动并再次迁移，Then 七张业务表存在，历史迁移校验通过且无重复写入。
2. 作为开发者，我要安全初始化：Given 仅开发环境提供密码，When 首次启动，Then 创建管理员，再启动不覆盖；生产不预置账号。
3. 作为用户，我要单端登录：Given 有效账号，When 登录两次，Then 获得不同令牌，旧令牌返回 401，新令牌可查询身份。
4. 作为用户，我要保护凭据：Given 错误密码、未知或禁用账号，When 登录，Then 返回统一 401，不泄露账号状态或密码。
5. 作为用户，我要退出登录：Given 已登录，When 退出，Then 原令牌不可复用。
6. 作为管理员，我要及时撤权：Given 有效令牌，When 角色权限变化或账号禁用，Then 下一请求即按新权限处理或撤销会话。
7. 作为客户端，我要可靠鉴权：Given 受保护资源，When 缺令牌或缺操作权限，Then 分别返回 401/403，带追踪标识；合法预检不要求登录。
8. 作为客户端，我要按角色获得菜单：Given 多个授权来源，When 请求菜单，Then 只返回已授权的去重入口。
9. 作为业务开发者，我要统一缓存访问：Given 有限有效期，When 写入、读取、删除或过期，Then 读取结果符合缓存生命周期。

## 决策与测试

遵循 ADR 0001、0002、0004。沿用完整上下文 MockMvc 检验 HTTP、权限与契约；在公开缓存接口、Flyway 和 MP 运行边界补充验证。默认 Testcontainers，缺 Docker 不静默跳过；本轮按用户选择使用临时独立 MySQL 与 Redis 复核相同测试。认证只读 Bearer 请求头，不发行 Cookie。登录、退出、本人信息和菜单以外的业务接口不在本批范围。

## 本地验收

从本批开始，完整构建需要真实 MySQL 和 Redis。默认测试通过 Testcontainers 自动创建独立实例，不使用下方 Compose 的数据卷。运行前确保 Docker 引擎可用、磁盘有充足可用空间。首次拉取镜像可能较慢。

使用 Colima 默认实例时，可在同一终端执行：

```bash
colima start --profile default
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
docker info
```

在仓库根目录执行：

```bash
cd backend
./mvnw clean verify
./mvnw verify -Popenapi-export
cd ..
```

两次构建都应通过，契约不应变化。只有主动修改接口时才需要重新导出。没有 Docker 不会跳过测试。可显式选择 `-Dit.services=local` 运行同一套测试，但仅限全新、隔离且可丢弃的回环实例。环境变量 `IT_MYSQL_PORT`、`IT_REDIS_PORT`、`IT_PASSWORD` 必填，用户 `admin_test` 与测试 Redis 使用同一临时密码。该模式会写入、删除测试数据，不能用于共享库、开发库或生产库。

自 Batch 6.5 起，后端验收使用同一临时 MySQL 实例内的三个独立空库。常规测试使用 `admin_platform_test`，历史版本升级测试独占 `admin_platform_upgrade`，初始化与重启测试独占 `admin_platform_bootstrap`。测试用户只需这三个库的权限。优先在仓库根目录执行 `python3 -B scripts/isolated.py backend --local`，由脚本创建和销毁本轮服务、库与凭据。默认 Docker 路径由 Testcontainers 完成初始化。

## 开发环境启动

先在当前终端设置 `ADMIN_DB_PASSWORD`、`ADMIN_REDIS_PASSWORD` 和 `ADMIN_BOOTSTRAP_PASSWORD`。不要把密码写进源码、命令参数或提交到仓库。在 macOS 默认 zsh 中可用以下命令隐藏输入：

```bash
read -rs 'ADMIN_DB_PASSWORD?MySQL 应用密码: '; echo
read -rs 'ADMIN_REDIS_PASSWORD?Redis 密码: '; echo
read -rs 'ADMIN_BOOTSTRAP_PASSWORD?首个管理员密码: '; echo
export ADMIN_DB_PASSWORD ADMIN_REDIS_PASSWORD ADMIN_BOOTSTRAP_PASSWORD
docker-compose -f infra/compose.yaml up -d --wait
java -jar backend/boot/target/admin-platform.jar --spring.profiles.active=dev
```

使用 Compose 插件的环境将 `docker-compose` 换成 `docker compose`。MySQL 和 Redis 只监听宿主机回环接口，默认端口 13306、16379。已有 MySQL 数据卷沿用初始化时的密码，修改环境变量不会重置。停止容器使用 `docker-compose -f infra/compose.yaml down`，不加 `-v`。

只有 dev 且非 prod、用户表为空并提供密码时，才创建账号 `admin`。初始密码至少 12 个字符、UTF-8 最多 72 字节。创建成功后可取消 `ADMIN_BOOTSTRAP_PASSWORD`，重复启动不会改密。生产默认关闭文档且无预置账号，需要设置 `ADMIN_DB_URL`、`ADMIN_DB_USER`、`ADMIN_DB_PASSWORD`、`ADMIN_REDIS_HOST`、`ADMIN_REDIS_PASSWORD`，可选 `ADMIN_REDIS_PORT`（默认 6379）。

在 <http://localhost:8080/doc.html> 验证以下接口。令牌只能通过 `Authorization: Bearer <token>` 传递，不要放在 URL、Cookie 或日志中。

| 方法 | 路径 | 期望 |
| --- | --- | --- |
| POST | `/api/v1/auth/login` | 提交 username、password，获得 token 和字符串 expiresIn |
| GET | `/api/v1/auth/me` | 返回字符串 id、用户名、昵称、操作权限，不含密码哈希 |
| GET | `/api/v1/auth/menus` | 返回按授权去重排序的菜单，routeName 对应前端白名单 |
| POST | `/api/v1/auth/logout` | 当前令牌失效，后续访问返回 401 |

重复登录应让旧令牌失效；错误密码不能替换已有会话。未登录 401、操作权限不足 403，均携带 TraceId。权限检查使用测试专用接口验真，不对外暴露测试端点。禁用由内部服务执行，管理 API 留到 Batch 3。

## 范围外

用户管理 CRUD、审计 AOP、完整 ArchUnit 及前端工程。
