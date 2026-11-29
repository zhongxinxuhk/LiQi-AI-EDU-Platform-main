# UI 重设计迁移指南 · 去AI 味 SaaS 化

> 对应设计稿：`LiQi-AI-EDU-Platform SaaS UI 重设计`（Ardot 文件 734678979505767）
> 新增文件：`lqedu-frontend/app/tokens.css`
> 生成时间：2026-10-09

---

## 一、为什么要改（先讲问题，不讲美学）

### 1.1 三个真实 Bug

| # | 问题 | 位置 | 后果 |
|---|---|---|---|
| **B1** | `console-main` 与 `student-main` **同时挂载**在同一个 `<main>` 上 | `app/admin/layout.tsx:31`、`app/teacher/layout.tsx:31` | 后者带暖黄底 `oklch(0.985 0.006 73)`，与控制台灰底冲突，且**三端底色不一致** |
| **B2** | `DM_Sans` 字体**不含中文字形** | `app/layout.tsx:9` | 中文全部回退到系统字体。项目精心选定的「品牌字体」对主要受众（中文用户）**从未真正生效** |
| **B3** | `DM Serif Display` 被挂载为 `--font-heading`，但全项目**无任何地方消费该变量** | `app/layout.tsx:15-19` | 一次无用的网络字体请求 + 潜在布局抖动 |

### 1.1.1 一处自我更正

初版文档曾记录「`.console-status-row` 使用但未定义」。**该结论错误**——它确实定义在 `app/globals.css:728-732`。误因是用带行首锚点的 `grep` 判断类是否定义，而该规则位于 `@layer utilities` 内部。已用 `awk` 追踪 `@layer` 上下文复核修正。

修正后的结论：18 个 `console-*` 类**全部有定义**，问题不是「样式丢失」，而是**样式本身过度装饰**。这直接改变了实施策略（见第三节）。

### 1.2 「不协调」的结构性根因

**四套设计系统同时存在并互相打架：**

| 系统 | 版本 | 冲突表现 |
|---|---|---|
| Tailwind CSS | v4 | 基础层 |
| shadcn/ui | 4.11.1 | 自带一套 radius / shadow token |
| **Ant Design** | **v6.4.5** | **自带 `border-radius: 6px`、`box-shadow`、栅格与色彩，与 shadcn token 直接冲突** |
| @base-ui/react | 1.6.0 | 第四套 primitives |

AntD 仅在 **5 个文件**中被引用，却通过 `@ant-design/nextjs-registry` + `antd/dist/reset.css` **全局注入**到每一个页面。这是「不协调」的第一根因——为了5 个页面牺牲了全部 40+ 页的视觉一致性。

### 1.3 「AI 味」的量化证据

对 `app/globals.css`（33 KB / 1085 行）的统计：

| 装饰手法 | 出现次数 | 判定 |
|---|---|---|
| `linear-gradient` | **42** | 过度使用。Linear / Stripe / Vercel 均为纯色 |
| `radial-gradient` | 6 | 同上 |
| `backdrop-filter` | **7** | 毛玻璃是 2023 年 AI 生成 UI 的最强标志 |
| `::before` / `::after` | **31** | 用于绘制网格纹理、噪点、径向光斑 |
| `mask-image` | 2 | 配合网格遮罩渐变，属装饰性图形手法 |
| 圆角档位 | **7 档**（18/16/14/13/12/10/6px） | 无规律，无法形成层级 |

另有 3 个 `--tsinghua-lilac*` 紫色变量（`globals.css:84-86`）与 `oklch(0.35 0.15 300)` 主色——**紫色 + 渐变 + 毛玻璃的组合，是当前 AI 生成 UI 最易识别的特征**。

---

## 二、改成什么

### 2.1 核心原则

1. **单一中性灰阶 + 1 个主色**，不做品牌紫
2. **层级靠 1px 描边与留白**，不靠阴影与渐变
3. **圆角只有 3 档**：6px（控件）/ 8px（卡片）/ 999px（头像·状态点）
4. **颜色只用于传达状态**，绝不用于装饰

