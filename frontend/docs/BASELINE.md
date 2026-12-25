# 阶段 1 前端基线总表

> 盘点日期：2026-12-25。本文是阶段 1 的独立交付物，汇总当前源码、五份领域分片和浏览器基线证据；不把目标设计或未验证能力写成当前实现。逐组件签名、逐 API 调用点、逐源码测试分类的行号索引见 [`baseline-parts/source-index.md`](baseline-parts/source-index.md)。
>
> 领域事实不在本文重复展开：账本见 [`baseline-parts/ledger.md`](baseline-parts/ledger.md)，日历与任务补充见 [`baseline-parts/calendar-and-task-extras.md`](baseline-parts/calendar-and-task-extras.md)，外壳/首页/设置见 [`baseline-parts/shell-home-settings.md`](baseline-parts/shell-home-settings.md)，任务工作区见 [`baseline-parts/task-workspace.md`](baseline-parts/task-workspace.md)，工时/报表/Agent/工具见 [`baseline-parts/worktime-reports-agent-tools.md`](baseline-parts/worktime-reports-agent-tools.md)。

## 1. 盘点口径与不可变边界

- 路由事实源是 [`src/router/index.js`](../src/router/index.js)，下表覆盖其中 56 个顶层 route entries；重定向单独标明，不为重定向虚构页面组件。
- 当前前端为 Vue 3/Vite。API 统一从 `packages/api-client/src/index.js` 暴露；源码中没有 `frontend/src/api/` 目录。完整调用者、函数和行号以 [`baseline-parts/source-index.md`](baseline-parts/source-index.md) 为准。
- 阶段 1 之后仍不可修改：`backend/`、`frontend/src/router/index.js`、`frontend/src/stores/`、`frontend/src/config/moduleNavigation.js`、`frontend/src/api/`（当前不存在，路径仍作为边界）、`frontend/packages/api-client/`、`frontend/packages/sync-engine/`。这些目录不是表现层重设计的工作面。
- 表现层允许范围：模板结构、class、token、共享 UI 组件和动效；`<script setup>` 中的数据获取、提交、权限、校验、错误触发、事件和数据流必须保持。新增 class 绑定或共享组件引用需在对应批次报告。
- 任务工作区继续保持三栏结构、尺寸、状态区分和交互；日历继续使用自研组件。布局/交互偏离必须先停下确认，不能以视觉改造为由改变业务结构。

## 2. 路由 / 重定向 → 页面组件表

以下按同一组件分组，但每一条实际 pathname 都明确列出；合计 56 条，与 `src/router/index.js` 顶层条目数一致。

