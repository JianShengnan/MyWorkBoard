# 前端重设计阶段 1：任务工作区业务基线

> 范围：仅记录 `TaskWorkspaceView.vue` 及其直接服务于任务工作区的任务列表、详情、组织侧栏、快速添加和浮层交互。日历、四象限、专注、习惯、倒数日、任务统计、任务设置等独立扩展页不在本清单内；不记录新的设计方向或视觉方案。
>
> 依据：根目录《前端重设计实施计划》阶段 1 的任务工作区范围；《Phase2-前端改造》§5 的三栏尺寸、交互和可访问性规则；源码盘点。本文是源码追踪清单，不是浏览器验收记录；本次未执行浏览器操作。

## 1. 源码边界和入口

### 1.1 核心文件

- 页面：`src/views/TaskWorkspaceView.vue`。当前约 10,000+ 行，承担壳层、组织侧栏、中栏列表、第三栏详情、快速添加、看板/时间线嵌入态、弹层和错误提示。
- 行组件：`src/components/tasks/TaskRow.vue`。父组件只传已经计算的标量和任务行状态，子组件发出交互事件；不直接读 store。
- 日期组件：`src/components/tasks/TaskDatePanel.vue` → `TaskDateTimePopover.vue`。快速添加、详情和任务行日期入口共用日期/时间段、提醒、重复和结束重复模型。
- 描述/评论编辑：`src/components/tasks/TaskMilkdownEditor.vue`、`TaskMilkdownEditorSurface.vue`；预览：`TaskMarkdownPreview.vue`。
- 筛选和组织：`SearchFilterSelect.vue`、`TaskFilterRuleEditor.vue`、`TaskOrganizationIcon.vue`、`src/components/TaskColorPicker.vue`。
- 纯函数：`src/views/taskList.js`（筛选结果的排序、时间/清单/标签/优先级/创建时间分组、分组拖放字段映射）；`taskWorkspaceTree.js`（父子任务展平、缩进和缓存）；`taskSidebar.js`、`taskSidebarCounts.js`、`taskSidebarPreferences.js`、`taskCompletionFilters.js`、`taskCompletionGroups.js`。
- 状态：`src/stores/tasks.js`（任务、清单、标签、分组、习惯/倒数日投影及 local-first/sync command）；`src/stores/taskFocus.js` 仅由工作区的专注入口使用。
- 路由：`src/router/index.js` 第 18–49 行；工作区路由都指向 `TaskWorkspaceView.vue`，独立任务扩展页不在本文范围。

### 1.2 路由与重定向契约

