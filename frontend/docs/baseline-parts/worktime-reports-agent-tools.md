# 工时、报表、Agent/MCP 与工具箱前端基线

> 审计日期：2026-12-25
> 审计范围：`frontend/src/router/index.js`、指定视图、相关组件/store/API、源码测试与 `frontend/e2e`。
> 用途：视觉-only 前端重设计基线。只允许改变模板结构、class、样式、token、动效和表现层组件引用；不得改变路由、store、API、权限、校验、数据口径、事件处理或异步时序。
> 证据状态：以下“当前实现”均以仓库源码为依据；“未确认”明确列出，不把规划文档或组件名称臆测成已实现能力。

## 一、审计结论与重设计边界

原稿存在若干会误导视觉-only 重设计的事实问题，主要包括：

- `/reports` 被误写成工时/账本混合图表页，实际是跨任务、账本、工时、习惯、专注和倒数日的周报/月报页；账本报表是另一个 `/ledger/reports` 页面，不在本文件范围内。
- `/punch`、`/records`、`/stats` 的数据并非 `records` 数组，而是 `worktimeStore.records` 的按日期对象；设置更新使用 `PUT`，并另有午休范围重算接口。
- Agent 状态主要由 `AgentChatView.vue` 的局部响应式状态、`useAppStore` 和 API wrapper 组成，仓库中没有可核实的 `stores/agent.js` 或 `stores/approval.js`。
- MCP 确认页使用带 `token` 查询参数的 confirmation API，并不提供原稿所写的 `/api/v1/mcp/actions/:id/approve|commit` 页面操作链；页面批准只冻结 action，是否可 commit 由风险等级和原 MCP scope 决定。
- 工具箱当前只有四个工具：`mortgage`、`tax`、`date`、`quit`；抖音工具已经移除并由通配路由重定向。工具面板没有 ECharts；戒烟“热力图”是日期格列表，不是 ECharts heatmap。
- `FocusStatsView.vue`、`TasksEnhancedView.vue`、`TasksInboxView.vue` 不是当前路由入口，不能作为本分片的可达页面基线。

重设计时必须保持：实际路由和重定向、当前 API 方法与 HTTP 方法、服务端权限/`If-Match`/幂等校验、离线/未登录分支、ECharts 数据与事件、SSE/队列时序、外部 OAuth/MCP 跳转、表单字段和错误状态。仅改变外观时，新增的 class 或共享表现组件要在批次报告中列出；不得为了“统一组件”改写业务逻辑。

## 二、实际路由矩阵

路由以 `frontend/src/router/index.js` 为准：

| 路由 | route name | 实际视图/用途 | 本文件是否覆盖 |
|---|---|---|---|
| `/punch` | `punch` | `PunchView.vue`，按日打卡 | 是 |
| `/records` | `records` | `RecordsView.vue`，月度/双周/单周/列表归档 | 是 |
| `/stats` | `stats` | `StatsView.vue`，工时趋势统计 | 是 |
| `/worktime/settings` | `worktime-settings` | `WorktimeSettingsView.vue`，工时设置、导入导出、清空 | 相关依赖一并记录 |
| `/reports` | `reports` | `ReportsView.vue`，周报/月报 | 是 |
| `/reports/week` | — | 重定向到 `/reports` | 是 |
| `/reports/month` | — | 重定向到 `/reports?period=MONTH` | 是 |
| `/agent/chat` | `agent-chat` | `AgentChatView.vue`，完整 Agent 会话页 | 是 |
| `/approvals`、`/approvals/:id` | `agent-approvals` | `AgentApprovalsView.vue`，站内 R4 审批中心 | 是 |
| `/mcp/actions/confirm` | `mcp-action-confirm` | `McpActionConfirmationView.vue`，外部 MCP action 确认 | 是 |
| `/oauth/consent` | `mcp-oauth-consent` | `McpOAuthConsentView.vue`，OAuth 2.1 + PKCE 授权同意页 | 是 |
| `/tools` | — | 重定向到 `/tools/mortgage` | 是 |
| `/tools/:tool(mortgage\|tax\|date\|quit)` | `tools` | `ToolsView.vue`，四个工具面板共用 wrapper | 是 |
| `/tools/:pathMatch(.*)*` | — | 重定向到 `/tools/mortgage`，包括已移除的工具路径 | 是 |

不要把以下路径误列为当前独立页面：`/ledger/reports` 是账本报表 `LedgerReportsView.vue`；`/tasks/stats` 是任务统计；`/tasks/focus/stats` 重定向到 `/tasks/stats?tab=FOCUS`；它们不属于本文件的 `/reports` 或 `/stats`。

`App.vue` 中与表现层密切相关但不得改变的壳层分支：

