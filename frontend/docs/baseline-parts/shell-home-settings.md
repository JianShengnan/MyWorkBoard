# 应用外壳、首页、设置、登录和通知面板基线

按 `41a09e6` 前端源码静态核对，路径相对 `frontend/`。以下是视觉重设计需要保留的现状，不是浏览器验收结果。API 以 `packages/api-client/src/index.js` 导出名或实际调用的 store 动作为准；前端控件可见不等于服务端授权。

## 一、应用外壳与路由

### 1.1 App.vue：认证、加载和页面生命周期

`src/App.vue`、`src/stores/app.js`、`src/router/index.js`。App、BottomNav、FloatingAgentAssistant 和本分片四个 View 不声明业务 props/emits。

- `ToastViewport`、`LoadingOverlay` 常驻；`!store.ready || navigationLoading` 时分别提示初始化或切换页面。ready 后 `authRequired` 只渲染 LoginView，**没有 `/login` 路由**；否则渲染导航、主内容、条件底栏/助手及 TaskSearchDialog。
- `init()` 先应用主题；无有效 `st_offline_user_v1` 不发刷新，直接要求登录。有缓存调用 `apiRefresh`，成功 `completeLogin` 校验账号范围、缓存身份、重置工时、切换账本/任务用户并 `connectDb()` 取工时（401 要求登录）。刷新失败仅在 `navigator.onLine === false` 且缓存可恢复时进入离线会话，否则清认证和域会话。`ensureHolidays` 异步加载节假日，不阻塞就绪。
- 路径变化才启动导航遮罩，afterEach 延迟 80ms 收起，onError 立即结束，5s 仅兜底导航。`page` 过渡 out-in，.22s 透明度和位移，减少动效时关闭。`routerViewKey`：工具箱共用 `/tools`；`taskWorkspaceRoutes` 中的清单、智能视图、搜索等共用 `/tasks/list`，避免重挂；其余按 `fullPath`。
- 挂载开启 dayClock；有用户且非离线会话时刷新 taskInbox、focus 并连接提醒，身份/离线状态变化重新处理，否则断连并重置专注。跨天 `rollDefaultDay`，有在线会话时立即及 60s 后刷新任务、工时、提醒。卸载清理计时器、观察器、键盘监听、路由钩子、提醒连接和时钟。

### 1.2 导航入口及显示条件

| 入口 | 路由 / 行为 |
|---|---|
| 品牌、返回 | 均到 `/`（workspace-home），非历史回退。`/` 与 `/agent/` 前缀（`/agent/chat`）按 isHome 整屏，保留品牌和顶栏操作，不挂返回、模块导航、底栏、悬浮助手 |
| 专注、提醒 | `focus.current` 时 `/tasks/focus`，显示计时及任务/习惯名；`/tasks/inbox-notify` 任务提醒，未读超过 99 显示 `99+` |
| 明暗、头像 | `store.toggleTheme()`，动态 aria-label 为切换为亮色/暗色模式；头像仅 span，昵称/用户名首字或“我”，不是账号菜单 |
| 审批、报表、通知面板、工具箱、设置 | `/approvals`（支持 `/:id?`）、`/reports`（周/月别名 `/reports/week`、`/reports/month`，月带 `period=MONTH`）、`/desk`、`/tools/mortgage`、`/settings` |
| 独立日历、设置、审批、外部授权 | `/calendar` 与 `/tasks/calendar` 同组件但非任务域。`/calendar`、`/settings`、审批及 `/oauth/consent`、`/mcp/actions/confirm` 顶栏无二级项。外部授权只明确排除 BottomNav，**不排除助手或整个顶栏**。`/calendar`、`/settings` 的 BottomNav 内部无项不出 nav；审批的底栏回落工时。`/desk`、`/reports` 顶栏和底栏均回落工时 |

`src/config/moduleNavigation.js` 与 `App.vue`、`src/components/BottomNav.vue` 共同决定入口：