| 路径/路由名 | 工作区语义 | 关键参数/查询 |
|---|---|---|
| `/tasks` | 重定向 | `/tasks/today` |
| `/tasks/inbox` / `tasks-inbox` | 收集箱 | 使用 `store.inbox.publicId`；收集箱不可拖动、改名、删除 |
| `/tasks/today` / `tasks-today` | 今天 | 可带 `?date=YYYY-MM-DD`，合法日期由 `calendarDate` 解析；不带日期时包含逾期未完成任务 |
| `/tasks/tomorrow` / `tasks-tomorrow` | 明天 | 时间窗口从本地明天零点计算，逾期基准仍为今天 |
| `/tasks/next7` / `tasks-next7` | 最近 7 天 | 今天起至第 8 天前的时间窗口 |
| `/tasks/all` / `tasks-all` | 全部任务 | `workspaceView=LIST\|KANBAN\|TIMELINE`；看板/时间线是同一工作区内嵌模式 |
| `/tasks/list/:publicId` / `tasks-list` | 清单 | `publicId` 过滤 `listId`；普通任务清单可显示添加分组、共享链接、清单动态 |
| `/tasks/group/:publicId` / `tasks-group` | 清单分组 | 过滤属于该分组清单的任务 |
| `/tasks/tag/:publicId` / `tasks-tag` | 标签 | 过滤 `tagIds` 包含 `publicId` |
| `/tasks/filter/:publicId` / `tasks-filter` | 智能清单 | 通过筛选器规则在本地任务集合计算；仅该路由显示“显示检查事项”菜单项 |
| `/tasks/shortcut/:shortcut` / `tasks-shortcut` | 快捷视图 | 当前实现：`assigned` 真实空结果、`summary` 本地摘要、`archived` 归档清单任务；快捷项 `this-week`、`next-week`、`no-date`、`no-tag` 在 router 中兼容重定向到 `/tasks/all` |
| `/tasks/search` / `tasks-search` | 搜索工作区 | 搜索条件写入 query，`patchSearchQuery` 使用 `router.replace`；可带 `open` 打开任务详情 |
| `/tasks/completed` / `tasks-completed` | 已完成 | 只看 `status=COMPLETED`，按 `completedAt` 日期分组和筛选 |
| `/tasks/abandoned` / `tasks-abandoned` | 已放弃 | 只看 `status=ABANDONED`，按 `abandonedAt` 日期分组和筛选 |
| `/tasks/trash` / `tasks-trash` | 垃圾桶 | 只看 `deleted`；头部仅保留清空/打印，不显示快速添加 |
| `/tasks/board` | 兼容重定向 | `/tasks/today?workspaceView=KANBAN` |
| `/tasks/timeline` | 兼容重定向 | `/tasks/today?workspaceView=TIMELINE` |

任务详情直链使用 `?task=<publicId>`。页面 watch 同时监听 `route.query.task` 和 `store.tasks.length`，任务尚未 hydrate 完成时也会在加载后打开详情。路由变化会清理当前详情、上下文菜单、已完成分页；移动端还清理批量选择和习惯详情。

## 2. 三栏工作区和状态模型

### 2.1 DOM 骨架

`clone-task-shell` 下固定为：

1. `clone-task-sidebar`：固定视图、清单/文件夹、筛选器、标签、状态入口、一周日期导航、迷你月历；其内部 `clone-sidebar-scroll` 滚动，迷你月历在侧栏底部固定。
2. 中间 `main.clone-task-main`：标题/工具栏、搜索或完成筛选、快速添加、列表/看板/时间线内容、空态和错误条。
3. `clone-detail-divider`：详情栏拖动分隔条；`role=separator`、垂直方向、`tabindex=0`。
4. `clone-detail-pane`：常驻任务详情；列表模式是第三栏，KANBAN/TIMELINE 为主画布上的详情浮层；批量操作、清单动态、习惯详情共用第三栏位置但有独立语义。

列表模式桌面网格当前源码为 `sidebar × minmax(420px, 1fr) × 5px × detail`，详情默认按视口宽度 35% 计算并限制 420–680px（可调到 720px）；历史宽度 390px 不作为新默认值，但显式保存值会沿用。任务规范的最小中栏/右栏规则仍以《Phase2-前端改造》§5 为不变业务约束，具体当前 CSS 断点和宽度以源码为准。

### 2.2 工作区视图状态

- `selectedWorkspaceView`：`LIST`、`KANBAN`、`TIMELINE`；由 `workspaceView` query 初始化，切换使用 `router.replace`，不更改当前路由范围。
- `selectedTask`、`editorOpen`：当前详情或新建编辑态；`openDetail`/`openCreate` 在第三栏原位打开，不切换到独立编辑页。
- `detailPresentation()`：决定移动详情是否全屏、是否 `role=dialog`、是否隐藏；批量、清单动态和看板/时间线浮层与普通移动任务详情互斥。
- `detailHistoryPresentation`：移动任务详情打开时 pushState，返回键只关闭详情；主动关闭会清理这条历史，不应把用户带离任务路由。桌面不压历史条目。
- `sidebarHidden` / `isMobileSidebar`：桌面侧栏可折叠到 0 轨道；`max-width:900px` 时侧栏默认收起，按钮、遮罩和左缘右滑展开，选择入口/Escape/遮罩关闭。
- `detailWidth` / `detailResizeState`：桌面 `>=1280px` 才启用详情分隔条；账号级 localStorage key 为 `task_detail_width:<accountScope>`，范围 320–720px，双击恢复按当前视口计算的默认宽度。
- `sections`、`groupCollapsed`、`collapsedCompletedDays`、`collapsedSubtaskIds`：分别控制侧栏分区、清单分组、完成日期组和任务树分支，按账号/视图作用域持久化或随路由重置，不能跨账号串用。

