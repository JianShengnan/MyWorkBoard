# 前端重设计基准：日历与任务域（事实核对版）

> 审计范围：`frontend/src/router/index.js`、`frontend/src/views/TasksCalendarView.vue`、`frontend/src/views/calendar/`、`frontend/src/views/Task*.vue`、`frontend/src/components/tasks/`、相关习惯/倒数日/专注组件及源码文本测试。
>
> 用途：视觉-only 前端重设计行为边界。只允许调整模板结构、class、样式、token 和表现层共享组件；不得改路由、store、API、提交逻辑、权限判断、校验、ARIA 语义或交互事件。以下内容以当前源码为准，不把旧设计文档或截图当成已实现功能。

## 1. 共通约束

- Vue 3 + Vite；任务数据主要由 `useTasksStore()` 管理，专注由 `useTaskFocusStore()` 管理，提醒收件箱由 `useTaskInboxStore()` 管理，账号/主题由 `useAppStore()` 管理。
- 登录、离线和账号边界由 `App.vue`、app store 及各 store 控制；重设计不得绕过 `authRequired`、`authUser` 或 `offlineSession` 分支。
- 任务页共用顶栏、`TaskModuleRail`、底部导航及全局 `TaskSearchDialog`。Teleported 弹窗、popover、快速添加卡片的关闭、Escape、遮罩、focus、z-index 和移动端让位均是行为敏感点。
- 日历、工作区、专注均有桌面/平板/手机分支；不能用桌面截图代替移动端验收。

## 2. 日历组件契约与布局敏感点

`TasksCalendarView` 使用 `CalendarSidebar`、`CalendarFilterDrawer`、`CalendarMonthView`、`CalendarTimeGrid`、`CalendarAgendaView`、`CalendarYearView`、`CalendarEventCard`、`CalendarTaskCard`、`CalendarTaskPanel`、`CalendarSettingsDialog`。直接核实的公共契约如下：

- `CalendarSidebar`/`CalendarFilterDrawer`：`anchor`、`today`、`scope` 等日期/筛选 props；emits `move-month`、`go-today`、`select`、`update:scope`；drawer 另有 `close`、`clear`。
- `CalendarMonthView`：`weeks`、`monthIndex` 必填；另有 `byDay/cellHeight/todayKey/selectedKey/muteOutsideMonth/lunar/holidays/showWeekNumber/mobile`；emits `select-day/open-event/select-range/drop-task`。
- `CalendarTimeGrid`：`days` 必填；另有 `byDay/todayKey/lunar/holidays/hiddenTop/hiddenBottom/allDayHeight/allDayCollapsed/hourHeight`；emits `open-event/create-at/create-allday/create-range/move-block/resize-block/select-day/drop-task` 及四个 `update:*`。
- `CalendarAgendaView`：`days` 必填，另有 `byDay/todayKey/lunar/holidays/moreBefore/moreAfter`；emits `open-event/select-day/load-more`。`CalendarYearView` emits `select-day/open-month`。
- `CalendarEventCard`/`CalendarTaskCard`：事件/任务必填，支持 `mobile/style`；详情卡还可能有 habit/countdown/session/lists/tags/focusMinutes；emits 包含 close、complete/reopen、update、delete、focus、open-detail，以及习惯和专注操作。
- `CalendarTaskPanel`：`tasks/lists/tags/groupBy/undated/overdue/hideNotes/hideHierarchy/mobile`；emits `close/schedule/drag-end` 和对应 `update:*`。`CalendarSettingsDialog` emits `close/update:settings/update:layers/update-list-color/update-habit-color/update-countdown-color`。

月格高由容器 `clientHeight` 测量，桌面最小约 96px，手机使用移动计算；时间网格默认 `hiddenTop=420`、`hiddenBottom=1380`、`allDayHeight=120`、`hourHeight=48`，可通过设置回写。快速添加、事件卡、日期 popover、专注详情使用 `getBoundingClientRect()` fixed 定位；Teleported 后不得假设父级定位上下文。