### 2.2 Token 对照表

| 语义 | 新值 | 替代原值 |
|---|---|---|
| 主色 | `#111111` | `oklch(0.35 0.15 300)` 紫 |
| 画布 | `#F7F7F8` | 多层渐变叠加 |
| 卡片 | `#FFFFFF` + `1px #E4E4E7` | `backdrop-filter: blur(14px)` |
| 正文 | `#3C3C43` | — |
| 辅助文字 | `#86868B` | — |
| 正常 | `#ECFDF3` / 文字 `#04663A` / 点 `#12B76A` | `bg-emerald-500` 圆点 |
| 告警 | `#FFF7E8` / 文字 `#8A5200` / 点 `#F79009` | `bg-amber-500` 圆点 |
| 故障 | `#FEF2F2` / 文字 `#99231F` / 点 `#F04438` | `bg-red-500` 圆点 |
| 通知 | `#F2F7FC` / 文字 `#1B4E85` / 点 `#2E90FA` | `bg-sky-500` 圆点 |
| 阴影 | `0 1px 2px rgb(0 0 0/6%)`，仅浮层 | `0 16px 42px oklch(... / 7%)` |

---

## 三、实施策略：CSS 覆写，而非逐页改 TSX

初版计划是「逐页把 `.console-*` 改成 `.lq-*`」。**实际改用 CSS 覆写**——因为这 18 个类全部有定义，直接在 `tokens.css` 末尾重定义即可。

| 维度 | 逐页改 TSX | **CSS 覆写（已采用）** |
|---|---|---|
| 改动量 | 40+ 文件 | **1 个文件** |
| 破坏风险 | 高（40+ 页面） | **极低（不动 TSX）** |
| 生效范围 | 改过才生效 | **全部页面立即生效** |
| 回滚 | 逐页还原 | **删掉一段 CSS** |

### 3.1 层叠优先级验证（关键）

- 旧 `.console-*` 规则位于 `@layer utilities { }` 内
- `tokens.css` 的覆写规则**不在任何 layer 中**
- CSS 规范：**无 layer 的规则优先级高于任何 layer**

已用编译产物实测确认覆写生效：

```css
/* 编译后最终生效的规则 */
.console-sidebar { background: var(--lq-surface); box-shadow: none;
                   border-right: 1px solid var(--lq-border); }
.console-sidebar:before, .console-sidebar:after { display: none; }
```

### 3.2 已完成的改动

| 文件 | 改动 | 状态 |
|---|---|---|
| `app/tokens.css` | 新增。token 层 + `.lq-*` 组件类 + 深色模式 + AntD 对齐 + **`.console-*` 覆写段** | ✅ 已创建（900+ 行） |
| `app/layout.tsx` | 引入 `tokens.css`；`DM_Sans`→`Inter`（修 B2）；移除 `DM_Serif_Display`（修 B3） | ✅ 已修改 |
| `app/admin/layout.tsx` | 移除冲突的 `student-main`（修 B1） | ✅ 已修改 |
| `app/teacher/layout.tsx` | 移除冲突的 `student-main`（修 B1） | ✅ 已修改 |
| `app/admin/dashboard/page.tsx` | 修正 `console-status-row` 误用为卡片容器；告警→`lq-row`、资源→`lq-meter`、服务状态→标准 `<table>`；移除渐变 Sparkline、英文徽章、紫色 tone 映射 | ✅ 已修改 |
| 其余约 37 个页面 | **无需改动**，由 CSS 覆写自动生效 | ✅ 已覆盖 |

### 3.3 一个被修掉的语义 Bug

`admin/dashboard` 原代码把 `console-status-row`（语义为「带边框的小行」）当作**卡片容器**使用 12 次，三处面板（资源/告警/操作）都是。已改为：

- 告警、操作记录 → `lq-row`（无框列表行 + 底部分隔线）
- 资源占用 → `lq-meter`（标签 / 数值 / 进度条）
- 服务状态 → 标准 `<table>` + `lq-status` 状态点

