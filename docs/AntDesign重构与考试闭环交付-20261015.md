# Ant Design 重构与考试闭环交付

日期：2026-10-15。分支：`dev`。

## 交付范围

用户确认“三端统一为简洁的 Ant Design 风格”。管理员、教师、学生端共用 Ant Design 6 的中文语言包、浅色主题、蓝色主色、控件尺寸和基础组件。保留 Next.js 16 App Router、React 19、BFF 与既有身份体系。

- `AntdRegistry` 负责服务端样式注入；`ConfigProvider`、`App` 负责主题与组件上下文。
- 三端侧栏使用统一的 `Layout.Sider` / `Menu`，支持当前路由选中、分组、折叠、窄屏图标导航。
- 按钮、输入、卡片、标签、头像、分隔线、菜单、抽屉迁移到 Ant Design；旧页面通过 `components/ui` 适配层保留业务调用。35 处旧下拉框与多行文本框迁移为 Ant Design 控件，旧 FormData 字段继续使用 name 提交。
- 申请创建、管理审批、教师考试页面直接使用 `Form` / `Table` / `Drawer`，学生考试使用 `Radio` / `Checkbox`。审批分页、筛选、409 冲突刷新及故障重试保留。
- Base UI、shadcn、class-variance-authority 依赖及 shadcn 配置移除；Tailwind 保留用于布局。系统字体替代 Google Fonts，生产构建不再需要下载字体。
- 旧业务页仍存在 HTML 表格、原生表单结构与部分定制布局；本轮完成统一底层和重点业务页迁移，不宣称所有页面已逐个重写为 Ant Design Table/Form。

## 设计参考与许可边界

实际浏览了 React Bits、Aceternity UI、Uiverse.io，并选择以下参考方向：