| 路径（完整列出） | 类型 / 页面组件 | 保留的入口语义 |
|---|---|---|
| `/` | 页面：`HomeView.vue` | 工作台首页 |
| `/agent/chat` | 页面：`AgentChatView.vue` | AI 对话 |
| `/calendar` | 页面：`TasksCalendarView.vue` | 聚合日历（工时/账本层由页面逻辑决定） |
| `/approvals/:id?` | 页面：`AgentApprovalsView.vue` | 审批中心，可选审批 ID |
| `/mcp/actions/confirm` | 页面：`McpActionConfirmationView.vue` | 外部操作确认 |
| `/oauth/consent` | 页面：`McpOAuthConsentView.vue` | 外部应用授权 |
| `/reports` | 页面：`ReportsView.vue` | 跨域报表 |
| `/reports/week` | 重定向 → `/reports` | 周报兼容入口 |
| `/reports/month` | 重定向 → `/reports?period=MONTH` | 月报兼容入口，保留 `period` 查询参数 |
| `/desk` | 页面：`DeskNotifyView.vue` | 通知面板 |
| `/punch` | 页面：`PunchView.vue` | 打卡 |
| `/records` | 页面：`RecordsView.vue` | 工时记录 |
| `/stats` | 页面：`StatsView.vue` | 工时统计 |
| `/worktime/settings` | 页面：`WorktimeSettingsView.vue` | 工时设置 |
| `/tasks` | 重定向 → `/tasks/today` | 任务模块默认入口 |
| `/tasks/inbox`、`/tasks/today`、`/tasks/tomorrow`、`/tasks/next7` | 页面：`TaskWorkspaceView.vue` | 收件箱、今天、明天、最近 7 天 |
| `/tasks/calendar` | 页面：`TasksCalendarView.vue` | 任务日历 |
| `/tasks/board` | 重定向 → `/tasks/today?workspaceView=KANBAN` | 看板工作区分支 |
| `/tasks/timeline` | 重定向 → `/tasks/today?workspaceView=TIMELINE` | 时间线工作区分支 |
| `/tasks/quadrant` | 页面：`TasksQuadrantView.vue` | 四象限 |
| `/tasks/search` | 页面：`TaskWorkspaceView.vue` | 搜索结果工作区 |
| `/tasks/stats` | 页面：`TaskStatsView.vue` | 任务统计 |
| `/tasks/data`、`/tasks/settings` | 重定向 → `/tasks/app-settings?pane=data` | 数据/旧设置兼容入口 |
| `/tasks/app-settings` | 页面：`TaskAppSettingsView.vue` | 任务设置；支持 `pane` 查询参数 |
| `/tasks/filter/:publicId` | 页面：`TaskWorkspaceView.vue` | 智能清单 |
| `/tasks/shortcut/this-week`、`/tasks/shortcut/next-week`、`/tasks/shortcut/no-date`、`/tasks/shortcut/no-tag` | 重定向 → `/tasks/all` | 固定快捷路径兼容入口 |
| `/tasks/shortcut/:shortcut` | 页面：`TaskWorkspaceView.vue` | 参数化任务快捷视图 |
| `/tasks/all`、`/tasks/completed`、`/tasks/abandoned`、`/tasks/trash` | 页面：`TaskWorkspaceView.vue` | 全部、已完成、已放弃、垃圾桶 |
| `/tasks/inbox-notify` | 页面：`TaskNotificationsView.vue` | 任务提醒 |
| `/tasks/focus` | 页面：`TaskFocusView.vue` | 专注 |
| `/tasks/focus/stats` | 重定向 → `/tasks/stats?tab=FOCUS` | 专注统计兼容入口 |
| `/tasks/habits` | 页面：`TaskHabitsView.vue` | 习惯 |
| `/tasks/countdowns` | 页面：`TaskCountdownsView.vue` | 倒数日 |
| `/tasks/list/:publicId`、`/tasks/group/:publicId`、`/tasks/tag/:publicId` | 页面：`TaskWorkspaceView.vue` | 清单、清单分组、标签 |
| `/ledger` | 页面：`LedgerView.vue` | 账本总览 |
| `/ledger/transactions` | 页面：`LedgerTransactionsView.vue` | 流水 |
| `/ledger/conflicts` | 页面：`LedgerConflictsView.vue` | 同步冲突处理 |
| `/ledger/reports` | 页面：`LedgerReportsView.vue` | 账本报表 |
| `/ledger/scheduled-tasks` | 页面：`LedgerScheduledTasksView.vue` | 账本定时任务 |
| `/ledger/manage` | 页面：`LedgerManagementView.vue` | 账本管理；账户/成员/回收站/日志由 `view` 查询状态区分 |
| `/tools` | 重定向 → `/tools/mortgage` | 工具箱默认入口 |
| `/tools/:tool(mortgage\|tax\|date\|quit)` | 页面：`ToolsView.vue` | 房贷、个税、日期、戒烟四个工具参数 |
| `/tools/:pathMatch(.*)*` | 重定向 → `/tools/mortgage` | 工具箱未知路径兜底 |
| `/settings` | 页面：`SettingsView.vue` | 全局设置 |

### 路由状态补充

