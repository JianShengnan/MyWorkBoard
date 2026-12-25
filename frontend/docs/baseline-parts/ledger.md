# 账本模块基线清单

> 盘点范围：`frontend/src/router/index.js`、`frontend/src/views/Ledger*.vue`、`frontend/src/components/ledger/`、账本 store/API 调用、账本相关 e2e 和单元测试。本文只记录当前源码可确认的事实，供视觉-only 重设计使用；不把目标设计或未验证能力当作现状。

## 1. 路由、导航与查询参数

`frontend/src/router/index.js` 当前有 6 条账本路由，均没有路由级权限守卫；页面内部根据当前账本、联网状态和权限决定可操作性。

| 路由 | 视图 | 主要用途 | 视觉重设计需要保留的 URL 状态 |
|---|---|---|---|
| `/ledger` | `LedgerView.vue` | 总览、AI 记账、账户/分类/预算快捷管理、导入和 CSV 导出 | 页面内部状态；总览不是报表页 |
| `/ledger/transactions` | `LedgerTransactionsView.vue` | 流水分页、筛选、平铺/按天展示、编辑/复制/删除、同步状态 | `range=all`、`from`、`to`、`kind`、`accountId`、`primaryCategoryId`、`secondaryCategoryId`、`merchantId`、`memberId`、`projectId`、`payee`、`project`、`member`、`note`；`action=create` 可直接打开新建流水（可带 `date`） |
| `/ledger/reports` | `LedgerReportsView.vue` | 可配置报表 Tab、多种统计图表、PNG/PDF 导出、月度 AI 分析 | `report`、`scope=year|month|custom`、`period`、自定义范围的 `from`/`to`；图表点击会跳转流水页并带实体/分类筛选 |
| `/ledger/manage` | `LedgerManagementView.vue` | 账户、分类、商家、项目、成员/角色、账本、回收站、操作日志 | `view=accounts|categories|merchants|projects|members|books|recycle|audit`；成员页另有 `section=members|roles` |
| `/ledger/conflicts` | `LedgerConflictsView.vue` | 同步冲突三栏对照、逐字段合并、拒绝记录 | `id` 可定位并高亮指定冲突 |
| `/ledger/scheduled-tasks` | `LedgerScheduledTasksView.vue` | 周期流水定时任务的创建、启停、立即执行、删除 | 当前未发现页面专用查询参数 |

`frontend/src/config/moduleNavigation.js` 的账本导航还把账户、成员与权限、回收站、操作日志映射到 `/ledger/manage` 的不同 `view` 查询参数。重设计不能只保留 6 个 pathname 而丢失这些入口和 query。

## 2. 共享账本组件契约

以下是 `frontend/src/components/ledger/` 中可确认的 Vue 组件契约。视觉改造可以改模板结构和样式，但不能改变这些数据流；没有声明 emits 的组件不要臆造双向绑定。

### 2.1 表单、筛选与资源组件

- `LedgerTransactionEditor.vue`
  - props：`model`（必填对象）、`accounts`、`categories`、`kinds`、`merchantOptions`、`memberOptions`、`projectOptions`、`usageTransactions`（均默认为空数组）、`lockKind`（布尔值）。
  - 不声明 emits；通过传入的 `model` 对象直接修改表单字段。
  - 收入/支出要求分类；转账显示转出账户和转入账户，并排除与转出账户相同的转入账户。金额为 `number` 输入，最小值 `0.01`、步长 `0.01`；备注最多 500 字符。
  - 内嵌 `LedgerCategoryCombobox`。
- `LedgerCategoryCombobox.vue`
  - props：`modelValue`、`kind`（必填）、`categories`、`usageTransactions`、`primaryPlaceholder`、`secondaryPlaceholder`。
  - emits：`update:modelValue`、`change`。
  - 只接受与 `kind` 对应的二级分类；一级/二级均为可输入检索的下拉组合框，并按最近流水使用频率排序。