## 3. 核查补充：实际路由、操作边界与视觉敏感点

### 3.1 路由和共享外壳

路由来源为 `frontend/src/router/index.js`。以下路径是当前实际入口；标注“重定向”的路径没有独立 view，不应为其设计新的页面壳层：

- `/calendar` → `TasksCalendarView.vue`（`calendar`）；`/tasks/calendar` → 同一组件（`tasks-calendar`）。两者的差异是 `/calendar` 开启工时/账本聚合层，任务日历仅请求节假日层。
- `/tasks` → `/tasks/today`；`/tasks/inbox`、`/tasks/today`、`/tasks/tomorrow`、`/tasks/next7`、`/tasks/search`、`/tasks/all`、`/tasks/completed`、`/tasks/abandoned`、`/tasks/trash`、`/tasks/filter/:publicId`、`/tasks/shortcut/:shortcut`、`/tasks/list/:publicId`、`/tasks/group/:publicId`、`/tasks/tag/:publicId` → `TaskWorkspaceView.vue`。
- `/tasks/board` → `/tasks/today?workspaceView=KANBAN`；`/tasks/timeline` → `/tasks/today?workspaceView=TIMELINE`。看板和时间线是工作区内分支，不是独立页。
- `/tasks/quadrant` → `TasksQuadrantView.vue`；`/tasks/stats` → `TaskStatsView.vue`；`/tasks/app-settings` → `TaskAppSettingsView.vue`；`/tasks/inbox-notify` → `TaskNotificationsView.vue`；`/tasks/focus` → `TaskFocusView.vue`；`/tasks/habits` → `TaskHabitsView.vue`；`/tasks/countdowns` → `TaskCountdownsView.vue`。
- `/tasks/data` 和 `/tasks/settings` 都重定向到 `/tasks/app-settings?pane=data`；`/tasks/focus/stats` 重定向到 `/tasks/stats?tab=FOCUS`；固定的 `this-week`、`next-week`、`no-date`、`no-tag` 快捷路径重定向到 `/tasks/all`。
- `App.vue` 在 `/tasks` 路径下渲染任务顶栏/`TaskModuleRail`；全局渲染 `TaskSearchDialog`，并处理 `Ctrl/Cmd+K` 搜索、`Ctrl/Cmd+Z` 撤销和 `N` 新建任务。重设计不能删除这些外壳或键盘行为。

### 3.2 日历实际数据和操作边界

- 日历事件由 `buildCalendarEvents` 合成，来源包括任务、习惯、倒数日、专注记录；聚合 `/calendar` 还包括工时和账本。事件点击工时跳 `/punch`，账本跳 `/ledger/transactions`，任务/习惯/倒数日/专注分别跳对应任务页。
- `apiGetTaskCalendar({ from, to, layers, lunar: 1 })` 返回农历/节假日；`apiListFocusSessions({ from, to })` 返回专注记录。日历还调用 `apiListTaskFilters`、`apiListTaskFilterTasks`、`apiCreateTaskReminder`、`apiUpdateFocusSession` 和 `apiDeleteFocus`。请求失败、并发旧请求覆盖防护和整月农历合并都是行为边界。
- 快速添加的保存 payload 可能包含标题、描述、优先级、清单、标签、checklist、RRULE、全天/开始/结束时间；非全天时间按 15 分钟吸附，普通时间段至少 15 分钟。提醒是任务同步拿到 public ID 后异步创建的独立资源。
- 日历支持日/周/月/年/日程/多日/多周、前后导航、今天、跳转日期、筛选范围、图层、显示设置、安排任务面板、快速添加、事件详情、打印 compact/detail、拖拽移动/调整大小及全天折叠。Escape 关闭顺序涉及筛选抽屉、安排面板、快速添加、事件卡、日期 popover、设置和菜单。
- 日历偏好实际键是 ``calendar_view_v1:${appStore.authUser?.id || 'local'}``；对象保存 `devices.desktop/mobile` 的 view/spans 以及颜色、scope、timePrefs、layers、planPanel。旧顶层 view/spans 只用于桌面迁移。原稿中的 `taskCalendar.preferences`、`showLunar`、默认 day 均不准确。