## 3. 组织侧栏业务清单

### 3.1 固定入口和对象

- 系统集合：所有、今天、明天、最近 7 天、指派给我、收集箱、摘要、归档；状态入口：已完成、已放弃、垃圾桶；均使用真实路由或明确的空结果，不伪造协作者。
- 清单区：置顶分组、置顶清单、分组清单、未分组清单；清单显示图标、颜色点、未完成计数和更多菜单。系统收集箱只在系统集合出现。
- 筛选器区：仅展示用户创建的智能清单；支持普通/高级规则、预览、置顶、显示/隐藏、复制、删除。
- 标签区：一级/二级标签、颜色点、未完成计数；支持显示/隐藏、置顶、添加子标签、合并、打开新窗口、删除。
- 迷你月历：六周格、农历/节日/节气和任务日期点；可翻月、回到今天、展开月视图或收起为当前周。

### 3.2 组织操作和约束

- 清单/分组/标签/筛选器行支持右键或省略号菜单；菜单坐标由 `getBoundingClientRect()` 计算并钳制到视口。
- 清单、分组、标签、筛选器支持 HTML5 drag/drop 排序；清单可移入分组；清单拖到另一清单的中间区域会进入新建分组暂存流程。拖放落点由 `getListDropPlacement` 区分 before/after/merge。
- 拖放失败应恢复可见顺序并设置 `store.error`；系统收集箱禁止拖动和危险组织操作。
- 清单编辑可改名称、图标、颜色、列表/看板/时间线视图、任务/笔记类型和智能清单可见性；新建清单中的新文件夹先暂存，取消主表单不得写入。
- 筛选高级编辑器限定条件类型/操作符、AND/OR 序列、日期范围、清单/标签引用和节点深度；预览是本地计算，不写任务。
- 账号在线时侧栏偏好走服务端 sidebar-preferences revision/If-Match；本地按账号缓存为离线回退。启动期间的本地改动要合并到服务端快照，不能被迟到响应覆盖。

## 4. 中栏列表和任务行

### 4.1 筛选、分组、排序

- `sourceTasks` 先按回收站/完成/放弃/归档清单等路由投影；`visibleTasks` 再按路由范围、搜索条件、完成筛选和排序计算。已完成任务在时间型视图只认 `completedAt` 落在当天，不能因历史到期日每天重复出现。
- 分组支持：时间（逾期/今天/之后/无日期）、清单、标签、优先级、创建时间和无分组；清单分组在 `/tasks/all` 可包含空清单。今天视图另混合习惯和倒数日，但它们保留各自的完成/只读语义。
- 排序支持手动、到期时间、创建/修改时间、标题、标签、优先级和完成时间；方向支持正/倒序。已完成/已放弃在默认时间排序时按状态发生时间倒序。
- 完成/放弃分组默认只展示 5 条，滚动接近底部或“查看更多”每次增加 5 条；垃圾桶批量清空逐条请求，最后统一 hydrate，404 视为已清除，其他失败收集后报告。

### 4.2 `TaskRow` 契约与动作

`TaskRow.vue` 关键 props：`task`、`groupColor`、`selected`、`multi`、`dragging`、`dragOver`、`dropPlacement`、`subtaskCollapsed`、`editingTitle`、`titleDraft`、`batchMode`、`showTags`、`showDescription`、`showChecklist`、`showListLink`、`completionRoute`。关键 emits：