- `LedgerTransactionFilters.vue`
  - props：`model`（必填对象）、`accounts`、`categories`、`kinds`、`merchantOptions`、`memberOptions`、`projectOptions`。
  - emits：`update({ key, value })`、`reset`、`reset-period`、`quick-period('month'|'year')`。
  - 含日期范围、快速周期、流水类型、账户、一级分类、二级分类、商家、成员、项目、备注等筛选字段。选择一级分类会清空二级分类。
- `LedgerResourceIcon.vue`
  - props：`icon`、`type`、`color`、`title`、`compact`。
  - 资源图标可能出现在账户、分类、项目等列表和流水明细中，颜色由资源数据传入。
- `LedgerActionIcon.vue`
  - props：`action`（必填）、`label`（必填）、`type`（默认 `button`）、`disabled`。
  - 通过按钮事件向父级冒泡，不声明 emits；图标 action 包括新增、编辑、删除、复制、下载、PDF、显示/隐藏、刷新、筛选、上传、分页和确认/取消等。
- `LedgerIconPicker.vue`
  - props：`modelValue`、`label`、`type`；emits：`update:modelValue`。
  - 以 `type` 决定可选图标，按钮使用 `aria-pressed`。
- `LedgerBookSwitcher.vue`
  - 组件自身提供当前账本下拉和“新建账本” Sheet；新建表单字段为名称（必填、最多 120 字符）、币种（必填、最多 3 字符）、初始化方式 `EMPTY|SYSTEM_TEMPLATE|COPY`，复制模式还要求来源账本。
  - 当前源码搜索未发现它被上述账本视图挂载；不要把它记录成现有页面必然可见的控件。组件内部使用 `useLedgerStore()`，切换或创建成功派发 `ledger-book-changed`，失败通过 message 报错。
- `LedgerReportChart.vue`
  - props：`option`（必填）、`ariaLabel`（默认“账本报表图表”）、`height`（默认 `280px`）、`showTable`（默认 `true`）。
  - emits：`chart-click`，把 ECharts click 参数传给父级。
  - 同时提供图表下的可访问数据表（受 `showTable` 控制），用 `ResizeObserver` 自适应，用主题属性变化重建/更新图表；尊重 `prefers-reduced-motion`。
- `LoadingOverlay.vue`
  - props：`open`、`label`（默认“正在加载…”）；无 emits。渲染 `role=status`、`aria-live=polite` 的全屏遮罩。

`Card`、`Dialog`、`Drawer`、`Sheet`、`Empty`、`Table`、`Toggle`、`TabsRoot/TabsList/TabsTrigger` 等是通用 UI 或 Reka UI 组件，不属于 `components/ledger`，但账本页面依赖其 Dialog/Drawer/Sheet 的打开关闭、焦点和键盘行为。

## 3. 页面行为与视觉敏感点

### 3.1 `/ledger` 总览（`LedgerView.vue`）

- 首次挂载调用 `ledgerStore.init({ waitForRemote: false })`，使用 store 投影的当前账本、账户、分类、商家、成员、项目、交易和预算；在线时另调用 `apiListLedgerBudgets(bookId, month)`。
- 顶部动作包括“自然语言记账”“导出 CSV”“导入 CSV/Excel”；导入先产生预览并跳转审批中心，不是直接写入流水。页面也提供“记一笔”、AI 规则管理、账户/分类/预算快捷管理和首页卡片编辑/恢复默认。
- AI 记账流程：`apiLedgerAiPreview(bookId, text)` 生成尚未入账的草稿；用户可以逐条改类型、金额、日期、账户、转入账户、分类、商家、成员、项目和备注；需要处理警告、核对需要复核的分类，且“记住关键词”必须为 2–80 字并出现在原备注或商家中；确认调用 store 的 `confirmAi`，再写入账本。分类关键词规则支持新增、编辑、启用/停用、删除，调用 `apiCreateLedgerAiCategoryRule`、`apiUpdateLedgerAiCategoryRule`、`apiDeleteLedgerAiCategoryRule` 等。
- 普通流水保存前调用 `ledgerTransactionDraft`：收入/支出要求当前账本中存在且匹配类型的二级分类；商家、成员、项目若填写则必须能在当前账本选项中找到；转账要求转入账户，且不能与转出账户相同；金额转为数字，接口/同步错误统一显示错误消息。删除前有确认 Dialog，删除后不再计入统计。
- 总览有可拖拽的汇总卡片与内容卡片，配置存于 `localStorage` 键 `ledger-home-widgets-v1`；主题变化重绘 5 个 ECharts 实例（按日支出、支出分类、月度柱状收支、月度折线收支、预算环图）。不要把总览的这些图表误写成 `/ledger/transactions` 的图表。
- 交互跳转：账户概览可进入 `/ledger/transactions?accountId=...&range=all`；日历日期可进入流水页的 `from/to`；当前账本变化通过 `ledger-book-changed` 事件触发刷新。
- 表现层敏感点：总览卡片拖放、空预算/空流水状态、AI 草稿多行表单、导入进度状态、加载遮罩、在线/离线提示、暗色主题 ECharts token、≤1023px 的卡片网格和 ≤767px 的窄屏布局。