- 工时 `/punch`、`/records`、`/stats`、`/worktime/settings`；仅前三页有工资口径，税前 pre/税后 post 改变时 `worktimeStore.saveSettings({basis})`。
- 账本 `/ledger`、`/ledger/transactions`、`/ledger/manage?view=accounts`、`/ledger/reports`、`/ledger/scheduled-tasks`、管理页 `view=categories/members/recycle/audit`；未给 view 默认管理，merchants/projects/books 也高亮管理。`/ledger/conflicts` 非独立导航项。
- 任务 `/tasks` → `/tasks/today`，另有 calendar、quadrant、focus、habits、countdowns、看板、stats、app-settings。`/tasks/board`、`/tasks/timeline` → `/tasks/today?workspaceView=KANBAN` 或 `TIMELINE`；`/tasks/settings`、`/tasks/data` → `/tasks/app-settings?pane=data`。任务主项按 activePrefix/activeExclude 判断。**入口有差异**：App 为看板保留当前路径和 query 并设置 workspaceView，有该参数时不高亮任务主项；底栏直接使用原始 `item.to` 和 `navigationItemIsActive`，看板目标仍是 `/tasks/today`，没有同样的 query 转换。
- 工具箱 `/tools/:tool` 仅 mortgage、tax、date、quit；根及未匹配子路径回房贷。

### 1.3 断点、键盘与测量

- `src/styles/theme.css:1320–1423`：任务域 ≥768px 隐藏顶栏，依赖 `.workspace-topbar.task-domain-topbar + .app-main` 留出 50px；`components/tasks/TaskModuleRail.vue` ≤767px 隐藏。侧栏有首页、任务、日历、四象限、专注、统计（`/tasks/focus/stats` → `/tasks/stats?tab=FOCUS`）、习惯、倒数、搜索弹窗、主题、同步、提醒和设置。同步禁用条件为离线/同步中/无账号范围，保留 pending、错误、aria-busy；先派发可取消 `task:manual-sync`，未阻止才 `tasks.syncNow()`。
- window keydown 仅处理 `/tasks` 前缀，跳过 defaultPrevented、可编辑内容和 INPUT/TEXTAREA/SELECT。Cmd/Ctrl+Z `undoLast`，Cmd/Ctrl+K `openTaskSearch`（搜索路由带 q），无 Meta/Ctrl 的 N 派发 `task-new-request`；没有额外排除 Shift/Alt。
- ≤1024px 隐藏返回、模块名和顶栏二级导航，底栏默认从隐藏变为 fixed，左右/底安全区参与 padding；含 `.cal-shell` 时隐藏，含 `.clone-task-shell` 在 901–1279px 隐藏。`ResizeObserver` 量 `topbarRef`、`bottomNavRef.$el`，ready/认证/首页/外部流程/fullPath 变化后 nextTick 重绑。根变量 `--app-topbar-h` / `--app-bottombar-h` CSS 初值 64/56px，实测取整，节点缺失 64/0，隐藏实测 0，卸载移除。
- BottomNav 通过 `.module-bottom-nav.clientWidth` 和 `.bottom-nav-measure` 的 `[data-measure-key]`、`[data-measure-more]` 测量。逐项试放，普通项宽缺省 64，溢出才预留更多宽度，按钮间距按 4px；至少 1 项，首个活跃项不在可见区时换入末位。保留 ResizeObserver、测量 DOM 和 `aria-current=page`。
- “更多”列全量及底栏/更多标识，**上移、下移按钮**交换相邻项，首尾禁用，不是拖拽。`workspace_mobile_${moduleKey}_nav_order_v1` 按模块而非账号保存，过滤失效项并追加新项。保留 `aria-expanded`、`aria-controls=mobile-module-more`、遮罩、关闭、Escape、导航和路由变化收起。

### 1.4 随身 AI（src/components/FloatingAgentAssistant.vue）