- `check`：完成/重开；Command/Ctrl 点击时转为多选，不触发完成。
- `content`：打开详情；Command/Ctrl 点击时切换多选。
- `context`：右键或行末更多菜单打开任务上下文菜单。
- `toggle-subtask`：展开/收起任务树。
- `drag-start`、`drag-target`、`drop`、`drag-end`：任务排序/跨组字段拖放。
- `remove-tag`、`tag-flyout-show/hide`、`open-indicator`、`open-date`、`navigate-list`：标签、元数据、日期和清单入口。
- `save-inline-title`、`cancel-inline-title`、`update:title-draft`：行内标题编辑。

行内元数据包含标签、描述、检查项比例、子任务比例、重复、专注累计、附件数、日期/时间段和清单入口。笔记条目隐藏完成框和优先级；日期按钮独立阻止冒泡；标签/清单/指示器操作不得误选中行。

### 4.3 任务菜单、批量和拖放

- 行/右键菜单按现有契约提供：日期/清除日期、优先级、子任务、置顶、移动清单、标签、专注、创建副本、复制链接、完成/重开、删除；未定义完整语义的放弃/转换入口不得伪造为空操作（已放弃与笔记形态已有明确契约时按对应菜单显示）。
- 多选由 Command/Ctrl 点击标题或完成框进入；桌面使用第三栏批量面板，移动端使用右侧抽屉和遮罩。批量日期、优先级、移动、追加标签、完成、删除复用 `store.batchTasks`，完成/删除后清空选择，删除需要确认。
- 手动顺序由 `store.sortTask` 写回 `sortOrder`。同组非手动拖动会自动切换为手动；按清单/标签/优先级/时间分组跨组拖放才写入对应字段；看板/时间线详情不改变任务数据语义。
- 子任务由 `buildTaskListGroups` 按 `parentId` 展平，保留树深度、循环保护和 `sortOrder`；折叠组用 `aria-hidden`/`inert` 使隐藏行不可交互。

## 5. 快速添加和详情业务契约

### 5.1 快速添加

- 快速添加在列表/看板列标题内原位展开；已完成、已放弃和垃圾桶不显示。`N` 键聚焦 `.clone-quick-add input`，输入候选支持 `!` 优先级、`#` 标签、`~` 清单以及上下键/Enter/Escape。
- `quickAdd` 调用 `/tasks/parse`，先形成可编辑 `quickDraft`，随后当前实现的确认/创建路径由 `createQuickAddTask` 写入 store；标题为空或解析中不提交。工作区快速添加的最终 payload 包含标题、描述、清单、优先级、开始/截止时间、全天、时区、RRULE、重复基准、标签和检查项。
- 提醒是任务创建后的独立在线资源；任务成功后才逐条调用提醒 API。任务已创建但提醒失败时明确显示“任务已添加，可在详情中重试”。附件先在页面内存暂存，任务成功后上传；离线/失败保留待传状态，不进入 task JSON 同步载荷。
- 看板列快速添加复用同一 `quickEntry`、提醒和重复状态，但按列分组预填清单/优先级/标签/时间；成功后关闭草稿并提示。点击外部/Escape 取消未提交草稿。

### 5.2 详情编辑