### 3.2 `/ledger/transactions` 流水明细（`LedgerTransactionsView.vue`）

- 页面标题动作：筛选、设置显示列、（有写权限时）记一笔。同步状态栏显示在线/离线、待同步数量、当前账本冲突和拒绝；拒绝记录可导出 JSON，冲突链接到 `/ledger/conflicts`。
- 桌面端为可配置列的表格，列可显示/隐藏、拖拽排序、固定/取消固定、拖拽表头手柄调整宽度；支持表头排序、搜索商家/项目/成员/备注、平铺或按天分组。按天视图有日期分隔行及收入/支出汇总。移动端使用流水卡片列表，不应在重设计时误删操作按钮或日期/账户/分类/成员/项目/备注信息。
- 每行按权限显示复制、编辑、删除。编辑和复制打开 `LedgerTransactionEditor` Sheet；删除打开确认 Dialog。筛选桌面使用 Dialog，窄屏使用 Drawer；列设置使用 Drawer。
- 服务端在线模式调用 `apiListLedgerTransactions(bookId, { page, pageSize, sort, direction, q, ...filters })` 分页；本地/离线模式用 store 投影。分页页大小选项、当前页、上一页/下一页和收入/支出合计是用户可见行为。
- 新建流水默认账户优先取 URL/当前筛选账户（该账户仍存在时），否则取最近使用账户；成员默认取当前用户在当前账本中的成员名。`lockKind` 仅在编辑转账时锁定流水类型。
- `canWriteOwn` 为账本主人或具有 `TRANSACTION_OWN_WRITE`/`TRANSACTION_ANY_WRITE` 的成员；`canWrite(item)` 允许主人或 `TRANSACTION_ANY_WRITE` 操作全部流水，`TRANSACTION_OWN_WRITE` 只能操作本人创建的流水。无写权限时应保留阅读、筛选和分页，不应展示写入按钮。
- 表现层敏感点：`localStorage` 键 `ledger-transactions-display-mode`、`ledger-transaction-columns-v2`；桌面表格 sticky 列和表头、横向滚动、表格内部纵向滚动、按天分隔行；`@media` 主要断点为 767px（桌面表格/移动列表）及更窄的 480px/360px 细化布局。不要把移动卡片改回横向溢出的桌面表格。

### 3.3 `/ledger/reports` 报表（`LedgerReportsView.vue`）

- 顶部 Tab 可从报表库添加/移除并拖拽排序，至少保留一个；配置存于 `localStorage` 键 `ledger-report-tabs-v1`。当前选中的报表和时间范围同时同步到 URL query。
- 报表选项包括：基础统计、分类、账户、商家、月份、支出分类、收入分类、账户明细、成员、项目分类、项目。不同报表包含账户/负债/净资产、收支趋势、分类/商家/成员/项目占比与排名、账户流入/流出/净流入等图表和表格；图表/排名项可点击跳转流水页并带分类、账户、商家、成员或项目筛选。
- 时间范围支持按年、按月、自定义；自定义范围要求合法日期且开始日期不晚于结束日期。左右按钮按当前模式移动上年、上月或同长度周期。
- 支持导出当前报表 PNG（`html2canvas`）和打印 PDF；导出态有加载/禁用状态，导出的克隆内容会隐藏 Tab、导出按钮和日期选择器。
- “DeepSeek 分析”仅在在线且按月范围可用，调用 `apiLedgerMonthlyAnalysis(bookId, payload)`；按年/自定义或离线时应保持禁用和说明文案。报表加载有安全超时保护。
- `LedgerReportChart` 的 `chart-click`、可访问表格、响应式 resize、主题变量（收入/支出/强调色/坐标轴/网格/卡片）和 reduced-motion 是表现层不可破坏的契约。当前页面源码直接定义许多内联排名/表格子组件，不能只盘点 `components/ledger`。