- 任务工作区的 `workspaceView`、搜索/过滤器/清单/分组/标签参数，以及任务设置的 `pane`，是页面状态而不是新页面；详情见 [`task-workspace.md`](baseline-parts/task-workspace.md) §1、§7。
- 账本流水筛选（`range`、日期、账户、分类、成员、项目、备注等）和 `action=create` 不能在重设计中丢失；账本管理的 `view` 子入口同理，见 [`ledger.md`](baseline-parts/ledger.md) §1。
- `/calendar` 与 `/tasks/calendar` 共用 `TasksCalendarView.vue`，但聚合层不同；不能把它们合并成仅由 URL 文本区分的静态页面。

## 3. 共享组件契约入口

共享契约的完整 props/emits/插槽/定位与焦点约束见分片和行号索引；这里列出重设计必须优先复用或保持契约的入口。

| 层 | 入口 | 契约重点 |
|---|---|---|
| 应用外壳 | `src/App.vue`、`BottomNav.vue`、`TaskModuleRail.vue`、`FloatingAgentAssistant.vue` | 登录/离线分支、顶栏全局入口、模块侧栏、移动端底栏、全局搜索/快捷键、Teleport 层级和焦点；见 [`shell-home-settings.md`](baseline-parts/shell-home-settings.md) §1、[`calendar-and-task-extras.md`](baseline-parts/calendar-and-task-extras.md) §1 |
| `components/ui` | `Button`、`Card`、`Dialog`、`Drawer`、`Empty`、`Input`、`Sheet`、`Table`、`Textarea`、`ToastViewport`、`Toggle` | 通用尺寸、disabled/loading/empty、插槽、`v-model`、关闭/焦点/键盘；当前目录共 11 个组件。契约见 [`shell-home-settings.md`](baseline-parts/shell-home-settings.md) §2 |
| `packages/ui` | `packages/ui/src/Button.vue`、`Card.vue` | 与 `components/ui` 存在重复实现；阶段 1 只记录边界，合并策略不能偷偷改变调用方，见 [`shell-home-settings.md`](baseline-parts/shell-home-settings.md) §2 |
| 账本 | `src/components/ledger/` 的表单、筛选、导入、冲突、报表和图表组件 | 当前账本、同步状态、权限、ECharts click 回传；见 [`ledger.md`](baseline-parts/ledger.md) §2 |
| 任务/日历 | `TaskRow`、`TaskQuickAdd`、`TaskDatePanel`、`TaskDateTimePopover`、`TaskSearchDialog`、`TaskDataPanel`、`Calendar*` | emits、Teleported popover、日期定位、拖放、提醒异步创建和焦点顺序；见 [`task-workspace.md`](baseline-parts/task-workspace.md) §1–§7、[`calendar-and-task-extras.md`](baseline-parts/calendar-and-task-extras.md) §2 |
| 首页/设置 | `src/components/home/`、`src/components/settings/` | 首页 widget、主题选择、日历/推送/数据/协作设置；见 [`shell-home-settings.md`](baseline-parts/shell-home-settings.md) §4 |
| Agent/外部流程 | Agent chat/action/approval 组件及 MCP 确认/授权页面 | 流式输出、审批、R4 确认边界、错误/取消/恢复；见 [`worktime-reports-agent-tools.md`](baseline-parts/worktime-reports-agent-tools.md) §三 |

## 4. API 调用点与数据边界

完整 API 函数清单、调用文件、调用位置和模块归类以 [`baseline-parts/source-index.md`](baseline-parts/source-index.md) 为唯一逐调用点索引；本文不复制函数全文。当前调用点按文件/模块归纳如下，所有文件均为源码中已核实的生产入口：