- `showBasis` 仅在路径 `/punch`、`/records`、`/stats` 显示税前/税后切换。
- `isExternalFlow` 在路径 `/oauth/consent`、`/mcp/actions/confirm` 时为真；底部导航隐藏。
- `/agent/*` 被视为首页壳层分支；`/tools/*` 使用工具箱模块导航；工时导航由 `worktimeNavigation` 提供。

## 三、工时模块

### 3.1 共享数据、API、权限与状态

来源：`frontend/src/stores/worktime.js`、`frontend/src/views/PunchView.vue`、`RecordsView.vue`、`StatsView.vue`、`WorktimeSettingsView.vue`，以及 `frontend/packages/api-client/src/index.js` 的 OpenAPI wrapper。

`worktimeStore` 的实际状态：

- `settings`：设置对象，默认值包括 `workStart: '09:00'`、`workEnd: '18:00'`、`lunchMin: 90`、`daysPerMonth: 21.75`、`autoDays: true`、`salaryPre`、`salaryPost`、`basis`、`salaries`。
- `records`：以 `YYYY-MM-DD` 为 key 的对象，不是数组；每条记录由服务端返回，保存后按日期替换，删除后按日期移除。
- `punchDate`、`recMonth`、`revision`、`loading`。
- `fetch()` 并行请求设置和全部记录；记录通过 `limit=200`、`offset` 分页拉取，直到最后一页。

实际工时 API：

| 操作 | wrapper | HTTP/API |
|---|---|---|
| 读取设置 | `getWorktimeSettings` | `GET /api/v1/worktime/settings` |
| 更新设置 | `apiPutWorktimeSettings` | `PUT /api/v1/worktime/settings`，携带 `If-Match` revision |
| 更新午休及历史口径 | `apiPutWorktimeLunch` | `PUT /api/v1/worktime/settings/lunch`，携带 `If-Match`，payload 含 `lunchMin`、`scope`、可选 `fromDate` |
| 分页读取记录 | `apiListWorktimeRecords` | `GET /api/v1/worktime/records?limit=&offset=` |
| 新增记录 | `apiCreateWorktimeRecord` | `POST /api/v1/worktime/records`，携带 `Idempotency-Key` |
| 修改记录 | `apiUpdateWorktimeRecord` | `PATCH /api/v1/worktime/records/{id}`，携带 `If-Match` |
| 删除记录 | `apiDeleteWorktimeRecord` | `DELETE /api/v1/worktime/records/{id}`，携带 `If-Match` |
| 节假日 | `getHolidays` | `GET /api/v1/holidays?year=`，由 `appStore.ensureHolidays(year)` 去重加载 |

服务端认证失败时，`appStore.connectDb()` 将 `authRequired` 置为真；应用也支持离线会话。账号切换/离线恢复会 reset 工时 store，不能把上一账号内存数据带到下一账号。工时记录不是 ledger 的 local-first sync 资源，不能在重设计中套用账本的离线写入文案。

### 3.2 `/punch`：PunchView.vue

**实际表现结构与交互**

- 日期导航：前一天、`type=date` 日期输入、后一天、“今天”。路由 query 中合法的 `date=YYYY-MM-DD` 会作为初始日期。
- 表单输入：实际上班时间、实际下班时间、自定义休息分钟；两个“记录现在”按钮；保存打卡、删除记录。
- 页面还展示当天工时/加班或早退、税前/税后时薪对比、当天工资和本周小柱状概览等计算信息；具体卡片名称和层级以模板为准，不要用原稿中的虚构 `WorktimeCard` 组件作为事实。

**数据和校验敏感点**

- 表单 payload 字段是 `date`、`start`、`end`、`rest`，不是 `startTime`/`endTime`。`rest` 由数字输入，范围由模板约束为 `0–600`、步长 5。
- 未保存日期会按节假日/调休判断：工作日预填设置中的标准上下班时间；休息日不预填。已存在记录回填其 `start`、`end`、`rest`。
- 保存按钮在没有上下班时间时禁用；删除需要已有记录并经过 `window.confirm`。服务端负责最终校验和 revision/幂等处理，视觉改造不能绕过错误提示或保存中状态。
- 加班/早退、午休、法定工作日和工资口径通过 `CALC`、服务端已保存字段及 `appStore.holidays` 计算；不能在模板重设计时改变金额、分钟或日期口径。
- `showBasis` 的税前/税后切换在应用顶栏，不是 PunchView 自己的 props。

**表现层敏感点**

- 日期输入、前后导航和“今天”应在窄屏仍可点击，不能因卡片布局造成横向溢出。
- “保存中…”、删除失败、未登录/离线会话、节假日加载后的预填变化必须保持可见语义。
- 深色主题需保持统计数字、警示色、输入框和卡片层级可读；不把 `CALC` 结果重新计算成另一套展示口径。
- 当前视图没有 `defineProps`/`defineEmits`；它直接使用 Pinia store、route 和 app store。

### 3.3 `/records`：RecordsView.vue

**实际视图模式**