- App 条件 `!isHome && store.authUser && !store.offlineSession`；内部 `v-show` 排除 hidden 与 modalObscured。`src/utils/{agentEntryPreferences,useAgentEntryPreferences}.js` 按 `workspace_agent_entry:${encodeURIComponent(accountScope || 'local')}` 保存 floating/docked/hidden 和 left/right。无存档默认右侧，≤767px 默认贴边，否则悬浮；同页 `workspace-agent-entry-change`、跨页 storage、换账号同步。存储失败提示仅本次有效；系统基础设置和任务外观的 AgentEntrySettings 可调整，恢复按钮设 docked。
- 非模态 dialog、关联标题、展开状态、消息 polite 和生成状态；打开聚焦 textarea，菜单聚焦首按钮，Esc 先收菜单再关面板并回焦，外部 pointerdown、互斥面板也可关闭。MutationObserver 检测可见 `[aria-modal=true]`、`dialog[open]`、`.ui-*-backdrop`（dialog/sheet/drawer）、任务、日历及 `.mobile-more-backdrop` 等并收起。勿改掉 `syncModalObscured` 或 `.floating-agent-options button` 所依赖节点。固定层 z-index 55，移动底距 `max(var(--app-bottombar-h, 56px), env(safe-area-inset-bottom)) + 32px`；保留左右安全区、滚动到底、减少动效。
- 推荐问题直接发；Enter.exact、表单提交，空白/发送中拦截，输入自增高上限 132。`workspace_floating_agent_session:${accountScope || 'local'}` 恢复 `apiListAgentMessages` 末 20 条，恢复 404 清 ID；无会话 `apiCreateAgentSession`。切账号递增 epoch、abort、清状态再恢复，卸载中止请求。
- `apiStreamAgentTurn` 带 clientRequestId、message、deepThinking=false；处理文本增量、工具开始/完成、完成/取消/失败。仅未收事件且已有会话时回退 `apiChatWithAssistant`，回退失败且命中 404 可重建再试；最终 FAILED 气泡和错误提示。助手 Markdown 经 marked + DOMPurify 白名单。`input.required` / `confirmation.required` 或回退 actions 引导 `/agent/chat?session=…`，无 ID 不可展开；不在浮层直接审批。

## 二、共享组件契约

`src/components/ui/` 下 11 个组件；只有 Dialog/Drawer/Sheet 与 Toggle 使用对应 Reka 原语，其他不能按同一套原语替换。

| 组件 | props / 默认值 | emits、插槽及语义 |
|---|---|---|
| Button | variant=ink、size=default、type=button、disabled:Boolean | 默认槽，原生 button，`ui-button variant-* size-*`，无声明 emits |
| Card / Table | 无 | Card 为 header/default/footer；Table 默认槽包在 `.ui-table-wrap > table` |
| Dialog / Drawer / Sheet | open:Boolean、title=''；仅 Dialog 有 contentClass='' | `update:open`，默认和 footer 槽，Dialog 另有 title 槽；保留 Portal、遮罩、标题、关闭按钮和焦点行为 |
| Input | modelValue 字符串/数字默认空串，type=text，min/max/step，placeholder，disabled | `update:modelValue` 和 `change` 均传 target.value |
| Textarea / Toggle | 前者 modelValue=''、rows=5、placeholder；后者 modelValue、disabled 为 Boolean | `update:modelValue`，分别为字符串、开关值 |
| Empty / ToastViewport | description=暂无数据 / 无 | Empty 为 status；Toast 读取 `services/message.js`，polite，error 为 alert，其他为 status |

`packages/ui/src/` 另有原生 Tailwind Button（默认 primary，另有 outline/ghost/danger，sm 小尺寸）和 Card（header/default/footer），非上述应用实现。`components/ledger/LoadingOverlay` 接收 open、label（默认“正在加载…”），status/polite。`components/settings/SettingSwitch` 声明 modelValue:Boolean 和 label，发 `update:modelValue`；勿混淆原生 disabled 透传和声明 prop。

## 三、主题矩阵

### 3.1 全局明暗和强调色