- **统一客户端**：`packages/api-client/src/index.js`；认证、账本、任务、工时、报表、Agent/MCP、工具和设置资源均从此处导出。
- **Pinia stores**：`src/stores/app.js`、`auth.js`、`ledger.js`、`quitSmoking.js`、`taskFocus.js`、`taskInbox.js`、`tasks.js`、`worktime.js`。这些 store 是缓存、离线/同步、账号隔离和跨页面状态的边界，不能用组件内临时请求替代。
- **外壳/首页/工具组件**：`src/components/FloatingAgentAssistant.vue`、`home/HomeAiWidget.vue`、`tools/useToolPreference.js`；设置资源在 `settings/SettingsCalendarPane.vue`、`SettingsPushPane.vue`、`sidebarObjectSync.js`；任务辅助资源在 `tasks/FocusBatchDialog.vue`、`FocusDateTimeField.vue`、`TaskDataPanel.vue`、`TaskDatePanel.vue`、`TaskSearchDialog.vue`。
- **任务/日历页面**：`src/views/TaskWorkspaceView.vue`、`TasksEnhancedView.vue`、`TasksInboxView.vue`、`TasksQuadrantView.vue`、`TaskFocusView.vue`、`TaskStatsView.vue`、`TasksCalendarView.vue`、`calendar/CalendarTaskCard.vue`。
- **账本页面**：`src/views/LedgerView.vue`、`LedgerTransactionsView.vue`、`LedgerReportsView.vue`、`LedgerScheduledTasksView.vue`、`LedgerManagementView.vue`。
- **工时/报表页面**：`src/views/ReportsView.vue`、`DeskNotifyView.vue`；`DeskNotifyView` 还直接使用 `EventSource` 和轮询 `fetch`，不能按普通静态请求处理。
- **Agent/MCP/认证/设置页面**：`AgentApprovalsView.vue`、`AgentChatView.vue`、`LoginView.vue`、`McpActionConfirmationView.vue`、`McpOAuthConsentView.vue`、`SettingsView.vue`。

API 的校验、权限、提交和错误边界按领域分片回指如下：

| 领域 | 不可变边界 | 事实入口 |
|---|---|---|
| 账本 | 当前账本隔离、写权限/成员角色、离线 append-only、冲突/拒绝/回收站、导入导出确认 | [`ledger.md`](baseline-parts/ledger.md) §3–§6 |
| 任务工作区 | 三栏状态、列表/标签/过滤器权限、任务/习惯/倒数日/专注保存、快速添加校验、批量/删除确认 | [`task-workspace.md`](baseline-parts/task-workspace.md) §2–§8 |
| 日历 | 日期范围、图层、农历/节假日、15 分钟吸附、最短时长、拖拽/调整大小、旧请求防覆盖、Escape 关闭链 | [`calendar-and-task-extras.md`](baseline-parts/calendar-and-task-extras.md) §2–§4 |
| 工时 | 打卡/记录/设置的日期和时间校验、载入/提交/错误状态、账号边界 | [`worktime-reports-agent-tools.md`](baseline-parts/worktime-reports-agent-tools.md) §一 |
| 报表 | 时间范围、空数据、图表重绘和主题响应；报表只读数据不应被视觉改造改变 | [`worktime-reports-agent-tools.md`](baseline-parts/worktime-reports-agent-tools.md) §二 |
| Agent/MCP | 会话流式状态、审批/取消/失败恢复、R4 高风险操作必须确认、OAuth/MCP 授权边界 | [`worktime-reports-agent-tools.md`](baseline-parts/worktime-reports-agent-tools.md) §三 |
| 工具箱 | `/tools/:tool` 参数分流及纯计算表单校验；偏好读写 | [`worktime-reports-agent-tools.md`](baseline-parts/worktime-reports-agent-tools.md) §四 |
| 外壳/设置 | 登录、离线账号、主题持久化、设置面板状态、快捷键、底栏容量和安全区 | [`shell-home-settings.md`](baseline-parts/shell-home-settings.md) §1、§3–§5 |

## 5. ECharts 与日历实现清单

### 5.1 ECharts

项目使用 ECharts，图表只允许改颜色、字体、网格、提示框、图例等表现层配置；`series` 数据定义、字段映射、click 回调和明暗切换重建逻辑不可变。