- `openDetail` 选择任务并保留列表上下文；标题、描述、日期/时间段、全天、持续分钟、父任务、清单、优先级、标签、重复、提醒、检查项、子任务、评论和附件均在第三栏或其浮层内操作。
- 标题失焦保存；描述由 Milkdown 编辑器写 Markdown，650ms 空闲写入 local-first 队列，聚焦时持有 sync lock，失焦先 flush 后释放；手动同步需等待当前描述保存完成。
- `saveDetail` 清理标题、过滤空检查项并按当前数组索引生成 `sortOrder`；提醒需联网，任务主体可以 local-first。日期/重复/优先级即时或按弹层提交；日期/提醒/重复弹层互斥，切换任务、关闭详情时全部收起。
- 检查项支持新增、完成/重开、标题编辑、删除、拖动、上移/下移；检查项提醒由独立提醒字段保存，未完成条目才参与触发。子任务支持新增、标题编辑、完成、日期、优先级、拖动排序、右键菜单和进入子任务详情。
- 详情更多菜单使用真实能力：移动清单、置顶、放弃/恢复、标签、附件、专注、任务/笔记动态浮层、导出、复制链接、创建副本、模板、转换任务/笔记、删除；转换只改条目类型，不改所在清单。
- 删除和清空垃圾桶是危险操作，必须确认；清单/标签/文件夹删除、归档、解散也必须通过应用内确认，取消不能发写请求。

## 6. 数据调用、保存、权限和错误

### 6.1 Store 与同步边界

- `useTasksStore.init({ waitForRemote:false })` 先展示本地投影，再并行远程加载任务、清单、标签、筛选器偏好和迷你月历；页面不等待全量网络才开放本地工作区。
- 任务新增/编辑/完成/放弃/重开/删除/批量/排序通过 store command 写入 local-first projection 和 oplog，再由 `scheduleSync` 在 1.2 秒空闲后同步；`syncNow` 受编辑锁、在线状态、账号 scope 和冲突重跑保护。
- `store.create` 按显式 `itemKind` 或目标清单 `objectType` 推断 TASK/NOTE；`store.update` 移动父任务时还会同步处理后代清单归属。`batchTasks` 除批量提醒外走本地引擎并统一 hydrate。
- 清单/标签/文件夹和侧栏偏好部分直接在线调用并带 revision；排序/归组失败不得先永久改变可见顺序。提醒、评论、附件、清单动态是独立资源，不能伪装成任务同步成功。

### 6.2 权限、离线和冲突

- `store.online=false`：任务主体可进入待同步队列；提醒、附件上传、清单分组/组织在线操作、永久清除和批量提醒明确拒绝或显示“需要联网”。
- `store.conflicts`/`store.rejected` 在工作区错误条展示；冲突提供“保留本地并重试”和“采用服务端”两个真实处理路径，调用 `store.resolveConflict` 后再 `syncNow`。
- API/同步错误写入 `store.error` 或局部错误状态并提供重试；保存中状态禁用重复提交。错误不能只依赖短暂 Toast，且不能静默覆盖本地草稿。
- 账号 scope 是所有任务、视图偏好、侧栏宽度/折叠和模板 localStorage key 的隔离边界；切换账号必须重新加载 scope 状态。

## 7. 宽度、拖拽、键盘和 DOM 依赖

### 7.1 必须保留的 DOM/几何依赖

- 详情分隔条和侧栏分隔条通过 `pointerdown` + `pointermove` + `pointerup/cancel` 调宽，期间设置 `document.body.style.userSelect='none'`，结束时恢复并持久化；详情键盘左右每次 16px，Shift 每次 48px，边界 320–720px，双击恢复默认。
- 组织菜单、任务上下文菜单、日期/提醒/重复/标签浮层、搜索筛选菜单都依赖触发元素 `getBoundingClientRect()` 定位，并在窗口边缘钳制；部分浮层通过 Teleport 到 `body` 或对话框容器，需保持外点和 Escape 白名单。
- 日期/标签浮层使用 `ResizeObserver`、window resize/scroll 跟随锚点；切换任务或滚动不能把浮层留在旧任务坐标。
- `document` 上注册多个 `pointerdown` 关闭处理器；事件冒泡阻止顺序是业务依赖：行内容、完成框、日期、标签、清单和更多按钮必须先执行自身操作。
- 移动详情依赖 `100dvh`、safe-area、独立滚动容器和 `window.history.pushState/popstate`；详情关闭后焦点、滚动和路由上下文不能被重置。

### 7.2 键盘/可访问性契约