### 3.4 `/ledger/manage` 管理（`LedgerManagementView.vue`）

- 管理 Tab 为账户、分类、商家、项目、成员、账本、回收站、操作日志；成员 Tab 内有“成员管理”和“角色与权限”子 Tab。账户有资产/负债范围；分类有支出/收入范围；资源列表可切换是否显示已隐藏项。
- 账户、分类、商家、项目支持新增、编辑、隐藏/显示、删除；账户还展示净资产、总资产、总负债。成员支持添加/编辑/移除，角色支持新增/编辑/删除；系统角色不可编辑/删除。账本支持新建、切换、编辑/删除相关操作及导出 XLSX。回收站支持分页、恢复、永久删除和清空；日志支持分页。
- 管理数据依赖 `ledgerStore.init()`；在线时调用 `apiListLedgerBooks()`、`apiListLedgerRecycle(bookId, { page, pageSize })`、`apiListLedgerAuditLogs(bookId, { page, pageSize })` 和 `apiDownloadLedgerExport(bookId, 'xlsx')`。管理页离线时明确报错“账本管理需要联网”。
- `can(permission)` 由 OWNER 或当前账本权限决定：资源写操作使用 `RESOURCE_MANAGE`，成员操作使用 `MEMBER_MANAGE`，角色操作使用 `ROLE_MANAGE`，清空/永久清除使用 `RECYCLE_ALL`。成员和角色的新增、编辑、移除/删除及部分账本高风险操作走站内 R4 审批，成功后会跳到 `/approvals/:id`，不能在视觉改造中改成直接保存。
- 管理 Tab 持久化键为 `salary-sync:ledger-management-view`，成员子 Tab 键为 `salary-sync:ledger-member-section`；URL query 会优先于本地持久化值。900px 以下表格切换为卡片/窄布局，重设计需保留操作与权限隐藏关系。

### 3.5 `/ledger/conflicts` 冲突（`LedgerConflictsView.vue`）

- 首次进入初始化 store；在线时先 `syncNow()`，再 hydrate，只展示当前账本尚未自动合并的冲突以及拒绝记录。页面支持重新检查、全部采用服务端、导出拒绝记录。
- 每条冲突显示字段、上次同步（base）、本地、服务端四列；有冲突字段时按字段选择本地或服务端，不能由本地改动覆盖的字段显示“沿用服务端”。支持采用服务端版本、保留本地并重试、按所选合并后重试。删除冲突或服务端实体已不存在时不提供字段合并。
- `ledgerConflictModel.js` 负责 `buildConflictRows`、差异排序、可见字段、默认选择、合并 payload、删除/服务端实体缺失判断。处理失败时本地数据保留；`rowsCache` 按冲突 ID 缓存三栏对照。`?id=` 用于定位/高亮冲突。
- 表现层敏感点：冲突表格在 ≤767px 改成带 `data-label` 的块级布局；本地/服务端变化高亮、冲突字段标记、批量操作 busy/加载状态、拒绝区块和空状态不可省略。

### 3.6 `/ledger/scheduled-tasks` 定时任务（`LedgerScheduledTasksView.vue`）