- `index.html` 首屏读 `st_theme`、自动模式下的 `st_sun_cache` 日出/日落时间；`src/stores/app.js` 再按 `src/utils/sunTimes.js` 重算。`st_sun_auto` 仅 `0` 关闭，默认开启；手动无有效值时按系统偏好。自动模式按下次转换设定时器，最长 5 分钟复核，页面恢复可见或聚焦也检查。
- `st_sun_city` 与 `st_sun_geo` 互斥，选择城市或时区推断清定位，定位成功存 lat/lng 并清城市。`st_accent` 缺省 sun；旧 green/blue/plum/rust 分别映射 forest/ocean/berry/sun。`applyTheme` 更新 html.light/dark、data-theme、meta theme-color，内联覆盖 `--accent`、`--up`、`--accent-soft`、`--secondary` 并写回解析结果。night 配色与 dark class 是不同维度。
- `src/styles/theme.css` 看层叠后的 paper/card/ink/line、workspace、状态色及图表 `--chart-axis/grid`（分别为 `--chart-axis`、`--chart-grid`）、`--chart-axis-line`、`--income`、`--expense`；不是每个变体各自声明全部色。`src/styles/tailwind.css` 用 `@theme inline`。首页 LedgerReportChart 的画布须解析具体色，保留尺寸监听、class/data-theme 变化重建、series/字段/回调。

**ACCENTS** (`st_accent`):
```js
{
  sun: { light: '#1d1d21', dark: '#ffd85a', soft: '#fff7dc', darkSoft: '#3a3422' },
  ocean: { light: '#137d80', dark: '#79e2dd', soft: '#e9f8f6', darkSoft: '#173b3c' },
  forest: { light: '#2f7653', dark: '#9bd39e', soft: '#eef6d9', darkSoft: '#22392c' },
  berry: { light: '#a94771', dark: '#f09abd', soft: '#fff1cf', darkSoft: '#442735' },
  night: { light: '#e8edf5', dark: '#e8edf5', soft: '#252c37', darkSoft: '#252c37' }
}
```

### 3.2 任务外观（不等于系统强调色）

`/tasks/app-settings?pane=appearance` 的 `SettingsLookPanes`（必传 pane:String）使用 `src/components/settings/{settingsState,useSettings,themeArt}.js`。`app_settings_v1` 本地深度监听，合并限默认字段。颜色默认 DEFAULT，三系列独立，重复点击同项回 NONE，保留 `aria-pressed`、选中标记、缩略图。四季和上海有 WebP，其余有渐变；自定义照片按钮仅提示待接入。可确认选项、选择和持久化，未发现这四个字段自动驱动全站背景的调用。

**COLOR_THEMES** (`settings.colorTheme`):
- `DEFAULT`, `AZURE`, `TURQUOISE`, `TEAL`, `FERN`, `APRICOT`, `PEACH`, `TWILIGHT`, `SANDAL`, `NAVY`, `GRAY`, `NIGHT`

**SEASON_THEMES** (`settings.seasonTheme`):
- `SPRING`, `SUMMER`, `AUTUMN`, `WINTER` （均有渐变）

**CITY_THEMES** (`settings.cityTheme`):
- `BEIJING`, `GUANGZHOU`, `HANGZHOU`, `LONDON`, `MOSCOW`, `NEWYORK`, `SANFRANCISCO`, `SEOUL`, `SHANGHAI`, `SHENZHEN`, `SYDNEY`, `TOKYO`

**PHOTO_THEMES** (`settings.photoTheme`):
- `TOWER`, `OCEAN`, `DESERT`, `LEAVES`, `FREEDOM`, `DAWN`, `SPRINGBREEZE`, `FROST`, `FIELD`, `RIDGE`

## 四、首页（src/views/HomeView.vue）

- `/`：问候按时段，昵称/用户名/你，日期、到期/逾期、习惯剩余及本月正支出摘要。AI 对话到 `/agent/chat`。按需依次 `ledgerStore.init`、`tasksStore.init`（waitForRemote）、空记录时 `worktimeStore.fetch`，挂载时戒烟可见且未加载才 `fetchAll`；分别捕获失败，不阻断后续。`dayKey` 是 **home-grid** 的 key，跨日重挂，cell 以 widget.key 为 key。
- 自定义/完成保留 aria-pressed；编辑时整格 draggable，× 收起、已收起栏＋恢复、拖放移动、恢复默认均立即写 `home_widget_layout_v1:${scope || 'local'}`；去重、丢未知、补新项，存储失败仅内存。`src/components/home/homeLayout.js` 默认全显，12 栏按 444 / 363 / 444 / 3333 排列，≤1439px 六栏（流水整行），≤900px 单栏。保留 span-*、hw-key-*、is-editing/dragging/drop-target、`.hw` 拖放反馈及不被裁剪的收起按钮。
- 以下按 `src/components/home/Home*Widget.vue` 默认顺序列出，13 张均传 editing:Boolean，无自定义 emits。`HomeWidgetFrame` 接收必填 title、可选 kicker/meta、editing，插槽 actions/default/footer，拖动图标仅提示。