- 侧栏折叠、分组折叠支持按钮、Enter/Space；图标按钮有 `aria-label`；折叠有 `aria-expanded`，隐藏内容 `aria-hidden/inert`。
- 详情分隔条为 `role=separator`、`aria-orientation=vertical`、`tabindex=0` 并支持 ArrowLeft/Right；侧栏分隔条同样支持键盘调宽。
- Escape 按优先级关闭标签悬浮、看板快速添加、详情更多、行日期子菜单、快速操作、工作区菜单、右键菜单、组织菜单、批量/侧栏/详情；移动详情的浏览器返回只关闭详情。
- 任务行完成框、拖动柄、更多、日期、标签移除和元数据指示器均有独立可达名称；拖动排序必须保留菜单或上移/下移备选路径。
- 触控/窄屏主操作热区不能小于 44px；桌面行的视觉密度、移动端扩展命中区和标签折叠属于表现层，但不能破坏独立按钮命中边界。

## 8. 不可变业务行为与可改的纯视觉测试样例

### 8.1 重设计不可改变

以下属于功能/数据/交互契约，源码测试和实现均不得因视觉改造删除或改语义：

- 路由、重定向、query 参数含义、任务直链打开和移动返回历史行为。
- 三栏工作区的任务页结构、列表上下文保留、详情原位编辑、看板/时间线内嵌模式和移动端页面内详情语义。
- 任务/笔记形态差异、完成/放弃/删除状态、完成时间分组、任务树 parentId/sortOrder、清单/标签/筛选器真实数据边界。
- local-first、revision/冲突处理、离线队列、同步锁、撤销、在线提醒/附件资源边界和错误重试。
- 快速添加的解析后草稿、确认后写入、默认值、RRULE/提醒 payload、日期段校验和任务创建后附件/提醒顺序。
- 任务行事件分流、Command/Ctrl 多选、拖放字段映射、菜单外点/Escape、危险操作确认和所有 ARIA 语义。

### 8.2 可随视觉重设计调整的测试样例

`src/views/tasksEnhanced.test.js` 中仅约束类名、CSS 规则、颜色、字号、圆角、阴影、间距或视觉结构的断言可随新 token/组件更新，例如：

- `task workspace keeps reading width and focus states deliberate on wide screens`：`.clone-task-main` 阅读线宽、focus 样式等纯表现规则。
- `task completion box is visually smaller than the task label with a mobile-specific size`：完成框尺寸及移动媒体查询。
- `task navigation, collapsible groups and sortable rows expose motion and reduced-motion behavior`：过渡类、`prefers-reduced-motion`、折叠动效。
- `task detail width can be resized accessibly and persists per account` 中仅关于分隔条视觉宽度/边框的断言；键盘、范围、持久化和 `role` 断言按行为保留。
- `task rows expose ... accurate metadata`、`标签 +N 悬浮展开...` 中仅关于 chip、图标、颜色、标签分档和浮层外观的断言。

以下测试即使包含源码文本匹配，也按行为处理，不得改写为迁就新视觉：

- `task list routes use the replacement workspace...` 的路由指向和工作区契约。
- `task detail collaboration...`、`task detail repeat...`、`task detail ... Milkdown...` 的编辑器事件、Markdown/清洗、提醒/重复数据流。
- `task rows open the persistent detail editor...`、`selected tasks ... batch actions...` 的选中、详情和批量调用关系。
- `task date, recurrence, and reminder popovers preserve task state boundaries` 的草稿/即时保存、互斥、在线提醒和切换任务隔离。
- `task detail checklist supports pointer and keyboard ordering` 的拖动/上下移、`sortOrder` 和越界行为。
- `stores/tasks.test.js` 中 local-first、hydrate、账号隔离、批量、排序、同步锁、冲突和认证失败行为。

## 9. 相关自动化索引与待确认项

### 9.1 直接相关测试文件