`TABS` 为 `month`（月度）、`2week`（双周）、`week`（单周）、`list`（列表）。模式存在本地组件状态 `viewMode`，不等于路由 query。月份/周期由左右按钮移动；月度模式另外提供按当前 `recMonth` 编辑税前月薪、税后到手的输入，输入变更后立即调用 `saveSettings({ salaries })`。

**实际表现与操作**

- 顶部周期导航和四个视图 tab。
- 汇总：打卡天数、总工时、加班、实际时薪；无记录时显示空态。
- 月度日历格显示工时热度、休息日/假期/今日状态；单击展开当天详情，双击跳转 `/punch` 并带日期到对应记录；列表模式显示记录卡片和删除按钮。
- 记录删除有确认；不存在记录时不请求删除。

**数据口径与表现敏感点**

- 直接读取 `worktimeStore.records[date]`，按日期对象过滤；不存在一个单独的 `RecordTable`、`MonthSelector` 组件可作为已实现组件契约。
- `month`/`list` 使用整月日期范围；`week`/`2week` 使用从周一开始的 7/14 天范围。显示的“有效排班”同时考虑法定工作日和休息日出勤。
- 月薪输入是 `number`、step 100、允许空值回退为 0；保存调用设置 API，不是独立“月薪 API”。
- 删除、周期切换、日历展开和跳转均有独立事件；视觉替换不得把单击和双击合并成同一动作，也不得把删除按钮的事件冒泡成编辑跳转。
- 当前视图没有 props/emits；内部使用 `Button`、`Input`、`Empty`，这些组件的契约见“共享 UI 组件”。

### 3.4 `/stats`：StatsView.vue

**实际功能**

- 预设范围：`week`、`month`、`year`、`lastWeek`、`lastMonth`、`lastYear`、`custom`。
- 自定义范围 Dialog 有开始/结束日期；校验要求两者非空且 `start <= end`，失败显示消息，不提交 API。
- 粒度为日/月；长范围可按月聚合。图表点击后在页面下方显示被点击日期/月份的总工时、加班、上下班时间。
- 所有数据从 `worktimeStore.records/settings`、节假日和 `CALC.periodStats` 派生；没有单独的 stats API。

**ECharts 真实契约**

- `LedgerReportChart` props：`option`（必填 Object）、`ariaLabel`（默认“账本报表图表”）、`height`（默认 `280px`）、`showTable`（默认 true）；emits：`chart-click`。
- StatsView 传入 `:option="chartOption"`、`aria-label="工时趋势图"`、`height="300px"`、`:show-table="false"`，监听 `@chart-click="onChartClick"`。
- `buildWorktimeBarOption` 生成零基线柱状图，按标准工时拆分“工时/加班”堆叠段，可能生成标准工时 `markLine`；颜色使用 `$accent`、`$warn`、`$chart-axis`、`$chart-grid` 等 token 字符串，由 `LedgerReportChart` 读取 CSS 变量解析。
- 图表组件注册 `BarChart`、`LineChart`、`PieChart`、`GridComponent`、`LegendComponent`、`MarkLineComponent`、`TooltipComponent` 和 CanvasRenderer；工时页当前实际使用柱状配置。
- `LedgerReportChart` 通过 `ResizeObserver` resize，通过 MutationObserver 观察根元素 `class`/`data-theme` 重绘；`prefers-reduced-motion` 会将动画时长置零。视觉改造必须保留这些监听、aria role、结构化数据表（若 `showTable` 开启）和 chart-click。

### 3.5 `/worktime/settings`：WorktimeSettingsView.vue

虽然不是用户点名的五个主视图之一，但它是工时重设计不可遗漏的相关页：

- 标准上班时间、标准下班时间、午休扣除分钟、自动获取法定工作日/手动每月排班天数。
- 修改午休不是普通即时保存：打开 Dialog 后选择 `NONE`（只改设置）、`ALL`（重算全部）、`FROM_DATE`（从日期起重算）；请求进行时按钮显示“处理中…”，失败保留错误。
- 下方提供工时数据 JSON 导出到文本框、复制全部数据、从文本框导入（先 JSON 解析，再两次确认，覆盖全部工时数据）、清空全部工时数据（两次确认）。这些是破坏性操作，视觉重设计不得把危险按钮改成无确认的普通按钮。
- `Toggle` props：`modelValue`、`disabled`；emits `update:modelValue`。设置页使用它切换 `autoDays`。

## 四、报表模块

### 4.1 `/reports`：ReportsView.vue

这是跨域周期报告，不是 `/ledger/reports` 的账本报表库。页面内部没有 `LedgerReportChart`、`ReportFilter` 组件；它直接调用 ECharts 并在当前文件中构建布局和 option。

**路由和数据 API**

