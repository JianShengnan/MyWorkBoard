# 阶段 2｜前端视觉诊断

基于 `12445f1`，路径相对 `frontend/`。对象是日常操作型 Web 应用，不限于 `packages/ui`。按 PRODUCT、BASELINE、Impeccable audit 和本地 Web Interface Guidelines 抽查。**一致性未通过**：同一种操作的字色、形状和热区由不同层决定。最先影响使用的不是衬线字体，而是暗色主按钮难读、手机常用操作偏小。

|维度|分数 / 4|依据|
|---|---:|---|
|可访问性|2|有表单标签、焦点和减少动效规则，主按钮对比度失败|
|性能|3|有页面过渡降级；三栏布局动画需测量，未做帧率或包体基准|
|主题|2|明暗与强调色可切换，前景色未同步|
|响应式|2|有手机布局和安全区，多个操作未达到项目 44px 要求|
|实现一致性|2|变量、全局覆盖和局部实现并存|
|合计|11/20|可用，需系统改进；抽样判断，不是全站合规认证|

## 问题与处理顺序

P0 0、P1 2、P2 7、P3 0。下列仅为后续建议。44px 来自 `docs/ARCHITECTURE.md:315`，不等同于 WCAG 2.5.8 的 24px 判断。

|级别 / 层|证据|影响与建议|
|---|---|---|
|P1 · token · 对比度|`src/stores/app.js:85,157`；`src/styles/theme.css:532,1680,1684,1693-1696`|暗色 sun 把按钮背景变为 #ffd85a，而深色文字仅按 night 强调色设置。登录按钮实测 #fff，1.38:1，低于 WCAG 1.4.3 普通文字 4.5:1。CSS 按明暗 × 强调色配对前景与背景，逐组合核验，不改 store。|
|P1 · 共享组件 · 触控|`src/components/ui/Button.vue:18-20`；`src/styles/theme.css:75-76,801-805,1741`；`src/views/LedgerTransactionsView.vue:716`|手机实测登录提交高 38、主题切换 34×36；流水行按钮局部指定 32×32。相邻复制、编辑、删除容易点错。让共享热区至少 44×44，清理局部缩小规则，图标本身不必放大。|
|P2 · token · 形状|`src/styles/tailwind.css:20-22,56`；`src/styles/theme.css:68,1149,1375,1377`|sm/md/lg 都是 4px，实际按钮 3→12px，卡片强制 20/23px。只改 --radius 不会统一界面。按控件、容器和覆盖层映射尺度。|
|P2 · token · 层次|`src/styles/theme.css:133,140,1013,1023,1264`；`src/App.vue:175-176`|已有 --module-shadow，但侧板和抽屉另写阴影，页面与面板各写时长。按层级定义阴影、按反馈类型定义时长与缓动，保留减少动效分支。|
|P2 · 共享组件 · 反馈|`src/styles/theme.css:321-328,1375,1423`；`src/views/LedgerView.vue:14-16`|汇总卡没有整卡点击操作，却匹配通用 hover 上移；后置阴影覆盖不等于取消位移。仅可点击卡片给出可操作反馈，静态金额保持稳定。|
|P2 · 外壳 · 导航|`src/styles/theme.css:1394-1396,1404-1406,1478`|窄屏顶栏隐藏文字，按钮从 38px 缩至 36px，底栏却有 52px 高度。陌生用户更难辨认和命中顶部入口。优先保证热区和可辨识性，保留底栏二级导航与安全区。|
|P2 · 页面 · 流水层级|`src/views/LedgerTransactionsView.vue:5-9,581`；`src/styles/theme.css:13,47,49-52,135`|手机首屏中英文标题、分隔符和二次标题占据多行，“记一笔”只显示加号。正文其实是无衬线，部分标题另用衬线。降低辅助标签权重，突出日期、金额和主操作，不靠统一换字体解决。|
|P2 · 页面 · 账本主题|`src/views/LedgerView.vue:14-16,552,556`；`src/styles/theme.css:1377-1378,1705-1714`|局部页面样式之外，全局按 DOM 序号指定三张卡的底色与金额色，另给 night 特判。收入在汇总与结余中可呈不同色；建议按数据角色与表面配色，不改排序、字段或图表。|
|P2 · 页面 · 任务与日历|`src/components/tasks/TaskRow.vue:164,383`；`src/views/TaskWorkspaceView.vue:8298,9250,10786`；`src/views/calendar/CalendarTimeGrid.vue:855-856`|拖入反馈在父子样式重复，日历另设事件边线和圆角；三栏宽度动画可能触发布局，未实测卡顿。统一状态色和圆角来源，保留拖放提示、减少动效、三栏尺寸与交互，不能因扫描告警删除边线。|

## 证据、误报与边界

- Chromium 实测 `/login` 明暗切换：[手机暗色](../../docs/evidence/redesign-audit/ss2-login-390-1.png)、[桌面暗色](../../docs/evidence/redesign-audit/ss2-login-1440-1.png)。只切换主题，未提交表单。对照阶段 1 [桌面账本](../../docs/evidence/redesign-baseline/1440-light/ledger.png)、[手机流水](../../docs/evidence/redesign-baseline/390-dark/ledger-transactions.png)，不是本轮重跑全部 168 张。
- `detect src` 共 7 条 side-tab：上述 3 处拖入和 1 处日历事件，另有 `src/components/tasks/TaskDataPanel.vue:111` 状态、`src/styles/theme.css:133,715` 面板分界和选中详情。均有上下文用途，未按 7 个装饰缺陷计数。
- 保留 `src/styles/theme.css:39-46` 的键盘焦点与等宽数字、`src/views/LoginView.vue:20-23` 的包裹标签。未验证全主题矩阵、真机、读屏、全部键盘路径和拖放性能。
- 后续顺序：P1 `/impeccable colorize`、`/impeccable adapt`；P2 `/impeccable typeset`、`/impeccable animate`；实施后 `/impeccable audit` 复查，最后 `/impeccable polish`。本阶段不实施、不选择视觉方向。
