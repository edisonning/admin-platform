# 业务控件统一使用 Element Plus

只安装组件库、测试页面行为，仍会让手写控件和官方组件并存，造成交互和主题不一致。业务页面（含登录页和页面私有组件）及公共组件使用 Element Plus 或基于它的项目组件，不用原生标签和 CSS 仿制已有控件。页面结构、侧栏导航、品牌插画可以自定义，主题优先使用 `--el-*` 变量。

## 选型

| 场景 | 组件 |
| --- | --- |
| 表单与输入 | `ElForm`、`ElFormItem`、`ElInput`（含多行）、`ElInputNumber` |
| 选择与切换 | `ElSelect`、`ElOption`、`ElDatePicker`、`ElRadio`、`ElCheckbox`、`ElSwitch` |
| 列表与状态 | `ElTable`、`ElTableColumn`、`ElPagination`、`ElTag`、`ElEmpty`、`ElLoading` |
| 操作与反馈 | `ElButton`、`ElDialog`、`ElDrawer`、`ElMessageBox`、`ElMessage`、`ElNotification` |
| 上传与树形数据 | `ElUpload`、`ElTree` |

## 检查与例外

[ESLint](../../frontend/eslint.config.mjs) 检查 `src/views/` 和 `src/components/` 下的 Vue 模板，拒绝原生 `form`、`input`、`textarea`、`select`、`button`、`table`、`dialog`。检查源码而非渲染后的 DOM，保留语义布局标签。分页仿制、运行时动态渲染和主题一致性仍需代码审查，不能靠改标签或移文件绕过规范。

官方组件不能满足特殊交互或无障碍需求时，先说明限制、替代方案和影响，取得人工确认。确需原生控件时，在 ESLint 配置中按具体文件和标签集中记录原因，保留其他检查，并补充允许与拒绝两类[门禁用例](../../frontend/tests/checks/run.mjs)。不允许行内豁免或整目录放行。