- 在线读取 `apiListLedgerScheduledTasks(bookId)`；创建、更新、执行、删除通过 store 的 scheduled-task command（对应 `apiCreateLedgerScheduledTask`、`apiUpdateLedgerScheduledTask`、`apiRunLedgerScheduledTask`、`apiDeleteLedgerScheduledTask`）。离线时不显示可用的远程任务列表。
- 创建表单支持任务名称、任务类型、开始日期、日历规则或间隔规则。日历规则包括一次、每日、每周、每月（每月几号或第几周星期几）、每年；周期流水 payload 支持流水类型（支出、收入、借入、借出、收债、还债）、金额、账户、二级分类和备注。
- 周期流水为收入/支出时必须选择同类型的二级分类；金额为必填且最小 `0.01`。每月第 5 个星期规则可能在某月不执行，页面显示提示；年度日期会按月份最大天数校正。
- 用户可新增、启用/停用、立即执行、删除任务。立即执行的结果区分已生成流水、该日期已执行（幂等）和未执行；删除使用浏览器确认。

## 4. Store、API 与同步边界

- 账本页面主要使用 `useLedgerStore()`，其初始化会加载当前账本及账户、分类、商家、成员、项目、角色、交易、预算等本地投影；在线时与服务端同步。核心同步 API 为 `apiPullLedgerSync`、`apiPushLedgerSync`，写入优先经 store command facade，不能在视觉重设计中改为直接改响应式数组。
- store/API 还覆盖账本与资源 CRUD、分页流水、预算、回收站恢复/清除、审计日志、周期任务、AI 预览/确认、AI 分类规则、导入预览和审批准备。可确认的页面直接 API 包括：`apiListLedgerTransactions`、`apiListLedgerBudgets`、`apiLedgerAiPreview`、`apiLedgerMonthlyAnalysis`、`apiListLedgerScheduledTasks`、`apiListLedgerBooks`、`apiListLedgerRecycle`、`apiListLedgerAuditLogs`、`apiDownloadLedgerExport`。
- 离线新增/编辑/删除会先更新本地投影并进入 oplog；联网后自动 push/pull。同步冲突和拒绝是用户可见状态，用户可刷新、裁决或导出拒绝记录。数据按用户和当前账本隔离。

## 5. 校验、权限与错误状态清单

视觉改造不得隐藏以下行为：

- 流水：金额必须大于 0（输入层为 `0.01` 起）；日期和账户必填；转账必须有不同的转入账户；收入/支出必须有匹配类型的二级分类；商家、成员、项目若填写必须来自当前账本；备注最多 500 字符。
- AI 草稿：金额、日期、账户、成员必须有值；收入/支出要求分类；转账要求不同的转入账户；存在 warning、待复核分类或非法记忆关键词时不能确认全部。
- 预算：月份必须为 `YYYY-MM`；金额必须为有限数且大于 0；非月度总预算时必须选择下拉中的一级或二级支出分类。
- 管理：管理操作要求在线；操作按钮按权限隐藏；高风险成员/角色/账本/回收站操作进入审批边界。
- 定时任务：周期收入/支出要求匹配类型二级分类；金额最小 `0.01`；月/年日期规则受月份天数限制。
- 报表：自定义开始/结束日期均有效且开始不晚于结束；月度 AI 分析要求在线且按月。
- 错误消息优先使用服务端 `detail`，其次使用异常 `message`，最后使用页面默认中文文案；加载、保存、删除、导入、导出、同步和冲突处理均有 busy/disabled 状态。离线成功文案应明确“已离线保存/删除，联网后自动同步”。

## 6. 测试与验收分类

### 6.1 账本专用单元/源码行为测试

- `frontend/src/components/ledger/ledgerCategoryMatcher.test.js`：一级/二级分类匹配与父级查找。
- `frontend/src/components/ledger/ledgerPreferences.test.js`：流水草稿生成、二级分类/商家校验、转账分类处理、表单回填、常用选项排序。
- `frontend/src/components/ledger/ledgerAiReview.test.js`：AI 分类待复核、草稿可确认、记忆关键词和审核 payload。
- `frontend/src/components/ledger/ledgerAiApi.test.js`：AI 分类规则/确认 API 调用契约。
- `frontend/src/components/ledger/chartPalette.test.js`：图表资源颜色和调色板行为。
- `frontend/src/views/ledgerConflictModel.test.js`：冲突三栏差异、默认选择和合并模型。
- `frontend/src/utils/ledgerRecency.test.js`：最近流水计算。
- `frontend/src/stores/ledgerCommands.test.js`：离线资源写入、本地投影和 oplog。
- `frontend/src/utils/clientSession.test.js`、`frontend/src/stores/app.test.js`：用户/账本 IndexedDB 与会话隔离、权限范围和离线恢复。
- `frontend/src/components/home/homeAssets.test.js`、`frontend/src/views/calendar/calendarEvents.test.js`：首页账本汇总兜底、日历账本事件结构。