| 卡片 | 操作、数据和去向 |
|---|---|
| Tasks、Calendar | 任务创建、完成、习惯 DONE/CLEAR，链接 `/tasks/today`、`/tasks/habits`；日历选日、任务和流水编辑、完整日历 `/calendar` |
| Ledger、Assets、Cashflow | 最近流水与编辑，更多 `/ledger/transactions`；账户资产和收支趋势，账本 `/ledger`、报表 `/ledger/reports` |
| Budget、Category | 月预算 `saveResource('budget', payload)`，正有限金额保留两位、有效年月、已有项带 id/revision；在线同步成功刷新资源。支出分类月/年筛选、分类报表 |
| Worktime | 补记 `saveRecord`：校验 YYYY-MM-DD、HH:mm 格式，允许跨夜，休息分钟取整限制 0–600；`/stats` |
| Ai | `apiChatWithAssistant` 带 ephemeral=true，不是悬浮 SSE；`apiKeepAgentSession` 保留会话，转 `/approvals` 或 `/agent/chat` 带 session/title |
| QuitSmoking | 区分加载、未配置和已配置，`days` 周记录、今日增减/归零 `setTodaySmoked`、指定日补录 `setDaySmoked`，已有记录提示覆盖，详情 `/tools/quit` |
| Countdown、Payday、Holiday | 普通倒数和内置 payday/holiday 分开，结合工资、节假日；保留空态、`/tasks/countdowns`、`/worktime/settings` 和 `/calendar` 入口 |

`HomeTaskEditor(task:Object 必填)` 发 close/saved；`tasksStore.update`、complete/reopen。`homeWidgetEdits.js` 规整标题空白、截 200，空白/未变跳过；优先级 NONE/LOW/MEDIUM/HIGH；日期要求 dueAt、带 startAt/allDay，仅传 rrule 才改重复及锚点，清日期同时清三字段。`HomeTransactionEditor(open=false,transaction=null)` 发 update:open/saved，保存要求当前账本、转账需转入账户；已有流水可删除。保留 saving 防重、错误反馈、`saveTransaction/deleteTransaction`、在线同步后无错误才刷新账户。

## 五、系统设置（src/views/SettingsView.vue）

`/settings?module=…` 初始仅接受以下七项，否则 general。点击只改 activeModule，`v-show` 非懒加载；挂载即加载模型、Token、授权、诊断和运行数据；推送和订阅子组件也独立挂载。AgentEntrySettings、SettingsPushPane、SettingsCalendarPane 无业务 props/emits。以下数字范围为控件属性，不代表后端或提交函数强制校验。

### general / account

五个色点 `setAccent`，自动开关 `setThemeAuto`，仅手动显示两段 `setTheme('light'/'dark')`，点当前档不反跳；顶栏、登录、侧栏 toggleTheme 反转并关闭自动。日出日落、城市/时区、当前定位，保留定位中禁用、拒绝和不支持等 sunError 以及入口偏好。退出先 confirm；`appStore.logout` 即使 `apiLogout` 失败仍清 token、离线身份、账本和任务会话、重置工时与登录状态。

### model / operations

