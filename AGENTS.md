# Repository Guidelines

## Project Structure & Module Organization

- `backend/` contains the Java 17 Spring Boot service. Application code is under `backend/src/main/java/com/salarytracker`, tests under `backend/src/test/java`, and Flyway migrations under `backend/src/main/resources/db/migration`.
- `backend/modules/` defines module boundaries; `backend/app/` assembles the application.
- `frontend/` contains the Vue 3/Vite client. Put views in `src/views`, reusable components in `src/components`, API wrappers in `src/api`, Pinia stores in `src/stores`, and theme styles in `src/styles`.
- `frontend/packages/` holds shared packages such as `sync-engine`, `api-client`, and UI primitives.
- `deploy/` contains Dockerfiles, Compose definitions, Nginx configuration, database initialization, and local/deployment helpers.
- docs/ 目前包含了架构设计 部署文档 阶段1的详细设计文档，开始任务前一定要参考，并且修改后对应修改文档

## Build, Test, and Development Commands

```bash
cd backend && mvn spring-boot:run   # start API on :8080
cd backend && mvn test              # run JUnit/architecture tests
cd backend && mvn package           # build the backend JAR
cd frontend && npm install          # install frontend dependencies
cd frontend && npm run dev          # start Vite on :5173
cd frontend && npm run build        # create the production bundle
cd frontend && node --test packages/sync-engine/src/index.test.js
```

For a local MySQL-backed API, use `bash deploy/dev-backend.sh`. Run the full stack with `docker compose --env-file deploy/.env -f deploy/docker-compose.yml up -d --build`.

## Coding Style & Naming Conventions

Use four-space indentation in Java and two spaces in Vue/JavaScript. Java types use `PascalCase`; methods and variables use `camelCase`; constants use `UPPER_SNAKE_CASE`. Name Vue components in `PascalCase.vue`. Keep controllers thin, place business rules in services, and preserve module boundaries. No repository-wide formatter is configured; match nearby code and run `git diff --check` before committing.

## Testing Guidelines

Use JUnit 5 names ending in `Test.java`; write behavior-focused method names such as `recognizesAllSupportedTransactionKinds`. Architecture changes must keep `ArchitectureBoundaryTest` passing. Add Node tests beside shared package code as `*.test.js`. There is no fixed coverage threshold; cover new rules, migrations, and regressions.

### Frontend Manual Verification

- Frontend increments must include browser-based acceptance. Use the browser automation or interactive browser tools to inspect the rendered page, capture screenshots when visual behavior is affected, and exercise the changed workflow at representative desktop and mobile widths. Record the route, viewport, theme, interaction path, result, and any remaining issue.
- Continue running non-browser frontend gates such as Node tests, type checks, OpenAPI generation checks, and production builds when relevant; these gates complement browser acceptance and do not replace it.
- Maintain `docs/前端手工检查清单.md` as the persistent frontend verification record. At the end of every increment, append or update the increment section with affected pages, setup requirements, concrete browser steps, expected results, responsive/theme checks, screenshots or evidence paths, and regression areas.
- Do not claim frontend acceptance from code review or build success alone. If browser access is unavailable or a workflow cannot be exercised, record the blocker and leave that acceptance item pending.

## Commit & Pull Request Guidelines

All Git commit messages must use a concise conventional prefix such as `feat:`, `fix:`, `docs:`, `chore:`, or `test:`, followed by a specific Chinese summary, for example `feat: 完善账本流水管理` or `fix: 修复账本成员缓存串用`. Do not use an English summary. Keep the subject concise and use a Chinese body when additional context is necessary. PRs should describe scope, data/schema impact, test commands and results, linked issues, and screenshots for UI changes. Keep unrelated changes in separate commits.

For incremental development requested in this repository, finish each increment by updating the relevant files under `docs/` (including `docs/前端手工检查清单.md` whenever frontend behavior or a user-visible workflow is affected), running proportional non-browser verification plus browser acceptance, refreshing any affected local development services so the checked-out code is available for testing, and creating a local Git commit containing only that increment. Do not push, deploy, or include unrelated untracked files unless the user explicitly requests it. If verification or service refresh is blocked, document and report the blocker before committing.

## Security & Configuration Tips

Never commit `deploy/.env`, credentials, tokens, database snapshots, or generated build output. Add schema changes as a new versioned Flyway migration; do not rewrite an applied migration. Avoid destructive Compose commands such as `down -v` unless data removal is explicitly intended.

## Deployment & SSH

For this project, all future SSH connections must use the repository-local `workboard.pem` key; do not use password authentication. Connect with `ssh -i ./workboard.pem ubuntu@212.64.29.21`. Keep the key permission at `600`, never display or copy its contents, and never add it to Git. The root `.gitignore` must continue to exclude `/workboard.pem`.

## Frontend Redesign Constraints (redesign/frontend)

前端重设计期间（详见 `docs/前端重设计实施计划.md`）必须遵守：

- 只在 `redesign/frontend` 分支上工作，按批次提交；全部批次与总体验收通过后再合回 `main`。不推送、不部署。
- 禁止修改：`backend/`、`frontend/src/router/index.js`、`frontend/src/stores/`、`frontend/src/config/moduleNavigation.js`、`frontend/src/api/`、`frontend/packages/api-client/`、`frontend/packages/sync-engine/`。每批用 `git diff --stat <批次起点> -- <上述路径>` 证明为空。
- 只改表现层：`<template>` 结构、样式、token、共享组件、动效。`<script setup>` 中的数据获取、提交、权限判断、报错触发逻辑不变；为表现层新增的 class 绑定或共享组件引用须在批次汇报中列出。
- 任务域与日历保留三栏结构、尺寸与交互规则（`docs/Phase2-前端改造.md` §5、`docs/日历视图复刻计划.md`），只更换颜色、字体、圆角和动效；不必逐项对齐滴答清单截图，需要偏离结构或交互时先停下说明。
- 设计 token 集中定义，组件内不写死颜色和间距；Tailwind CSS 4 用 `@theme`，不使用 `tailwind.config.js`；图标只用 Lucide；不引入新的 UI 组件库或状态管理方案。
- ECharts 只改样式（颜色、字体、网格、提示框、图例），`series` 数据定义、字段映射、事件回调和明暗切换重建逻辑不变。项目未使用 FullCalendar，日历为自研组件。
- 主题系统是用户功能：明暗/日出日落自动、强调色、颜色主题、季节/城市/照片主题都必须在新视觉下可用，选项不得删减。
- 源码文本测试：只约束类名、样式规则、色值的断言可随重设计修改，每批列出“文件:行号、原断言、新断言、理由”；约束功能行为（函数逻辑、调用关系、事件、数据流、ARIA 语义）的断言一律不动，无法归类时按行为断言处理。
- 设计 skill 只用 impeccable，审查用 web-design-guidelines。功能清单以 `frontend/docs/BASELINE.md` 为准。
- 本地联调：8080 可能被其他项目占用时，后端用 `--server.port=18080` 连接 Docker 开发库（3307），Vite 设 `VITE_API_PROXY_TARGET=http://127.0.0.1:18080`。基线与对比截图用 `frontend/scripts/qa-redesign-baseline.mjs`。
