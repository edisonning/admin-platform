# 前端把 Vue 模板纳入必过检查

采用 Vue 3、Pinia 和 Element Plus，使用 ESLint 10 Flat Config 执行分层规则。普通 TypeScript 编译检查不覆盖 Vue 单文件组件模板，因此类型门禁还要覆盖模板；规则升级须用违规样例验证，不能以关闭规则换取通过。