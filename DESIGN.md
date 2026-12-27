---
name: 个人工作台
description: 桌面手账 · 现代轻拟物 3D 家庭工作台
colors:
  paper: "#eae6de"
  card: "#fcfbf8"
  well: "#efebe2"
  ink: "#1f1d1a"
  accent: "#b85d3b"
  anchor: "#2b2722"
  income: "#2e7755"
  expense: "#b94a39"
typography:
  body:
    fontFamily: '-apple-system, BlinkMacSystemFont, "SF Pro Text", "PingFang SC", "HarmonyOS Sans SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif'
    fontSize: "14px"
    fontWeight: 400
    lineHeight: 1.55
  editorial:
    fontFamily: '"Iowan Old Style", "New York", Georgia, "Songti SC", "STSong", serif'
rounded:
  card: "20px"
  anchor: "22px"
  tear: "17px"
  button: "12px"
  inner: "11px"
spacing:
  inline: "8px"
  group: "16px"
  grid-gap: "18px"
  card-pad: "20px 22px 16px"
  shell-gutter: "clamp(16px, 2.25vw, 32px)"
---
# Design System: 个人工作台

## Overview

**桌面手账 · 现代轻拟物 3D（Tactile Editorial Desk）**。温润轻盈的生活感、平时极简克制、交互时丝滑展开完整信息且绝对零页面抽动。柔和来自暖石画布与厚白陶瓷卡的明度差和三层漫射光影，触感来自一凸一凹的实体键帽与内凹详情槽，秩序来自清晰的书签色条与低饱和分类色标。

完整定调规格与三套精选配色参数见 [`docs/superpowers/specs/2026-12-27-frontend-tactile-desk-design.md`](docs/superpowers/specs/2026-12-27-frontend-tactile-desk-design.md)；领域工作流盘点见 [`frontend/docs/统一交互与信息组织.md`](frontend/docs/统一交互与信息组织.md)。

## Colors

`main.js` 先加载 `tailwind.css`，再加载 `theme.css`。组件一律读取语义 CSS 变量，不写死十六进制色值。优先将**默认亮色 + 暗色**做到标杆质感；其余 12 套颜色主题与季节/城市/照片主题保留设置项，在 R6 统一完成保底兼容与对比度验收。

**三套核心精选色板**（默认主配色为 **1 · 暖石赤陶**；**2 · 青瓷松烟** 与 **3 · 晨雾靛青** 作为一等精选主题）：

| 方案 | 亮色（画布 / 卡片 / 锚点深卡 / 主色） | 暗色（画布 / 卡片 / 锚点深卡 / 主色） |
| --- | --- | --- |
| 1 · 暖石赤陶（默认） | `#EAE6DE` / `#FFFFFF→#F9F6F0` / `#2B2722` / `#B85D3B` | `#131412` / `#252622→#1C1D1A` / `#362923` / `#DC8665` |
| 2 · 青瓷松烟 | `#E6EBE4` / `#FFFFFF→#F6F9F5` / `#223830` / `#2D6A54` | `#101513` / `#202A26→#171F1C` / `#233B32` / `#6CC09B` |
| 3 · 晨雾靛青 | `#E7EAEF` / `#FFFFFF→#F7F9FC` / `#233047` / `#355C9A` | `#101319` / `#202634→#171B25` / `#26344D` / `#749CE8` |

| 语义用途 | 变量来源 | 使用限制 |
| --- | --- | --- |
| 画布与凸起卡片 | `--paper` / `--canvas-grad`、`--card`（`--surface-top` → `--surface-bot`） | 画布与白卡保持清晰明度阶差；照片主题上文字落在实底卡片 |
| 内凹槽与输入面 | `--well-bg`、`--well-shadow` | 用于详情槽、输入框、未勾选圆坑，与外层白卡形成一凸一凹 |
| 深色锚点卡 | `--anchor-bg` → `--anchor-bg-2`、`--anchor-ink`、`--anchor-accent` | 每屏最多 1 张（如首页净资产钱包卡），用于压住重心，不泛滥 |
| 正文、辅助、弱提示 | `--ink`、`--ink2`、`--muted` | 普通文字对比度 ≥ 4.5:1，控件边界与焦点 ≥ 3:1 |
| 主强调与实体底边 | `--accent-top` / `--accent` / `--accent-bot` / `--accent-lip` | 支撑 3D 键帽受光面与实体按压底边 |
| 收支与异常 | `--up`、`--down`、`--warn`、`--destructive` | 金额保留正负号，异常保留文字，危险动作写出后果 |
| 低饱和分类色标 | `--cat-1` ~ `--cat-5`（浅底 + 前景成对） | 仅用于分类徽章、图标块、书签色条与便签抬头，保持低饱和不刺眼 |

