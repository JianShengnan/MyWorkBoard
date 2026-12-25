# 源码静态索引

> 阶段 1 的可复核检索入口。命令均从 `frontend/` 根执行；行号是 2026-12-25 盘点时的快照，源码变更后需重新定位。该索引不把同名 API 包装/客户端声明误认成页面调用，也不替代各领域分片中的操作和权限说明。

## 1. 组件 props / emits / expose 声明

Vue SFC 的对外契约可直接从声明处复核：

```bash
rg -n 'defineProps|defineEmits|defineExpose|props:|emits:' src packages/ui -g '*.vue' -g '*.js'
```

静态声明匹配结果（按组件源文件）约 113 个，包含 `defineProps`/`defineEmits`/`defineExpose` 以及 Options API/`defineComponent` 声明。优先领域索引：

- 外壳、设置、13 个 Home widgets、11 个 `components/ui`：[`shell-home-settings.md`](shell-home-settings.md) §1–§5。
- 账本表单/筛选/图表/图标/加载组件：[`ledger.md`](ledger.md) §2。
- Calendar 与任务扩展组件：[`calendar-and-task-extras.md`](calendar-and-task-extras.md) §2–§3。
- TaskWorkspaceView、TaskRow、TaskQuickAdd、日期/Markdown/筛选契约：[`task-workspace.md`](task-workspace.md) §1、§4–§7。
- 工时、报表、Agent/MCP、工具页面契约：[`worktime-reports-agent-tools.md`](worktime-reports-agent-tools.md) 各模块小节。

不存在组件 `index.js` barrel 时，以实际 `.vue` import 和 SFC 声明为准；`defineExpose` 的父组件引用是额外公开接口，不要只查 props/emits。

## 2. API 调用位置

### 2.1 生产调用者检索（排除测试与生成实现）

```bash
rg -n '\bapi[A-Z][A-Za-z0-9_]*\(' src --glob '!*.test.*'
rg -n '\b(fetch|EventSource)\(' src --glob '!*.test.*'
```

第一条限定 `src/`、排除测试后，盘点时命中 40 个生产源码文件中的 296 处 API 调用表达式；包含 `packages/` 导出/声明时会额外命中定义/转发，不能把它们算作页面调用。按域/文件归纳：

| 调用域 | 主要调用文件 | 常见资源边界 |
|---|---|---|
| 认证/外壳/首页 | `src/stores/auth.js`、`src/stores/app.js`、`src/views/LoginView.vue`、`src/views/HomeView.vue`、`src/components/home/HomeAiWidget.vue` | 登录/注册/刷新/退出、节假日、首页工作台与 Agent 数据 |
| 账本 | `src/stores/ledger.js`、`LedgerView.vue`、`LedgerTransactionsView.vue`、`LedgerReportsView.vue`、`LedgerManagementView.vue`、`LedgerScheduledTasksView.vue`、`LedgerConflictsView.vue`、`src/components/ledger/*` | 同步、流水/预算、资源/角色/审批、报表、导入导出、周期流水 |
| 任务 | `src/stores/tasks.js`、`TaskWorkspaceView.vue`、`TasksEnhancedView.vue`、`TasksInboxView.vue`、`TasksQuadrantView.vue`、`TaskFocusView.vue`、`TaskStatsView.vue`、`TaskNotificationsView.vue`、`TaskAppSettingsView.vue` | 任务/清单/标签/筛选器、提醒/评论/附件/活动、专注、通知、导入导出 |
| 日历 | `TasksCalendarView.vue`、`src/views/calendar/CalendarTaskCard.vue` | calendar layers / lunar、筛选器、专注记录、提醒、focus 更新/删除 |
| 工时/戒烟 | `src/stores/worktime.js`、`src/stores/quitSmoking.js`、Punch/Records/Stats/WorktimeSettings 与对应组件 | 工时记录/设置、节假日、戒烟与烟瘾 |
| 设置/Agent/MCP | `SettingsView.vue`、`AgentChatView.vue`、`AgentApprovalsView.vue`、`McpActionConfirmationView.vue`、`McpOAuthConsentView.vue`、`FloatingAgentAssistant.vue`、`SettingsCalendarPane.vue`、`SettingsPushPane.vue`、`sidebarObjectSync.js` | 模型连接、调用统计、MCP token/OAuth、审批、Agent turn/SSE、CalDAV、push |
| 工具偏好 | `src/components/tools/useToolPreference.js` | 工具偏好读写；面板计算以本地逻辑为主 |

注意：`TaskWorkspaceView.vue` 通过 imports 集中 API 名称，不代表 45 个名字都在该单文件直接调用；`stores/*` 与 helper 也会持有真实请求。全量函数/行号可在 `rg` 输出定位；非 `api*` 的浏览器接口另查 `fetch`、`EventSource` 和 WebSocket。

### 2.2 直接浏览器网络调用

- `src/views/DeskNotifyView.vue`：`EventSource` 连接 ntfy 实时流，断线/失败时 `fetch` 轮询；这是 push 通知链路，不是 api-client 封装。
- 其他原生网络调用需结合 `rg -n '\b(fetch|EventSource|WebSocket)\(' src --glob '!*.test.*'` 复核，勿把无关 DOM `fetch` 名称或注释算作 API。

## 3. ECharts 实例逐项入口

`rg -n 'echarts\.init|init\(.*chart|LedgerReportChart|chartRef' src --glob '*.vue'` 定位实例创建；不要混同 option factory 与真实容器挂载。

- `src/views/LedgerView.vue`：5 个 ref（`dailyRef`、`categoryRef`、`barRef`、`lineRef`、`budgetRef`），按日支出、分类、月收支柱图、月收支线图、预算环图。
- `src/components/ledger/LedgerReportChart.vue`：封装容器与 click/表格/resize/主题响应；`LedgerReportsView.vue` 创建 29 个组件实例。
- `src/views/ReportsView.vue`：5 个 ref（任务、支出、工时、习惯、专注）。
- 合计 39 个。真实 `series`/维度/事件映射不得在视觉批次中改变。

## 4. 自研日历实例

```bash
rg -n 'Calendar(MonthView|TimeGrid|AgendaView|YearView|Sidebar|FilterDrawer|SettingsDialog|TaskPanel|EventCard|TaskCard)' src/views/TasksCalendarView.vue src/views/calendar src/components/home/HomeCalendarWidget.vue
```

真实实例/props/emits 与定位依赖见 [`calendar-and-task-extras.md`](calendar-and-task-extras.md) §2–§3。仓库虽可能保留 FullCalendar 包依赖，但当前 Vue 源码没有 FullCalendar 组件/实例/初始化调用；不可把依赖存在误报成产品使用。

## 5. 源码文本测试分类入口

```bash
rg -n 'assert\.(match|doesNotMatch|equal|deepEqual|ok)|readFile\(' src packages/sync-engine -g '*.test.*'
```

重点源码读取测试：`src/views/tasksEnhanced.test.js`（约 1000 级别断言，行为和纯表现混合）、`src/views/taskMobileSecondBatch.test.js`、`src/views/taskDetailPresentation.test.js`、`src/utils/appShellMetrics.test.js`、`src/components/settings/settingsState.test.js`，以及 Calendar/ledger 分片所列测试。

- 可调整：仅 CSS/class/token/色值/字体/圆角/阴影/间距/纯布局的断言。逐批记录文件:行号、原断言、新断言和纯表现理由。
- 不可调整：路由、数据字段、函数行为、调用关系、API payload、事件/props/emits、校验、权限、同步/离线、ARIA、键盘、焦点、点击区等断言。
- 模糊项按行为断言处理；测试文件即使使用 `assert.match(source, /.../)`，也不能因此把功能契约分类成视觉。

## 6. Playwright/E2E 入口

```bash
rg -n 'test\(|test\.describe|toHaveScreenshot|expect\(.*\)\.toHave|aria-|role=|getBy' e2e -g '*.spec.js'
```

当前 spec：`agent-chat.spec.js`、`destructive-approval.spec.js`、`member-role-approval.spec.js`、`offline-ledger.spec.js`、`settings-layout.spec.js`、`visual-a11y.spec.js`、`worktime-resource.spec.js`。两个 snapshot 文件在 `e2e/visual-a11y.spec.js-snapshots/`。测试依赖 Playwright Chromium/WebKit、E2E global setup 的后端/数据库、临时账号以及页面选择器；样式类选择器可随重设计更新，role/label、流程、接口、登录、无障碍及 viewport 可操作性不能删改。