- `src/views/LedgerView.vue`：5 个实例（按日支出、支出分类、月度柱状收支、月度折线收支、预算环图），通过 `dailyRef/categoryRef/barRef/lineRef/budgetRef` 挂载；主题 `MutationObserver` 触发重绘。
- `src/components/ledger/LedgerReportChart.vue`：共享 ECharts 包装组件，当前由 `LedgerReportsView.vue` 挂载 29 个实例。覆盖资产/负债账户、收支与净资产趋势、商家/分类/成员/项目收入支出分布、退款、账户流入/流出/净流入等报表；带 click 回调、`ResizeObserver` 和 `class/data-theme` 主题观察。
- `src/views/ReportsView.vue`：5 个实例（完成任务、支出、净工时、习惯、专注），对应 `taskChart/expenseChart/workChart/habitChart/focusChart`；主题和 `data-theme` 变化时重建。
- **总计**：当前源码有 39 个已核实的 ECharts 挂载实例（5 + 29 + 5）。详细 option/aria-label 行号见 [`baseline-parts/source-index.md`](baseline-parts/source-index.md)。
- **明确没有 FullCalendar**：源码、依赖和组件清单均未发现 FullCalendar；日历是下述自研 Vue 组件，不得引入 FullCalendar 作为重设计捷径。

### 5.2 自研日历实例清单

- 页面实例：`src/views/TasksCalendarView.vue`；`/calendar` 和 `/tasks/calendar` 共用此页面。
- 视图实例：`CalendarMonthView.vue`、`CalendarTimeGrid.vue`、`CalendarAgendaView.vue`、`CalendarYearView.vue`，分别承载月格、时间网格、日程、年视图。
- 交互/面板实例：`CalendarSidebar.vue`、`CalendarFilterDrawer.vue`、`CalendarSettingsDialog.vue`、`CalendarTaskPanel.vue`。
- 事件/任务卡片实例：`CalendarEventCard.vue`、`CalendarTaskCard.vue`；事件还包括任务、习惯、倒数日、专注，聚合日历另包括工时和账本。
- 相关复用组件：`HomeCalendarWidget.vue` 是首页日历 widget；`TaskDatePanel.vue`、`TaskDateTimePopover.vue` 是任务日期编辑浮层，不是 FullCalendar 实例。
- 关键布局契约：月格高度测量、时间网格 `hiddenTop/hiddenBottom/allDayHeight/hourHeight`、fixed 定位的快速添加/事件卡/日期 popover、Teleported 层级、拖拽/调整大小、视图切换和 Escape 关闭顺序，详见 [`calendar-and-task-extras.md`](baseline-parts/calendar-and-task-extras.md) §2–§4。

## 6. 主题矩阵与实际变量

### 6.1 明暗 × 强调色

| 维度 | 实际选项 | 写入/读取位置 |
|---|---|---|
| 明暗模式 | `light` / `dark`；自动模式由日出日落解析 | `src/stores/app.js`：`html.light`/`html.dark`、`st_theme`、`meta[name=theme-color]` |
| 强调色 | `sun`、`ocean`、`forest`、`berry`、`night` | `ACCENTS` + `st_accent`；`document.documentElement.dataset.theme`；动态写入 `--accent`、`--accent-soft`、`--up`、`--secondary` |
| 日出日落 | 自动、城市或定位坐标；缓存日出/日落 | `st_sun_auto`、`st_sun_city`、`st_sun_geo`、`st_sun_cache`；首屏脚本和 app store 都参与解析 |

强调色的实际 light/dark/soft/darkSoft 值和 CSS 变量状态表见 [`shell-home-settings.md`](baseline-parts/shell-home-settings.md) §3.1–§3.4；重设计不能删掉任何强调色或自动模式。

### 6.2 颜色主题 × 背景主题

设置页当前暴露以下独立矩阵，值写入设置状态并由 `useSettings` 持久化：