- `period` 为 `WEEK` 或 `MONTH`，默认 `WEEK`；`/reports/month` 以 query `period=MONTH` 初始化。切换周期、前后周期、刷新均重新请求。
- `apiReport(type, date)`：`WEEK` 请求 `GET /api/v1/reports/weekly?date=YYYY-MM-DD`，`MONTH` 请求 `GET /api/v1/reports/monthly?date=YYYY-MM-DD`。
- `apiReportSummary(type, date, refresh)`：`GET /api/v1/reports/summary?type=&date=&refresh=`；首屏无总结时后台生成，点击“重新生成”传 `refresh=true`。
- 返回内容包括 `report`、可选 `summary`、可选 `external`。页面点击报告条目时按后端返回的 `link` 使用 `router.push`，不要在视觉组件中重新拼接链接。

**页面内容**

- 周报/月报 tab、上一/下一周期、刷新、导出 PDF（`window.print()`）。当前进行中的周期显示“统计截至今天”，未来周期下一步按钮禁用。
- 本期总结，可重新生成；KPI 至少包括完成任务、支出、收入、净工时、加班、习惯、专注，具体展示由 `report.kpi` 字段决定。
- 任务、支出、工时、习惯、专注、倒数日等区块，以及后端返回的“生活与其他” external 区块。external 文案说明来自 WorkBuddy 的补充数据，不应被视觉改造伪装成本站实时 API 数据。
- 五个 ECharts 图表：任务完成柱状图、支出柱状图、净工时柱状图（7.5 小时参考线）、习惯完成/缺卡饼图、专注分钟柱状图。日期轴按本地日期生成，不能改用 `toISOString().slice(0, 10)`。

**表现层敏感点**

- 每次重新 load 会 dispose 旧 chart 并创建新实例；主题切换通过 MutationObserver 重新 render，卸载时 disconnect/dispose。不要改成只替换 CSS 而留下旧 canvas 颜色，也不要删除清理逻辑。
- 当前图表 option 中存在直接色值和 `tokenColor` fallback；若要进行视觉-only 重设计，应集中替换表现层 token/颜色，同时保持 series 数据、`markLine`、点击链接、日期范围和报告字段不变。
- 打印 CSS 隐藏 `.no-print`，报告页面去除最大宽度和部分间距；PDF 实际是浏览器打印，不是服务端导出文件。
- 报表加载失败显示错误文案；总结加载失败不覆盖已有总结。`loading` 只控制刷新按钮/状态，不能因为重排而阻断可读内容。
- 当前视图无 props/emits；图表是文件内直接初始化，不要在文档中引用不存在的 `ReportFilter` 组件作为现状。

## 五、Agent 工作台

### 5.1 `/agent/chat`：AgentChatView.vue

**状态归属与 API**

当前没有可核实的 `stores/agent.js`。页面使用：

- `useAppStore()`：登录用户、`accountScope`、离线会话状态等。
- 组件局部 refs/computed：会话、消息、分组、队列、模型连接、SSE 控制器、滚动跟随、附件、录音、实体选择器和 action 卡片状态。
- `frontend/packages/api-client/src/index.js` 的 Agent API；未登录/离线时部分会话可退回账号 scope 隔离的 localStorage `workspace_ai_conversations_v1:<scope>`。

主要 API：

- 会话：`GET/POST /api/v1/agent/sessions`、`PATCH /sessions/{id}`、`PATCH /sessions/{id}/model`、`POST /sessions/{id}/archive`、`DELETE /sessions/{id}`、`POST /sessions/{id}/keep`。
- 消息与 turn：`GET /sessions/{id}/messages`、`GET /turns/{id}`、`GET /turns/{id}/trace`、`POST /turns/{id}/cancel`、`POST /turns/{id}/retry`。
- SSE：`POST /api/v1/agent/sessions/{sessionId}/turns`，通过 `apiStreamAgentTurn` 发送 `clientRequestId`、消息和 `deepThinking`，并支持 AbortController；SSE 失败/首事件前有 fallback `apiChatWithAssistant` 路径。
- 会话分组：`GET/POST /agent/session-groups`、`PATCH /{id}`、`DELETE /{id}`；会话移动使用 `PATCH /sessions/{id}/group`。
- 队列：`GET/POST /sessions/{id}/queue`、`PUT /sessions/{id}/queue/order`、`DELETE /agent/queue/{turnId}`。
- 模型连接：列表、创建、更新、测试、删除、设默认；当前页面至少使用列表和会话换模型。
- action：`GET /agent/actions/{id}`、`POST /answer`、`POST /approve`、`POST /reject`、`POST /commit`；工具调用另有 `POST /agent/tools/{toolName}/invoke`。
- 账本相关受控能力：文件导入预览和认证导出由对应 API wrapper 调用；不要把它们改成普通文件下载或无确认写入。

**页面结构与表现层契约**