## Typography

正文与操作沿用系统中文字体。问候大标题、净资产、倒数天数等情绪/锚点数字适度混排温润衬线（`.editorial-serif`）。常规页标题桌面 26–34px、手机 22–26px，卡片标题 15.5–16px（700），正文与列表项 13.8–14px，次级详情与标签 12px；手机输入 16px 防缩放。金额、工时、日期与计数一律使用 `.num` 等宽数字，数列右对齐。

## Layout & Density

以**“舒服不累眼、一眼扫清重点”**优先，不再强制要求桌面首屏记录条数必须大于等于旧版紧凑基线。卡片内边距 `20px 22px 16px`，网格间距 `16–18px`，首页与常用列表单行锁定 `44px`，长表格行高 `42–44px`；移动端触控目标保持 ≥ `44×44px`。任务工作区三栏与自研日历保留既有结构几何与交互规则。

## Elevation, Depth & Tactile 3D

统一顶部自然漫射光源，形成克制的现代轻拟物 3D 层次（亮/暗两套独立调光）：

- **厚纸/陶瓷浮卡**：顶部 `1px` 受光高光内边 + 极淡上下受光微渐变 + 底部 `2px` 实体厚边 + 三层物理环境光阴影（接触影 + 主体影 + 远层柔漫射）；左上边缘以 `4.5×24px` 手账书签色条替代全大写英文 Kicker。
- **3D 键帽按钮**：顶部高光 + `2–3px` 实体底边（`--btn-lip` / `--accent-lip`）；`:hover` 上抬 `-1px`，`:active` **真实下沉 `2–2.5px`** 压缩底边，松手回弹。
- **内凹槽与圆珠**：详情槽、输入框、未勾选复选框呈内凹阴影；复选框勾选后弹起为带顶部微高光的凸起彩色圆珠。
- **深色锚点卡**：带 `4px` 实体底边与随光标流动的柔和镜面光斑，悬停时克制 3D 微倾（`≤ ±3.5°`）。
- **撕页便签卡**：独立浮在画布上，顶部配彩纸夹层、微型装订孔与虚线压痕，悬停微抬 `-3px`。

## Motion & Zero-Jump Progressive Disclosure

**绝对铁律：零页面抽动（0px Layout Shift）**。禁止在悬停列表行或卡片时撑高元素顶动下方卡片。

- **顶栏与次要按钮**：默认仅显简洁图标（提醒只留小红点），悬停/聚焦时通过 `grid-template-columns: 0fr -> 1fr`（`240ms cubic-bezier(0.22, 1, 0.36, 1)`）横向丝滑展开文字标签。主操作（如 `＋ 记一笔`）常显不折叠。
- **卡片角标操作**：卡片右上角默认只留 `→` / `＋`，悬停卡片时横向展开「全部流水 →」「全部任务 →」。
- **列表行 + 底部内凹详情槽**：每行锁定 `44px`，默认只呈 3 个核心锚点（图标/勾选 + 主标题 + 金额/色点）；悬停时该行微抬并在右侧原位切换快捷 3D 小按钮，完整明细在卡片底部固定 `36px` 内凹槽内平滑切换。长表格同样锁定行高、原位呈现操作，不撑开行高。
- **锚点卡与便签卡**：高度锁定；钱包卡底栏在固定 `58px` 槽内原位上下翻转，便签底部固定高度说明行柔和渐亮。
- **兜底与无障碍**：触屏设备（`@media (hover: none)`）通过点击选中行驱动详情槽，重要导航不依赖 hover 才能发现；图标按钮必须带 `aria-label` 与聚焦展开；`prefers-reduced-motion: reduce` 时关闭 3D 倾角、按压位移与展开过渡，保留即时状态反馈。

## Do's and Don'ts

- **要做**：让画布、凸起白卡、内凹详情槽与深色锚点卡形成清晰物理层次。
- **要做**：平时做减法降噪，把次级说明收敛到悬停胶囊、原位按钮和固定高度详情槽。
- **不要**：在悬停列表行或卡片时改变其高度，导致下方卡片与整页抽动。
- **不要**：在卡片上堆砌全大写英文 Kicker、重复大图标块或 10px 过密蚂蚁字。
- **不要**：在静息态使用刺眼高饱和色或满屏同质白盒子。