## 7. 不可变路径快速核查

```bash
git diff --stat <本批起点> -- backend frontend/src/router/index.js frontend/src/stores frontend/src/config/moduleNavigation.js frontend/src/api frontend/packages/api-client frontend/packages/sync-engine
```

预期为空。若采用命名路径引用，保持仓库 AGENTS.md 列出的路径原样；`frontend/src/api/` 当前缺失不构成可在重设计中新增/修改 API 层的许可。

## 8. 生产 API 调用逐行附录

以下是 `src/` 中排除 `*.test.*` 后的 296 处调用表达式；格式为 `文件:行号:函数`。同一行多个调用分别列出。

```text
src/components/FloatingAgentAssistant.vue:175:  const session = await apiCreateAgentSession { id, title: text.slice(0, 24) || '随身 AI 对话' })
src/components/FloatingAgentAssistant.vue:189:    const rows = await apiListAgentMessages sessionId.value)
src/components/FloatingAgentAssistant.vue:219:    await apiStreamAgentTurn id, { clientRequestId: uid(), message: text, deepThinking: false }, async (event, data) => {
src/components/FloatingAgentAssistant.vue:236:        const response = await apiChatWithAssistant text, sessionId.value)
src/components/FloatingAgentAssistant.vue:247:            const response = await apiChatWithAssistant text, renewedSessionId)
src/components/home/HomeAiWidget.vue:151:    const response = await apiChatWithAssistant text, sessionId.value, { ephemeral: true })
src/components/home/HomeAiWidget.vue:183:      await apiKeepAgentSession sessionId.value)
src/components/settings/SettingsCalendarPane.vue:195:    const data = await apiGetTaskFeedToken )
src/components/settings/SettingsCalendarPane.vue:211:    const data = await apiGetTaskSettings )
src/components/settings/SettingsCalendarPane.vue:225:    const saved = await apiUpdateTaskSettings { feedIncludeDescription: next }, settingsRevision)
src/components/settings/SettingsCalendarPane.vue:240:    const data = await apiCreateTaskFeedToken )
src/components/settings/SettingsCalendarPane.vue:255:    const data = await apiRotateTaskFeedToken )
src/components/settings/SettingsCalendarPane.vue:270:    await apiRevokeTaskFeedToken )
src/components/settings/SettingsCalendarPane.vue:312:    Object.assign fc, await apiFeishuCalendarStatus())
src/components/settings/SettingsCalendarPane.vue:322:    const result = await apiFeishuCalendarEnable )
src/components/settings/SettingsCalendarPane.vue:337:    const result = await apiFeishuCalendarSync )
src/components/settings/SettingsCalendarPane.vue:352:    await apiFeishuCalendarDisable )
src/components/settings/SettingsCalendarPane.vue:368:    Object.assign fc, await apiFeishuCalendarScope(patch))
src/components/settings/SettingsCalendarPane.vue:370:    const result = await apiFeishuCalendarSync )
src/components/settings/SettingsCalendarPane.vue:391:    Object.assign cd, await apiCalDavStatus())
src/components/settings/SettingsCalendarPane.vue:401:    const result = await apiCalDavSync )
src/components/settings/SettingsCalendarPane.vue:416:    Object.assign cd, await apiCalDavToggle(value))
src/components/settings/SettingsPushPane.vue:216:    const status = await apiFeishuStatus )
src/components/settings/SettingsPushPane.vue:229:    bindCode.value = await apiFeishuBindCode )
src/components/settings/SettingsPushPane.vue:240:    await apiFeishuUnbind )
src/components/settings/SettingsPushPane.vue:268:    const [list, pref] = await Promise.all [apiListPushChannels(), apiGetPushPreference(), loadFeishu()])
src/components/settings/SettingsPushPane.vue:288:    deliveries.value = await apiListPushDeliveries 12)
src/components/settings/SettingsPushPane.vue:298:    const row = await apiSavePushChannel kind, {
src/components/settings/SettingsPushPane.vue:335:    const result = await apiTestPushChannel kind)
src/components/settings/SettingsPushPane.vue:350:    const result = await apiSavePushPreference {
src/components/settings/sidebarObjectSync.js:150:    return await apiGetTaskSidebarPreferences )
src/components/settings/sidebarObjectSync.js:161:  const latest = await apiGetTaskSidebarPreferences )
src/components/settings/sidebarObjectSync.js:164:  const saved = await apiUpdateTaskSidebarPreferences
src/components/tasks/FocusBatchDialog.vue:284:    sessions.value = await apiListFocusSessions {})
src/components/tasks/FocusDateTimeField.vue:122:    const data = await apiGetTaskCalendar { from, to, layers: 'holiday', lunar: 1 })
src/components/tasks/TaskDataPanel.vue:53:    preview.value = await apiPreviewTaskImport file, value => { uploadProgress.value = value })
src/components/tasks/TaskDataPanel.vue:63:    const result = await apiCommitTaskImport preview.value.previewId, true)
src/components/tasks/TaskDataPanel.vue:73:    const blob = await apiDownloadTaskExport format, true)
src/components/tasks/TaskDatePanel.vue:310:    const result = await apiGetTaskCalendar { from, to, layers: 'holiday', lunar: 1 });
src/components/tasks/TaskSearchDialog.vue:242:    filters.value = await apiListTaskFilters )
src/components/tools/useToolPreference.js:24:      const result = await apiGetToolPreference tool)
src/components/tools/useToolPreference.js:47:      const saved = await apiPutToolPreference tool, JSON.parse(serialized), revision.value)
src/stores/app.js:298:        await apiLogout )
src/stores/app.js:340:        const session = await apiRefresh )
src/stores/auth.js:10:      try { const data = await apiLogin credentials); this.user = data.user; return data }
src/stores/auth.js:15:      try { const data = await apiRegister payload); this.user = data.user; return data }
src/stores/auth.js:19:      try { await apiLogout ) } finally { this.user = null }
src/stores/ledger.js:234:      const book = await apiCreateLedgerBook payload)
src/stores/ledger.js:274:      const remoteBooks = await apiListLedgerBooks )
src/stores/ledger.js:287:        apiListLedgerAccounts bookId, true),
src/stores/ledger.js:288:        apiListLedgerCategories bookId, true),
src/stores/ledger.js:289:        apiListLedgerNamed bookId, 'merchants', true),
src/stores/ledger.js:290:        apiListLedgerMembers bookId),
src/stores/ledger.js:291:        apiListLedgerNamed bookId, 'projects', true),
src/stores/ledger.js:292:        apiListLedgerRoles bookId),
src/stores/ledger.js:293:        apiListLedgerBudgets bookId, month)
src/stores/ledger.js:30:  push:  bookId, operations) => apiPushLedgerSync(bookId, operations),
src/stores/ledger.js:313:      const accounts = await apiListLedgerAccounts bookId, true)
src/stores/ledger.js:31:  pull:  bookId, cursor) => apiPullLedgerSync(bookId, cursor)
src/stores/ledger.js:329:        const response = await apiListLedgerTransactions bookId, { page, pageSize: 100 })
src/stores/ledger.js:501:      return apiInvokeAgentTool tool, {
src/stores/ledger.js:511:      return apiInvokeAgentTool 'ledger.member.delete.prepare', {
src/stores/ledger.js:520:      return apiInvokeAgentTool tool, {
src/stores/ledger.js:530:      return apiInvokeAgentTool 'ledger.role.delete.prepare', {
src/stores/ledger.js:538:      const result = await apiUpdateLedgerBook book.id, payload, book.revision)
src/stores/ledger.js:545:      return apiInvokeAgentTool 'ledger.book.delete.prepare', { bookId: book.id })
src/stores/ledger.js:550:      const result = await apiRestoreLedgerRecycle this.currentBookId, item.type, item.id, createClientId())
src/stores/ledger.js:557:      return apiInvokeAgentTool 'ledger.recycle.purge.prepare', {
src/stores/ledger.js:567:      return apiInvokeAgentTool 'ledger.recycle.purge.prepare', {
src/stores/ledger.js:575:      return apiCreateLedgerScheduledTask this.currentBookId, payload)
src/stores/ledger.js:580:      return apiUpdateLedgerScheduledTask this.currentBookId, task.id, payload, task.revision)
src/stores/ledger.js:585:      return apiDeleteLedgerScheduledTask this.currentBookId, task.id)
src/stores/ledger.js:590:      const result = await apiRunLedgerScheduledTask this.currentBookId, task.id)
src/stores/ledger.js:597:      const result = await apiLedgerAiConfirm this.currentBookId, draftId, transactions, createClientId(), reviews)
src/stores/ledger.js:605:      const preview = await apiImportLedgerPreview this.currentBookId, file, 'AUTO', progress.onUploadProgress)
src/stores/ledger.js:608:      return apiInvokeAgentTool 'ledger.import.confirm.prepare', {
src/stores/quitSmoking.js:137:        const saved = await apiPutQuitSmokingDay today, { smokedCount: target, note: optimisticDay.note }, revision)
src/stores/quitSmoking.js:139:        this.summary = await apiGetQuitSmokingSummary )
src/stores/quitSmoking.js:176:        const saved = await apiPutQuitSmokingDay day, { smokedCount: target, note: current?.note || '' }, current?.revision || 0)
src/stores/quitSmoking.js:178:        this.summary = await apiGetQuitSmokingSummary )
src/stores/quitSmoking.js:216:        const saved = await apiCreateQuitSmokingCraving
src/stores/quitSmoking.js:219:        this.summary = await apiGetQuitSmokingSummary )
src/stores/quitSmoking.js:234:        const saved = await apiUpdateQuitSmokingCraving craving.id, { resisted: nextResisted }, craving.revision)
src/stores/quitSmoking.js:236:        this.summary = await apiGetQuitSmokingSummary )
src/stores/quitSmoking.js:254:        await apiDeleteQuitSmokingCraving craving.id, craving.revision)
src/stores/quitSmoking.js:255:        this.summary = await apiGetQuitSmokingSummary )
src/stores/quitSmoking.js:56:          apiGetQuitSmokingSettings ),
src/stores/quitSmoking.js:57:          apiGetQuitSmokingSummary ),
src/stores/quitSmoking.js:58:          apiListQuitSmokingDays { from: addDate(today, { days: -89 }), to: today }),
src/stores/quitSmoking.js:59:          apiListQuitSmokingCravings { from: addDate(today, { days: -29 }), to: today })
src/stores/quitSmoking.js:76:        this.settings = await apiUpdateQuitSmokingSettings payload, this.settings?.revision)
src/stores/quitSmoking.js:77:        this.summary = await apiGetQuitSmokingSummary )
src/stores/taskFocus.js:111:        const [current, settings, stats] = await Promise.all [apiGetCurrentFocus(), apiGetFocusSettings(), apiGetFocusStats()])
src/stores/taskFocus.js:134:        const list = await apiListFocusSessions { from, to })
src/stores/taskFocus.js:174:        this.current = await apiStartFocus {
src/stores/taskFocus.js:194:        await apiFinishFocus this.current.publicId, status, this.current.revision)
src/stores/taskFocus.js:196:        this.stats = await apiGetFocusStats )
src/stores/taskFocus.js:209:        const created = await apiStartFocus {
src/stores/taskFocus.js:217:        this.stats = await apiGetFocusStats )
src/stores/taskFocus.js:239:      const updated = await apiUpdateFocusSession session.publicId, payload, session.revision)
src/stores/taskFocus.js:245:      const updated = await apiUpdateFocusSession session.publicId, { note }, session.revision)
src/stores/taskFocus.js:251:      await apiDeleteFocus session.publicId, session.revision)
src/stores/taskFocus.js:253:      this.stats = await apiGetFocusStats )
src/stores/taskFocus.js:257:        try { await apiDeleteFocus session.publicId, session.revision) } catch { /* 单条失败不影响其它 */ }
src/stores/taskFocus.js:259:      this.stats = await apiGetFocusStats )
src/stores/taskFocus.js:263:      this.settings = await apiUpdateFocusSettings payload, this.settings.revision)
src/stores/taskInbox.js:14:        const [page, count] = await Promise.all [apiListTaskInbox({ unread: unreadOnly, page: 0, size: 100 }), apiGetTaskInboxUnread()])
src/stores/taskInbox.js:26:      apiStreamTaskInbox message => { this.messages.unshift(message); this.unread += 1 }, () => {
src/stores/taskInbox.js:37:    async markRead ids) { const count = await apiReadTaskInbox({ ids, all: false }); await this.refresh(); return count },
src/stores/taskInbox.js:38:    async markAllRead ) { await apiReadTaskInbox({ ids: [], all: true }); await this.refresh() },
src/stores/taskInbox.js:39:    async clearRead ) { await apiClearTaskInbox(); await this.refresh() }
src/stores/tasks.js:172:    return await apiAssignTaskListGroup id, groupId, revision, sortOrder)
src/stores/tasks.js:175:    const latest =  await apiListTaskLists()).find(item => item.publicId === id)
src/stores/tasks.js:177:    return apiAssignTaskListGroup id, groupId, latest.revision, sortOrder)
src/stores/tasks.js:357:            apiListTaskListGroups ), apiListTaskLists(), apiListDeletedTaskLists(), apiListTaskTags(), apiListHabits(),
src/stores/tasks.js:358:            apiListCountdowns ), apiListCountdownGroups()
src/stores/tasks.js:369:          const habitStats = await Promise.all (habits || []).map(habit => apiGetHabitStats(habit.publicId)))
src/stores/tasks.js:399:        const first = await apiListTasks { view, page: 0, size: 200 })
src/stores/tasks.js:407:            requests.push apiListTasks({ view, page, size: 200 }))
src/stores/tasks.js:489:      const groups = await apiListCountdownGroups )
src/stores/tasks.js:495:      const group = await apiCreateCountdownGroup payload)
src/stores/tasks.js:501:      const saved = await apiUpdateCountdownGroup group.publicId, {
src/stores/tasks.js:510:      await apiDeleteCountdownGroup group.publicId, group.revision)
src/stores/tasks.js:52:    return apiPushTaskSync [...ready].sort((a, b) => Number(a.operation === 'DELETE') - Number(b.operation === 'DELETE')).map(({ bookId, payload, ...operation }) => {
src/stores/tasks.js:593:      const restored = await apiRestoreTask item.publicId, item.revision)
src/stores/tasks.js:603:      await apiRestoreTaskList item.publicId, item.revision)
src/stores/tasks.js:608:      const created = await apiCreateTaskListGroup payload)
src/stores/tasks.js:617:      const updated = await apiUpdateTaskListGroup item.publicId, payload, item.revision)
src/stores/tasks.js:61:  pull:  _scope, cursor) => apiPullTaskSync(cursor)
src/stores/tasks.js:624:      await apiDeleteTaskListGroup item.publicId, item.revision)
src/stores/tasks.js:675:        const result = await apiBatchTasks { targets: current.map(item => ({ publicId: item.publicId, revision: item.revision })), action, ...values })
src/stores/tasks.js:732:        await apiPurgeTask item.publicId)
src/stores/worktime.js:106:      const result = await apiDeleteWorktimeRecord current.id, current.revision)
src/stores/worktime.js:41:    const page = await apiListWorktimeRecords { limit, offset })
src/stores/worktime.js:83:      const result = await apiPutWorktimeSettings submitted, this.settings.revision)
src/stores/worktime.js:89:      const result = await apiPutWorktimeLunch payload, this.settings.revision)
src/stores/worktime.js:98:        ? await apiUpdateWorktimeRecord current.id, payload, current.revision)
src/stores/worktime.js:99:        : await apiCreateWorktimeRecord payload, createClientId())
src/views/AgentApprovalsView.vue:187:    approvals.value = await apiListAgentApprovals filter.value)
src/views/AgentApprovalsView.vue:189:    if  targetId) selected.value = await apiGetAgentApproval(targetId)
src/views/AgentApprovalsView.vue:195:async function select item) { selected.value = await apiGetAgentApproval(item.id); await router.replace(`/approvals/${item.id}`) }
src/views/AgentApprovalsView.vue:200:    selected.value = await apiApproveAgentApproval selected.value.id)
src/views/AgentApprovalsView.vue:214:  try { selected.value = await apiRejectAgentApproval selected.value.id); message.success('审批已拒绝'); await load() }
src/views/AgentChatView.vue:453:  const rows = await apiListAgentMessages id)
src/views/AgentChatView.vue:472:async function reconcileActionStates messages) { const actions = messages.flatMap(item => item.actions || []); await Promise.all(actions.map(async action => { try { const state = await apiGetAgentAction(action.actionId); if (!['WAITING_INPUT', 'WAITING_CONFIRMATION', 'APPROVED'].includes(state.status)) action.uiStatus = state.status } catch { action.uiStatus ||= 'EXPIRED' } })) }
src/views/AgentChatView.vue:474:async function loadQueue id) { if (!id || !store.authUser || store.offlineSession) return; const queue = await apiListAgentQueue(id); queueRevisions.value = { ...queueRevisions.value, [id]: Number(queue?.revision || 0) }; const others = queuedPrompts.value.filter(item => item.conversationId !== id); queuedPrompts.value = [...others, ...(queue?.items || []).map(normalizeQueueItem)]; if (id === activeId.value) turnRunning.value = activeQueuedPrompts.value.some(item => item.status !== 'QUEUED') }
src/views/AgentChatView.vue:480:    await apiKeepAgentSession item.id)
src/views/AgentChatView.vue:485:async function loadConversations ) { if (!store.authUser || store.offlineSession) return loadLocalConversations(); try { const [sessions, groups, models] = await Promise.all([apiListAgentSessions(), apiListAgentSessionGroups(), apiListAgentModelConnections()]); conversations.value = (sessions || []).map(item => ({ ...item, messages: [] })); sessionGroups.value = groups || []; modelConnections.value = models || []; const requested = route.query.session
src/views/AgentChatView.vue:490:async function changeConversationModel event) { const id = event.target.value; if (!activeConversation.value || !id) return; try { const updated = await apiChangeAgentSessionModel(activeConversation.value.id, id); Object.assign(activeConversation.value, updated); message.success('当前会话模型已切换') } catch (error) { event.target.value = activeConversation.value.modelConnectionId || defaultModelId.value; message.error(error?.response?.data?.detail || '切换模型失败') } }
src/views/AgentChatView.vue:522:async function archiveConversation item) { closeConversationMenu(); if (!store.authUser || store.offlineSession) return message.warning('本地会话暂不支持归档'); try { await apiArchiveAgentSession(item.id); removeConversationFromList(item.id); message.success('会话已归档') } catch { message.error('归档会话失败') } }
src/views/AgentChatView.vue:523:async function deleteConversation id) { if (!id) return; if (store.authUser && !store.offlineSession) try { await apiDeleteAgentSession(id) } catch { return message.error('删除会话失败') }; removeConversationFromList(id); closeConversationDialog(); message.success('会话已删除') }
src/views/AgentChatView.vue:524:async function renameConversation ) { const item = conversationDialog.value.item, title = renameTitle.value.trim(); if (!item || !title || title === item.title) return closeConversationDialog(); try { const updated = store.authUser && !store.offlineSession ? await apiUpdateAgentSession(item.id, { title }) : { title }; item.title = updated?.title || title; item.updatedAt = updated?.updatedAt || item.updatedAt; persist(); closeConversationDialog(); message.success('会话已重命名') } catch { message.error('修改标题失败') } }
src/views/AgentChatView.vue:525:async function togglePinned item) { closeConversationMenu(); try { const updated = await apiUpdateAgentSession(item.id, { pinned: !item.pinnedAt }); Object.assign(item, updated); message.success(item.pinnedAt ? '会话已置顶' : '已取消置顶') } catch { message.error('更新置顶状态失败') } }
src/views/AgentChatView.vue:526:async function moveConversation item, groupId) { closeConversationMenu(); try { const updated = await apiMoveAgentSession(item.id, groupId); Object.assign(item, updated); message.success(groupId ? '会话已移动' : '会话已移至未分组') } catch { message.error('移动会话失败') } }
src/views/AgentChatView.vue:535:    const updated = await apiMoveAgentSession item.id, groupId)
src/views/AgentChatView.vue:537:    if  item.pinnedAt) Object.assign(item, await apiUpdateAgentSession(item.id, { pinned: false }))
src/views/AgentChatView.vue:544:async function saveSessionGroup ) { const name = groupName.value.trim(), item = conversationDialog.value.item; if (!name) return; try { if (conversationDialog.value.type === 'group-create') sessionGroups.value.push(await apiCreateAgentSessionGroup({ id: uid(), name })); else Object.assign(item, await apiRenameAgentSessionGroup(item.id, { name })); closeConversationDialog(); message.success('分组已保存') } catch { message.error('保存分组失败') } }
src/views/AgentChatView.vue:545:async function deleteSessionGroup item) { closeGroupMenu(); if (!window.confirm(`删除分组“${item.name}”？其中的会话会移到未分组。`)) return; try { await apiDeleteAgentSessionGroup(item.id); conversations.value.forEach(session => { if (session.groupId === item.id) session.groupId = null }); sessionGroups.value = sessionGroups.value.filter(group => group.id !== item.id); message.success('分组已删除') } catch { message.error('删除分组失败') } }
src/views/AgentChatView.vue:763:      const preview = await apiImportLedgerPreview action.form?.bookId || action.structuredContent?.input?.bookId, file)
src/views/AgentChatView.vue:766:    replaceAction item, action, await apiAnswerAgentAction(action.actionId, payload))
src/views/AgentChatView.vue:774:    const result = await apiInvokeAgentTool 'ledger.import.confirm.prepare', { bookId: input.bookId, batchId: input.batchId, duplicateStrategy: 'SKIP' })
src/views/AgentChatView.vue:783:async function rejectAction action) { action.busy = true; try { const result = await apiRejectAgentAction(action.actionId); action.uiStatus = result.status || (action.status === 'NEEDS_INPUT' ? 'CANCELLED' : 'DENIED'); action.resultSummary = '已取消，本次未写入任何数据'; persist() } catch (error) { message.error(error?.response?.data?.detail || '取消失败') } finally { action.busy = false } }
src/views/AgentChatView.vue:787:    await apiApproveAgentAction action.actionId)
src/views/AgentChatView.vue:788:    const result = await apiCommitAgentAction action.actionId)
src/views/AgentChatView.vue:804:  const blob = await apiDownloadLedgerExport result.bookId, result.format || 'xlsx', { from: result.from || undefined, to: result.to || undefined })
src/views/AgentChatView.vue:834:async function removeQueuedPrompt id) { try { await apiRemoveQueuedAgentTurn(id); await loadQueue(activeId.value) } catch { message.error('移除排队消息失败') } }
src/views/AgentChatView.vue:835:async function clearPromptQueue conversationId) { const queued = queuedPrompts.value.filter(item => item.conversationId === conversationId && item.status === 'QUEUED'); await Promise.all(queued.map(item => apiRemoveQueuedAgentTurn(item.id).catch(() => null))); await loadQueue(conversationId) }
src/views/AgentChatView.vue:846:  try { const result = await apiReorderAgentQueue activeId.value, { revision: queueRevisions.value[activeId.value] || 0, turnIds: reordered.map(item => item.id) }); queueRevisions.value = { ...queueRevisions.value, [activeId.value]: result.revision }; await loadQueue(activeId.value) } catch { queuedPrompts.value = [...queuedPrompts.value.filter(item => item.conversationId !== activeId.value), ...previous]; message.warning('队列已变化，已恢复服务端最新顺序'); await loadQueue(activeId.value).catch(() => {}) }
src/views/AgentChatView.vue:850:async function cancelTurn turnId) { try { await apiCancelAgentTurn(turnId); activeTurnController?.abort(); await loadQueue(activeId.value); const target = activeMessages.value.find(item => item.turnId === turnId); if (target) Object.assign(target, { status: 'CANCELLED', typing: false, content: target.content || '本轮对话已取消。' }); message.success('已停止生成') } catch { message.error('停止生成失败') } }
src/views/AgentChatView.vue:851:async function retryTurn item) { try { const turn = await apiRetryAgentTurn(item.turnId, uid()); queuedPrompts.value = [...queuedPrompts.value, normalizeQueueItem(turn)]; item.retryTurnId = turn.id; message.success('已加入重试队列'); await loadQueue(activeId.value) } catch (error) { message.error(error?.response?.data?.detail || '重试失败') } }
src/views/AgentChatView.vue:866:async function hydrateTrace target, keepBottom = true) { if (!target?.turnId || !store.authUser || store.offlineSession) return; try { const trace = await apiGetAgentTrace(target.turnId); const usage = (trace.modelExecutions || []).reduce((sum, row) => ({ inputTokens: sum.inputTokens + Number(row.inputTokens || 0), outputTokens: sum.outputTokens + Number(row.outputTokens || 0), cacheHitTokens: sum.cacheHitTokens + Number(row.cacheHitTokens || 0), cacheMissTokens: sum.cacheMissTokens + Number(row.cacheMissTokens || 0), reasoningTokens: sum.reasoningTokens + Number(row.reasoningTokens || 0), totalTokens: sum.totalTokens + Number(row.totalTokens || 0) }), { inputTokens: 0, outputTokens: 0, cacheHitTokens: 0, cacheMissTokens: 0, reasoningTokens: 0, totalTokens: 0 }); Object.assign(target, { usage, durationMs: trace.totalDurationMs, firstTokenMs: trace.firstTokenMs, modelName: trace.modelName, providerType: trace.providerType, currency: trace.currency, estimatedCost: trace.estimatedCost, modelExecutions: trace.modelExecutions || [], toolExecutions: trace.toolExecutions || [] }); persist(); if (keepBottom) await scrollToBottom() } catch { /* Trace is optional and must never hide the answer. */ } }
src/views/AgentChatView.vue:869:async function recoverTurn target) { for (let attempt = 0; attempt < 4; attempt++) { try { const turn = await apiGetAgentTurn(target.turnId); target.status = turn.status; if (turn.status === 'COMPLETED' && turn.responseJson) { await applyReply(target, parseMetadata(turn.responseJson)); return true }; if (['FAILED', 'CANCELLED'].includes(turn.status)) { target.content = turn.errorMessage || (turn.status === 'CANCELLED' ? '本轮对话已取消。' : 'Agent 执行失败。'); target.typing = false; persist(); return true } } catch { /* bounded recovery */ }; await new Promise(resolve => window.setTimeout(resolve, 500 * (attempt + 1))) }; target.content ||= '响应连接已中断，后台仍可能在执行。刷新页面后可恢复已完成消息。'; target.typing = false; persist(); return false }
src/views/AgentChatView.vue:876:    if  store.authUser && !store.offlineSession) try { conversation = { ...(await apiCreateAgentSession({ id: draft.id, title: draft.title, modelConnectionId: defaultModelId.value || null })), messages: [] } } catch { message.error('无法创建服务端会话'); return null }
src/views/AgentChatView.vue:892:      const turn = await apiEnqueueAgentTurn conversation.id, { clientRequestId: pending.id, message: text, deepThinking: pending.deepThinking })
src/views/AgentChatView.vue:912:    await apiStreamAgentTurn conversation.id, { clientRequestId, message: text, deepThinking: Boolean(pending.deepThinking) }, async (event, data) => {
src/views/AgentChatView.vue:927:    if  !received) try { await applyReply(assistant, await apiChatWithAssistant(text, conversation.id)); replyReconciled = true; return } catch (fallback) { error = fallback }
src/views/DeskNotifyView.vue:85:    const channels = await apiListPushChannels )
src/views/LedgerManagementView.vue:580:    if  tab.value === 'books' && ledger.online) ledger.books = await apiListLedgerBooks()
src/views/LedgerManagementView.vue:581:    if  tab.value === 'recycle') recycle.value = await apiListLedgerRecycle(ledger.currentBookId, { page: recycle.value.page || 1, pageSize: recyclePageSize.value })
src/views/LedgerManagementView.vue:582:    if  tab.value === 'audit') audit.value = await apiListLedgerAuditLogs(ledger.currentBookId, { page: audit.value.page || 1, pageSize: auditPageSize.value })
src/views/LedgerManagementView.vue:788:    const data = await apiDownloadLedgerExport item.id, 'xlsx')
src/views/LedgerReportsView.vue:1791:    aiAnalysis.value = await apiLedgerMonthlyAnalysis ledger.currentBookId, {
src/views/LedgerReportsView.vue:2494:    const rows = await apiListLedgerBudgets bookId, budgetMonth.value)
src/views/LedgerScheduledTasksView.vue:83:async function load ) { loading.value=true; try { await ledger.init({waitForRemote:false}); tasks.value=ledger.online ? await apiListLedgerScheduledTasks(ledger.currentBookId) : [] } catch(error) { message.error(error.response?.data?.detail || error.message || '定时任务读取失败') } finally { loading.value=false } }
src/views/LedgerTransactionsView.vue:498:      const response = await apiListLedgerTransactions ledgerStore.currentBookId, {
src/views/LedgerView.vue:147:async function loadAiRules ){aiRules.value=await apiListLedgerAiCategoryRules(ledgerStore.currentBookId)}
src/views/LedgerView.vue:151:async function saveAiRule ){await mutateAiRule(async()=>{if(!aiRuleForm.categoryId)throw new Error('请选择二级分类');const payload={keyword:aiRuleForm.keyword,categoryId:aiRuleForm.categoryId,enabled:true};if(aiRuleForm.id)await apiUpdateLedgerAiCategoryRule(ledgerStore.currentBookId,aiRuleForm.id,payload,aiRuleForm.revision);else await apiCreateLedgerAiCategoryRule(ledgerStore.currentBookId,payload);resetAiRuleForm()})}
src/views/LedgerView.vue:152:async function toggleAiRule rule){await mutateAiRule(()=>apiUpdateLedgerAiCategoryRule(ledgerStore.currentBookId,rule.id,aiRuleTogglePayload(rule),rule.revision))}
src/views/LedgerView.vue:153:async function removeAiRule rule){await mutateAiRule(async()=>{await apiDeleteLedgerAiCategoryRule(ledgerStore.currentBookId,rule.id,rule.revision);if(aiRuleForm.id===rule.id)resetAiRuleForm()})}
src/views/LedgerView.vue:221:    const rows=await apiListLedgerBudgets bookId,month)
src/views/LedgerView.vue:386:     const result=await apiLedgerAiPreview ledgerStore.currentBookId,aiText.value)
src/views/LoginView.vue:48:    const data = registering.value ? await apiRegister form) : await apiLogin({ username: form.username, password: form.password })
src/views/McpActionConfirmationView.vue:107:    action.value = await apiGetMcpActionConfirmation token.value)
src/views/McpActionConfirmationView.vue:114:  try { action.value = await apiApproveMcpActionConfirmation token.value); message.success('参数已批准并冻结，批准本身没有写入业务数据') }
src/views/McpActionConfirmationView.vue:121:  try { action.value = await apiRejectMcpActionConfirmation token.value); message.success('外部操作已拒绝') }
src/views/McpOAuthConsentView.vue:49:async function load ) { loading.value = true; try { preview.value = await apiPreviewMcpOAuthAuthorization(request.value); selectedBookIds.value = [...(preview.value.selectedBookIds || [])] } catch (e) { error.value = e?.response?.data?.detail || '授权请求无效或已过期' } finally { loading.value = false } }
src/views/McpOAuthConsentView.vue:50:async function decide approved) { if (busy.value) return; busy.value = true; try { const result = await apiDecideMcpOAuthAuthorization({ request: commandRequest.value, approved, bookIds: selectedBookIds.value }); window.location.assign(result.redirectUrl) } catch (e) { error.value = e?.response?.data?.detail || '授权处理失败'; busy.value = false } }
src/views/ReportsView.vue:404:    const payload = await apiReport period.value, iso)
src/views/ReportsView.vue:424:    const result = await apiReportSummary period.value, iso, force)
src/views/SettingsView.vue:392:async function loadModels ) { try { modelConnections.value = await apiListAgentModelConnections() } catch { modelStatus.value = '模型配置加载失败，请确认已登录' } }
src/views/SettingsView.vue:395:async function saveModel ) { try { const payload = { ...modelForm.value, pricing: modelForm.value.pricing }; const result = selectedModelId.value ? await apiUpdateAgentModelConnection(selectedModelId.value, { ...payload, revision: modelConnections.value.find(item => item.id === selectedModelId.value)?.revision }) : await apiCreateAgentModelConnection(payload); modelStatus.value = '模型配置已保存'; modelDialogOpen.value = false; await loadModels(); selectedModelId.value = result?.id || selectedModelId.value } catch (error) { modelStatus.value = error?.response?.data?.detail || '模型配置保存失败' } }
src/views/SettingsView.vue:396:async function testModel id = selectedModelId.value) { try { const result = await apiTestAgentModelConnection(id); modelStatus.value = result.success ? `连接成功，耗时 ${result.durationMs}ms` : `连接失败：${result.status}`; await loadModels() } catch { modelStatus.value = '连接测试失败' } }
src/views/SettingsView.vue:397:async function makeDefault ) { try { await apiSetDefaultAgentModelConnection(selectedModelId.value); await loadModels(); modelStatus.value = '已设为默认模型' } catch { modelStatus.value = '设置默认模型失败' } }
src/views/SettingsView.vue:398:async function toggleModel item) { try { await apiUpdateAgentModelConnection(item.id, { enabled: !item.enabled, revision: item.revision }); await loadModels(); modelStatus.value = item.enabled ? '模型已禁用' : '模型已启用' } catch (error) { modelStatus.value = error?.response?.data?.detail || '模型状态更新失败' } }
src/views/SettingsView.vue:399:async function removeModel id = selectedModelId.value, name = '此模型配置') { if (!window.confirm(`删除“${name}”？`)) return; try { await apiDeleteAgentModelConnection(id); await loadModels(); modelStatus.value = '模型配置已删除' } catch { modelStatus.value = '删除模型配置失败' } }
src/views/SettingsView.vue:400:async function loadMcpTokens ) { const request = ++mcpTokenRequest; mcpTokenLoading.value = true; try { const [page, books] = await Promise.all([apiListMcpTokens({ page: mcpTokenPage.value, pageSize: mcpTokenPageSize.value, status: mcpTokenStatus.value }), apiListLedgerBooks()]); if (request !== mcpTokenRequest) return; const result = page?.items ? page : { items: page || [], total: (page || []).length, totalPages: 1 }; mcpTokens.value = result.items || []; mcpTokenTotal.value = Number(result.total || 0); mcpTokenPages.value = Math.max(1, Number(result.totalPages || 1)); ledgerBooks.value = books || [] } catch { if (request === mcpTokenRequest) message.error('MCP Token 列表加载失败') } finally { if (request === mcpTokenRequest) mcpTokenLoading.value = false } }
src/views/SettingsView.vue:401:async function loadMcpGrants ) { try { mcpGrants.value = await apiListMcpOAuthGrants() } catch (error) { if (error?.response?.status !== 404) message.error('OAuth 授权列表加载失败') } }
src/views/SettingsView.vue:402:async function loadMcpOperations ) { const request = ++mcpEventRequest; mcpEventLoading.value = true; try { const [diagnostics, clients, events] = await Promise.all([apiGetMcpDiagnostics(), apiListMcpOAuthClients(), apiListMcpProtocolEvents({ page: mcpEventPage.value, pageSize: mcpEventPageSize.value, status: mcpEventStatus.value === 'ALL' ? undefined : mcpEventStatus.value })]); if (request !== mcpEventRequest) return; const result = events?.items ? events : { items: events || [], total: (events || []).length, totalPages: 1 }; mcpDiagnostics.value = diagnostics; mcpClients.value = clients || []; mcpEvents.value = result.items || []; mcpEventTotal.value = Number(result.total || 0); mcpEventPages.value = Math.max(1, Number(result.totalPages || 1)) } catch { if (request === mcpEventRequest) message.error('MCP 连接诊断加载失败') } finally { if (request === mcpEventRequest) mcpEventLoading.value = false } }
src/views/SettingsView.vue:412:    const [metrics, budget, alerts] = await Promise.all [apiGetAgentOperationMetrics(operationsQuery.value), apiGetAgentUsageBudget(), apiListAgentBudgetAlerts()])
src/views/SettingsView.vue:420:async function markBudgetAlertRead alert) { try { await apiMarkAgentBudgetAlertRead(alert.id); alert.status = 'READ' } catch { message.error('告警已读状态保存失败') } }
src/views/SettingsView.vue:427:    const rows = await apiListAgentOperationCalls { ...operationsQuery.value, failuresOnly: failuresOnly.value, page: callsPage.value, pageSize: callsPageSize.value })
src/views/SettingsView.vue:439:  try { const result = await apiGetAgentOperationCallTrace turnId); if (request === traceRequest) callTrace.value = result }
src/views/SettingsView.vue:443:async function saveBudget ) { try { const budget = await apiSaveAgentUsageBudget(budgetForm.value); budgetForm.value.revision = budget.revision; budgetStatus.value = '预算已保存'; await loadOperations() } catch (error) { budgetStatus.value = error?.response?.data?.detail || '预算保存失败' } }
src/views/SettingsView.vue:447:    const result = await apiCreateMcpToken { ...mcpForm.value, expiresAt: mcpForm.value.expiresAt ? new Date(mcpForm.value.expiresAt).toISOString() : null })
src/views/SettingsView.vue:457:async function revokeMcpToken token) { if (!window.confirm(`撤销“${token.name}”？已连接的外部 Agent 将立即失效。`)) return; try { await apiRevokeMcpToken(token.id); await loadMcpTokens(); message.success('Token 已撤销') } catch { message.error('撤销 Token 失败') } }
src/views/SettingsView.vue:461:    await apiPurgeMcpToken token.id)
src/views/SettingsView.vue:467:async function revokeMcpGrant grant) { if (!window.confirm(`撤销“${grant.clientName}”的 OAuth 授权？该客户端需要重新授权才能连接。`)) return; try { await apiRevokeMcpOAuthGrant(grant.id); await loadMcpGrants(); message.success('OAuth 授权已撤销') } catch { message.error('撤销 OAuth 授权失败') } }
src/views/SettingsView.vue:468:async function disconnectMcpClient client) { if (!window.confirm(`断开“${client.clientName}”？该客户端的全部授权和 Token 将立即失效。`)) return; try { await apiDisconnectMcpOAuthClient(client.clientId); await Promise.all([loadMcpGrants(), loadMcpOperations()]); message.success('OAuth 客户端已断开') } catch { message.error('断开 OAuth 客户端失败') } }
src/views/TaskFocusView.vue:756:    const rows = await apiListFocusSessions { from: exportDialog.from, to: toKey })
src/views/TaskStatsView.vue:407:    overview.value = await apiGetStatsOverview )
src/views/TaskStatsView.vue:416:    task.value = await apiGetStatsTaskPage { mode: taskMode.value, date: taskDate.value, groupMode: 'LIST' })
src/views/TaskStatsView.vue:425:    focusPage.value = await apiGetStatsFocusPage {
src/views/TaskWorkspaceView.vue:1741:    const result = await apiGetTaskCalendar { from, to, layers: "holiday", lunar: 1 });
src/views/TaskWorkspaceView.vue:2687:    const result = await apiGetTaskCalendar { from: dateKey(from), to: dateKey(to), layers: "holiday", lunar: 1 });
src/views/TaskWorkspaceView.vue:3398:    for  const reminderPayload of reminderPayloads) await apiCreateTaskReminder(saved.publicId, reminderPayload);
src/views/TaskWorkspaceView.vue:3639:    const reminders = await apiListTaskReminders task.publicId);
src/views/TaskWorkspaceView.vue:3951:      if  quickReminder.reminder) await apiDeleteTaskReminder(task.publicId, quickReminder.reminder.publicId, quickReminder.reminder.revision);
src/views/TaskWorkspaceView.vue:3962:        ? await apiUpdateTaskReminder task.publicId, quickReminder.reminder.publicId, payload, quickReminder.reminder.revision)
src/views/TaskWorkspaceView.vue:3963:        : await apiCreateTaskReminder task.publicId, payload);
src/views/TaskWorkspaceView.vue:4733:    const result = await apiListTaskListActivity listId, { page, size: 50 });
src/views/TaskWorkspaceView.vue:5033:    const reminders = await apiListTaskReminders task.publicId);
src/views/TaskWorkspaceView.vue:5043:    try { await apiDeleteTaskReminder taskPublicId, reminder.publicId, reminder.revision); }
src/views/TaskWorkspaceView.vue:5054:        try { rowReminderExisting.value.push await apiCreateTaskReminder(taskPublicId, payload)); }
src/views/TaskWorkspaceView.vue:5741:      const reminders = await apiListTaskReminders task.publicId);
src/views/TaskWorkspaceView.vue:6629:    const parsed = await apiParseTaskQuickAdd text);
src/views/TaskWorkspaceView.vue:6711:        for  const reminderPayload of reminderPayloads) await apiCreateTaskReminder(saved.publicId, reminderPayload);
src/views/TaskWorkspaceView.vue:6751:    activities.value =  await apiListTaskActivity(task.publicId, { size: 20 }))?.items || [];
src/views/TaskWorkspaceView.vue:6765:    apiListTaskComments task.publicId, { size: 50 }),
src/views/TaskWorkspaceView.vue:6766:    apiListTaskAttachments task.publicId),
src/views/TaskWorkspaceView.vue:6782:    await apiCreateTaskComment task.publicId, { bodyMarkdown: commentDraft.value.trim() });
src/views/TaskWorkspaceView.vue:6805:    await apiUpdateTaskComment editing.value.publicId, comment.publicId, { bodyMarkdown: commentEditDraft.value.trim() }, comment.revision);
src/views/TaskWorkspaceView.vue:6819:    await apiDeleteTaskComment editing.value.publicId, comment.publicId, comment.revision);
src/views/TaskWorkspaceView.vue:6842:    await apiUploadTaskAttachment task.publicId, file, (value) => { attachmentProgress.value = value; });
src/views/TaskWorkspaceView.vue:6858:    const blob = await apiDownloadTaskAttachment task.publicId, file.publicId);
src/views/TaskWorkspaceView.vue:6876:    await apiDeleteTaskAttachment editing.value.publicId, file.publicId, file.revision);
src/views/TaskWorkspaceView.vue:6937:          await apiUpdateTaskReminder
src/views/TaskWorkspaceView.vue:6943:        else await apiCreateTaskReminder serverTask.publicId, reminder);
src/views/TaskWorkspaceView.vue:6945:        await apiDeleteTaskReminder
src/views/TaskWorkspaceView.vue:7385:        const saved = await apiUpdateTaskSidebarPreferences payload, sidebarPrefsRevision.value);
src/views/TaskWorkspaceView.vue:7390:            const latest = await apiGetTaskSidebarPreferences );
src/views/TaskWorkspaceView.vue:7393:            const saved = await apiUpdateTaskSidebarPreferences payload, sidebarPrefsRevision.value);
src/views/TaskWorkspaceView.vue:7411:    const saved = await apiGetTaskSidebarPreferences );
src/views/TaskWorkspaceView.vue:7421:      const migrated = await apiUpdateTaskSidebarPreferences legacy, Number(saved?.revision || 0));
src/views/TaskWorkspaceView.vue:7636:    const result = await apiMergeTaskTag source.publicId, target.publicId, target.revision, source.revision);
src/views/TaskWorkspaceView.vue:7711:  try { await apiCreateTaskFilter filterPayload(item, { name: `${item.name} 副本`, sortOrder: filters.value.length })); await loadFilters(); message.success("已复制筛选器"); }
src/views/TaskWorkspaceView.vue:7786:        const created = await apiCreateTaskListGroup { name: folderName, color: organizationDialog.newGroupColor, icon: organizationDialog.newGroupIcon, sortOrder: store.listGroups.length, pinned: false });
src/views/TaskWorkspaceView.vue:7804:      if  item) await apiUpdateTaskFilter(item.publicId, payload, item.revision);
src/views/TaskWorkspaceView.vue:7805:      else await apiCreateTaskFilter payload);
src/views/TaskWorkspaceView.vue:7810:        const group = await apiCreateTaskListGroup { name, color: organizationDialog.color, icon: organizationDialog.icon || "", sortOrder: store.listGroups.length, pinned: organizationDialog.pinned });
src/views/TaskWorkspaceView.vue:7869:    else if  kind === "tag") { await apiDeleteTaskTag(item.publicId, item.revision); await store.refreshServer(); }
src/views/TaskWorkspaceView.vue:7870:    else { await apiDeleteTaskFilter item.publicId, item.revision); await loadFilters(); }
src/views/TaskWorkspaceView.vue:8024:      if  kind === "tag") for (const value of ordered) await apiUpdateTaskTag(value.publicId, { name: value.name, color: value.color || "", parentId: value.parentId || "", sortOrder: value.sortOrder }, value.revision);
src/views/TaskWorkspaceView.vue:8025:      else for  const value of ordered) await apiUpdateTaskFilter(value.publicId, { ...value, sortOrder: value.sortOrder }, value.revision);
src/views/TaskWorkspaceView.vue:8044:    const result = await apiMergeTaskTag currentSource.publicId, currentTarget.publicId, currentTarget.revision, currentSource.revision);
src/views/TaskWorkspaceView.vue:8080:      for  const value of ordered) await apiUpdateTaskListGroup(value.publicId, { name: value.name, sortOrder: value.sortOrder }, value.revision);
src/views/TaskWorkspaceView.vue:8096:    filters.value = await apiListTaskFilters );
src/views/TaskWorkspaceView.vue:8213:  const taskSettingsLoad = apiGetTaskSettings ).then(settings => { if (settings) quickAddSettings.value = settings; }).catch(() => {});
src/views/TasksCalendarView.vue:1196:          await apiCreateTaskReminder createdId, {
src/views/TasksCalendarView.vue:680:    const next = await apiUpdateFocusSession session.publicId, patch, session.revision)
src/views/TasksCalendarView.vue:695:    await apiDeleteFocus session.publicId, session.revision)
src/views/TasksCalendarView.vue:829:    const rows = await apiListTaskFilterTasks filterId, { size: 500 })
src/views/TasksCalendarView.vue:864:      apiGetTaskCalendar { from, to, layers, lunar: 1 }),
src/views/TasksCalendarView.vue:865:      apiListFocusSessions { from, to }).catch(() => [])
src/views/TasksCalendarView.vue:893:    filters.value =  await apiListTaskFilters()) || []
src/views/TasksEnhancedView.vue:85:async function loadBoard ){try{error.value='';const data=mode.value==='quadrant'?await apiGetTaskQuadrant():await apiGetTaskBoard(dimension.value);board.columns=data?.columns||[]}catch(e){error.value=detail(e)}}
src/views/TasksEnhancedView.vue:91:async function runSearch ){if(!query.value)return;try{searchResult.value=await apiSearchTasks(query.value);recentSearches.value=[query.value,...recentSearches.value.filter(v=>v!==query.value)].slice(0,10);localStorage.setItem(recentSearchKey(),JSON.stringify(recentSearches.value))}catch(e){error.value=detail(e)}}
src/views/TasksEnhancedView.vue:92:async function parseQuick ){try{draft.value=await apiParseTaskQuickAdd(quickText.value);draftDue.value=draft.value.dueAt?new Date(new Date(draft.value.dueAt).getTime()-new Date().getTimezoneOffset()*60000).toISOString().slice(0,16):''}catch(e){error.value=detail(e)}}async function createDraft(){try{const list=store.lists.find(v=>v.name===draft.value.listName)||store.inbox;const tags=store.tags.filter(v=>draft.value.tagNames?.includes(v.name)).map(v=>v.publicId);await store.create({title:draft.value.title,description:'',priority:draft.value.priority,dueAt:draftDue.value?new Date(draftDue.value).toISOString():'',listId:list?.publicId,tagIds:tags,rrule:draft.value.rrule});quickText.value='';draft.value=null;setNotice('任务已新增')}catch(e){error.value=detail(e)}}
src/views/TasksEnhancedView.vue:93:async function loadFilters ){try{filters.value=await apiListTaskFilters()}catch(e){error.value=detail(e)}}function filterSummary(f){return[({OPEN:'待完成',COMPLETED:'已完成',ALL:'全部'}[f.status]),f.dueRange!=='ANY'?f.dueRange:'',f.keyword?`含“${f.keyword}”`:'',f.priorities?.map(priorityLabel).join('/')].filter(Boolean).join(' · ')}function editFilter(f=null){editingFilter.value=f;Object.assign(filterForm,f?JSON.parse(JSON.stringify(f)):{name:'',listIds:[],tagIds:[],priorities:[],status:'OPEN',dueRange:'ANY',keyword:'',includeSubtasks:true,matchAllTags:false,sortOrder:filters.value.length,pinned:false});filterOpen.value=true}async function saveFilter(){try{if(editingFilter.value)await apiUpdateTaskFilter(editingFilter.value.publicId,filterForm,editingFilter.value.revision);else await apiCreateTaskFilter(filterForm);filterOpen.value=false;await loadFilters();if(mode.value==='filter')await loadFiltered();setNotice('智能清单已保存')}catch(e){error.value=detail(e)}}async function removeFilter(f){if(!confirm(`删除智能清单“${f.name}”？任务不会被删除。`))return;try{await apiDeleteTaskFilter(f.publicId,f.revision);await loadFilters()}catch(e){error.value=detail(e)}}async function loadFiltered(){if(!route.params.publicId)return;try{filteredTasks.value=(await apiListTaskFilterTasks(route.params.publicId,{size:200}))?.items||[]}catch(e){error.value=detail(e)}}async function toggleTask(task){await(task.status==='COMPLETED'?store.reopen(task):store.complete(task));await loadFiltered()}
src/views/TasksEnhancedView.vue:94:async function loadStats ){try{stats.value=await apiGetTaskStats(statsRange)}catch(e){error.value=detail(e)}}
src/views/TasksInboxView.vue:186:      await Promise.all ordered.map((item, index) => item.sortOrder === index ? null : apiUpdateTaskFilter(item.publicId, filterPayload(item, index), item.revision)))
src/views/TasksInboxView.vue:195:async function loadFilters ) { if (!store.online) { filters.value = []; filteredTasks.value = []; return }; try { filters.value = (await apiListTaskFilters()).sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0)); if (route.name === 'tasks-filter') filteredTasks.value = (await apiListTaskFilterTasks(route.params.publicId, { size: 200 }))?.items || [] } catch (error) { store.error = detail(error, '筛选器加载失败') } }
src/views/TasksInboxView.vue:255:async function openEdit task) { selectedTask.value = task; editing.value = task; resetForm(task); editorOpen.value = true; if (store.online) { try { const reminders = await apiListTaskReminders(task.publicId); const reminder = reminders?.[0]; if (reminder) Object.assign(form, { reminderEnabled: true, reminderKind: reminder.kind, reminderOffset: reminder.offsetMinutes ?? 30, remindLocal: reminder.remindAt ? toLocalInput(reminder.remindAt) : '', reminder }) } catch (error) { editorError.value = detail(error, '提醒加载失败') } } }
src/views/TasksInboxView.vue:280:async function save ) { editorError.value = ''; try { const saved = editing.value ? await store.update(editing.value, payload()) : await store.create(payload()); if (form.reminderEnabled || form.reminder) { if (!store.online) throw new Error('提醒需要联网保存'); await store.syncNow(); const serverTask = store.tasks.find(item => item.publicId === saved.publicId) || saved; const reminder = { kind: form.reminderKind, offsetMinutes: form.reminderKind === 'RELATIVE' ? form.reminderOffset : null, remindAt: form.reminderKind === 'ABSOLUTE' && form.remindLocal ? new Date(form.remindLocal).toISOString() : null, channel: 'IN_APP', dailyUntilDone: false }; if (form.reminderEnabled) form.reminder ? await apiUpdateTaskReminder(serverTask.publicId, form.reminder.publicId, reminder, form.reminder.revision) : await apiCreateTaskReminder(serverTask.publicId, reminder); else await apiDeleteTaskReminder(serverTask.publicId, form.reminder.publicId, form.reminder.revision) } selectedTask.value = store.tasks.find(item => item.publicId === saved.publicId) || saved; editorOpen.value = false } catch (error) { editorError.value = detail(error, '任务保存失败') } } async function complete(task) { try { await store.complete(task); selectedTask.value = store.tasks.find(item => item.publicId === task.publicId) || null } catch (error) { store.error = detail(error, '完成任务失败') } } async function reopen(task) { try { await store.reopen(task); selectedTask.value = store.tasks.find(item => item.publicId === task.publicId) || null } catch (error) { store.error = detail(error, '重新打开失败') } } async function remove(task) { if (!window.confirm(`删除任务“${task.title}”？`)) return; try { await store.remove(task); if (editing.value?.publicId === task.publicId) editorOpen.value = false; if (selectedTask.value?.publicId === task.publicId) selectedTask.value = null } catch (error) { editorError.value = detail(error, '删除任务失败') } } async function restore(task) { try { await store.restore(task) } catch (error) { store.error = detail(error, '恢复任务失败') } }
src/views/TasksInboxView.vue:326:async function loadActivity task) { if (!store.online) return; activityLoading.value = true; try { activities.value = (await apiListTaskActivity(task.publicId, { size: 20 }))?.items || [] } catch (error) { editorError.value = detail(error, '活动记录加载失败') } finally { activityLoading.value = false } }
src/views/TasksInboxView.vue:327:async function loadCollaboration task) { comments.value = []; attachments.value = []; commentError.value = ''; attachmentError.value = ''; if (!store.online || !task) return; try { comments.value = (await apiListTaskComments(task.publicId, { size: 50 }))?.items || []; attachments.value = (await apiListTaskAttachments(task.publicId)) || [] } catch (error) { commentError.value = detail(error, '评论或附件加载失败') } }
src/views/TasksInboxView.vue:328:async function addComment ) { if (!editing.value || !commentDraft.value.trim()) return; commentError.value = ''; try { await apiCreateTaskComment(editing.value.publicId, { bodyMarkdown: commentDraft.value }, uuid()); commentDraft.value = ''; await loadCollaboration(editing.value); await loadActivity(editing.value) } catch (error) { commentError.value = detail(error, '发表评论失败') } }
src/views/TasksInboxView.vue:330:async function saveComment comment) { if (!editing.value || !commentDraft.value.trim()) return; commentError.value = ''; try { await apiUpdateTaskComment(editing.value.publicId, comment.publicId, { bodyMarkdown: commentDraft.value }, comment.revision); editingCommentId.value = ''; commentDraft.value = ''; await loadCollaboration(editing.value); await loadActivity(editing.value) } catch (error) { commentError.value = detail(error, '保存评论失败') } }
src/views/TasksInboxView.vue:331:async function removeComment comment) { if (!editing.value || !window.confirm('删除这条评论？')) return; try { await apiDeleteTaskComment(editing.value.publicId, comment.publicId, comment.revision); await loadCollaboration(editing.value); await loadActivity(editing.value) } catch (error) { commentError.value = detail(error, '删除评论失败') } }
src/views/TasksInboxView.vue:333:async function uploadAttachmentFile file) { if (!editing.value || !file) return; if (!store.online) { attachmentError.value = '当前离线，附件未上传；联网后可重试'; return } attachmentError.value = ''; attachmentProgress.value = 1; try { await apiUploadTaskAttachment(editing.value.publicId, file, value => { attachmentProgress.value = value }); pendingAttachment.value = null; await loadCollaboration(editing.value); await loadActivity(editing.value) } catch (error) { attachmentError.value = detail(error, '上传附件失败') } finally { attachmentProgress.value = 0 } }
src/views/TasksInboxView.vue:335:async function downloadAttachment file) { try { const blob = await apiDownloadTaskAttachment(editing.value.publicId, file.publicId); const url = URL.createObjectURL(blob); const link = document.createElement('a'); link.href = url; link.download = file.fileName; link.click(); URL.revokeObjectURL(url) } catch (error) { attachmentError.value = detail(error, '下载附件失败') } }
src/views/TasksInboxView.vue:336:async function removeAttachment file) { if (!editing.value || !window.confirm(`删除附件“${file.fileName}”？`)) return; try { await apiDeleteTaskAttachment(editing.value.publicId, file.publicId, file.revision); await loadCollaboration(editing.value); await loadActivity(editing.value) } catch (error) { attachmentError.value = detail(error, '删除附件失败') } }
src/views/TasksQuadrantView.vue:350:          await apiCreateTaskReminder publicId, {
src/views/calendar/CalendarTaskCard.vue:406:    const list = await apiListTaskReminders props.task.publicId)
src/views/calendar/CalendarTaskCard.vue:439:      if  reminder.value) await apiDeleteTaskReminder(props.task.publicId, reminder.value.publicId, reminder.value.revision)
src/views/calendar/CalendarTaskCard.vue:450:        ? await apiUpdateTaskReminder props.task.publicId, reminder.value.publicId, payload, reminder.value.revision)
src/views/calendar/CalendarTaskCard.vue:451:        : await apiCreateTaskReminder props.task.publicId, payload)
```