- 左侧历史会话栏：新对话、新建/重命名/删除分组、置顶、归档、删除、拖拽会话到分组；小于约 900px 时选择会话或新建后收起侧栏，遮罩按钮关闭。
- 中央消息区：用户/assistant 消息、Markdown 内容、消息附件、assistant action 卡片、工具调用明细、Token/费用/耗时 popover、复制、失败/取消重试、路由入口。消息区有自动跟随/用户上滚暂停跟随和“回到底部”按钮。
- 底部 composer：自动增长 textarea（`v-auto-grow`，上限 150）、文件/图片选择、浏览器录音、模型选择、DeepSeek 模型可用的深度思考开关、发送按钮；输入非空或有附件才可提交。
- 队列：排队消息可拖拽排序、删除；运行中的消息可停止；队列有 revision，服务端冲突时恢复服务端顺序。不能只改变队列视觉而删除拖拽/取消状态。
- action 卡片：可能是需要补充字段、普通确认、删除影响、导入预览或跳转站内 R4 审批；R4 不应显示成普通低风险“一键执行”。实体 picker 展示人类名称但提交 ID，歧义时必须要求显式选择。

**SSE 和异步安全敏感点**

- 保持 `turn.received`、`assistant.delta`、`tool.started`、`tool.completed`、`turn.completed` 等事件驱动的消息更新；完成态应复用同一消息对象，不能在流结束时无条件重建全部消息。
- 断流恢复通过有限次 `apiGetAgentTurn` 轮询；失败/取消可重试，但不得自动重复 commit。
- 发送、取消、审批、提交、导入预览、实体选择和队列请求的错误需保留当前可操作状态；不要用装饰性 loading 覆盖全部工作台。
- 页面当前无 `defineProps`/`defineEmits`；不要把内部 refs 当成可供父组件调用的公共 props/emits。

### 5.2 `/approvals`、`/approvals/:id`：AgentApprovalsView.vue

没有 `stores/approval.js`。页面局部维护 `approvals`、`selected`、`loading`、`busy`、筛选状态，并调用：

- `GET /api/v1/agent/approvals?status=` 列表。
- `GET /api/v1/agent/approvals/{id}` 详情。
- `POST /api/v1/agent/approvals/{id}/approve` 批准并由服务端执行 R4 executor。
- `POST /api/v1/agent/approvals/{id}/reject` 拒绝。

当前筛选为全部、待审批、已完成、已拒绝、失败、已过期；列表选择后路由改为 `/approvals/{id}`。页面按 `actionType` 渲染账本导入、删除账本、回收站永久清除、成员/角色和 `task.*` R4 action。

**必须保持的业务/表现信息**

- 高风险页明确展示 R4、审批状态、审批编号、创建/过期时间和执行影响。
- 导入显示预计写入/重复跳过/错误跳过、文件、模板、重复策略和最多前 50 行解析明细。
- 删除账本、回收站永久清除显示冻结快照、影响数量、资源类型、revision；任务审批使用服务端 `previewRows`、`stats`、`typeLabel`、`approveLabel`、`returnPath`，不要用账本字段硬套任务 action。
- 仅 `PENDING` 显示拒绝/批准；完成、拒绝、失败、过期状态显示结果并提供返回路径。批准前后会重新校验权限、revision、OWNER/系统角色保护、用户隔离和幂等，UI 不能暗示“只要页面点按钮就必定成功”。
- 当前无 props/emits；不是独立 `ApprovalList`/`ApprovalDetail` 组件契约。

## 六、MCP 与 OAuth 外部流程

### 6.1 `/mcp/actions/confirm`：McpActionConfirmationView.vue

实际输入是 `route.query.token`。页面调用：

- `GET /api/v1/mcp/actions/confirmation?token=`：读取 action。
- `POST /api/v1/mcp/actions/confirmation/approve?token=`：批准并冻结参数。
- `POST /api/v1/mcp/actions/confirmation/reject?token=`：拒绝。

页面不调用原稿所写的 `/api/v1/mcp/actions/:id/approve` 或 `/commit`。它展示工具名、action summary、MCP client/token 名称、风险等级、创建/过期时间、Action ID、结构化 preview 和冻结 input。

批准语义必须保留：

- `R2` 允许在原 MCP client 具备对应 commit scope 时由外部客户端继续显式调用 `agent.action.commit`；批准页本身不写业务数据。
- 非 R2（尤其 R3/R4）批准后仍禁止 MCP commit；参数变化必须重新 prepare。
- `COMPLETED`、`CONFLICT`、`FAILED`、`DENIED`、`CANCELLED`、`EXPIRED` 的结果文案必须区分；冲突不得“尽力覆盖”。
- 页面是外部流程，`App.vue` 隐藏底部导航。确认链接缺 token、过期或 API 错误时显示错误卡片和返回工作台，不可渲染成空白成功态。
- 当前视图无 props/emits；`token` 只来自 URL，不从 localStorage 取。

### 6.2 `/oauth/consent`：McpOAuthConsentView.vue