### 3.5 突破性发现：3 个 CSS Module 是「影子设计系统」

全局 token **管不到 CSS Module**。项目内有 3 个 `.module.css` 自带私有变量与渐变：

| 文件 | 规模 | 问题 |
|---|---|---|
| `components/auth/university-login.module.css` | 1092 行 | 私有 `--login-accent: oklch(0.35 0.15 300)`（紫），被引用 **20+ 处** |
| `app/login/register/register.module.css` | — | 同构问题，6 处渐变 |
| `components/tools/tool-shell.module.css` | — | 无紫色，无需改 |

**关键点**：因为全文件都走 `var(--login-accent)`，**改这一个变量值即 neutralize 20+ 处紫色**。

同时发现并修掉的两处遗漏：
- `.roleSwitch button[data-active="true"]` 里的 `oklch(0.35 0.15 300 / 32%)` 带 **alpha 后缀**，第一版正则未覆盖 → 补正则 `oklch\(([\d.]+)\s+([\d.]+)\s+(2[89]\d|3[0-2]\d)\)` 后共替换 **34 处**
- 移除 `DM_Serif` 后，3 个 CSS 文件仍引用 `var(--font-dm-serif)` → 在 `tokens.css` 加**兼容别名**指向 Inter，避免回退 Georgia 造成风格分裂

保留的两处彩色是**语义色**，未动：`oklch(0.96 0.035 155)` 绿、`oklch(0.97 0.035 22)` 红。

### 3.6 验证状态

| 检查 | 结果 |
|---|---|
| `npx tsc --noEmit` | ✅ 通过 |
| `npx eslint`（4 个 TSX 改动文件） | ✅ 无告警 |
| 编译产物 CSS 覆写验证 | ✅ 已确认（见 3.1） |
| 编译产物 Module 验证 | ✅ `roleSwitch[data-active]` 背景编译为 `#ebebee`（原紫色已消除） |
| 浏览器实拍 `/login` | ✅ 紫色与渐变均已消除 |
| 浏览器实拍 `/login/register` | ✅ 主按钮、tab、底色均中性化 |
| `/admin/dashboard` 实拍 | ⚠️ 需登录态（307跳转），未实测 |
| `npm run build` | ⚠️ 本机被 safe-delete 守卫拦截，与代码无关（已用 `git stash` 对照验证） |

### 3.7 环境备忘

- 本机已有常驻 `next dev` 在 **3000 端口**，直接复用，不要重复启动（会报 "Another next dev server is already running"）。
- 改 CSS Module 后**浏览器缓存不失效**，需 `agent-browser close` 重开daemon 才能看到新样式；判断是否真的生效要看编译产物里的最终值，不要只看截图。
- 视觉验证用 `agent-browser`（已装 Chrome 155），命令：`agent-browser open <url>` → `screenshot <path>` → `close`。

---

## 五、剩余事项

| 事项 | 说明 |
|---|---|
| 登录三端验证 | `/admin/dashboard`、`/teacher/*`、`/student/*` 需登录态，本轮只做了 CSS 层面验证 |
| `globals.css` 旧类清理 | 覆写已生效，`.console-*` 旧定义（485–732 行）可择机删除，**但删除前需确认三端实拍无回归** |
| AntD 收敛 | 5 文件引用，路径见第二节 |

---

## 六、设计稿对照

| 画板 | 内容 |
|---|---|
| `01 · 设计系统 Design Tokens` | 色彩、圆角、字体、层级、状态色、已删除写法清单 |
| `02 · 管理控制台 Admin Console` | 侧边导航 + KPI 行 + 资源占用 + 告警 + 服务状态表 |
| `03 · 教师端 Teacher Console` | 简化侧栏 + 问候语 + KPI + 待批改表格 |
| `04 · 学生端 Student Portal` | 顶部导航 + 待办卡 + 课程进度列表 + 空状态 |