- `apiListAgentModelConnections`，新增/编辑弹窗 `apiCreateAgentModelConnection` / `apiUpdateAgentModelConnection`，更新带 revision。名称最长 120、DEEPSEEK/OPENAI_COMPATIBLE、URL、模型名、密码型 API Key（编辑留空、列表只显示 mask）、超时 5000–120000ms。固定/DeepSeek 峰谷，CNY/USD，输入、输出、缓存命中/未命中、思考单价 min=0。`apiTestAgentModelConnection`、`apiSetDefaultAgentModelConnection`（已选且非 system-environment）、启停、确认后 `apiDeleteAgentModelConnection`；systemManaged 禁用停用和删除，保留 modelStatus、空态、刷新。
- 今日/本周/本月/近 7 或 30 天/自定义起止，自动/小时/天/周；刷新 `apiGetAgentOperationMetrics`、`apiGetAgentUsageBudget`、`apiListAgentBudgetAlerts`，重置明细页。六指标、趋势、模型费用、慢工具、预算进度、最近失败。`apiSaveAgentUsageBudget` 带版本，CNY/USD 日/月限额、50/80/100% 告警，仅告警不阻断；`apiMarkAgentBudgetAlertRead` 标已读。
- `apiListAgentOperationCalls` 可仅看失败/取消，10/20/50/100 分页；`apiGetAgentOperationCallTrace` 单行展开/收起、模型用量/工具/失败摘要，原会话 `/agent/chat?session=…`。保留 loading、空态、operationsError/callsError/traceError、budgetStatus、分页禁用和请求序号防旧响应覆盖。

### mcp

- `apiListMcpTokens` 状态过滤、分页，`apiListLedgerBooks` 限账本；不选表示用户已有权的全部。`apiCreateMcpToken` 创建中、名称 trim 为空或无 scope 禁用。名称最长 120，默认 90 天、日期转 ISO 或 null，限流 1–600/分钟。READ_ONLY、PREPARE、COMMIT、FULL_WORKSPACE 重置三域 read/prepare/commit；对应 prepare 未选则禁用并移除 commit。保留已批准 R2 限定、R3/R4 站内审批或禁用提示。
- rawToken 一次性 status 区复制，失败提示手动，“我已保存”清显示。未撤销可 `apiRevokeMcpToken`，已撤销可 `apiPurgeMcpToken`，均需确认；**无重命名**。`apiListMcpOAuthGrants`、`apiListMcpOAuthClients`，确认撤权 `apiRevokeMcpOAuthGrant` 或断开 `apiDisconnectMcpOAuthClient`。展示 `/mcp` 地址，`apiGetMcpDiagnostics` 刷新和复制脱敏诊断、`apiListMcpProtocolEvents` 事件面板过滤/分页/返回。保留错误提示、禁用与敏感信息边界。

### push / calendar（src/components/settings/）

- `SettingsPushPane`：`apiFeishuStatus/BindCode/Unbind` 对应飞书状态、生成/重发绑定码（提示 10 分钟）、解绑。`apiListPushChannels`：飞书群 webhook/secret、Bark key/server、NTFY server/topic/token、EMAIL to。主题格式提示字母数字下划线短横线、至少 4 位。未保存或未 ready 开关只改表单；ready 时 `apiSavePushChannel` 失败回滚；测试先保存，成功才 `apiTestPushChannel`。`apiGetPushPreference`、`apiSavePushPreference` 管任务/检查项、习惯汇总及小时、静默起止，`apiListPushDeliveries(12)` 刷新记录。
- `SettingsCalendarPane`：`apiGetTaskSettings`、`apiUpdateTaskSettings` 带 revision 写 feedIncludeDescription。`apiGetTaskFeedToken`、`apiCreateTaskFeedToken`、`apiRotateTaskFeedToken`、`apiRevokeTaskFeedToken`，可复制返回的 URL，轮换/撤销前确认旧地址失效。`apiFeishuCalendar` 系列 Status/Enable/Sync/Scope/Disable：未绑定禁启、任务/倒数范围变更后同步、关闭确认。`apiCalDavStatus`、`apiCalDavSync`、`apiCalDavToggle`；保留忙碌禁用、最近同步和错误。

## 六、登录和通知