这些测试主要保护功能、数据流、调用关系、权限和同步行为，重设计不得为改颜色、类名或间距而修改其行为断言。若新增源码文本断言，应明确区分表现层断言和行为断言。

### 6.2 Playwright e2e / 视觉无障碍

- `frontend/e2e/offline-ledger.spec.js`：断网新增、编辑、删除，刷新后保留 pending，恢复网络后同步；同步错误、用户/账本隔离及冲突状态。
- `frontend/e2e/member-role-approval.spec.js`：成员和角色变更进入 R4 审批中心，批准后回到管理页。
- `frontend/e2e/visual-a11y.spec.js`：账本总览、流水、报表的路由走查，严重/关键 axe 问题、无横向溢出、无未命名控件、标题层级、移动端点击区、键盘 Dialog 关闭/焦点恢复、报表 Tab 键盘切换；还覆盖桌面/移动视觉基线中的账本页面。
- `frontend/e2e/destructive-approval.spec.js`：高风险破坏性操作必须经过审批确认（账本相关覆盖以测试文件当前内容为准）。
- `frontend/scripts/qa-redesign-baseline.mjs`：基线脚本包含 `/ledger`、`/ledger/transactions`、`/ledger/reports`、`/ledger/manage?view=categories`、`/ledger/conflicts` 等账本路由的登录后内容和截图检查；它不是行为测试，截图仅作为重设计前后视觉证据。

视觉-only 批次仍需按项目要求在真实浏览器中检查桌面和移动宽度、亮/暗主题以及典型空数据、加载、离线、无权限、冲突、审批跳转和导入/导出状态；构建、Node 测试或源码审查不能替代浏览器验收。

## 7. 主题与表现层敏感点汇总

- 账本使用全局主题变量和组件 scoped CSS；ECharts 读取收入/支出、强调色、坐标轴、网格、卡片等 token，并监听明暗主题变化。不要改动 series 数据定义、字段映射、图表点击回调或主题重建逻辑。
- 关键持久化键：`ledger-home-widgets-v1`、`ledger-transactions-display-mode`、`ledger-transaction-columns-v2`、`ledger-report-tabs-v1`、`salary-sync:ledger-management-view`、`salary-sync:ledger-member-section`。
- 关键响应式规则：流水桌面表格/移动卡片以 767px 为主要切换点；管理表格在 900px 以下变窄屏布局；总览卡片在 1023px 以下收缩。桌面 sticky 表格列/表头、横向滚动、图表 ResizeObserver、报告导出克隆、Dialog/Drawer/Sheet 焦点管理均属于表现层敏感点。
- 所有资源颜色、分类图标、收入/支出语义、禁用/警告/错误/冲突状态、空状态和加载状态都应在新视觉下保持可辨识；不能用仅颜色表达冲突或权限，现有文字、`aria-label`、`role` 和可访问表格应保留。

## 8. 当前无法从前端源码确认的事项

- 具体用户是否拥有某项权限、服务端最终授权结果、审批是否会被批准，取决于后端数据和登录账号，不能由基线文档预设。
- 账本 API 的完整字段定义、错误码、分页总数语义和后端金额/日期校验应以 `frontend/packages/api-client` 生成契约及后端实现为准；本文只记录页面实际调用和前端可见校验。
- 浏览器视觉基线、移动端真实设备（Android Chrome/iOS Safari）和不同主题组合的人工结果不由源码盘点得出，必须在《docs/前端手工检查清单.md》中单独记录。
- `LedgerBookSwitcher.vue` 当前未在账本视图中发现挂载点；是否由其他未扫描的动态入口使用，需要运行时进一步确认，本文不把它算入已渲染页面。