### 3.3 共享任务组件契约

以下 props/emits 来自各组件的 `defineProps/defineEmits`，是视觉改造不能改变的接口：

- `TaskRow`：`task` 必填；另有 `groupColor`、选择/拖拽/编辑/打印/显示字段等 props。emits 为 `check`、`content`、`context`、`toggle-subtask`、`drag-start`、`drag-target`、`drop`、`drag-end`、`remove-tag`、`tag-flyout-show/hide`、`open-indicator`、`open-date`、`navigate-list`、`save-inline-title`、`cancel-inline-title`、`update:titleDraft`。
- `TaskQuickAdd`：props 是 `open/dateLabel/dueAt/allDay/title/description/priority/listId/tagIds/checklist/lists/tags/createTag/reminderMinutes/rrule/saving/placeholder/ariaLabel/mobile/style`；emits 是各字段 `update:*`、`save`、`close`。标题为空或保存中不可提交；手机是贴底全宽面板。
- `TaskDatePanel`：props 含 `dueAt/startAt/allDay/rrule/recurrenceAnchor/reminder/defaultTime/defaultReminderMinutes/autoReminderDefault/initialMenu/applyLabel`；emits `apply`、`clear`、`update:reminder`、`update:rrule`。
- `TaskDateTimePopover`：支持 DATE/TIME/DATETIME、全天、单日期和区间端点；emits `update:mode`、`quick-date`、`move-month`、`select-date`、`select-time`、`clear-time`、`clear-date`、`toggle-all-day`、`apply` 以及区间各端点的 `update:*`。
- `TaskMilkdownEditor`：props `modelValue/label/placeholder/toolbarVisible/compact`；emits `update:modelValue/focus/blur`；expose `runToolbar/insertLink/focusEditor`。`TaskMarkdownPreview` 只接受 `value`。
- `TaskFilterRuleEditor`：`modelValue` 必填，另有 `lists/groups/tags`，emit `update:modelValue`。`TaskDataPanel` 只有 `hideHeading` prop，数据导入是预览后显式确认，不得改为直接写入。

### 3.4 习惯、倒数日和专注的实际契约

- `HabitRow` props 是 `habit`、`checkins`、`week`、`today`、`layout`、`active`、`selectable`、`selected`，emits `open/toggle/select/menu`。`HabitWeekStrip` props `week/progress/active`，emit `pick`。
- `HabitFormDialog` props `open/habit/presetGroup/saving`，emits `close/submit`；`HabitCheckDialog` props `open/habit/date/current/target`，emits `close/confirm`；`HabitLogDialog` props `open/habit/date/mood/note/status`，emits `close/save/mute`；`HabitSkipDialog` props `open/habit/date/reason`，emits `close/confirm`。详情组件还有 `toggle/edit/style/archive/remove/close/focus/log/deleteLog/dayMenu` 等行为事件。
- `CountdownCard` 当前使用 `item/today/now`，emits `edit/style/note/archive/restore/remove/pin/cycle`；不是 `countdown/settings`。`CountdownFormDialog` 还接收 `groups/initialGroup/saving/error`，保存错误必须仍可呈现。
- `FocusTargetPicker` 使用 `selectedId/inline/defaultTab`，emit `pick`；`FocusRecordDialog` 只有 `open`，emit `close/saved`；`FocusBatchDialog` 只有 `open`，emit `close/changed`；`FocusDateTimeField` 使用 `modelValue/placeholder/panelGroup/panelName`，emit `update:modelValue`；`FocusRecordDetail` 使用 `open/session/anchorEl/variant`，emit `close/saved/deleted`。原稿中的 `modelValue`、`types`、`sessions`、`selected`、`presetMinutes` 等契约均不应采用。
- 专注页实际操作包括开始、完成、放弃、任务/习惯/预设目标、POMODORO/STOPWATCH、时长、声音/音量/提示音/背景噪声、设置、补记、单条和批量记录管理、Excel 导出。进行中时目标/部分控件禁用，时间编辑要求结束时间晚于开始时间，删除前确认。