- `src/views/LoginView.vue`：登录/注册切换清错误，保留输入。用户名 trim、必填 minlength=3；密码不 trim、必填 minlength=8；注册另有可选昵称和 email（trim）。原生表单 submit.prevent，`apiLogin({username,password})` 或 `apiRegister(form)`，再 `store.completeLogin(data.user)`，不主动改路由。处理中禁提交，错误按 detail、message、通用文案显示 `role=alert`；保留标签、自动填充和主题按钮。
- `src/views/DeskNotifyView.vue`（`/desk`，desk-notify）：`apiListPushChannels` 取首个 NTFY 且 ready（不另判 enabled），默认 https://ntfy.sh，未取到或无主题显示文字引导。主题超过 8 位只显示前八位加省略号。状态 idle/connecting/open/error，计数、未授权提示、等待空态、标题/时间/正文/标签。
- EventSource `/{编码主题}/sse?since=1h`；不支持、5s 未 open 或中断时显示诊断，立即并每 15s 请求 `/json?poll=1&since=…`，从 lastSeen 或 1h 补，轮询失败静默等待。open 停轮询；重试关旧连接停轮询再连接；卸载关连接及计时器。仅 message、按 id 去重，前插最多 100；空列表禁清空，清空不重置游标或删除远端。
- default/denied/unsupported 时显示授权按钮，不支持则点击无操作。仅 granted 且页面非“可见且聚焦”时弹系统通知。系统通知点击先 focus，列表项或通知有 click 才新窗口打开。

## 七、测试分类与待验收

- **不可改行为**：`src/utils/appShellMetrics.test.js:10–41` 高度、ref、观察器和变量生命周期；末段虽匹配 CSS，涉及安全区/底栏避让按行为保护。`src/views/tasksEnhanced.test.js:27–54,90–93,104–105` 路由、复用 key、加载条件、按键与撤销；`src/config/moduleNavigation.test.js` 导航次序与激活。不要把按键源码匹配当作实机快捷键验收。
- **不可改数据与功能**：`src/stores/app.test.js` 匿名启动、离线恢复和在线刷新拒绝（不是主题全覆盖）；`src/utils/` 下 agentEntryPreferences、sunTimes、dayClock，`src/directives/autoGrowTextarea.test.js`、`src/services/message.test.js`；`src/components/home/` 下 homeMetrics、homeWidgetEdits、homeAssets、homeCalendarModel、homeDashboard 的 `.test.js`；`src/components/settings/settingsState.test.js` 是任务设置 PANE_KEYS、合并/重置、智能清单、主题数量/唯一性及缩略图，不是系统七模块。图表另看 `src/components/ledger/chartPalette.test.js`、`src/utils/worktimeChart.test.js`。
- **仅表现候选**：`src/views/tasksEnhanced.test.js:584` 模块卡片动画规则、`:1019` 弹层 select 字号。只限纯类名/样式/色值；含事件、ARIA、测量、数据流或无法拆分的一律按行为。后续改断言逐条记录文件:行号、原断言、新断言、理由。本次未改测试。
- `e2e/visual-a11y.spec.js`：登录及错误、`/punch /records /stats /ledger /ledger/transactions /ledger/reports /settings` 七路由 axe（WCAG 2/2.1 A/AA serious、critical）、横向溢出、命名、标题和移动目标 44px；另查弹窗键盘、报表 tab、1024 底栏直显 >3 且 ≤9、375 按钮排序持久化与溢出激活。仅设置页 reload 2×4 旧配色矩阵，未明确关日出自动，不证明实际明暗或 night 覆盖。**仅两处截图断言**：桌面 `/settings` settings-light.png、375 `/ledger/reports` reports-mobile.png。不是 56 张；不得把行为断言当快照更新。
- **现存差异待核**：该 spec:245–256 要求移动顶栏“切换配色风格/帮助中心/退出登录”，与当前 App 不符。`e2e/settings-layout.spec.js` 要求运行质量与 MCP 同时可见，当前按模块互斥。不能据旧断言补造功能或声称已通过。
- 本次仅源码审计，未跑浏览器或真实接口。后续桌面、平板、移动及明暗下复核导航/遮罩、登录错误与离线切换、AI 遮挡/回焦、首页编辑和跨日、七模块、外观持久化及通知降级；真实服务权限、定位授权、外部推送/订阅送达和截图对比仍待验证。