页面从 query 读取 `response_type`、`client_id`、`redirect_uri`、`scope`、`state`、`code_challenge`、`code_challenge_method`、`resource`，映射为 API command。

- 预览：`GET /api/v1/mcp/oauth/authorization`，显示 client 名称、回调 origin、scope 说明和可访问账本。
- 决策：`POST /api/v1/mcp/oauth/authorization/decision`，提交 `request`、`approved`、`bookIds`；成功后使用服务端返回的 `redirectUrl` 调 `window.location.assign`。
- scope 当前包括账本/工时/任务的 read、prepare、commit 文案；prepare 只生成预览和站内确认，commit 仅提交获批的低风险 R2 action。不要在视觉层删除 scope 明细或账本选择范围。
- 有账本列表时至少选择一个；拒绝同样走服务端决定并重定向，不是只关闭页面。请求无效、PKCE 不符、回调不可信等错误要保留错误态。
- 该页是外部流程，不显示底部导航；无 props/emits。

MCP 设置、PAT、OAuth grant/client、诊断和协议事件的 API wrapper 还包括：`apiListMcpTokens`、`apiCreateMcpToken`、`apiRevokeMcpToken`、`apiPurgeMcpToken`、`apiListMcpOAuthGrants`、`apiRevokeMcpOAuthGrant`、`apiGetMcpDiagnostics`、`apiListMcpOAuthClients`、`apiDisconnectMcpOAuthClient`、`apiListMcpProtocolEvents`。本审计没有把它们虚构成上述三个视图中的子组件；它们主要由设置页或外部协议使用，重设计时要通过实际调用位置单独核对。

## 七、工具箱

### 7.1 `/tools/:tool`：ToolsView.vue

实际工具数组只有：

| key | 面板 | 功能 |
|---|---|---|
| `mortgage` | `MortgagePanel.vue` | 单一/组合房贷、还款计划、提前还款模拟 |
| `tax` | `TaxPanel.vue` | 累计预扣、社保估算/手填、年终奖测算 |
| `date` | `DatePanel.vue` | 日期差、日期加减、工作日推算 |
| `quit` | `QuitSmokingPanel.vue` | 戒烟记录、渴望、恢复里程碑、焦油/一氧化碳估算 |