## 4. 测试分类、E2E 现状和验收要求

### 4.1 已核实的源码测试

- 日历：`frontend/src/views/calendar/` 下的 `calendarColors/Drag/Events/Gesture/Lanes/Lunar/Mobile/MonthCompact/Plan/Range/TimeGrid/Preferences.test.js`，以及 `frontend/src/views/tasksCalendarPreferences.test.js`。覆盖事件构建、拖拽/手势、车道、农历、移动月格、安排面板、范围、时间网格和按设备偏好；不是仅 `frontend/packages/sync-engine` 测试。
- 任务工作区：`taskWorkspaceTree.test.js`、`taskSidebar.test.js`、`taskSidebarCounts.test.js`、`taskSidebarPreferences.test.js`、`taskList.test.js`、`taskColors.test.js`、`taskCompletionFilters.test.js`、`taskCompletionGroups.test.js`、`taskChecklist.test.js`、`taskDetailPresentation.test.js`、`taskFilterRules.test.js`、`taskAdvancedFilter.test.js`、`taskOrganizationIcons.test.js`、`taskQuadrant.test.js`、`taskSummary.test.js`、`tasksEnhanced.test.js`、`taskMobileSecondBatch.test.js`、`taskQuickAdd*.test.js`、`taskSearch.test.js`，以及 `stores/tasks.test.js`。
- 习惯/倒数日：`components/habits/habitUtils.test.js`、`components/countdowns/countdownUtils.test.js`。
- 统计：`views/taskStats.test.js`，当前断言统计路由、focus-stats 重定向、三个服务端聚合接口、页签切换加载、日期请求、空状态和轴/时长格式化。

### 4.2 表现层与行为断言

允许随重设计调整的仅是类名、颜色、间距、圆角、阴影、字体、样式规则、图表主题 option 以及只服务于表现层的选择器断言；每批应记录文件/行号、旧断言、新断言和理由。

不得修改路由映射/重定向、store/API 调用、请求参数、事件名、props/emits、状态值、数据字段、校验、确认框、权限/登录分支、ARIA 语义、拖拽/滚动/响应式行为断言。无法明确归类时按行为断言处理。纯函数测试和源码文本测试不能证明真实浏览器布局。

### 4.3 E2E 和浏览器验收

当前 `frontend/e2e/` 已核实的用例主要是通用视觉无障碍、设置、离线账本、审批、工作台 Agent 等；没有发现专门覆盖任务日历、四象限、习惯、倒数日或专注完整交互的任务域 E2E。因此不能仅凭现有 E2E、源码测试或生产构建宣称任务域视觉验收。每个前端增量仍需按仓库要求在桌面/移动宽度、明暗主题实际走查，并将路由、viewport、主题、交互路径、结果和证据写入 `docs/前端手工检查清单.md`。

## 5. 无法确认项

1. 后端返回的每一种日历事件完整 JSON schema、服务器权限矩阵及冲突响应细节；本文只记录前端已使用字段和调用。
2. `TaskWorkspaceView` 的所有局部模板分支和所有内部传递 props；本文只列出已直接核实的共享组件契约，不对未读到的变量作推断。
3. 所有真实账号、离线恢复、窄屏键盘、系统字体下的最终像素表现；必须通过浏览器手工验收。
4. 未列出的 localStorage 键名、默认值和跨账号迁移行为；应继续以对应源码为唯一来源，不能根据旧文档、截图或命名猜测。