| 维度 | 实际选项 |
|---|---|
| 颜色主题 `colorTheme` | `DEFAULT`、`AZURE`、`TURQUOISE`、`TEAL`、`FERN`、`APRICOT`、`PEACH`、`TWILIGHT`、`SANDAL`、`NAVY`、`GRAY`、`NIGHT`（12 项） |
| 季节系列 `seasonTheme` | `NONE`、`SPRING`、`SUMMER`、`AUTUMN`、`WINTER` |
| 城市系列 `cityTheme` | `NONE`、`BEIJING`、`GUANGZHOU`、`HANGZHOU`、`LONDON`、`MOSCOW`、`NEWYORK`、`SANFRANCISCO`、`SEOUL`、`SHANGHAI`、`SHENZHEN`、`SYDNEY`、`TOKYO` |
| 摄影系列 `photoTheme` | `NONE`、`TOWER`、`OCEAN`、`DESERT`、`LEAVES`、`FREEDOM`、`DAWN`、`SPRINGBREEZE`、`FROST`、`FIELD`、`RIDGE`；另有“自定义”入口但当前提示功能待接入 |

实际 CSS token 层分两部分，不能混写：

1. `src/styles/tailwind.css` 的 `@theme inline` 映射语义 token：`--background`、`--foreground`、`--card`、`--card-foreground`、`--primary`、`--primary-foreground`、`--secondary`、`--secondary-foreground`、`--muted`、`--muted-foreground`、`--accent`、`--accent-foreground`、`--border`、`--ring`、`--destructive`、`--destructive-foreground` 和 `--radius-*`。
2. `src/styles/theme.css` 的 `:root/html.dark/html[data-theme]` 选择器定义 `--paper`、`--card`、`--ink`、`--ink2`、`--muted`、`--dim`、`--line`、`--line2`、`--workspace-*`、`--yellow`、`--cream`、`--cyan`、`--pink`、`--peach`、`--violet`、`--module-shadow` 及图表专用 `--chart-axis`、`--chart-grid`、`--chart-axis-line`、`--income`、`--expense`。颜色主题/艺术主题的选项定义在 `settingsState.js`，本文不把“选项存在”臆测为它们已经改写上述全局 CSS 变量；当前可核实的全局动态写入仅是 app store 的四个变量和 `data-theme`。

## 7. 表现层敏感点

- **外壳与响应式**：桌面侧栏、移动/平板模块二级底栏、底栏容量与“更多”、当前溢出项可达、顶栏配色/同步/设置/账户入口、`safe-area-inset-*` 和页面底部留白；`ARCHITECTURE.md` §5.2.1 要求可点击区域不小于 44px。
- **任务三栏**：侧栏/中栏/右侧详情的尺寸和滚动容器，任务行状态色与优先级，快速添加，Teleported 菜单/弹窗，拖拽、键盘、撤销、新建和详情 focus；见 [`task-workspace.md`](baseline-parts/task-workspace.md) §2、§4、§7。
- **日历**：月格高度、时间网格滚动和全天区、视图切换、拖拽/resize、日期 popover fixed 几何、安排任务面板、图层和打印模式；桌面截图不能替代手机/平板检查。
- **账本**：总览卡片拖放和 localStorage 布局、ECharts 暗色可读性、同步状态/冲突/拒绝、流水表格分页和筛选、空预算/空流水/加载遮罩、导入进度；见 [`ledger.md`](baseline-parts/ledger.md) §3、§7。
- **工时/报表/Agent/工具**：表单错误和提交状态、报表图表重绘、流式消息和审批确认、MCP 授权、工具参数分流；见 [`worktime-reports-agent-tools.md`](baseline-parts/worktime-reports-agent-tools.md) §十。
- **视觉系统**：`theme.css` 现有全局类与 scoped style 并存；圆角、阴影、动效、图表 token、字体和硬编码色值是表现层敏感点，但不能借机改变 ARIA、数据流或交互。

## 8. 源码测试：表现层与行为边界

逐文件、逐行断言归类见 [`baseline-parts/source-index.md`](baseline-parts/source-index.md)；这里固定判定规则：