- `src/views/tasksEnhanced.test.js`：工作区整体契约、路由替换、三栏/移动详情、快速添加、菜单、批量、任务行、组织侧栏、日期/重复/提醒、检查项、看板/时间线嵌入和视觉敏感断言的集中索引。
- `src/views/taskDetailPresentation.test.js`、`taskMobileSecondBatch.test.js`：移动详情 dialog/隐藏状态、浏览器返回、焦点/安全区、批量与详情互斥。
- `src/views/taskList.test.js`、`taskWorkspaceTree.test.js`、`taskSidebar.test.js`、`taskSidebarCounts.test.js`、`taskSidebarPreferences.test.js`：排序、分组、树展平、组织拖放、计数和账号级偏好。
- `src/views/taskCompletionFilters.test.js`、`taskCompletionGroups.test.js`：已完成/已放弃日期、清单筛选和按状态发生时间分组。
- `src/views/taskChecklist.test.js`、`taskQuickAddDate.test.js`、`taskQuickAddRepeat.test.js`、`taskQuickAddAttachments.test.js`、`taskQuickAddSuggestions.test.js`：检查项排序、日期/提醒、RRULE、附件和快捷输入候选。
- `src/stores/tasks.test.js`：本地投影、同步/冲突、离线生命周期、批量、排序、账号切换和错误保留。
- `e2e/` 当前没有专门的任务工作区 spec；现有 E2E 主要覆盖 Agent、账本、设置、成员审批和工时资源。因此不能把现有 E2E 通过等同于任务工作区浏览器验收。

### 9.2 交接时优先补证的待确认项

- 需在真实登录数据下确认：`/tasks/all`、`/tasks/today`、清单/标签/筛选器、已完成/已放弃、垃圾桶和搜索的代表性桌面/平板/375px 移动路径。
- 需确认三栏独立滚动、侧栏折叠后中栏宽度、详情拖动/键盘/双击/刷新恢复，以及移动侧栏遮罩、左缘滑动、返回键和 safe-area。
- 需确认真实任务数据下：任务行右键/更多、标签 `+N` 浮层、日期时间段保存、RRULE/提醒回显、检查项/子任务排序、多选批量失败回滚和拖放落点。
- 需覆盖亮色/暗色、非默认强调色、长标题/长描述、空/满数据、离线/重连、revision 冲突、权限拒绝、保存失败和附件/提醒网络错误。
- 需由阶段总表补充全局调用点、完整组件签名表、测试逐项索引和实际截图证据。本文仅完成工作区业务细节盘点，不声称上述路径已通过浏览器。

## 10. 盘点证据

- 路由证据：`/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/router/index.js` 第 18–49 行。
- 工作区实现证据：`/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/views/TaskWorkspaceView.vue` 的模板、`sourceTasks/visibleTasks/groups` 派生状态、`openDetail/saveDetail/quickAdd/createQuickAddTask`、`dropTask`、`onKeydown` 和 `onMounted/onBeforeUnmount`。
- 行契约证据：`/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/components/tasks/TaskRow.vue` 第 1–115 行及其样式中的 `clone-task-row`/容器查询/触控命中区。
- 日期契约证据：`/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/components/tasks/TaskDatePanel.vue` 与 `TaskDateTimePopover.vue` 的 props、emits、日期段校验、提醒/重复浮层和外点关闭。
- 数据/同步证据：`/Users/jianshengnan/Downloads/Projects/salary-sync/frontend/src/stores/tasks.js` 的 `create/update/complete/abandon/reopen/remove/batchTasks/sortTask/purge/syncNow/resolveConflict`。
- 规格证据：《/Users/jianshengnan/Downloads/Projects/salary-sync/docs/前端重设计实施计划.md》阶段 1、§3 F4 范围和已确认决策；《/Users/jianshengnan/Downloads/Projects/salary-sync/docs/Phase2-前端改造.md》§5、§6–10 结构、交互、列表、详情和响应式规则。
