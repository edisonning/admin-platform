# 单仓维护契约，后端分开编译、单体部署

前后端放在同一仓库的 `backend/` 与 `frontend/`，让接口变更和调用方修订可以在同一次合并中审查。后端采用 JDK 21 与 Spring Boot 4.x，按 `common`、`framework`、`modules`、`boot` 四个 Maven 子模块编译，只由 `boot` 组装一个应用。相比只按包分层，这让底座无法直接引用业务实现；同一编译单元内的业务边界仍由 ArchUnit 守护。

`framework` 定义查询身份、写入操作日志所需的接口，`modules/system` 提供实现。接口签名不出现业务实体，`boot` 不承载业务逻辑。