- [React Bits Animated Content](https://reactbits.dev/animations/animated-content)：轻量页面入场；本项目自写 160ms CSS，沿用减少动态效果的系统偏好支持。
- [Aceternity Sidebar](https://ui.aceternity.com/components/sidebar)：折叠导航与响应式信息层级；实际由 Ant Design Sider/Menu 实现。
- [Uiverse Buttons](https://uiverse.io/buttons)：对照按钮交互状态；实际使用 Ant Design 的禁用、加载与焦点样式。
- Ant Design 官方 [Next.js 接入](https://ant.design/docs/react/use-with-next/)、[主题定制](https://ant.design/docs/react/customize-theme/) 与 [App 上下文](https://ant.design/components/app/) 用于实现核对。

参考站点没有复制源码、模板或图片，没有增加第三方动画运行时；无需把参考网站的组件许可声明混入仓库。所用 Ant Design 保留 npm 包自带许可。

## 考试业务

承接此前“继续完成关键业务代码”任务，在原学生只读考试列表上新增：

1. 教师对本人课程创建试卷，随卷编辑六类题目，保存草稿、核对并发布；发布后不可修改。仅创建者可管理，课程归属在后端再次校验。
2. 学生凭有效班级/课程关系获取已发布考试，开考前不返回题目。首次开考时间由 PostgreSQL 提供，V28 保存尝试记录；重复开始不重置截止时间。
3. 截止为 `min(首次开考 + 时长, 考试结束)`；交卷校验时间窗、归属、重复题号及未知题号，重复/并发交卷仅允许一次成功。
4. 单选、多选、判断、填空按确定性规则判分；多选完全匹配，填空按顺序去首尾空格后精确匹配。主观题/编程题保留待评分，此类试卷总分为空。
5. 学生刷新可查询本人结果，教师可查询交卷学生和成绩。学生响应始终不含参考答案，BFF 剥离自报身份、状态、总分和答案分数。

新增 7 个后端端点与 6 个 BFF route 文件，数据库迁移 `V28__exam_attempts.sql`；下一可用版本 V29。迁移不包含演示数据。开始/提交使用考试行锁保障原子性，同一考试的提交会串行化；大规模并发容量尚未压测。

未交付：独立题库、人工评阅 UI、编程执行器、重考、及格线、自动交卷、未提交答案保存及监考。界面明确提示刷新丢失未提交答案，不能据此宣称正式高并发考试平台验收完成。

## 停止模拟成绩写入

删除作业按长度计算分数的 Mock。自动评分与创建评分任务完成权限检查后返回 503，不写成绩、不写任务、不产生学习事件。前端入口置灰，人工评分保留。BFF 按既有规则把后端 5xx 映射为 502。历史成绩没有批量清洗，接手方需要识别历史 Mock 来源。

## 收尾检查：账户菜单、角色抽屉与最终截图

最后一轮针对顶栏账户菜单与角色切换抽屉做了真实浏览器验收，并产出三端截图。

- **账户菜单**：顶栏头像按钮展开 Ant Design `Dropdown`，菜单项透出 `menuitem` 角色、可展开可点击。适配层 `components/ui/dropdown-menu.tsx` 把原业务调用映射到 `Dropdown.menu.items`，收起由 Ant Design 负责。
- **角色抽屉**：`components/ui/sheet.tsx` 以 Ant Design `Drawer` 实现 `SheetContent`，`SheetTitle` 的 `id` 经 `aria-labelledby` 关联到抽屉面板，当前身份卡与角色列表正常渲染。
- **修复：Esc 不能一次关闭抽屉（本轮新发现的产品缺陷）**。Ant Design 的 Esc 关闭依赖 `@rc-component/portal` 的全局浮层栈，且只让「栈顶」那一个响应。从账户下拉菜单点开抽屉时，下拉弹层在离场动画期间仍留在栈里，紧随其后的第一次 Esc 会被这个「已在关闭」的下拉吃掉，抽屉纹丝不动。实测现象：第一次按键无效、约 0.7 秒后第二次按键才关闭。
  修复落在 `components/ui/sheet.tsx`：抽屉打开期间在 `document` 上补一次 Esc 兜底关闭（`document` 冒泡早于 `window`，故先于 Ant Design 自身处理）。若确有内层浮层处于打开态则让内层先关，判据是 Ant Design 给已关闭浮层打的 `pointer-events: none` 标记，以此区分「真的打开」与「正在离场」。
  该缺陷以变异测试固定：不修复时浏览器脚本必然超时失败，修复后单次 Esc 即关闭。
- **最终截图**：申请列表与审批、教师考试、学生考试、账户菜单、三端窄屏共 8 张，输出到 `D:/lqedu-test/_e2e-antd-20261015/`（本机路径，未入库）。

## 验证

- 后端 `mvn verify`：396 常规测试 + 134 嵌入式 PostgreSQL 集成测试通过，0 失败、0 跳过。常规数量比上一批少 1，是删除旧 Mock 算分测试；新增考试集成测试 8 项。
- 前端：15 文件、129 测试通过；TypeScript（`tsc --noEmit`）、ESLint、正常 Turbopack 生产构建通过，无字体 mock 或特殊网络设置。以上四项在前述 Esc 修复后重跑，均绿。
- 生产 Next.js + 隔离 HTTP fixture 的浏览器脚本覆盖：申请创建→审批→学生结果、403 权限拒绝、409 冲突、错误重试；教师建卷→发布→学生开始→交卷→刷新结果→教师查询；账户菜单展开、角色抽屉「Esc 关闭」；三端 390×844 窄屏无页面横向溢出；浏览器异常为 0。fixture 不替代真实后端验收，后端规则由数据库集成测试覆盖。
- 脚本：`lqedu-frontend/scripts/application-browser-smoke.mjs`；通过 `PLAYWRIGHT_MODULE` 和 `BROWSER_EXECUTABLE` 使用外置 Playwright / Edge，截图可用 `SMOKE_SCREENSHOT_DIR` 输出。
- `git diff --check` 通过。未连接生产数据库、未部署服务。

## 剩余风险

项目仍未整体完工，10 月 13 日自检报告是变更前的历史快照，本报告更新其中考试写流程和 Mock 成绩两项结论。实验容器、真实模型、外部算力与评分服务等仍按对接规格书处理。

本轮删除旧 UI 依赖后，`npm audit` 仍报告 14 项（2 moderate、10 high、2 critical），涉及现有 Next.js、sm-crypto 和工具链依赖。此次未进行 Next.js/密码学库升级，不能将构建与功能测试通过解释为依赖安全认证；部署前应单独完成依赖升级与登录加密回归。