`ToolsView.vue` 是路由 wrapper：根据 `route.params.tool` 计算 active panel，左侧 `router-link` 工具轨道和右侧动态 `<component :is=
`ToolsView.vue` 是路由 wrapper：根据 `route.params.tool` 计算 active panel，左侧 `router-link` 工具轨道和右侧动态 `<component :is="activeTool.panel" />`。面板没有定义 props/emits，状态都在面板内部。桌面使用约 236px 工具轨道；900px 以下变为可横向滚动的工具 tab/紧凑导航，360px 以下还有窄屏规则。工具页的“计算类工具不会上传数据”文案只适用于计算面板，不适用于戒烟服务端记录。

### 7.2 房贷、个税、日期

- `MortgagePanel.vue`：`mode` 为 `single|combined`；单笔输入金额、年利率、年限、等额本息/等额本金；组合贷分别输入商贷和公积金金额/利率/年限；可启用提前还款，输入已还期数、金额并选择缩短期限/降低月供策略。`amortize`、`amortizeCombined`、`prepaymentPlan` 是纯函数，金额按整数分计算并处理末期残差。输入错误由计算结果捕获并在面板显示，不可在视觉重设计时吞掉错误。
- `TaxPanel.vue`：月收入、专项附加扣除、其他月扣除、测算月数；社保支持“按比例估算/直接填合计”；另有社保基数、年终奖。`monthlyWithholding`、`annualTax`、`bonusTaxSeparate`、`compareBonus`、`socialInsuranceEstimate` 是纯函数；月份要求 1–12，负值/无效收入和缴费基数由函数抛出并转为面板错误。
- 房贷和个税均调用 `useToolPreference('mortgage'|'tax', { read, apply, delay: 900 })`。该 composable 登录在线时 `GET/PUT /api/v1/tools/{tool}/preference`，带 `If-Match` revision，深度 watch 防抖保存；加载、已恢复、保存中、已保存、冲突、离线、失败都应保留。不是 `localStorage` 持久化，也不是每个工具都使用此 API。
- `DatePanel.vue`：日期差、日期加减、工作日推算；纯前端调用 `dateMath.js`，工作日依据 `appStore.holidays` 的 `off` 字段并回退周末规则。日期格式要求 `YYYY-MM-DD`；区间过大或工作日推算超出保护范围会抛 `RangeError`。它不调用 tool preference API，也没有服务端保存。

### 7.3 `QuitSmokingPanel.vue`：戒烟记录

戒烟不是纯前端计算面板，使用 `useQuitSmokingStore` 和在线 `/api/v1/tools/quit-smoking/**` 资源：

| 操作 | API |
|---|---|
| 读取设置/汇总 | `GET /settings`、`GET /summary` |
| 读取日记录/渴望 | `GET /days?from=&to=`、`GET /cravings?from=&to=` |
| 保存设置 | `PUT /settings`，`If-Match` |
| 保存某日吸烟数 | `PUT /days/{date}`，`If-Match`；今天走乐观更新，历史日期保存后刷新 summary |
| 新增渴望 | `POST /cravings`，带 `Idempotency-Key` |
| 修改/删除渴望 | `PUT/DELETE /cravings/{id}`，`If-Match` |

实际 store 行为和表现：

- 首次加载并行读取设置、summary、最近 90 天 days、最近 30 天 cravings。服务端按账号时区返回 `summary.todayDate`；客户端不能自行把本地日期当服务端“今天”。
- 今日操作为 `-1`、`+1`、清零；数值限制为 0–200，并做乐观更新，失败回滚。历史补录可选最近 90 天，已有日期会回填原支数并明确提示保存会覆盖；未来日期由服务端拒绝。
- 渴望表单强度 1–5、触发场景、备注最多 120 字、忍住/没忍住；新增带幂等键，已有记录可切换忍住状态或删除，错误回滚。
- 设置包含开始戒烟时间、基线每日支数、每包价格、每包支数、香烟类型、每支焦油和一氧化碳；切换预设类型会回填 mg 数值，用户仍可调整。保存时把 `datetime-local` 转为 ISO，并提交浏览器时区。
- 页面显示恢复里程碑、30 天日期格、焦油/一氧化碳估算和免责文案。30 天日期格是 `<ol class="heat">` 的 CSS 状态列表，不是 ECharts；原稿的 “HeatMap ECharts” 应删除。
- 该模块权限由后端 `tools:read`/`tools:write` 方法权限控制；页面文案明确“不参与离线同步”。

## 八、共享 UI 组件契约与视觉敏感点

本分片涉及的共享组件实际契约如下：

- `Button.vue` props：`variant`（默认 `ink`）、`size`、`type`、`disabled`；透传 slot；没有 emits。
- `Input.vue` props：`modelValue`、`type`、`min`、`max`、`step`、`placeholder`、`disabled`；emits `update:modelValue`、`change`，`change` payload 是字符串值。
- `Textarea.vue` props：`modelValue`、`rows`、`placeholder`；emit `update:modelValue`。
- `Dialog.vue` props：`open`、`title`、`contentClass`；emit `update:open`；支持默认 slot、`title` slot 和 `footer` slot。
- `Toggle.vue` props：`modelValue`、`disabled`；emit `update:modelValue`。
- `Empty.vue` prop：`description`。
- `LedgerReportChart.vue` 详见 StatsView 一节；它不是 ReportsView 的封装。

只做视觉重设计时应优先保留原生语义、aria label、`role=tab`/`aria-selected`、`role=img`、`details` 数据表、按钮 disabled 条件和输入类型。颜色、间距、圆角、字体、边框、动画可以改，但以下内容不能改：

1. 任何 `router.push` 目标、route query、重定向路径和外部 `window.location.assign`。
2. API wrapper、HTTP method、payload 字段、`If-Match`/`Idempotency-Key`、错误处理、加载/保存/冲突状态。
3. ECharts series 数据、字段映射、点击回调、图表实例创建/销毁、主题 MutationObserver 和 ResizeObserver。
4. Agent SSE 事件、消息对象复用、滚动跟随、队列 revision、action 风险分支和审批边界。
5. 工具纯函数、服务端戒烟资源、账号隔离、服务端时区和权限文案。

## 九、测试与验收分类

### 9.1 直接相关的源码单测

- `frontend/src/stores/worktime.test.js`：设置/记录读取、资源 API URL、创建/更新/删除、revision、午休接口、导入/清空等 store 行为。
- `frontend/src/utils/calc.test.js`：工时、工资、法定工作日和日期边界计算。
- `frontend/src/utils/worktimeChart.test.js`：柱状图、零基线、工时/加班堆叠、标准工时 markLine、坐标轴 token、标签抽稀。
- `frontend/src/components/tools/mortgage.test.js`：金额精度、还款方式、组合贷和提前还款。
- `frontend/src/components/tools/tax.test.js`：累计预扣、奖金比较、社保估算和输入边界。
- `frontend/src/components/tools/dateMath.test.js`：日期解析、日期差、日期偏移、节假日/工作日和跨度保护。
- `frontend/src/components/tools/quitSmoking.test.js`：戒烟日期/热力状态、连续天数、省钱与物质估算、里程碑纯函数。
- `frontend/src/stores/app.test.js`：主题/会话/节假日和账号状态相关行为。
- Agent 相关纯函数/恢复测试包括 `frontend/src/utils/agentMessageRecovery.test.js`、`agentEntryPreferences.test.js` 等；Agent 主视图不是通过一个 `agent.js` store 单测保护。

### 9.2 E2E 与视觉/无障碍

- `frontend/e2e/worktime-resource.spec.js`：`/punch` 和 `/records` 真实资源读取/新增/修改/删除；并断言移除的旧 API alias 不应请求。
- `frontend/e2e/visual-a11y.spec.js`：包含 `/punch`、`/records`、`/stats` 等工时页的多视口/主题/无障碍与布局检查，也覆盖账本、设置和移动端导航。它不能证明 `/reports`、工具箱或外部 OAuth/MCP 已完整验收。
- `frontend/e2e/agent-chat.spec.js`：主要从首页入口打开 Agent，覆盖 SSE 首次回复、刷新恢复、实体消歧、动作卡片、工时/账本 action、R4 审批跳转、队列排序/取消/重试、滚动和分组等。
- `frontend/e2e/destructive-approval.spec.js`：回收站永久清除和账本删除审批。
- `frontend/e2e/member-role-approval.spec.js`：成员和角色审批。
- `frontend/e2e/settings-layout.spec.js`：设置页布局，不等同于 MCP OAuth/确认全流程。
- 工具箱目前主要由 `mortgage.test.js`、`tax.test.js`、`dateMath.test.js`、`quitSmoking.test.js` 覆盖纯函数；从当前 `frontend/e2e` 文件清单未确认有四个工具面板的完整浏览器业务 E2E。
- 从当前 `frontend/e2e` 文件清单未确认 ReportsView、McpActionConfirmationView、McpOAuthConsentView 的完整浏览器 E2E；它们的真实在线权限、重定向、打印/主题和错误态不能仅凭源码测试或构建通过宣称验收。

### 9.3 重设计批次的最低门禁

视觉批次至少运行：

```bash
cd frontend && npm test
cd frontend && npm run typecheck
cd frontend && npm run api:check
cd frontend && npm run build
cd .. && git diff --check
```

涉及 Agent/MCP、权限、API 或数据字段时，不应修改本文件之外的源码来“修测试”；应把行为断言视为不可修改。只约束 class、CSS、色值和布局的源码文本断言可以随视觉批次调整，但必须在批次报告列出文件/行号、原断言、新断言和理由。

### 9.4 必须记录的浏览器验收

根据仓库规范，视觉-only 批次仍需在 `docs/前端手工检查清单.md` 记录真实页面验收：

- 工时：`/punch`、`/records`、`/stats`、`/worktime/settings`；1440/768/390 或代表性桌面/移动宽度；亮/暗主题；输入、保存、删除、午休范围、导入导出和空态。
- 报表：`/reports` 周/月、前后周期、刷新、总结生成/失败、五类图表、主题重绘和浏览器打印。
- Agent：`/agent/chat` 会话/分组/队列/SSE/action；`/approvals/:id` R4 影响预览与批准/拒绝；真实账号和权限隔离。
- MCP：带真实合法 query 的 `/oauth/consent` 和带 token 的 `/mcp/actions/confirm`；授权/拒绝重定向、scope/账本选择、过期/冲突错误和外部流程无底栏。
- 工具：四个 `/tools/mortgage|tax|date|quit`，窄屏工具导航、输入错误、参数回填；戒烟在线读写、冲突/失败、补录边界和不把“热力图”误测为 ECharts。

若后端、登录态、浏览器自动化或真实 MCP client 不可用，应把对应项目记为“待验/阻塞”，不能用 `npm test`、构建成功或静态代码阅读替代。

## 十、无法仅由当前源码确认的事项

1. 本审计没有重新启动后端、登录真实账号或执行浏览器手工验收，因此不能独立确认线上数据、真实权限、跨设备偏好、MCP client 兼容性或截图结果。
2. `frontend/e2e` 未覆盖所有路由；尤其 Reports、OAuth/MCP 外部流程和工具箱面板的完整视觉/交互验收需按第 9.4 节补证。
3. 后端最终 DTO 校验细节、`WorktimeController` 的具体错误码和报告/工具服务端汇总口径，应以对应 Java controller/service 和 OpenAPI schema 为最终契约；本文件只记录前端已调用的字段和可见行为。
4. `frontend/docs/前端手工检查清单.md` 中已有的历史截图/验收记录未在本次审计中逐张复核，不能把其日期或结论自动迁移为当前批次通过。
5. 视觉重设计的最终 token、断点数值和动效参数不在本基线中规定；只能在不改变上述结构、语义和业务状态的前提下由设计批次确定。

---

**相关文件（源码依据）**

- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/router/index.js`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/PunchView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/RecordsView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/StatsView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/WorktimeSettingsView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/ReportsView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/AgentChatView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/AgentApprovalsView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/McpActionConfirmationView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/McpOAuthConsentView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/ToolsView.vue`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/stores/worktime.js`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/stores/quitSmoking.js`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/components/tools/`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/packages/api-client/src/index.js`
- `/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/e2e/`