- **可随重设计修改（表现层断言）**：只约束 class 名、CSS 选择器/声明、样式规则、token/色值、布局数值或截图像素的断言。典型来源是 `tasksEnhanced.test.js` 中匹配 `.clone-group-toggle`、`theme.css` 色值/规则的源码文本测试；修改时必须在批次报告记录“文件:行号、原断言、新断言、属于表现层的理由”。
- **一律不可修改（行为断言）**：函数逻辑、调用关系、API 方法和 payload、事件处理、数据流、路由/重定向、权限、校验、错误状态、localStorage 键语义、键盘操作、ARIA role/label/selected/current、同步/离线和 ECharts click 回调。无法归类时按行为断言处理。
- **E2E 的视觉部分**：截图、视口几何、颜色和布局差异可随新视觉基线更新，但登录、页面非空、错误、无横向溢出、可访问性、键盘、触控热区和导航持久化属于行为/质量门禁，不可通过改断言掩盖。
- **现有门禁**：阶段 0 记录的 `npm test` 676/676、`npm run build`、`npm run api:check`、`npm run typecheck` 均通过；阶段增量仍需按相关性复验，不能以单次截图替代测试。

## 9. E2E / 视觉测试依赖与证据

### 9.1 测试依赖

- Playwright 配置：[`playwright.config.js`](../playwright.config.js)，6 个项目：`desktop-chromium`、`desktop-webkit`、`mobile-375-chromium`、`visual-320-chromium`、`visual-768-chromium`、`visual-1024-chromium`；统一 `zh-CN`、`Asia/Shanghai`、`reducedMotion: reduce`，失败保留 screenshot/trace。
- 全局依赖：[`e2e/global-setup.js`](../e2e/global-setup.js) 需要 Docker Compose E2E 后端/数据库健康检查；默认使用 `backend/target/salary-tracker-backend.jar` 构建运行时镜像，也可按脚本环境走源码构建。Vite 通过 `VITE_API_PROXY_TARGET` 代理到本地后端。
- 功能/质量场景：`agent-chat.spec.js`、`destructive-approval.spec.js`、`member-role-approval.spec.js`、`offline-ledger.spec.js`、`settings-layout.spec.js`、`visual-a11y.spec.js`、`worktime-resource.spec.js`。覆盖流式 Agent、R4 审批、离线账本、成员角色、设置布局、WCAG/layout、资源读写和视觉快照。
- 视觉快照目前有 2 张 Playwright snapshot：`e2e/visual-a11y.spec.js-snapshots/settings-light-desktop-chromium-darwin.png` 与 `reports-mobile-mobile-375-chromium-darwin.png`。它们和重设计脚本的 168 张基线用途不同。

### 9.2 浏览器基线证据与复验

- 基线脚本：[`scripts/qa-redesign-baseline.mjs`](../scripts/qa-redesign-baseline.mjs)；覆盖 28 条代表性路由，在 `1440×900`、`768×1024`、`390×844` 三个宽度分别截取 `light`/`dark`，即 `28 × 3 × 2 = 168` 张。
- 证据目录：[`../../docs/evidence/redesign-baseline/`](../../docs/evidence/redesign-baseline/)，按 `1440-light`、`1440-dark`、`768-light`、`768-dark`、`390-light`、`390-dark` 分组；截图使用脚本创建的临时账号和代表性数据，脚本同时检查登录、内容区非空和页面错误。
- 复验结果：开发服务重启后，复验脚本退出码为 0；六组宽度/主题全部完成，日志无页面错误、无跳过。该结果证明基线脚本本身完成了 168 张输出和其基本检查，不等同于全量业务工作流验收。
- 首次服务启动超时/历史待复验项仍按 [`../../docs/前端手工检查清单.md`](../../docs/前端手工检查清单.md) 留档；不要把“脚本无错误”扩大解释为真实移动设备、完整触控或所有破坏性流程已验收。

## 10. 阶段 1 交付结论

当前可进入阶段 2 的范围是“只改表现层”：以本总表和五份分片为行为合同，以 `source-index.md` 为逐行静态索引，以 168 张基线和 Playwright/E2E 为验证入口。优先敏感面是外壳 token/响应式、任务三栏、日历 fixed/scroll 结构、账本图表与同步状态、Agent 审批和主题矩阵；任何路由、store、API client、同步引擎、权限/校验/ARIA/事件变化都超出阶段 1 盘点确认的可变范围。
