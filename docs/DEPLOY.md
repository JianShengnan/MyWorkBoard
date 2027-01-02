# 部署说明

## 2027-01-02 生产 MySQL 重建生效 F161 内存参数（运维维护）

- 变更范围：仅在生产 `/home/ubuntu/salary-tracker/docker-compose.prod.yml` 的 `mysql.command` 追加 `--performance-schema=OFF --temptable-max-ram=67108864 --max-connections=80`（与仓库配置对齐），执行 `up -d --no-deps mysql` 重建 `salary-mysql`，保留原有数据卷 `salary-tracker_mysql-data`。
- 维护前备份：`/home/ubuntu/salary-tracker/backups/salary-before-mysql-f161-20270102-222022.sql.gz`（18 MB，`gzip -t` 校验通过），配置备份 `docker-compose.prod.yml.bak.mysql-f161`（diff 仅变更 `mysql.command` 1 行）。
- 参数生效前后对比：
  - `performance_schema`：`ON` → **`OFF`**
  - `temptable_max_ram`：`1073741824`（1 GB）→ **`67108864`（64 MB）**
  - `max_connections`：`151` → **`80`**
  - `innodb_buffer_pool_size`：`134217728`（128 MB）→ **`268435456`（256 MB）**
  - `salary-mysql` 内存：`263MiB / 1.89GiB` → **`178.7MiB / 512MiB`（34.89%）**
  - 宿主机可用内存：`580Mi` → **`764Mi`**；Swap 占用：`1.2Gi` → **`644Mi`**
- 数据与隔离校验：重连耗时约 34s（17 次 healthcheck），恢复 `healthy`；重启前后行计数完全一致（`app_user=21`、`work_record=113`、`ledger_transaction=17045`、`task=20340`、`flyway_max_version=79`）；`salary-radicale`、`salary-ntfy`、`docker-web-1`、`docker-server-1` 的 `StartedAt` 全程未变。
- 连接池与公网验收：HikariCP 自动重连恢复（`Threads_connected=6`），未重启后端；`https://jsn1024.cn/api/health` 返回 `200`（`{"ok":true}`），`/api/v1/holidays?year=2026` 与 `year=2027` 均返回 `200`。

## 2027-01-02 C 档长期架构重构（阶段 1–6：`F094`/`F070`/`F035`/`F052`/`F149`/`F137`）生产发布（805306f）

- 对应提交：`cf24126`、`b534a23`、`449a1ce`、`2f51849`、`a1f0467`、`02b6347`、`264d877`、`a963d69`、`298986b`、`274db70`、`805306f`（已推送至 `origin/main`）。本轮为纯代码架构重构前后端联合发布：**无数据库 schema / Flyway 变更**（保持 `v79`），**无 Nginx / Compose 环境变量变更**。
  - **后端阶段 1–4（`cf24126`..`2f51849`）**：`F094` 下沉 `SecretCipher`、收口 `report` 包至 `app`、扩充 `ArchitectureBoundaryTest` 与新增 `SqlTableOwnershipTest`；`F070` 拆分 `TaskToolsConfiguration` 为 5 类；`F035` 拆分 `LedgerBookService` 为门面 + 5 个包私有协作类；`F052` 拆分 `TaskService` 为门面 + 6 个包私有协作类。
  - **前端阶段 5–6（`02b6347`..`274db70`）**：`F149` 拆分 `LedgerReportsView.vue`（4,142 → 613 行）为独立样式、指标/图表/导出模块与 9 个页签子组件；`F137` 拆分 `TaskWorkspaceView.vue`（11,470 → 3,835 行）为独立样式、纯工具、5 个新 composable、6 个工作台子组件及 `@vue/compiler-sfc` 编译期守卫单测。
- **发布前备份与回滚物资**：
  - 数据库逻辑备份：`/home/ubuntu/salary-tracker/backups/salary-before-805306f-20270102-221318.sql.gz`（18 MB，`gzip -t` 校验通过）；
  - 配置备份：`docker-compose.prod.yml.bak.805306f`（diff 仅变更两个镜像标签）；
  - 回滚镜像：`salary-backend:pre-805306f`（原 `24f3a9f`）、`salary-frontend:pre-805306f`（原 `24f3a9f`）；
  - `DEPLOYED_RELEASE` 已更新为 `805306f`。
- **生产镜像（`linux/amd64`，于 `/home/ubuntu/salary-tracker/releases/805306f` 构建）**：
  - `salary-backend:805306f`：`sha256:c4af8deb5175f4e738b6da243b9a700c567e2710ecb1914ce9beadfc1cfce788`（174,276,779 字节，JAR SHA-256 `349bc7b331a9212cdf514bddfb0b0b5769c0c97a535bf1104c37a4cde86a8a80`）；
  - `salary-frontend:805306f`：`sha256:1fb0ca823605ad4d46931877780f2712edd95cc85c5a56741a16e279ea3189a6`（32,088,508 字节，`index.html` SHA-256 `d7c9f4c7a06fc8a2ca5336b008497e3c0da9584409ea3bfaa11041a4f159005b`，入口 `/assets/index-C-nQS-vF.js`）。
- **滚动与隔离确认**：仅执行 `up -d --no-deps backend frontend`；`salary-mysql`（`2026-11-13T06:28:55.002107284Z`）、`salary-radicale`、`salary-ntfy`、`docker-web-1`、`docker-server-1` 的 `StartedAt` 全程未变。后端 **10.433s** 启动，Flyway 确认 schema `79` 无需迁移，`nginx -t` 通过，日志零报错与零警告。
- **公网验收（`https://jsn1024.cn` 与 `https://ntfy.jsn1024.cn`）**：
  - `/api/health`：`200`（`{"ok":true}`）；
  - `/`：`200`，已加载 `/assets/index-C-nQS-vF.js`，安全头（`Strict-Transport-Security`、`nosniff`、`SAMEORIGIN`、`strict-origin-when-cross-origin`、`no-cache, must-revalidate`）齐全；
  - `/assets/index-C-nQS-vF.js`：`200`（`gzip`、`immutable`、安全头齐全）；
  - `/api/v1/holidays?year=2026`：`ETag: W/"03d8eb7d46539f34181db0e872f6f6e51"` 复请求命中 **`304 Not Modified`**；
  - `/ledger/reports`、`/tasks/today`、`/manifest.webmanifest`、`/sw.js`、`/exam/`：**`200`**；`/swagger-ui.html`、`/v3/api-docs`：**`404`**；`/dav/`：**`302`**；`https://ntfy.jsn1024.cn/`：**`200`**；
  - 宿主机资源：内存 `1.3Gi / 1.9Gi`（可用 **`572Mi`**，Swap `1.2Gi / 3.9Gi`），根分区 `30G / 50G`（64%，可用 `18G`）。

## 2027-01-02 全量代码审查 A/B 档清理与 V78/V79 生产发布（24f3a9f）

- 对应提交：`31d6a7d`、`db61ce3`、`b9b85f0`、`b377329`、`6861405`、`7e25c8c`、`24f3a9f`（已推送至 `origin/main`），本轮为前后端 + 数据库（Flyway `V78`、`V79`）+ 后端 `JAVA_OPTS` 联合发布：
  - **A 档尾项（`31d6a7d`..`b377329`）**：`task.sort_order` 全链升 `long`/`Long`、`PushService` 邮箱正则与错误脱敏、存量明文密钥懒回填、`TransactionTemplate`/`afterCommit` 边界、`TraceIdFilter` 提前至 `HIGHEST_PRECEDENCE` 覆盖 401/403 与格式清洗、`EtagFilterConfig` 显式顺序、移除废弃 `schema.sql`、加固导入脚本、修复高级筛选/样式监听泄漏/OAuth 回调展示并移除死代码 `auth.js`。
  - **B 档清理（`6861405`..`24f3a9f`）**：移除 `easyexcel 3.3.4` 升级为 Apache POI `5.2.5`（`SafeExcelIo` 魔数 + `ZipSecureFile` + SAX/SXSSF）；引入 HttpClient 5 实现 `SafeOutboundHttp` 单次解析 IP Pinning（接入 `LlmGateway`/`PushHttp`）；新增 `V78`（`task_setting.feed_include_ledger` 默认 `FALSE`）与设置页开关（同时校验 `ledger:read`）；新增 `V79` 在线索引调优与 4 条冗余索引清理；统一首页/流水借贷现金流与净资产口径；收窄 Capacitor `allowNavigation` 至 `["jsn1024.cn"]`；补齐 CI `-Drequire.docker=true` 与 `claimNext`/`commitForToken` 并发测试（实测修复 `McpExternalActionService` 跨时区过期锁并发缺陷）。
  - **2C2G 内存与线程调优（`F161`）**：后端容器 `JAVA_OPTS` 已上线（`-Xms128m -Xmx512m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=96m -XX:MaxDirectMemorySize=64m -Xss256k -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError`），Tomcat 线程收紧为 `max: 64` / `accept-count: 64`；仓库 `docker-compose.prod.yml` 中的 MySQL 参数（`--performance-schema=OFF --temptable-max-ram=67108864 --max-connections=80`）**待下次计划维护窗口重建 MySQL 容器时生效**，本轮未重启线上 MySQL。
- **数据库迁移实测（Flyway `V78`、`V79`）**：
  - `V78__task_feed_include_ledger.sql`：耗时 **420ms**（`success=1`），`task_setting.feed_include_ledger`（`tinyint(1) NOT NULL DEFAULT 0`）已就绪；
  - `V79__optimize_indexes_and_drop_redundant.sql`：耗时 **1336ms**（`success=1`），总计 **1.756s**；`agent_turn.idx_agent_turn_status_created` 为 `(status,queue_position,created_at,session_id,user_id)`，`ledger_category.idx_ledger_category_book_parent` 为 `(book_id,deleted,parent_id)`，4 条待删冗余索引剩余数为 **0**。
- **发布前备份与回滚物资**：
  - 数据库逻辑备份：`/home/ubuntu/salary-tracker/backups/salary-before-24f3a9f-20270102-201001.sql.gz`（18 MB，`gzip -t` 校验通过）；
  - 配置备份：`docker-compose.prod.yml.bak.24f3a9f`；
  - 回滚镜像：`salary-backend:pre-24f3a9f`（原 `af2d1e1`）、`salary-frontend:pre-24f3a9f`（原 `af2d1e1`）；
  - `DEPLOYED_RELEASE` 已更新为 `24f3a9f`。
- **生产镜像（`linux/amd64`，于 `/home/ubuntu/salary-tracker/releases/24f3a9f` 构建）**：
  - `salary-backend:24f3a9f`：`sha256:fba7e3dd3a20ec41ba7668757fecbddddca7ee53ee27481e5dfab166741f45e9`（174,217,312 字节，JAR SHA-256 `2102f4434bd2cbf77beea785e71ee2d24aa9ff11438b24e40798d86004279721`）；
  - `salary-frontend:24f3a9f`：`sha256:5a1d3b858023b32ca45cfcf734d268f49a026403252fa7347fff6d44482d8094`（32,044,788 字节，`index.html` SHA-256 `4932890f9c92aac550a00738858d115131436c704fe44b8966daaff80ac0eeed`，入口 `/assets/index-CaH84j43.js`）。
- **滚动与隔离确认**：仅执行 `up -d --no-deps backend frontend`；`salary-mysql`（`2026-11-13T06:28:55Z`）、`salary-radicale`、`salary-ntfy`、`docker-web-1`、`docker-server-1` 的 `StartedAt` 全程未变。后端 **12.602s** 启动，`nginx -t` 通过，日志零报错与零解密警告。
- **公网验收（`https://jsn1024.cn` 与 `https://ntfy.jsn1024.cn`）**：
  - `/api/health`：`200`（`{"ok":true}`）；
  - `/`：`200`，含 `Strict-Transport-Security`、`nosniff`、`SAMEORIGIN`、`strict-origin-when-cross-origin`、`no-cache, must-revalidate`，已加载 `/assets/index-CaH84j43.js`；
  - `/assets/index-CaH84j43.js`：`200`（`gzip`、`immutable`、安全头齐全）；
  - `/api/v1/holidays?year=2026`：`ETag: W/"03d8eb7d46539f34181db0e872f6f6e51"` 复请求命中 **`304 Not Modified`**；
  - `F009` `X-Trace-Id` 验证：合法 `deploy-check-24f3a9f` 在 `401` 响应原样透传；非法 `bad id!@#` 在 `401` 响应被清洗为新 UUID（`f238df2b-e103-45c3-b737-e7190b0b235d`）；
  - `/swagger-ui.html`、`/v3/api-docs`：**`404`**；`/manifest.webmanifest`、`/sw.js`、`/exam/`：**`200`**；`/dav/`：**`302`**；`https://ntfy.jsn1024.cn/`：**`200`**；
  - 宿主机资源：内存 `1.3Gi / 1.9Gi`（可用 **`629Mi`**，Swap `1.2Gi / 3.9Gi`），根分区 `30G / 50G`（63%，可用 `18G`）。

## 2027-01-02 移除飞书接入、全量代码审查修复与 P1/P2/P3 收口生产发布（af2d1e1）

- 对应提交：`0bc5f25`、`d59a96a`、`7e980fc`、`2b954ee`、`c4f092e`、`c690a40`、`4a1d8a2`、`548279b`、`4f00e0e`、`3d5ddf2`、`fda214b`、`9348cd2`、`af2d1e1`（已推送至 `origin/main`），本轮为前后端 + 数据库（Flyway `V77`）+ 宿主机 Nginx/Compose 联合发布：
  - **飞书接入彻底下线**：移除全部飞书 Webhook/OAuth/日历/卡片与推送通道（保留历史 `V67`/`V69`/`V75` 迁移校验和），生产 Compose 不再透传 `FEISHU_*`。
  - **安全与配置加固**：宿主机 `.env` 补齐 64 位十六进制随机 `APP_SECURITY_SECRET_KEY`（未在日志打印，旧 `JWT_SECRET` 加密行经 `TaskSecretCipher` 回退兼容平滑轮换）、`APP_AUTH_REGISTRATION_ENABLED=false`、`MYSQL_BUFFER_POOL_SIZE=256M`（`.env` 权限 `600`）；`radicale/users` 收紧为 `600` 并确认容器 `uid=0` 可读；后端启用 `APP_SECURITY_STRICT_SECRETS=true`、`APP_AUTH_RATE_LIMIT_ENABLED=true`、`APP_DOCS_PUBLIC_ENABLED=false`、`SPRINGDOC_ENABLED=false`、`APP_CORS_ALLOWED_ORIGINS=https://jsn1024.cn` 与 `mem_limit: 768m`；新增 `attachments-data:/data/salary-tracker/attachments` 持久化卷。
  - **Nginx 合并（保留 `/exam` 与 `/exam/` 代理块原样）**：上线 `nginx.conf`、`nginx-locations.conf`、`nginx-security-headers.conf`，开启 `server_tokens off`、HSTS `includeSubDomains`、安全头全 location 继承、`/api/v1/auth/`、`/oauth/register` 与 `/dav/` 限流、Agent SSE 关闭缓冲、Swagger/OpenAPI 公网返回 `404`、ntfy 80 跳转 HTTPS、`client_max_body_size 30m`。
  - **数据库迁移（Flyway `V77`）**：执行 `V77__unify_ai_table_collations.sql`（含 `SET FOREIGN_KEY_CHECKS = 0/1`），将 15 张历史 `utf8mb4_unicode_ci` AI/MCP 表统一转为 `utf8mb4_0900_ai_ci`；生产库耗时 **4.491s**，`flyway_schema_history` 为 `version=77, success=1`，剩余 `utf8mb4_unicode_ci` 业务表数为 **0**。
- **发布前备份与回滚物资**：
  - 数据库逻辑备份：`/home/ubuntu/salary-tracker/backups/salary-before-af2d1e1-20270102-190707.sql.gz`（15 MB，`gzip -t` 校验通过）；
  - 配置备份：`docker-compose.prod.yml.bak.af2d1e1`、`nginx.conf.bak.af2d1e1`、`nginx-locations.conf.bak.af2d1e1`；
  - 回滚镜像：`salary-backend:pre-af2d1e1`（原 `09673bb`）、`salary-frontend:pre-af2d1e1`（原 `09673bb`）；
  - `DEPLOYED_RELEASE` 已更新为 `af2d1e1`。
- **生产镜像（`linux/amd64`，于 `/home/ubuntu/salary-tracker/releases/af2d1e1` 构建）**：
  - `salary-backend:af2d1e1`：`sha256:aab743b9705d9454fa5e371642a9bba524f99badd620921f40d9f8c7af85ac39`（JAR SHA-256 `6bc0c6e2d5bb22a0b6a39755604b1040cafb5e2f700a273913af416d3ef0e9fa`）；
  - `salary-frontend:af2d1e1`：`sha256:71c512f88f87213bc254a73da113287876e47b448669c62403b515b714f826e3`（`index.html` SHA-256 `8c5c75cd2b34696513c084a50ed6faa39d821c57055b236525f5068affdb7b02`，入口 `/assets/index-DxxSJW5r.js`）。
- **滚动与隔离确认**：仅执行 `up -d --no-deps backend frontend`；`salary-mysql`（Up 7w healthy）、`salary-radicale`（Up 5w healthy）、`salary-ntfy`（Up 5w）、`docker-web-1`（Up 2w）、`docker-server-1`（Up 2w）的 `StartedAt` 全程未变。后端 **14.978s** 启动，`nginx -t` 通过，日志零报错与零解密异常。
- **公网验收（`https://jsn1024.cn` 与 `https://ntfy.jsn1024.cn`）**：
  - `/api/health`：`200`（`{"ok":true}`）；
  - `/`：`200`，响应含 `server: nginx`、`Strict-Transport-Security: max-age=31536000; includeSubDomains`、`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`、`Referrer-Policy: strict-origin-when-cross-origin`、`Cache-Control: no-cache, must-revalidate`，已加载 `/assets/index-DxxSJW5r.js`；
  - `/assets/index-DxxSJW5r.js`：`200`（`content-encoding: gzip`、`Cache-Control: public, max-age=31536000, immutable`、`HSTS`/`nosniff`）；
  - `/api/v1/holidays?year=2026`：`GET` 返回 `200` 与 `ETag: W/"03d8eb7d46539f34181db0e872f6f6e51"`，携带 `If-None-Match` 复请求返回 **`304 Not Modified`**；
  - `/swagger-ui.html` 与 `/v3/api-docs`：**`404`**；
  - `/api/v1/feishu/event` 与 `/api/v1/tasks`：**`401`**；
  - `/manifest.webmanifest` 与 `/sw.js`：`200`（`no-cache, must-revalidate`）；
  - `/exam/`：**`200`**；`/dav/`：**`302`**；`https://ntfy.jsn1024.cn/`：**`200`**；
  - 宿主机资源：内存 `1.3Gi / 1.9Gi`（可用 `573Mi`，Swap `1.2Gi / 3.9Gi`），根分区 `30G / 50G`（63%，可用 `18G`）。

## 2027-01-01 全栈性能优化（一期–四期）与 2C2G 配置调优前后端联合发布（09673bb）

- 提交 `cde03d2`、`7d58a75`、`ce7c3cc`、`ff1863e`、`012d53a`、`8378a82`、`09673bb` 已推送至远程 `origin/main`，本轮为前后端 + 数据库（Flyway `V76`）+ 宿主机 Nginx/Compose 联合发布：
  - **前端与同步引擎**：入口 JS `581.6 KB → 213.0 KB`（`gz 67.5 KB`）、CSS `224 KB → 163.1 KB`，移除 5 个未使用的 `@fullcalendar/*` 包，构建期生成 130 个 `.gz` 预压缩产物；SW 预缓存由 178 项收紧至 20 项；IndexedDB v3 新增 `by_book` 索引与 `markRaw`，财务趋势/收支聚合单遍 $O(T)$ 化（万级实测提速 33×–41×），流水页视口裁剪与聊天 Markdown LRU。
  - **后端并发、SQL 与缓存**：定时调度线程池扩至 6、`AgentTurnService` 改为有界线程池（4–12/64）、`AuditAspect` 异步无锁入队并解耦 `AuthenticatedUser` SPI；消除 `ReportService` 24 次查表与 `TaskService` 相关子查询/N+1、`TaskStatsService` 7→1 单次聚合、`TaskEfficiencyService` GET 零写、Caffeine 本地缓存与 `EtagFilterConfig`（忽略随机 `traceId` 实现只读接口 `304 Not Modified`）。
  - **数据库迁移（Flyway `V76`）**：执行 `V76__performance_indexes.sql`，新建 16 条复合/覆盖索引并删除重复索引 `idx_work_record_user_date`；生产库耗时 **10.342s**（`flyway_schema_history` 已确认 `version=76, success=1`）。
  - **2C2G 宿主机增量补丁（保留全部密钥、飞书/CalDAV/ntfy/Radicale 配置与同域 `/exam/` 代理块）**：
    - `nginx.conf`：顶部新增 `upstream salary_backend { server salary-backend:8080; keepalive 32; keepalive_requests 1000; keepalive_timeout 60s; }`。
    - `nginx-locations.conf`：`location /assets/` 开启 `gzip_static on;`，后端 `proxy_pass` 统一指向 `http://salary_backend` 并启用 HTTP/1.1 keepalive（保留 `/exam/` 块不动，`nginx -t` 通过）。
    - `docker-compose.prod.yml`：`DB_URL` 追加 JDBC 批处理与服务端预编译参数；后端新增 `JAVA_OPTS=${JAVA_OPTS:--Xms128m -Xmx512m -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError}`；宿主机 `.env` / 仓库模板默认 `MYSQL_BUFFER_POOL_SIZE=256M`（本轮未重启 `salary-mysql` 容器）。
- 发布前数据库逻辑备份：`backups/salary-before-09673bb-20270101-215018.sql.gz`（18 MB，`gzip -t` 校验通过）；`salary-mysql`（Up 7 weeks healthy）、`salary-radicale`、`salary-ntfy`、`docker-web-1`、`docker-server-1` 全程未动。
- 生产镜像（`linux/amd64`，于生产机 `/home/ubuntu/salary-tracker/releases/09673bb` 本机构建）：
  - `salary-backend:09673bb`：镜像 ID `sha256:54e48e64a55fc18f758a07626087f2af545ac81752f31608b65619b2a2f2e244`（177,088,553 字节）；
  - `salary-frontend:09673bb`：镜像 ID `sha256:1d601d92a501f79abfb0455299c4a6d548984a8312cc3e695321e8b2e1de7419`（32,039,619 字节，入口 `/assets/index-CqN56tzL.js` 与 `/assets/index-DFMfNkqb.css`）。
- 回滚物资：旧镜像保留为 `salary-backend:pre-09673bb`（原 `c2bf3de`）与 `salary-frontend:pre-09673bb`（原 `6e632f8`），配置备份为 `docker-compose.prod.yml.bak.09673bb`、`nginx.conf.bak.09673bb`、`nginx-locations.conf.bak.09673bb`，`DEPLOYED_RELEASE` 已更新为 `09673bb`。
- 公网验收（`https://jsn1024.cn`）：
  - `/api/health`：`200`（`{"ok":true}`，TTFB 124ms）；
  - `/`：`200`（`cache-control: no-cache, must-revalidate`，已加载 `/assets/index-CqN56tzL.js` 与 `/assets/index-DFMfNkqb.css`）；
  - `/assets/index-CqN56tzL.js`：`200`（`content-encoding: gzip`、`content-length: 68987`、`vary: Accept-Encoding`、`cache-control: public, max-age=31536000, immutable`）；
  - `/api/v1/holidays?year=2026`：首次 `200` 返回 `ETag: W/"03d8eb7d46539f34181db0e872f6f6e51"`，携带 `If-None-Match` 复请求命中 **`304 Not Modified`（0B）**；
  - `/manifest.webmanifest`、`/sw.js`、`/ledger`、`/tasks/today`、`/calendar`、`/settings`、同域 `/exam/` 均返回 `200`；宿主机内存 `1.4Gi / 1.9Gi`（可用 `488Mi`，Swap 由 `1.3Gi` 降至 `1.0Gi`）。

## 2026-12-31 「拾序」全项目移动端适配（P0–P3）前端发布（6e632f8）

- 提交 `f072820`、`5137375`、`f3e312c`、`1e80da1`、`6e632f8` 已推送至远程 `origin/main`，本轮为纯前端与 Capacitor 原生壳发布（`git diff e077bad..6e632f8 -- backend` 为空）：包含移动端顶栏折叠菜单（常驻拾序/专注/提醒/深浅切换/设置/更多）、顶部 `safe-area-inset-top`、Capacitor 原生状态栏同步与 13 处导出统一 Filesystem/Share 适配、首页习惯长按与 6 处 Hover-only 触屏兜底、弹层 `100dvh`/底部安全区与 `MonthPicker` 底栏化、冲突表横向滚动及移动端 16px 输入防放大。
- 仅构建并替换 `salary-frontend` 容器，`salary-backend:c2bf3de`、`salary-mysql`、`salary-radicale`、`salary-ntfy` 与同域 `/exam/` 全程未动。
- 前端镜像：`salary-frontend:6e632f8`（`linux/amd64`，镜像 ID `sha256:64731d367bdd983a14ad06b7fff425ca4a9b374ae8a66d927c0fea45d5248192`，30,800,898 字节，入口 `/assets/index-Bm1u-AUw.js`、`/assets/index-D1rbguwI.css`）。
- 回滚物资：`salary-frontend:pre-6e632f8`（原 `f247188`）、编排备份 `docker-compose.prod.yml.bak.6e632f8`，`DEPLOYED_RELEASE` 已更新为 `6e632f8`。
- 公网验收：`https://jsn1024.cn/api/health`（`200`，`{"ok":true}`）、`/`（`200`，标题 `拾序`、viewport 已放开缩放、入口已切换为 `/assets/index-Bm1u-AUw.js` 与 `/assets/index-D1rbguwI.css`）、`/manifest.webmanifest`（`200`，`application/manifest+json`，`no-cache`）、`/sw.js`（`200`，`no-cache`）、`/ledger`、`/tasks/today`、`/calendar`、`/settings`、`/exam/` 均返回 `200`。

## 2026-12-31 「拾序」Android Capacitor 套壳 APK 工程落地

- 在 `frontend/` 下接入 Capacitor 6（`@capacitor/core`、`@capacitor/cli`、`@capacitor/android`）并新增 `frontend/capacitor.config.json` 与 `frontend/android/` 原生工程：
  - 包名 `cn.jsn1024.shixu`，应用名 `拾序`，采用「远程加载壳」模式（`server.url: "https://jsn1024.cn"`、`allowNavigation: ["jsn1024.cn", "*.jsn1024.cn"]`），与线上 HTTPS 同源复用 `HttpOnly` Refresh Cookie、SSE、Service Worker 与 IndexedDB 离线同步，前端发版后 APK 自动热更新无需重装。
  - 已生成全套 5 档分辨率桌面图标（`mipmap-mdpi`~`xxxhdpi` 含自适应前景与 `#1E222B` 曜石炭底色）及暖纸 `#F7F5F1` 启动页；`MainActivity.java` 接入 `OnBackPressedCallback`，安卓返回键/侧滑优先在 WebView 路由内回退，根页面退至后台避免误退出。
- 本地重新编译 Debug APK 命令（需配置 `frontend/android/local.properties` 指向本机 Android SDK 34，并使用标准 OpenJDK 17–20，避免 GraalVM `jlink` 转换异常）：
  ```bash
  cd frontend
  npx cap sync android
  cd android && JAVA_HOME=/Users/jianshengnan/Library/Java/JavaVirtualMachines/openjdk-19.0.2/Contents/Home ./gradlew assembleDebug
  ```
- 产物路径：`frontend/android/app/build/outputs/apk/debug/app-debug.apk`（已通过 `aapt2` 与 `apksigner verify` 校验，`cn.jsn1024.shixu` / `拾序` / `minSdk 22` / `targetSdk 34`，体积约 6.5 MB；产物与 `local.properties` 均已 `.gitignore` 忽略不入库）。

## 2026-12-30 报表页「下一周 / 下一月」翻页按钮修复发布（f247188）

- 提交 `f247188` 已推送至远程 `origin/main`，本轮为纯前端修复：修正 `ReportsView.vue` 中 `isCurrent` 判定写反导致历史周期反而禁用「下一周 / 下一月」的问题，同时在月报切月前归 `1` 号防止月末日期跨月溢出。
- 仅构建并替换 `salary-frontend` 容器，`salary-backend:c2bf3de`、`salary-mysql`、`salary-radicale`、`salary-ntfy` 全程未动。
- 前端镜像：`salary-frontend:f247188`（`linux/amd64`，镜像 ID `sha256:e6f33a699535a522815c6f471400306c5d18d2e74d437901b35cae351299a132`，30,793,172 字节，入口 `/assets/index-YFj3F8Py.js`）。
- 回滚物资：`salary-frontend:pre-f247188`（原 `1f66ee8`）、编排备份 `docker-compose.prod.yml.bak.f247188`，`DEPLOYED_RELEASE` 已更新为 `f247188`。
- 公网验收：`https://jsn1024.cn/api/health` 返回 `200`（`{"ok":true}`），`/` 已加载新入口 `/assets/index-YFj3F8Py.js`。

## 2026-12-30 报表排除笔记统计与 MCP 任务查询已完成跨日口径修复发布（c2bf3de）

- 提交 `c2bf3de` 已推送至远程 `origin/main`，本轮为纯后端修复（无数据库 schema / Flyway 变更）：
  - `ReportService` 所有任务 KPI、明细、清单分布与每日完成统计增加 `COALESCE(item_kind,'TASK')<>'NOTE'`，消除 635 条笔记被计入在办/新建任务的问题；
  - `TaskService.listTasks`（`task.query` / `task.list.query`）与 `calendarItems`（`task.calendar`）日期范围查询按状态分流：未完成保持跨日区间交集，已完成仅按完成日 `completed_at`（缺省兜底 `due_at`）单点命中，日历接口同时排除 `NOTE` 与 `ABANDONED`。
- 发布前数据库逻辑备份：`backups/salary-before-c2bf3de-20261230-161611.sql.gz`（15 MB，`gzip -t` 通过）；`salary-mysql`、`salary-frontend:1f66ee8`、`salary-radicale`、`salary-ntfy` 全程未动。
- 后端镜像：`salary-backend:c2bf3de`（`linux/amd64`，镜像 ID `sha256:67191fc783eec12e2455b6c3c38880e390c7c727fd71ba44909f1476680b4695`，177,068,982 字节）。
- 回滚物资：`salary-backend:pre-c2bf3de`（原 `777554b`）、编排备份 `docker-compose.prod.yml.bak.c2bf3de`，`DEPLOYED_RELEASE` 已更新为 `c2bf3de`。
- 公网验收：后端日志确认 `Started SalaryTrackerApplication` 无异常，`https://jsn1024.cn/api/health` 返回 `200`（`{"ok":true}`）。

## 2026-12-30 首页日历已完成去重与今日手账快速添加修复发布（1f66ee8）

- 提交 `02542c6`、`1f66ee8` 已推送至远程 `origin/main`，本轮为纯前端发布（`git diff 21c2ea4..1f66ee8 -- backend deploy/nginx*` 为空）：修复首页「日历」卡将已完成跨天任务逐日铺开导致后续日期及重复实例堆叠展示的问题、首页顶部总览「今日已完成」按本地自然日匹配 `completedAt` 的口径，以及首页「今日手账」快速添加任务 `dueAt` 转为标准 UTC ISO-8601 避免同步被拒的问题。
- 仅在生产机本机构建并替换 `salary-frontend` 容器，`salary-backend`（`salary-backend:777554b`）、`salary-mysql`、`salary-radicale`、`salary-ntfy` 与宿主机 `nginx-locations.conf` 全程未动。
- 前端镜像：`salary-frontend:1f66ee8`（`linux/amd64`，镜像 ID `sha256:67f835c3115230ebf47e1528b5757baa3b84ce9a8a1b2536c804e4174fa4138b`，30,792,418 字节，入口 `/assets/index-BkxUJd82.js`）。
- 回滚物资：`salary-frontend:pre-1f66ee8`（原 `f8b429a`）、编排备份 `docker-compose.prod.yml.bak.1f66ee8`，`DEPLOYED_RELEASE` 已更新为 `1f66ee8`。
- 公网验收：`https://jsn1024.cn/api/health`（`200`，`{"ok":true}`）、`/`（`200`，已加载 `/assets/index-BkxUJd82.js`、`manifest.webmanifest`、`apple-touch-icon.png`）、`/sw.js` 与 `/manifest.webmanifest`（`200`，`cache-control: no-cache, must-revalidate`）均正常。

## 2026-12-30 「拾序」移动端 PWA 与图标全套发布（f8b429a）

- 提交 `cb549c1`、`f8b429a` 已推送至远程 `origin/main`，本轮为纯前端与 Nginx 缓存配置发布（`git diff 1887e75..f8b429a -- backend` 为空）：接入 `vite-plugin-pwa`、全套「拾序」叠层手账卡图标（`pwa-192x192.png`、`pwa-512x512.png`、`pwa-maskable-512x512.png`、`apple-touch-icon.png`、`favicon.svg`）、底部手动确认更新提示组件 `PwaUpdatePrompt.vue`，并在 Workbox `navigateFallbackDenylist` 排除 `/api`、`/mcp`、`/dav`、`/oauth`、`/.well-known`、`/v3/api-docs`、`/swagger-ui` 及同域 `/exam`。
- 仅构建并替换 `salary-frontend` 容器，同时增量补丁宿主机 `/home/ubuntu/salary-tracker/nginx-locations.conf`（保留 `/exam/` 代理块，为 `/manifest.webmanifest` 设置 `default_type application/manifest+json` 与 `no-cache`，为 `/sw.js`、`registerSW.js` 设置 `no-cache`）；`salary-backend`（`salary-backend:777554b`）、`salary-mysql`、`salary-radicale`、`salary-ntfy` 全程未动。
- 前端镜像：`salary-frontend:f8b429a`（`linux/amd64`，镜像 ID `sha256:f1defeca1184343a48f1b18b658af926160c33a771e6bd2187dd6604d92aec81`，70,255,817 字节，入口 `/assets/index-DKog-4tb.js`、`/manifest.webmanifest`、`/sw.js`）。
- 回滚物资：`salary-frontend:pre-f8b429a`（原 `06d96c6`）、编排备份 `docker-compose.prod.yml.bak.f8b429a`、Nginx 配置备份 `nginx-locations.conf.bak.f8b429a`，`DEPLOYED_RELEASE` 已更新为 `f8b429a`。
- 公网验收：`https://jsn1024.cn/api/health`（`200`，`{"ok":true}`）、`/`（`200`，标题 `拾序`、已加载 `/assets/index-DKog-4tb.js` 与 `manifest` / `apple-touch-icon`）、`/manifest.webmanifest`（`200`，`content-type: application/manifest+json`，`cache-control: no-cache, must-revalidate`）、`/sw.js`（`200`，`cache-control: no-cache, must-revalidate`，含 `exam` 排除规则）、全部 PWA 图标与 `/exam/` 均返回 `200`。

## 2026-12-30 任务工作台习惯右键菜单空引用崩溃紧急热修复（06d96c6）

- 提交 `06d96c6` 已推送至远程 `origin/main`，本轮为纯前端紧急修复（`git diff 105055e..06d96c6 -- backend` 为空）：修复 `bfc1ecd` 将习惯右键菜单抽离为 `<HabitContextMenu :done="habitDone(habitContext.habit)" />` 后，菜单关闭态 `habitContext.habit` 为 `null` 且存在习惯打卡记录时 `habitDone(habit)` 访问 `habit.publicId` 抛出 `TypeError` 导致 `/tasks/*` 整页白屏渲染报错的问题。
- 仅构建并替换 `salary-frontend` 容器，`salary-backend`（`salary-backend:777554b`）与 `salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）全程未动。
- 前端镜像：`salary-frontend:06d96c6`（`linux/amd64`，镜像 ID `sha256:fee5747876026ba47b379979102737b486dc5463803bf1147cd056fdbdf00005`，69,782,751 字节，入口 `/assets/index-B_oSTJxk.js`、`TaskWorkspaceView-CltDF1GX.js`）。
- 回滚物资：`salary-frontend:pre-06d96c6`（原 `777554b`）、编排备份 `docker-compose.prod.yml.bak.06d96c6`，`DEPLOYED_RELEASE` 已更新为 `06d96c6`。
- 公网浏览器实机验收：`https://jsn1024.cn/tasks/today` 刷新后已加载 `/assets/index-B_oSTJxk.js`，「页面渲染出错了」消失，零控制台报错，左侧栏、今日任务与习惯列表均恢复正常渲染。

## 2026-12-30 主页转账流水重复显示修复前后端联合发布（777554b）

- 提交 `777554b` 已推送至远程 `origin/main`（`8e73c5b..777554b`），本轮为前后端联合修复（无数据库 schema / Flyway 变更）：
  - 后端：`LedgerTransactionService.createTransfer` 改为沿用客户端传入的 `requestedPublicId(input)`，消除同步新建转账后本地孤儿 `clientId` 与服务端 `sourcePublicId` 并存问题；`createTransfer` / `updateTransfer` 不再向 `ledger_sync_oplog` 写入内部镜像行 `TRANSFER_IN`；`LedgerSyncService.pull` 过滤历史遗留的 `TRANSFER_IN` 变更并正常推进游标。
  - 前端：`ledgerRecency.js` 与 `stores/ledger.js` 在 `hydrate()` / `patchCollection()` 中过滤 `TRANSFER_IN` 并按 `transferGroupId` 收敛重复转账，联网且无待同步操作时检测到旧缓存重复条目会自动触发一次 `refreshCurrentBook` 自愈本地 IndexedDB。
- 发布前数据库逻辑备份：`backups/salary-before-777554b-20261230-091325.sql.gz`（15 MB，带 `--single-transaction --no-tablespaces`，`gzip -t` 校验通过）；`salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）容器与数据卷全程未重建。
- 生产镜像（`linux/amd64`）：
  - `salary-backend:777554b`：由本地 Maven 产物 `salary-tracker-backend.jar` 上传至 `/home/ubuntu/salary-tracker/releases/777554b/` 在服务器本机构建，镜像 ID `sha256:6d506f5788657e6dd3cb11a4ba99207e8de56e58e0f908cbc5b75190690dfeba`（177,068,725 字节）；
  - `salary-frontend:777554b`：由 `deploy/Dockerfile.frontend.runtime` 与本地 `npm run build` 产物构建并流式上传，镜像 ID `sha256:807a01b11e3cda264f77c09b249dd6e8caf3d6857f5a43f277cd5ef4e0b2c41e`（69,782,751 字节），入口产物 `/assets/index-Dug_B1Vd.js` 与 `/assets/index-cY7kGUcp.css`。
- 回滚物资：旧镜像保留为 `salary-backend:pre-777554b`（原 `3f47e76`）与 `salary-frontend:pre-777554b`（原 `bfc1ecd`），编排备份为 `docker-compose.prod.yml.bak.777554b`，`DEPLOYED_RELEASE` 已更新为 `777554b`。
- 执行 `docker compose --env-file .env -f docker-compose.prod.yml up -d --no-deps backend frontend` 切换容器：Flyway 校验 77 项迁移通过（schema 保持 `v75`），后端 14.55s 正常启动无报错，全部容器 `Up`。
- 公网验收：`https://jsn1024.cn/api/health`（`200`，`{"ok":true}`）、`/`（`200`，入口已切换为 `/assets/index-Dug_B1Vd.js` 与 `/assets/index-cY7kGUcp.css`）、`/ledger`（`200`）、`/tasks/today`（`200`）、`/assets/index-Dug_B1Vd.js`（`200`）、`/assets/index-cY7kGUcp.css`（`200`）、`/api/v1/holidays?year=2026`（`200`）。

## 2026-12-29 窄桌面左侧栏修复、两层预算级联下拉与首页任务/习惯组件复用发布（bfc1ecd）

- 提交 `bfc1ecd` 已推送至远程 `origin/main`（`0d68e30..bfc1ecd`，含 `f10f454`、`bfc1ecd`），本轮为纯前端更新：`git diff 0d68e30..bfc1ecd -- backend` 为空。涵盖任务工作台 `901–1279px` 左侧栏 320px 截断修复、两层预算范围级联下拉 `BudgetScopePicker`（账本预算设置与首页预算执行小组件共用）、首页任务小组件复用 `CalendarTaskCard`（`inline` 模式）完整编辑能力，以及首页与任务域共享 `HabitContextMenu` 右键菜单并新增「标记为未完成」。
- 仅构建并替换 `salary-frontend` 容器，`salary-backend`（`salary-backend:3f47e76`）与 `salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）全程未动。
- 前端镜像 `salary-frontend:bfc1ecd`（`linux/amd64`，镜像 ID `sha256:1689f9370ea48bd5e5814f5ee4801e5a20c84b3a8039e2992427db6c93718d3d`，69,781,727 字节，入口产物 `/assets/index-CpQPbXFT.js` 与 `/assets/index-cY7kGUcp.css`）；回滚物资：`salary-frontend:pre-bfc1ecd`（原 `3f47e76`）、编排备份 `docker-compose.prod.yml.bak.bfc1ecd`，`DEPLOYED_RELEASE` 已更新为 `bfc1ecd`。
- 公网验收：`https://jsn1024.cn/api/health`（`200`）、`/`（`200`，已切换至新 bundle）、`/tasks/today`（`200`）、`/ledger`（`200`）、`/assets/index-CpQPbXFT.js`（`200`）、`/assets/index-cY7kGUcp.css`（`200`）、`/api/v1/holidays?year=2026`（`200`）。

## 2026-12-29 任务域全链路整改（P0–P3）与拟物下拉框联合发布（3f47e76）

- 提交 `3f47e76` 已推送至远程 `origin/main`（`e952fa7..3f47e76`，共 6 个提交），本轮为前后端 + 数据库联合发布：
  - 数据库（Flyway `V73`–`V75`）：修复 `habit.remind_at` 截断、软删标签唯一键与 `focus_session` 外键 `ON DELETE SET NULL`，新增 `user_task_stats` 汇总表与每用户单调游标 `task_sync_cursor`；补齐提醒/任务/专注/活动/收件箱/保留清理复合与覆盖索引及 `ngram` 全文索引；移除废弃表 `task_recurrence_instance`、`task.sort_order` 升 `BIGINT`、统一 `feishu_calendar_*` 排序规则并补齐 `user_id` 外键。
  - 后端：每用户行锁单调 `sync_seq`、提醒事务提交后异步推送、附件 MIME/扩展名校验与 `nosniff`、推送出站 SSRF 防护、CalDAV XXE 防护与多用户目录隔离、AES-256-GCM 密钥落库加密（`TaskSecretCipher`）、每日 03:30 批量保留清理（`TaskRetentionScheduler`）、批量查询消除 N+1、流式 Excel 导入、稀疏中点 `BIGINT` 排序与 `TaskFeedExtraEventsProvider` 跨模块 SPI 解耦。
  - 前端：`sync-engine` 排序与 `REJECTED`/`FORBIDDEN` 本地回滚、拓扑 `pushTier` 同步、跨账号隔离与内存/监听器泄漏修复、Map 索引化与协作逻辑抽离（`useTaskDetailCollaboration`）、任务域弹窗与筛选下拉框统一切换为 `TactileSelect` 并补齐全局明暗下拉回退样式。
- 发布前数据库逻辑备份：`backups/salary-before-3f47e76-20261229-162222.sql.gz`（18 MB，带 `--no-tablespaces`，`gzip -t` 校验通过）；`salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）容器与数据卷全程未重建。
- 生产镜像（`linux/amd64`）：
  - `salary-backend:3f47e76`：由本地 Maven 产物 `salary-tracker-backend.jar` 上传至 `/home/ubuntu/salary-tracker/releases/3f47e76/` 在服务器本机构建，镜像 ID `sha256:3ac5c7212b13026bf837938374b756609338fec8669da3f6b62035498e4f34e7`（177,068,599 字节）；
  - `salary-frontend:3f47e76`：由 `deploy/Dockerfile.frontend.runtime` 与本地 `npm run build` 产物构建并流式上传，镜像 ID `sha256:f0b2dfec3971a30e66aa305fa216f6bcb8011894be8f6e3c5150ff6e348552f3`（69,765,337 字节），入口产物 `/assets/index-C_y0VCy8.js` 与 `/assets/index-Bqs4ii7I.css`。
- 回滚物资：旧镜像保留为 `salary-backend:pre-3f47e76`（原 `1b92be2`）与 `salary-frontend:pre-3f47e76`（原 `2e84bc0`），编排备份为 `docker-compose.prod.yml.bak.3f47e76`，`DEPLOYED_RELEASE` 已更新为 `3f47e76`。
- 执行 `docker compose --env-file .env -f docker-compose.prod.yml up -d --no-deps backend frontend` 切换容器：Flyway 成功校验 77 项迁移并应用 `V73`、`V74`、`V75` 至 `v75`（耗时 39.8s），后端 54.8s 正常启动无报错，全部容器 `Up`。
- 公网验收：`https://jsn1024.cn/api/health`（`200`，`{"ok":true}`）、`/`（`200`，入口已切换为 `/assets/index-C_y0VCy8.js` 与 `/assets/index-Bqs4ii7I.css`）、`/tasks/today`（`200`）、`/assets/index-C_y0VCy8.js`（`200`）、`/assets/index-Bqs4ii7I.css`（`200`）、`/api/v1/holidays?year=2026`（`200`）、未认证 `/api/v1/tasks/sync/pull`（`401`）。

## 2026-12-29 任务域全面 3D 轻拟物手账风格升级发布（2e84bc0）

- 提交 `2e84bc0` 已推送至远程 `origin/main`（`533a410..2e84bc0`），本轮为纯前端样式升级：任务工作台三栏（`TaskWorkspaceView.vue`、`TaskRow.vue`、`TaskModuleRail.vue`）及日历/习惯/倒数纪念日/四象限/专注/统计全套任务域子页统一升级为 3D 轻拟物手账风格（暖石/主题画布、浮起立体手账卡、内凹物理槽、3D 键帽按钮与按压反馈、微凹/3D 复选框及浮起弹层），并修复移动端详情标签药丸被全局按钮高度撑高的问题。`git diff 533a410..2e84bc0 -- backend` 为空。
- 仅构建并替换 `salary-frontend` 容器，`salary-backend`（`salary-backend:1b92be2`）与 `salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）全程未动。
- 前端镜像 `salary-frontend:2e84bc0`（`linux/amd64`，入口产物 `/assets/index-DUruqTdy.js`）；回滚物资：`salary-frontend:pre-2e84bc0`（原 `00a7fec`）、编排备份 `docker-compose.prod.yml.bak.2e84bc0`，`DEPLOYED_RELEASE` 已更新为 `2e84bc0`。
- 公网验收：`https://jsn1024.cn/`（`200`）、`/tasks/today`（`200`）、`/assets/index-DUruqTdy.js`（`200`）、`/api/v1/holidays?year=2026`（`200`）。

## 2026-12-29 任务详情检查项同步回弹、转换追加与移动端样式修复发布（00a7fec）

- 提交 `00a7fec` 已推送至远程 `origin/main`（`a36be63..00a7fec`），本轮为纯前端修复：`sync-engine` 飞行中修改快照检测与自动续推消除检查项添加闪烁/删除需多次的竞态、描述↔检查项转换保留原描述并追加、`TaskMilkdownEditorSurface` 外部同步静默避免多余防抖回写、窄屏子任务方框锁死 `17×17`、子任务右键菜单提至 `z-index: 360` 并补更多按钮、详情底栏按钮图标居中。`git diff a36be63..00a7fec -- backend` 为空。
- 仅构建并替换 `salary-frontend` 容器，`salary-backend`（`salary-backend:1b92be2`）与 `salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）全程未动。
- 前端镜像 `salary-frontend:00a7fec`（`linux/amd64`，入口产物 `/assets/index-BpGT76LJ.js`）；回滚物资：`salary-frontend:pre-00a7fec`（原 `1b92be2`）、编排备份 `docker-compose.prod.yml.bak.00a7fec`，`DEPLOYED_RELEASE` 已更新为 `00a7fec`。
- 公网验收：`https://jsn1024.cn/`（`200`）、`/assets/index-BpGT76LJ.js`（`200`）、`/api/v1/holidays?year=2026`（`200`）。

## 2026-12-29 任务域万级数据性能优化前后端联合发布（1b92be2）

- 提交 `1b92be2` 已推送至远程 `origin/main`（`55a8633..1b92be2`），本轮为前后端联合性能优化：同步引擎单事务 `replace()` 与批量 `putBatch()`、`tasks` store 稀疏拖拽排序（步长 1024）与增量内存维护、`visibilitychange` 60s 刷新节流与空同步免全量 `hydrate()`、`<TaskRow>` `provide/inject` + `v-memo` 单行渲染隔离与长分组 80 行渐进加载、以及后端 `TaskEfficiencyService.focusStats()` 4 次扫描合并为单条条件聚合 SQL。
- 发布前数据库逻辑备份：`backups/salary-before-1b92be2-20261229-100823.sql.gz`（14 MB，带 `--no-tablespaces`，`gzip -t` 校验通过）；`salary-mysql` 全程未重建、未触碰数据卷。
- 后端通过 `scp` 上传 72 MB `salary-tracker-backend.jar` 在服务器构建 `salary-backend:1b92be2`（`1230b359b556`）；前端镜像 `salary-frontend:1b92be2`（`linux/amd64`，入口产物 `/assets/index-OiP3tqn3.js`）。
- 回滚物资：旧镜像保留为 `salary-backend:pre-1b92be2`（原 `2ae597e`）与 `salary-frontend:pre-1b92be2`（原 `7c62ec8`），编排备份为 `docker-compose.prod.yml.bak.1b92be2`，`DEPLOYED_RELEASE` 已更新为 `1b92be2`。
- 公网验收：`https://jsn1024.cn/`（`200`）、`/assets/index-OiP3tqn3.js`（`200`）、`/api/v1/holidays?year=2026`（`200`）；后端 14.12s 正常启动，Flyway 校验 74 migrations 通过，容器全绿。

## 2026-12-29 习惯全量展示、收支微图交互、双列时间选择器与日历/导航修复发布（7c62ec8）

- 提交 `7c62ec8` 已推送至远程 `origin/main`（`bf52b42..7c62ec8`），本轮为纯前端修复：首页今日手账全量展示习惯、首页近 14 日收支曲线新增图例/网格/悬停读数交互、工时打卡移动端日期导航单行对齐、双列独立滚动时间选择器（时步进 1 / 分步进 15）、任务日历月视图色块解除全局 36px 按钮撑高消除重叠、以及任务域 768px+ 平板隐藏底栏消除双导航冲突。`git diff bf52b42..7c62ec8 -- backend` 为空。
- 仅构建并替换 `salary-frontend` 容器，`salary-backend`（`salary-backend:2ae597e`，Up 15 hours）与 `salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）全程未动。
- 前端镜像 `salary-frontend:7c62ec8`（`linux/amd64`，镜像 ID `sha256:b05a9fb3fa4e6d0a6496529dc894bddb1ffdd087efb6b242f25f0ca2fb347c89`，69,728,991 字节），入口产物 `/assets/index-CL5Tapmi.js` 与 `/assets/index-Dp3Om2tz.css`。
- 回滚物资：旧前端镜像保留为 `salary-frontend:pre-7c62ec8`（原 `2ae597e`），编排备份为 `docker-compose.prod.yml.bak.7c62ec8`，`DEPLOYED_RELEASE` 已更新为 `7c62ec8`。
- 验收（服务器本机 `https://127.0.0.1` 与公网 `https://jsn1024.cn` 一致）：`/api/health` 返回 `{"ok":true}`；`/`、`/punch`、`/calendar`、`/tasks/stats`、`/assets/index-CL5Tapmi.js` 均返回 HTTP 200；`/index.html` 保持 `cache-control: no-cache, must-revalidate` 且已加载新 bundle。

## 2026-12-28 首页浮窗/曲线、红入绿出、负债统计、分类图标库与统一日期时间选择器发布（2ae597e）

- 提交 `2ae597e` 已推送至远程 `origin/main`（`1074388..2ae597e`）。本轮包含前端体验升级（首页总览平滑曲线与悬浮详情浮窗、全站收入红/支出绿配色、负债账户与借入应付款统计修复、报表卡片统一排行条重构、64 个 Lucide 分类图标库与中文搜索、工时与账本统一的 `TactileDatePicker` 和半小时 `TactileTimePicker`、移动端任务详情复选框与标签删除按钮比例修复）及后端 1 处图标名校验放宽（`LedgerBookService.java` 支持合法 kebab-case 图标名）；无数据库 schema / Flyway 变更。
- 发布前逻辑备份：`/home/ubuntu/salary-tracker/backups/salary-before-2ae597e-20261228-180454.sql.gz`（17 MB，`gzip -t` 校验通过）；`salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）容器与数据卷全程未动。
- 生产镜像（`linux/amd64`）：
  - `salary-backend:2ae597e`：由本地 Maven 构建产物 `salary-tracker-backend.jar` 上传至 `/home/ubuntu/salary-tracker/releases/2ae597e/` 后在服务器本机构建，镜像 ID `sha256:b7ba5c5ca723ef0a9d13eb553928bfc88fc79e1bf4cee16bf5f0eeb01199f267`（177,035,609 字节）；
  - `salary-frontend:2ae597e`：由 `deploy/Dockerfile.frontend.runtime` 与本地 `npm run build` 产物构建并流式上传，镜像 ID `sha256:71ca6dd3d4d7729dde042731b207f9a38dca2ed34c259521eea445c401f40cd5`（69,723,871 字节），入口产物 `/assets/index-DY_sSYLb.js` 与 `/assets/index-C-1uwaiv.css`。
- 回滚物资：旧运行镜像保留为 `salary-backend:pre-2ae597e`（原 `e1823bb`，`sha256:d8dd78bcac8a731afe6b410c0fdaf70be8b1c853898eba35e4adbccef7ae4722`）与 `salary-frontend:pre-2ae597e`（原 `ecea347`，`sha256:234c834e8a6a35fada060508f9e297be0e384df7133a3b691a5f96acf926546a`）；编排备份为 `docker-compose.prod.yml.bak.2ae597e`；`DEPLOYED_RELEASE` 已更新为 `2ae597e`。
- 执行 `docker compose -f docker-compose.prod.yml up -d --no-deps backend frontend` 切换应用容器（约 18 秒就绪），运行镜像 ID 与构建加载一致。
- 验收（服务器本机 `https://127.0.0.1` 与公网 `https://jsn1024.cn` 一致）：`/api/health` 返回 `{"ok":true}`；`/`、`/login`、`/ledger`、`/ledger/reports`、`/punch`、`/tasks/today`、`/assets/index-DY_sSYLb.js` 均返回 HTTP 200；`/index.html` 响应头含 `cache-control: no-cache, must-revalidate` 且首页入口已切换为新 bundle。

## 2026-12-28 全站前端轻拟物重设计发布（ecea347）

- `redesign/frontend` 已 fast-forward 合回 `main` 并推送至远程 `origin/main`（`41a09e6..ecea347`）。本轮改动全部在前端表现层与相关文档/测试：涵盖全站轻拟物视觉体系（暖石膏/陶瓷白与深色模式）、首页方案 B 顶部总览指挥台与三合一重要日子卡片、登录页重做与纯图标明暗键帽、账本/工时/任务/日历/工具箱/设置与 Agent 页面改造，以及 `TactileSelect` 自定义下拉与 `MonthPicker` 月份选择器修复。`git diff 41a09e6..ecea347 -- backend` 为空，无后端源码或数据库 schema 变更。
- 本次为纯前端发布：仅构建并替换 `salary-frontend` 容器，`salary-backend`（`salary-backend:e1823bb`，Up 4 weeks）与 `salary-mysql`（`mysql:8.0`，Up 6 weeks healthy）全程未重建、数据卷未动。
- 前端镜像 `salary-frontend:ecea347`（`linux/amd64`，服务器加载后镜像 ID `sha256:234c834e8a6a35fada060508f9e297be0e384df7133a3b691a5f96acf926546a`，69,657,823 字节）由 `deploy/Dockerfile.frontend.runtime` 与本地 `npm run build` 产物构建，经 `docker save | gzip -1 | ssh 'gunzip | docker load'` 流式上传，入口资源为 `/assets/index-CJkkXp3b.js` 与 `/assets/index-BOUfrXX4.css`。
- 回滚物资：原前端镜像 `salary-frontend:41a09e6` 保留为 `salary-frontend:pre-ecea347`（ID `sha256:761bd7608019a6e5211694d607001a0f3911faaead45b163d2843ee4968bfd48`）；编排备份为 `docker-compose.prod.yml.bak.ecea347`；`DEPLOYED_RELEASE` 已更新为 `ecea347`。
- 使用 `docker compose -f docker-compose.prod.yml up -d --no-deps frontend` 切换容器（耗时约 20 秒），实际运行镜像 ID 与加载镜像一致。
- 验收（服务器本机 `https://127.0.0.1` 与公网 `https://jsn1024.cn` 一致）：`/api/health` 返回 `{"ok":true}`；`/`、`/login`、`/ledger`、`/stats`、`/tasks/today`、`/assets/index-CJkkXp3b.js`、`/assets/index-BOUfrXX4.css` 均返回 HTTP 200；`/index.html` 响应头含 `cache-control: no-cache, must-revalidate` 且首页入口已切换为新 bundle。

## 2026-11-12 工具箱前端发布（bfd41d0）

- 提交 `bfd41d0` 已推送至远程 `main`（`cee8c4f..bfd41d0`）。本轮改动全部在前端：新增独立「工具箱」模块（`/tools/:tool`）、顶栏入口与底栏五个工具图标，以及房贷/个税/日期/戒烟/抖音五个面板与对应纯函数单测。`git diff cee8c4f..bfd41d0 -- backend` 为空，后端源码与线上运行版本完全一致。
- 因此本次为纯前端发布：仅构建并替换前端镜像，`salary-backend` 容器未重建（部署前后均为 `Up` 且镜像仍为 `salary-backend:cee8c4f`），MySQL 容器与数据卷全程未动。工具箱后端接口与 Flyway V62 已在此前的 `cee8c4f` 发布中上线，`quit_smoking_setting` / `quit_smoking_day` / `quit_smoking_craving` 三表存在，schema 版本 `62`。
- 前端镜像 `salary-frontend:bfd41d0`（`linux/amd64`，运行镜像 ID `sha256:48252ba947f292269229f2559406cb239400fd377daecdbfcccf9e101ab6767e`，69,213,407 字节），由 `deploy/Dockerfile.frontend.runtime` 与本地 `npm run build` 产物构建，经 `docker save | gzip -1 | ssh 'gunzip | docker load'` 流式上传（本地未落 tar 包）。加载后在服务器内直接 `docker run` 抽检，确认镜像内含 `assets/ToolsView-BI1K8yvu.js` 与 `assets/index-h2ZVcJ8R.js` 入口。
- 回滚物资：原前端镜像 `salary-frontend:40a20b6` 保留为 `salary-frontend:pre-bfd41d0`（ID `sha256:fc338dcc33d88a8990d0991b48341e285d5d63e09ea2fef5d7646003b476d200`）；生产编排备份为 `docker-compose.prod.yml.bak.bfd41d0`；`DEPLOYED_RELEASE` 已更新为 `bfd41d0`（同文件内不含后端标签，后端版本仍为 `cee8c4f`，回滚后端请按镜像标签核对）。
- 本次按用户明确指示跳过发布前数据库逻辑备份：无 schema 变更、后端镜像未替换、未执行任何写库语句，风险边界仅限前端静态资源；回滚由 `pre-bfd41d0` 镜像与前一份编排备份覆盖。
- 一次性切换 `docker compose -f docker-compose.prod.yml up -d --no-deps frontend`，前端容器重建约 18 秒，期间静态页短暂 502/连接失败属预期。
- 验收（服务器本机与公网一致）：`/api/health` 返回 `{"ok":true}`；`/`、`/tools/mortgage`、`/assets/index-h2ZVcJ8R.js`、`/assets/ToolsView-BI1K8yvu.js` 均 HTTP 200；首页入口 hash 已由旧的 `40a20b6` 产物切换为 `index-h2ZVcJ8R.js` 且该 bundle 内含 `ToolsView` 引用；`/index.html` 仍为 `Cache-Control: no-cache, must-revalidate`；`/api/v1/tools/quit-smoking/summary` 返回 401（路由生效、需登录）而非 404。
- 未完成项：浏览器登录后的实际走查（顶栏「工具箱」入口、五个面板交互、移动端底栏五图标、戒烟记录落库）需用户用自己的账号按《前端手工检查清单》第 27 节确认。HTTP 200 与静态资源存在不等于交互已验收。

## 2026-10-21 任务侧栏交互增量发布

- 应用提交 `3c01c68` 已推送到远程 `main`，包含 9 个独立提交：移除组织对象“打开新窗口”菜单、统一侧栏区块缩进、稳定 mini 月历翻页、修正展开箭头、按日期筛选任务、支持侧栏宽度调整、将四个快捷筛选与系统集合分离、清单颜色改为独立圆点、补充对象拖放位置反馈。精确源码归档位于 `/home/ubuntu/salary-tracker/releases/3c01c68/source.tar.gz`，SHA-256 为 `ffebf6a5673c9a3960818c05c41a6db076222b565665a7c1069fb7539cd6beb6`。
- 发布前数据库逻辑备份 `/home/ubuntu/salary-tracker/backups/salary-before-3c01c68-20261021-223019.sql.gz` 大小约 5.4 MB，`gzip -t` 通过。旧后端和前端镜像分别保留为 `salary-backend:pre-3c01c68`、`salary-frontend:pre-3c01c68`，旧 Compose 文件保留为 `docker-compose.prod.yml.bak.3c01c68`。
- 本次为纯前端变更，仅重建并替换前端容器；运行镜像 `salary-frontend:3c01c68` 的镜像 ID 为 `sha256:86fade4eeea2f767c9490e53e177565590a38fc62d165f4b5cb143a9aff24751`（`linux/amd64`）。后端继续运行 `salary-backend:e8d0131`，其容器未重建；MySQL 容器 ID `eab10f4bfbb0d0821a84e14d3e575ff153cdd3e7ea1951ea96b7713ffa1d008d` 保持不变。无后端或数据库结构变更，Flyway 最新版本为 V45 且成功；核心记录为 `app_user=3`、`work_record=60`、`ledger_book=5`、`ledger_transaction=16633`。
- 服务器本机 `/api/health` 返回 `{"ok":true}`，`/`、`/tasks/all`、`/tasks/today` 均返回 HTTP 200。前端定向 Node 测试 41 项、生产构建和 `git diff --check` 通过。侧栏拖宽及真实清单/标签对象拖放仍需使用隔离测试数据按《前端手工检查清单》完成浏览器验收；服务器 HTTP 检查不代表这些交互已验收。

## 2026-10-21 任务侧栏与筛选器增量发布

- 应用提交 `e8d0131` 已推送至远程 `main`。提交包含侧栏图标、文件夹/标签交互、筛选器编辑与预览、高级筛选条件、系统集合菜单及迷你日历样式调整，并更新 Flyway 集成测试的最新版本断言。源码归档位于 `/home/ubuntu/salary-tracker/releases/e8d0131`，上传归档 SHA-256 为 `98066ed2862411fab9b76e2b98562c3ad5234b6a0bfc24c6b55b186369f368c6`。
- 发布前数据库逻辑备份 `/home/ubuntu/salary-tracker/backups/salary-before-e8d0131-20261021-2108.sql.gz` 为 4.2 MB，`gzip -t` 通过；旧应用镜像保留为 `salary-backend:pre-e8d0131`、`salary-frontend:pre-e8d0131`，其镜像 ID 分别为 `sha256:0f6c259a3ce984fc178512f99d9efbeacbaf7e672a9b3fe8ea2f441e4924589c` 与 `sha256:d8b8624fa85ba97386ea531928c3cebe920af1fdb3e3014db101542b51d5f6a3`；旧 Compose 配置保留为 `docker-compose.prod.yml.bak.e8d0131`。
- 从精确归档构建并部署 `linux/amd64` 镜像 `salary-backend:e8d0131`（镜像 ID `sha256:aa484eb1f6ecd704d44354a80bb05d5f76f64e6f78fba4b708856ba0f2fb1711`）和 `salary-frontend:e8d0131`（镜像 ID `sha256:24bb915e29a8224c328706b8d27d8226bf37c36c67d432b34832c1a5c8f22848`）。生产 Compose 固定标签与实际运行容器一致；仅重建 backend/frontend，MySQL 容器 ID `eab10f4bfbb0d0821a84e14d3e575ff153cdd3e7ea1951ea96b7713ffa1d008d` 保持不变。
- Flyway 已成功迁移至 V45，无失败迁移；核心记录检查为 `app_user=3`、`work_record=59`、`ledger_book=5`、`ledger_transaction=16633`。服务器本机 `/api/health` 返回 `{"ok":true}`，首页、`/tasks/all`、`/tasks/today` 均返回 HTTP 200。
- 前端 `npm test`、`npm run build` 通过；后端全量测试首次运行有 2 个迁移版本断言仍写 V38，更新到 V45 后 `FlywayMigrationIntegrationTest` 通过，首次运行其余 105 项通过。迷你日历视觉、移动端布局及暗色主题仍需按《前端手工检查清单》进行浏览器人工验收；服务器 HTTP 检查不作为视觉验收结论。

## 2026-10-20 任务左栏后端契约发布

- 应用提交 `1b7d5a3`（包含本地原先未推送的 `5e53553`、`cf18edb`、`515ec68` 和本轮实现）已推送至远程 `main`。精确提交归档位于 `/home/ubuntu/salary-tracker/releases/1b7d5a3/source.tar.gz`，SHA-256 为 `08a17173589fed7aff612d1ee903afbc50bd43fb03aaa017b132f1b12c98538c`。
- 发布前数据库备份 `/home/ubuntu/salary-tracker/backups/salary-before-1b7d5a3-20261020-155045.sql.gz` 为 4,316,907 字节且通过 `gzip -t`。MySQL 容器 ID `eab10f4bfbb0d0821a84e14d3e575ff153cdd3e7ea1951ea96b7713ffa1d008d` 保持不变；仅重建 backend/frontend。旧应用镜像保留为 `salary-backend:pre-1b7d5a3`（`785826e`）和 `salary-frontend:pre-1b7d5a3`（`785826e`），Compose 配置保留为 `docker-compose.prod.yml.bak.1b7d5a3`。
- 从该归档构建 `linux/amd64` 镜像并更新服务器 Compose 固定标签为 `1b7d5a3`。后端镜像 ID 为 `sha256:0f6c259a3ce984fc178512f99d9efbeacbaf7e672a9b3fe8ea2f441e4924589c`，前端镜像 ID 为 `sha256:d8b8624fa85ba97386ea531928c3cebe920af1fdb3e3014db101542b51d5f6a3`；实际运行容器标签与 ID 一致。
- Flyway 已应用 V41，schema 最新版本为 `41` 且成功标记为 `1`；`app_user=3`。服务器本机 `/api/health`、`/`、`/tasks/all`、`/tasks/today` 均返回 HTTP 200。公网 `https://jsn1024.cn/api/health` TLS 探测失败（LibreSSL `SSL_ERROR_SYSCALL`），因此不报告公网验收成功。
- 本轮无 UI 改动。浏览器侧栏偏好 API 接入、规则树编辑器与真实业务数据交互仍待前端增量及浏览器验收，详见《前端手工检查清单》P2-FE35。

## 2026-10-20 任务左栏与移动端布局发布

- 应用提交 `785826e`（包含本轮左栏及此前 11 个任务页增量）已推送至远程 `main`。精确提交归档位于服务器 `/home/ubuntu/salary-tracker/releases/785826ee889c4cfa34c8c1e494ecc969ebaf9dc9/source.tar.gz`，SHA-256 为 `6a8634f438d8c7d8f4974cbcb874aff1e433a794de12a0f4036cb6d53030bf78`。
- 发布前数据库备份 `/home/ubuntu/salary-tracker/backups/salary-before-785826e-20261020-170517.sql.gz` 非空且通过 `gzip -t`；MySQL 容器和数据卷未重建。旧运行镜像保留为 `salary-backend:pre-785826e`（原 `bf012ec`，镜像 ID `sha256:4838d95a6ffe6c954d99b9a4f97b33f911eae90d6c22465d490f39a8fcad9d1f`）与 `salary-frontend:pre-785826e`（原 `b5fd36c`，镜像 ID `sha256:a88e8b7c1c5681c68229a226f6ce16ad40eaa2ab08b5d7b2a33fa8ff55e55290`）；原服务器 Compose 文件保留为 `docker-compose.prod.yml.bak.785826e`。
- 从该归档构建并部署 `linux/amd64` 镜像 `salary-backend:785826e`（镜像 ID `sha256:704a966e3edeac38bde7c3bcb191635d80113f6732a634b0b8d6dbdc046be234`）和 `salary-frontend:785826e`（镜像 ID `sha256:68b82cc203e4554ffbe2122bafe777f1fcaa0eccfffe57f44662b42391be9d10`）。仅重建 backend/frontend；Flyway 成功应用 V39、V40 并到达 v40，`/api/health`、`/`、`/tasks/all`、`/tasks/today` 在服务器本机均返回 HTTP 200。
- 公网 `https://jsn1024.cn/api/health` 本轮探测超时，未据此判定公网验收通过。浏览器视觉、移动端抽屉与登录后交互仍待人工验收，步骤见《前端手工检查清单》本轮章节。

## 2026-10-16 本地前端切换 Vite 热更新

- 本地任务域和前端验收不再运行 `salary-frontend` Docker/Nginx 容器；已停止并删除本机该容器。
- 本地只通过 `docker compose ... up -d mysql backend` 提供数据库与 API，前端在 `frontend/` 执行 `npm run dev`，默认访问 `http://localhost:5173` 并由 Vite 代理 `/api`、`/mcp`。
- `deploy/docker-compose.local.yml` 已移除前端服务定义。生产 Compose、Dockerfile 和历史发布记录暂时保留，只用于明确的生产静态发布，不作为本地热更新入口。

## 2026-10-14 任务页特性收口生产发布

- 应用提交：`bf012ec`，已推送至远程 `main`；发布归档 `/home/ubuntu/salary-tracker/releases/bf012ec2f80b517c94476f95e5713a04f6f41289`，归档 SHA-256 为 `81d5d987c26e51890d1cc7051f65f349ff8d55bf6cbb4218ea4c64525d3a5f85`。
- 发布前数据库备份位于 `/home/ubuntu/salary-tracker/backups/salary-before-bf012ec-<timestamp>.sql.gz`，非空且通过 `gzip -t`；旧应用镜像保留为 `salary-backend:pre-bf012ec`、`salary-frontend:pre-bf012ec`，旧 Compose 配置保留为 `docker-compose.prod.yml.bak.bf012ec`。
- 服务器从精确提交归档构建 `linux/amd64` 镜像并仅执行 `--no-deps --force-recreate backend frontend`；实际运行镜像为 `salary-backend:bf012ec`（`sha256:4838d95a6ffe6c954d99b9a4f97b33f911eae90d6c22465d490f39a8fcad9d1f`）和 `salary-frontend:bf012ec`（`sha256:4cee193f8566ed680b787bea5101c11cf49fe5f93963e1605b84b69e795a7059`）。
- Flyway 成功校验 40 个迁移，schema 当前为 v38 且无新增迁移；MySQL 容器和数据卷未重建。`/api/health`、首页、`/tasks/today`、`/tasks/calendar`、`/tasks/habits`、`/tasks/countdowns` 均返回 HTTP 200。
- 浏览器视觉、响应式、主题及登录后真实交互仍按《前端手工检查清单》由用户人工验收；本次未将服务器 HTTP 检查当作前端人工验收。

## 2026-10-12 P2-I7 本地服务刷新

- 本轮新增 V36 智能清单、导入预览批次与全文索引，并交付任务增强视图和 Excel/CSV/ICS 导入导出；仅刷新本地 `salary-backend`、`salary-frontend`，未推送或部署生产。
- 本地 Compose 使用 `--no-deps --force-recreate backend frontend` 重建应用容器，MySQL 容器和数据卷未重建；健康接口通过，Flyway 已迁移至 v36。前端 OpenAPI 快照与生成客户端来自刷新后的实际运行应用。
- 自动验证覆盖预览零写入、确认单次消费、用户隔离、迁移回放和公式注入防护；页面拖动、响应式、主题以及真实 Excel 台账仍按《前端手工检查清单》人工验收。

## 2026-10-10 移动端任务抽屉点击穿透修复

- 前端应用提交：`91af661`，已推送至远程 `main`；发布目录为 `/home/ubuntu/salary-tracker/releases/91af661`，提交归档 SHA-256 为 `a040ca18c40188a193f27e2137ce835b2b7ab1a8bfc364c3df77769ba51f0c65`。服务器从该归档构建 `amd64` 镜像 `salary-frontend:91af661`，实际运行镜像 ID 为 `sha256:cf4ab1b1afa9b0b46c28bd42a045de2d13fb04560a77c62761c265fd448a3678`。
- 发布前数据库备份 `/home/ubuntu/salary-tracker/backups/salary-before-91af661-20261010-175159.sql.gz` 非空并通过 `gzip -t`；旧前端镜像保留为 `salary-frontend:pre-91af661`，旧 Compose 配置保留为 `docker-compose.prod.yml.bak.91af661`。
- 本轮仅使用 `--no-deps --force-recreate frontend` 重建前端容器；后端继续运行 `salary-backend:330d26c`，MySQL 容器及数据卷未重建。Flyway 保持 v35 且无失败迁移，核心记录保持 `app_user=3`、`work_record=50`、`ledger_book=5`、`ledger_transaction=16573`。
- 服务器本机、IP 与 `jsn1024.cn` 的首页、`/api/health`、`/tasks/today`、`/tasks/habits`、`/tasks/calendar`、`/tasks/countdowns` 均返回 HTTP 200。移动端关闭按钮、遮罩及抽屉内导航不再向页面下一层穿透，已由用户在本地完成人工交互验收。

## 2026-10-10 任务导航收口生产发布

- 前端应用提交：`5882c9d`，已推送至远程 `main`；发布目录为 `/home/ubuntu/salary-tracker/releases/5882c9d`，提交归档 SHA-256 为 `de65c64cac4c84cb89a7dbfb7e3946cfd0c3966d5d6ef705c985ff0294bd5c56`。服务器从该归档构建 `amd64` 镜像 `salary-frontend:5882c9d`，实际运行镜像 ID 为 `sha256:0675d38980038e65543c205325991876f8a1a54f20f33a973eabec8321f07743`。
- 发布前数据库备份 `/home/ubuntu/salary-tracker/backups/salary-before-5882c9d-20261010-173322.sql.gz` 非空并通过 `gzip -t`；旧前端镜像保留为 `salary-frontend:pre-5882c9d`，旧 Compose 配置保留为 `docker-compose.prod.yml.bak.5882c9d`。
- 本轮仅使用 `--no-deps --force-recreate frontend` 重建前端容器；后端继续运行 `salary-backend:330d26c`，MySQL 容器及数据卷未重建。Flyway 保持 v35 success=1，核心记录保持 `app_user=3`、`work_record=50`、`ledger_book=5`、`ledger_transaction=16573`。
- 服务器 IP 与 `jsn1024.cn` 的首页、`/api/health`、`/tasks/today` 均返回 HTTP 200；域名下 `/tasks/habits`、`/tasks/calendar`、`/tasks/countdowns` 同样返回 HTTP 200。顶部四项导航、任务页移动端左侧抽屉、亮暗主题和交互仍按《前端手工检查清单》由用户人工验收。

## 2026-10-10 Phase 2 任务效率工具生产发布

- 应用提交：`330d26c`，已推送至远程 `main`；发布目录为 `/home/ubuntu/salary-tracker/releases/330d26c`，提交归档 SHA-256 为 `156f377b479818dee0b450295559396b92b9d9b08421c54d2b74e964524ccf9c`。服务器从该归档构建 `amd64` 镜像 `salary-backend:330d26c` 与 `salary-frontend:330d26c`。
- 发布前数据库备份 `/home/ubuntu/salary-tracker/backups/salary-before-330d26c-20261010-171356.sql.gz` 非空并通过 `gzip -t`；旧镜像保留为 `salary-backend:pre-330d26c`、`salary-frontend:pre-330d26c`，旧 Compose 配置保留为 `docker-compose.prod.yml.bak.330d26c`。
- 仅使用 `--no-deps --force-recreate backend frontend` 重建应用容器，MySQL 容器与数据卷未重建。生产 Compose 和实际运行容器均指向 `330d26c`；后端镜像 ID 为 `sha256:fba1602db48963eba81066794e940f635779c0e889e53ff5e833f68f294b875a`，前端镜像 ID 为 `sha256:1a6abb13c802f56a81439f3b460670501be1005848a6677858b093209c7d71fc`。
- Flyway 从 v29 顺序应用 V30～V35 共 6 个迁移并成功到达 v35，后端约 15.7 秒启动。发布后核心记录为 `app_user=3`、`work_record=50`、`ledger_book=5`、`ledger_transaction=16573`；新增效率工具表可查询，初始 `focus_setting=0`、`habit=0`、`countdown=0`。
- 服务器 IP 与 `jsn1024.cn` 的首页、`/api/health`、`/calendar`，以及域名下 `/tasks/focus`、`/tasks/habits`、`/tasks/countdowns` 均返回 HTTP 200；未认证 MCP initialize 保持 HTTP 401。页面视觉、响应式、主题和登录后交互仍按《前端手工检查清单》由用户人工验收。

## 2026-10-08 MCP 文本完整结果兼容

- 领域工具继续返回顶层 `structuredContent`，同时在 `content[0].text` 摘要后附上完整 JSON payload，使仅读取文本的客户端可取得账本、账户、分类真实 ID 和操作元数据。文本与结构化结果共用权限过滤后的数据；无数据库迁移，无前端代码变更。
- 后端全量 `mvn -q test`：238 项，236 通过、2 项既有跳过；新增 MCP 工具处理器回归 5/5（账户、分类父子关系、账本范围、空数组、越权，含中文及特殊字符）。`mvn -q -pl app -am package -DskipTests`、`git diff --check` 通过。
- 本地后端已重启加载新 JAR，健康接口通过；协议版本 `2025-11-25` 的后端直连与 Nginx `/mcp` 均实测文本 JSON 和结构化结果一致，授权账本返回 7 个账户、58 个分类的完整 id/name，越权账本拒绝。临时只读诊断 PAT 已删除，审计记录保留。
- 提交 `85a6fd6` 已推送至远程 `main` 并部署，发布目录 `/home/ubuntu/salary-tracker/releases/85a6fd6`。上传本机验证过的 JAR 并校验 SHA-256，在服务器以提交归档内 `Dockerfile.backend.runtime` 构建 `amd64` 镜像 `salary-backend:85a6fd6`；运行容器镜像 ID 与构建结果一致。前端继续运行 `salary-frontend:989de6c`，MySQL 容器和数据卷未重建。
- 发布前备份 `/home/ubuntu/salary-tracker/backups/salary-before-85a6fd6-20261008-174308.sql.gz` 已通过 gzip 校验，旧镜像保留为 `salary-backend:pre-85a6fd6`，Compose 备份为 `docker-compose.prod.yml.bak.85a6fd6`。后端 9.816 秒启动，Flyway 校验 31 个迁移且无新增迁移，schema 保持 v29；核心记录仍为 `app_user=3`、`work_record=49`、`ledger_book=5`、`ledger_transaction=16562`。
- 生产内网与 `http://jsn1024.cn/mcp` 均通过 `2025-11-25` initialize、目录发现及三个目录工具检查，授权账本返回 7 个账户、58 个分类完整 ID，文本/结构化一致且未授权账本拒绝；临时只读 PAT 已清理，审计保留。公网域名首页和域名/IP 健康接口均为 HTTP 200。WorkBuddy 真实客户端和站内页面仍按《前端手工检查清单》待人工验收，重连后在新对话中重新调用工具。

## 2026-10-08 生产发布记录

- 应用提交：`989de6c`，远程 `main` 已包含此前未推送的 4 个提交；发布目录为 `/home/ubuntu/salary-tracker/releases/989de6c`，服务器从提交归档构建 `amd64` 镜像 `salary-backend:989de6c` 与 `salary-frontend:989de6c`。
- 发布前备份 `/home/ubuntu/salary-tracker/backups/salary-before-989de6c-20261008-160004.sql.gz` 已通过 gzip 完整性检查；旧镜像保留为 `salary-backend:pre-989de6c`、`salary-frontend:pre-989de6c`。生产 Compose 固定镜像标签已更新为 `989de6c`。
- 仅以 `--no-deps --force-recreate backend frontend` 重建应用容器，MySQL 容器及数据卷未重建。Flyway 成功校验 31 个迁移，当前版本 v29；发布后核心记录为 `app_user=3`、`work_record=49`、`ledger_book=5`、`ledger_transaction=16562`。
- 后端在 10.36 秒内启动；服务器 IP 与 `jsn1024.cn` 的首页、`/api/health` 和 OAuth protected-resource discovery 均返回 HTTP 200，未认证 MCP initialize 返回 401。前后端容器运行镜像 ID 与本轮构建镜像一致。

## 2026-10-08 移动端控件与流水高度修复

- 仅前端样式变更，无后端接口或数据库迁移；本轮不推送、不云部署。
- 本地 Vite `127.0.0.1:5173` 使用当前源码热更新；本地 Nginx `:80` 挂载 `frontend/dist`，生产构建后刷新服务供人工验收。
- 非浏览器门禁通过：前端 Node 测试 55/55、TypeScript 检查、Vite 生产构建及 `git diff --check`。本地 Nginx 前端刷新后健康检查通过；视觉和页面交互保持待人工验收，检查步骤见《前端手工检查清单》本轮章节。

## 2026-10-08 MCP 目录发现补强本地验证

- `mvn -q -pl modules/ai -am test` 通过（AI 111 项，110 通过，1 项真实模型评测默认跳过）；`mvn -q -pl app -am package -DskipTests` 打包通过，`git diff --check` 通过。
- 本地 Docker 已恢复；新 JAR 通过既有 `backend/target` 目录挂载供 `salary-backend` 读取，重启后端加载本轮代码，`GET http://127.0.0.1:8080/api/health` 返回 `{"ok":true}`。前端无需构建，无新增数据库迁移。
- 云端镜像版本检查被 SSH 主机指纹校验拦截，未绕过安全校验。用户 WorkBuddy 的实际 tools/list、Token scope 及缓存状态尚未验证，不能确定生产缺失工具的根因。本轮仅本地提交，未推送、未云部署。
- 客户端重连后先调用 `ledger.books.list`，再以 bookId 调用 `ledger.account.list` / `ledger.category.list`，确认具有 `mcp:ledger:read`；步骤见 [MCP 连接指南](MCP连接指南.md)。

> 状态日期：2026-09-28
> SSH 规则：所有连接必须使用仓库根目录的 `workboard.pem`，禁止密码认证。

## 2026-10-22 快捷新增重复规则前端发布

- 应用提交 `c107215` 已推送至 `origin/main`。服务器从该提交归档构建 `linux/amd64` 前端镜像 `salary-frontend:c107215`，镜像 ID 为 `sha256:95b81787cd34690d14e745bf5d79ab29af2522c4491a3ec10f844e5951fff8b3`。
- 生产 Compose 前端镜像标签更新为 `c107215`，部署前配置备份为 `docker-compose.prod.yml.bak.c107215`，旧前端镜像保留为 `salary-frontend:pre-c107215`。仅重建前端容器；后端 `salary-backend:e8d0131`、MySQL 容器及数据卷未改动。
- 部署后前端实际镜像标签和镜像 ID与构建结果一致；`GET /api/health` 返回 `{"ok":true}`，首页和 `/tasks/all` 均返回 HTTP 200。无后端/API/schema 变更，无需数据库备份或 Flyway 迁移。

生产环境通过 Docker Compose 运行 MySQL、Spring Boot 后端和 Nginx 前端；本地开发/验收使用 MySQL、后端容器加 Vite 开发服务器。生产 Nginx 对外提供 80 端口，并将 `/api`、MCP Streamable HTTP `/mcp`、`/.well-known/*` 和 OAuth 协议端点转发到后端。

## 2026-10-29 服务器镜像清理

- 清理前：镜像 105 个（13.09 GB）、构建缓存 25.9 GB，根分区 `/dev/vda2` 已用 41 G（86%，剩余 6.7 G）。
- 删除内容：`salary-backend:*` / `salary-frontend:*` 的历史标签 78 对（`pre-*`、`backup-*`、`rollback-*`、`deploy`、`latest` 以及各提交号）、旧命名 `salary-tracker-backend/frontend`、`deploy-backend/frontend`、`salary-preview-backend/frontend`，并先移除了两个两周前已退出的预览容器；随后 `docker image prune -f` 清悬空镜像（回收 1.08 GB）、`docker builder prune -a -f` 清构建缓存。
- 保留内容：运行中的 `salary-backend:0aebac3` / `salary-frontend:0aebac3`、上一个版本 `salary-backend:3803ac3` / `salary-frontend:3803ac3`（回滚用）、`mysql:8.0`（运行中）、基础镜像 `maven:3.9-eclipse-temurin-17` 与 `ubuntu:24.04`。
- 清理后：镜像 7 个（3.5 GB）、构建缓存 830 MB，根分区已用 13 G（27%，剩余 35 G），共释放约 28 GB。
- 复核：`salary-backend` / `salary-frontend` / `salary-mysql` 三个容器均正常运行，`GET /api/health` 返回 `{"ok":true}`，`/` 与 `/tasks/calendar` 均 200。
- 未处理：数据卷 `salary-tracker_mysql-data`、`salary-tracker_salary-data` 为旧编排遗留（约 203 MB），可能含历史数据，需确认后再删；`docker volume prune` 会一并清理，故未执行。

## 2026-10-29 部署记录（0aebac3）

- 应用提交 `0aebac3` 已推送至远程 `main`。提交内容：日历任务浮层的日期弹层补齐「提醒 / 重复」两行、侧栏迷你月历农历并发竞态修复、年视图改为完成量热力图、任务页颜色选择器的「更多颜色」统一为日历 `COLOR_GROUPS` 色板。
- 因本机无法直连 Docker Hub（`auth.docker.io` 超时），基础镜像改从 `docker.m.daocloud.io` 拉取 `--platform linux/amd64` 变体后重打标签，再本地构建 `salary-backend:0aebac3`（368 MB，arch=amd64）与 `salary-frontend:0aebac3`（67 MB，arch=amd64）。后端镜像使用 `Dockerfile.backend.runtime` + 本地 `mvn -o package` 产物。
- 镜像包 `salary-0aebac3-amd64.tar.gz`（202 MB，SHA-256 `8f77ed83451d39b838f6ebe82a74990be615964f4a93ae5d3f513ed4324ceae8`）上传后校验一致并 `docker load` 成功；加载完成后已删除该包。
- 发布前数据库逻辑备份 `/home/ubuntu/salary-tracker/backups/salary-before-0aebac3-20261029-082506.sql.gz`（5,014,514 字节，`gzip -t` 通过）。
- 生产 Compose 备份为 `docker-compose.prod.yml.bak.0aebac3`，镜像标签由 `3803ac3` 更新为 `0aebac3`，仅重建 backend/frontend（`--no-deps`），MySQL 容器与数据卷未动。
- 后端启动 18.3 秒，Flyway 一次性补齐 v46~v51 六个迁移（含本轮新增的 `51 - focus session note`），schema 现为 v51；`GET /api/health` 返回 `{"ok":true}`，`/`、`/tasks/all`、`/tasks/calendar` 均 200，新接口 `PUT /api/v1/tasks/focus/sessions/{publicId}` 返回 401（路由已生效、需要鉴权）而非 404。
- 服务器根分区部署后剩余 6.7G（86%），下次部署前建议先清理历史镜像。

## 已配置服务器

- 主机：`212.64.29.21`
- SSH 用户：`ubuntu`
- SSH 私钥：仓库根目录 `./workboard.pem`（仅本机存在，已由根 `.gitignore` 排除）

首次使用前确认权限为 `600`：

```bash
chmod 600 ./workboard.pem
ssh -i ./workboard.pem ubuntu@212.64.29.21
```

不得显示、复制、上传或提交私钥内容，不得回退到密码认证。所有 `ssh`、`scp` 和依赖 SSH 的同步流程都必须显式使用该密钥。

## 部署前准备

1. 准备一台安装 Docker Engine 与 Docker Compose 插件的 Linux 主机。
2. 将项目复制到主机并进入项目根目录。
3. 创建部署配置并修改数据库密码：

   ```bash
   cp deploy/.env.example deploy/.env
   ${EDITOR:-vi} deploy/.env
   ```

   可配置项：

   - `MYSQL_ROOT_PASSWORD`：MySQL root 密码。
   - `MYSQL_PASSWORD`：应用连接 MySQL 使用的密码。
   - `JWT_SECRET`：至少 32 字节的 access token 签名密钥。
   - `JWT_ACCESS_TTL`：access token 有效期，单位秒，默认 `7200`（2 小时）。
   - `JWT_REFRESH_TTL`：refresh token 有效期，单位秒，默认 `2592000`（30 天）。
   - `LEGACY_ADMIN_PASSWORD`：旧数据回填的 `admin` 账户初始密码。
   - `COOKIE_SECURE`：仅 HTTPS 生产环境设为 `true`；通过服务器 IP + HTTP 访问时必须为 `false`，否则浏览器不会发送 refresh cookie，刷新页面会反复回到登录页。
   - `APP_MCP_ENABLED`（映射到 `app.mcp.enabled` 时使用）：控制只读 MCP 入口；关闭后 `/mcp` 返回 404，不影响传统页面和 Web Agent。
   - `APP_MCP_WRITE_ENABLED`（映射到 `app.mcp.write-enabled`）：控制 MCP prepare、action 查询/取消和 R2 `agent.action.commit`，默认应为 `false`；关闭后只保留 read scope 工具。R3/R4 commit 不受此开关放宽，始终拒绝。
   - `APP_MCP_OAUTH_ENABLED`（映射到 `app.mcp.oauth-enabled`）：控制 OAuth discovery、DCR、authorize/token/revoke、站内授权管理和 OAuth access token 认证；默认 `false`，关闭后既有 OAuth token 也不能访问 `/mcp`，PAT 不受影响。
   - `APP_PUBLIC_BASE_URL`（映射到 `app.public-base-url`）：网站对外公开根地址，例如 `https://work.example.com`，不得带结尾 `/`。生产启用 OAuth 时必须配置，用于 issuer、resource metadata、授权地址和 MCP `WWW-Authenticate`；禁止配置成容器内地址或 HTTP 生产地址。

## 从源码构建并启动

```bash
sudo docker compose --env-file deploy/.env -f deploy/docker-compose.yml up -d --build
```

也可以使用仓库内的一键脚本：

```bash
sudo bash deploy/deploy.sh
```

脚本会检查 Docker、启动 Docker 服务、检查 80 端口、构建镜像、启动容器，并验证 `http://127.0.0.1/api/health`。

部署完成后，通过服务器的 80 端口访问应用。若服务器有防火墙或云安全组，请放行 TCP 80。

MCP 使用与网站相同的公开地址，例如 `https://work.example.com/mcp`。Nginx 必须保持 `/mcp` 的 `proxy_buffering off`、HTTP/1.1 和长读取超时，并转发 `/.well-known/*`、`/oauth/authorize`、`/oauth/token`、`/oauth/register`、`/oauth/revoke`。PAT 在网站设置页创建，完整值只显示一次；OAuth 正式接入必须同时设置 `APP_MCP_OAUTH_ENABLED=true` 和正确的 HTTPS `APP_PUBLIC_BASE_URL`。生产环境建议先保持 `APP_MCP_WRITE_ENABLED=false`，先验证只读 OAuth，再灰度开放 prepare/R2 commit。详细连接与验证见 [MCP 连接指南](MCP连接指南.md)。

### MCP 上线检查与数据保留

1. 发布包含 `V26__mcp_client_diagnostics.sql` 的版本后，确认 Flyway schema 为 v26，`mcp_protocol_event` 表及 OAuth 客户端/授权最近使用字段存在；不得修改或忽略已经应用的 V25/V26。
2. 使用站内登录态访问 `GET /api/v1/mcp/diagnostics`，确认 `configuredBaseUrl` 与 `observedBaseUrl` 一致、远程 OAuth 使用 HTTPS 且 `warnings` 为空。
3. initialize 首次协商可不带版本头；显式 `MCP-Protocol-Version` 当前只接受 `2025-06-18`。发布验收要区分 400 协议错误、401 凭据错误和 429 限流，不能把三者统一改写成登录失败。
4. 动态注册按来源 IP 限制为每小时 20 次和最多 100 个未撤销客户端；MCP 调用继续按 Token 每分钟 120 次限流。反向代理必须传递可信的客户端地址头，并限制只有受信代理能覆盖这些头。
5. 设置页断开 OAuth 客户端只撤销当前用户 grant、关联 Token 和未使用授权码，不应删除其他用户授权。诊断、客户端和协议事件 API 均需要网站 JWT，禁止由 Nginx 配置成匿名路径。
6. 每天北京时间 03:35 自动清理超过 1 天的过期/已消费授权码、超过 90 天的协议事件，并清除已撤销或过期超过 30 天的 OAuth 凭据 hash；该任务不删除业务审计与 `mcp_tool_call`。

上线后先查看设置页诊断摘要和最近协议事件，再按 [前端手工检查清单](前端手工检查清单.md) 分别记录 MCP Inspector、Codex 与 WorkBuddy 的真实客户端版本和结果。当前自动化验证不替代真实客户端及浏览器验收。

### Agent 运行质量面板（V27）

包含 `V27__agent_operations_budget.sql` 的版本启动时会新增用户预算及告警表。升级前备份数据库，升级后确认 Flyway 到 v27；不要改写已应用迁移。设置页的运行质量统计按北京时间提供今日、本周、本月、近 7 天、近 30 天和最多 366 天的自定义范围，支持小时/天/周粒度。总费用和趋势费用仅汇总预算币种，模型费用按原币种分别显示，不做隐式汇率换算。日/月预算支持 50%、80%、100% 站内告警与阈值开关；预算不阻断请求，不提供邮件/推送通知。

成本告警与调用追踪增量不新增迁移：直接复用 V27。Trace/预算事务提交后以独立事务生成告警，失败仅记录异常类型，不打印参数或密钥；每 5 分钟对当月有用量且启用预算的用户补算当前日/月。历史告警保留，只读或已读不触发删除；修改预算不重新发送同周期同币种同阈值告警，切换币种独立计数。未定价用量不参与费用告警。新接口为 `/api/v1/agent/operations/alerts`、`/alerts/{id}/read`、`/calls`、`/calls/{turnId}`，均需登录并按当前用户隔离。调用分页每页展示 20 条，API 额外返回第 21 条用于判断下一页；明细只显示统计和固定失败摘要，不自动重试。

### MCP Token 策略（V28）

V28 为 `mcp_personal_token` 增加权限模板、高风险策略和每分钟限流字段。升级后确认 Flyway 到 v28；旧 Token 默认按只读/已有 scopes 推断模板，OAuth Token 使用数据库默认策略。完整工作台模板只扩大 MCP 工具发现范围，不绕过领域权限、账本范围、幂等、revision 或站内 R3/R4 审批。生产建议从只读或可准备开始，确认审计和限流后再为独立客户端创建完整模板 Token。

2026-09-28 本地刷新记录：Docker Hub 获取 Node 构建镜像时返回 EOF，未完成镜像重建；改用本机 Maven/Vite 构建产物复制至现有应用容器并重启，MySQL 容器及数据卷未变更。此方式仅用于本地手工联调，应用容器重建会丢失容器层中的产物，后续正式发布仍须构建新镜像。本次没有远程推送或云部署。

2026-09-28 成本告警增量本地刷新：延续本机打包后复制至 `salary-backend:/app/app.jar` 和 `salary-frontend:/usr/share/nginx/html/` 并重启应用容器的方式，MySQL/卷未改动；Vite 5173 保持运行并读取最新源码。后端健康、Nginx 首页及 Vite 首页 HTTP 200；未登录访问告警、调用列表和单次明细均为 401。OpenAPI 快照与生成客户端已同步，全量 Maven、真实 MySQL 定向 11/11、Node 49/49、类型检查、客户端一致性和生产构建通过；前端交互验收留给用户。本轮没有重建正式镜像、推送或云部署。

## 使用已构建镜像

`deploy/docker-compose.prod.yml` 用于运行本地已有的 `salary-backend:latest` 和 `salary-frontend:latest` 镜像：

Nginx API 代理对账本导入使用 15 分钟连接/发送/读取超时，前端导入预览请求也使用 15 分钟超时，避免大账本批量写入被网关提前断开。

```bash
sudo docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml up -d
```

镜像可以通过项目中的 Dockerfile 构建：

```bash
sudo docker build -f deploy/Dockerfile.backend -t salary-backend:latest .
sudo docker build -f deploy/Dockerfile.frontend -t salary-frontend:latest .
```

如果 Docker 构建后端时在 Maven `dependency:go-offline` 阶段因网络或镜像源长时间卡住，可先在宿主机完成一次 Maven 构建，再使用运行时 Dockerfile 打包已经验证过的 JAR：

```bash
(cd backend && mvn -DskipTests package)
sudo docker build --platform linux/amd64 -f deploy/Dockerfile.backend.runtime -t salary-backend:latest .
```

### 跨架构服务器部署

如果在 Apple Silicon（`arm64`）Mac 上构建并上传到常见的 `x86_64` 云服务器，必须显式指定目标平台；否则镜像会因架构不匹配无法启动：

```bash
sudo docker build --platform linux/amd64 -f deploy/Dockerfile.frontend -t salary-frontend:latest .
sudo docker image inspect salary-frontend:latest --format 'architecture={{.Architecture}} os={{.Os}}'
sudo docker save salary-frontend:latest | gzip > salary-frontend-amd64.tar.gz
```

确认输出为 `architecture=amd64 os=linux` 后，再上传并加载镜像：

```bash
scp -i ./workboard.pem salary-frontend-amd64.tar.gz ubuntu@212.64.29.21:/tmp/
ssh -i ./workboard.pem ubuntu@212.64.29.21 'gunzip -c /tmp/salary-frontend-amd64.tar.gz | sudo docker load'
```

生产环境只替换前端时，不要执行会影响 MySQL 数据卷或后端的整套 `down`；在生产 Compose 文件所在目录执行：

```bash
sudo docker compose -f docker-compose.prod.yml stop frontend
sudo docker compose -f docker-compose.prod.yml rm -f frontend
sudo docker compose -f docker-compose.prod.yml up -d --no-deps frontend
sudo docker compose -f docker-compose.prod.yml ps frontend
```

确认新容器正常运行后，可删除服务器 `/tmp` 中的镜像压缩包。若需要回滚，应在加载新镜像前先为当前 `salary-frontend:latest` 创建备份标签。

## 本地联调

### 设置页模块化与 MCP 分页（2026-09-30）

设置页已拆为四个模块标签：基础设置、模型与成本、运行质量、MCP / 外部 Agent。MCP Token 接口 `GET /api/v1/mcp/tokens?page=0&pageSize=20` 与协议事件接口 `GET /api/v1/mcp/events?page=0&pageSize=20` 返回 `items/page/pageSize/total/totalPages`，旧的服务内部列表调用保持兼容。部署后需确认数据库迁移无需新增版本，并按 [`前端手工检查清单`](前端手工检查清单.md) 手工检查页码、筛选和移动端显示。

### 一键启动后端与开发数据库

首次需要把服务器数据同步到本地时执行：

```bash
bash deploy/dev-backend.sh --sync-production
```

脚本会启动独立的 `salary-mysql-dev`（MySQL 8，宿主机端口 `3307`），通过 SSH 只读导出生产数据库并覆盖本地开发库，然后打包并启动后端。数据库快照保存在 `.local/db/`，该目录已被 Git 忽略。

`deploy/sync-prod-db.sh` 强制使用仓库根目录的 `workboard.pem`，以 batch 模式连接并明确禁用密码认证；密钥缺失或认证失败时立即停止，不会降级到密码登录。

后续不需要重新同步生产数据时：

```bash
bash deploy/dev-backend.sh
```

已有最新 JAR 时可以附加 `--skip-build`。

只刷新本地数据库时可直接运行 `bash deploy/sync-prod-db.sh`；该操作会覆盖本地 `salary` 开发库，执行前应确认本地数据不需要保留。

生产快照包含真实用户数据，只能留在受控的本地开发机；不要复制到仓库、聊天记录或共享目录。同步脚本只读取生产库，但会删除并重建本地 `salary` 数据库。

先构建后端和前端产物：

```bash
(cd backend && mvn -DskipTests package)
(cd frontend && npm install && npm run build)
```

再启动后端联调 Compose（不启动前端容器）：

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.local.yml up -d mysql backend
```

另开终端启动 Vite：

```bash
cd frontend
npm run dev
```

该模式只把 `backend/target` 挂载到后端容器；前端源码由 Vite 热更新并通过 `http://localhost:5173` 访问。

本地联调 Compose 对 Flyway 使用宽松校验：关闭历史 checksum 校验，并忽略快照中已落地但尚未登记的 pending migration。这样可以直接使用旧的本地数据库快照启动后端；生产 Compose 仍保持严格校验。若需要验证迁移完整性，请使用上面的 `verify-backup-restore.sh` 恢复演练，而不要把本地宽松配置带到生产环境。

## 运维命令

以下命令均在项目根目录执行：

```bash
# 状态
sudo docker compose --env-file deploy/.env -f deploy/docker-compose.yml ps

# 查看日志
sudo docker compose --env-file deploy/.env -f deploy/docker-compose.yml logs -f backend
sudo docker compose --env-file deploy/.env -f deploy/docker-compose.yml logs -f mysql

# 重启或停止
sudo docker compose --env-file deploy/.env -f deploy/docker-compose.yml restart
sudo docker compose --env-file deploy/.env -f deploy/docker-compose.yml down
```

`down` 不会删除 `mysql-data` 数据卷。只有在明确需要重新初始化数据库时，才删除该卷；删除后数据库中的数据将无法从卷中恢复。

## 备份恢复演练

`deploy/verify-backup-restore.sh` 用于在本机 MySQL 容器内完成一次可重复的恢复验收。脚本只读导出源库，把备份恢复到显式命名的临时库，随后完成核心表数量对账、Flyway migrate/validate、临时后端启动和 `/api/health` 检查。它不会连接远程数据库，也不会接受 `salary`、`salary_e2e` 等普通库名作为恢复目标。

前置条件：

- MySQL 容器已经运行，并将端口映射到本机；本地开发栈默认是 `salary-mysql-dev:3307`。
- 已运行 `cd backend && mvn package`，生成 `backend/target/salary-tracker-backend.jar`。
- `VERIFY_DB_USER` / `VERIFY_DB_PASSWORD` 对应容器内已有应用用户；凭据只通过环境变量传入，不写入命令历史或仓库。
- 备份输出路径必须是一个尚不存在的 `.sql.gz` 文件。

本地开发库演练示例：

```bash
export VERIFY_DB_USER=salary
export VERIFY_DB_PASSWORD='本地应用数据库密码'
bash deploy/verify-backup-restore.sh \
  --container salary-mysql-dev \
  --source-database salary \
  --target-database salary_restore_verify_20260917_01 \
  --backup-output /tmp/salary-restore-20260917-01.sql.gz \
  --db-port 3307 \
  --health-port 18081
unset VERIFY_DB_PASSWORD
```

通过标准：

- gzip 完整性检查通过，备份文件非空。
- 源库已存在的 `app_user`、`work_record`、`ledger_book`、`ledger_transaction` 在恢复前后和应用迁移后数量一致；旧 schema 中缺失的核心表必须由 Flyway 创建成功。
- `flyway_schema_history` 没有失败记录，并输出当前 migration 版本。
- 临时后端的 `GET /api/health` 返回 `ok: true`。

脚本默认在退出时停止临时后端并删除 `salary_restore_verify_*` 临时库，备份文件保留供人工校验。需要检查恢复库时可加 `--keep-database`；检查结束后只删除命令输出中确认过的临时库，禁止对源库执行清理。演练失败时先保留终端输出和备份文件，修复原因后换一个新的临时库名重跑；生产系统与源库不需要回滚，因为整个流程对源库只有一致性只读导出。

2026-09-17 本地验收记录：在独立 tmpfs MySQL 8 容器中完成一次演练，`app_user`、`work_record`、`ledger_book`、`ledger_transaction` 恢复前后数量一致，Flyway 当前版本为 v11，临时后端健康检查通过，临时恢复库和容器均已清理。备份文件仅保留在 `/private/tmp`，不进入仓库。

2026-09-18 本地验收记录：对实际旧 schema 开发快照执行只读导出与隔离恢复；`app_user=3`、`work_record=32`、`ledger_transaction=89` 在迁移前后保持一致，原快照缺失的 `ledger_book` 由 Flyway v11 创建并回填 3 条，临时后端健康检查通过，`salary_restore_verify_*` 临时库已自动删除。脚本据此区分“已有表数量漂移”和“旧 schema 缺表待迁移”两类结果。

## 2026-09-17 生产发布记录

- 应用提交：`0fcd6d1`，发布目录：`/home/ubuntu/salary-tracker/releases/0fcd6d1`。
- 发布前备份：`backups/salary-before-6184e20-20260917-1830.sql.gz`，已通过 gzip 完整性检查；发布前镜像保留为 `salary-backend:pre-6184e20` 和 `salary-frontend:pre-6184e20`。
- 使用 Compose 项目名 `salary-tracker` 原位更新；MySQL 容器重建后继续挂载 `salary-tracker_mysql-data`，未删除或新建数据卷。
- Flyway v11 校验成功，13 个迁移全部有效且无需执行新迁移；四张核心表发布后记录数与发布前备份源一致。
- 内网与公网 `GET /api/health` 均返回 `{"ok":true}`，公网首页返回 HTTP 200，新后端与前端容器运行正常。

## 2026-09-18 生产发布记录

- 应用提交：`642d191`，以 `git archive` 创建独立发布目录：`/home/ubuntu/salary-tracker/releases/642d191`；后端和前端均在服务器上从该源码目录构建为 `amd64` 镜像。
- 发布前先将当前运行镜像保留为 `salary-backend:pre-642d191` 和 `salary-frontend:pre-642d191`，并完成可校验备份 `backups/salary-before-642d191-20260918-171520.sql.gz`（`gzip -t` 和 SQL 结尾标记均通过）。生产数据库账户没有 `PROCESS` 权限，因此备份明确使用 `mysqldump --no-tablespaces`；不读取 tablespace 元数据不会影响应用表的逻辑恢复。
- 仅通过 `docker compose ... up -d --no-deps --force-recreate backend frontend` 更新应用容器；MySQL 容器和数据卷未重建。切换后健康探测在第 6 次成功，启动早期的短暂 502 属于后端尚未监听时的预期窗口；若 60 次探测均失败，发布脚本会把上述 `pre-642d191` 标签重新标记为 `latest` 并重建应用容器。
- 发布后核心数据为 `app_user=3`、`work_record=38`、`ledger_book=5`、`ledger_transaction=16435`；Flyway 已验证 13 个迁移且当前 schema 为 v11，无失败迁移。
- 内网和公网 `GET /api/health`、首页与 `/v3/api-docs` 均返回 200；旧路径 `/api/data`、`/api/auth/login`、`/api/worktime/settings`、`/api/ledger/books` 均返回 404，未认证的 `/api/v1/worktime/settings` 和 `/api/v1/ledger/books` 均返回 401。线上 OpenAPI 统计为 49 个路径、70 个 operation、120 个 schema、0 个重复 operationId 与 0 个自由 object schema。

## 2026-09-20 生产发布记录

- 前端应用提交：`6d15aca`，发布目录：`/home/ubuntu/salary-tracker/releases/6d15aca`；提交归档在服务器上构建为 `amd64` 镜像 `salary-frontend:6d15aca`。
- 本次仅更新前端容器，后端、MySQL 容器及数据卷均未重建；当前前端镜像已保留为 `salary-frontend:pre-6d15aca`，用于快速回滚。
- 使用 `docker compose ... up -d --no-deps --force-recreate frontend` 完成切换；内网 `GET /api/health` 返回 `{"ok":true}`，公网 `/ledger` 与首页均返回 HTTP 200，MySQL 状态为 `running/healthy`。
- 发布内容包括 GPT 式 AI 工作台、会话侧栏和多模态输入界面、账本卡片布局、移动端底栏、五套主题以及暗夜导航选中态。知识库和任务仍保持规划状态，没有新增虚构后端接口。

## 2026-09-22 生产发布记录

- 应用提交：`1d2c465`，发布目录：`/home/ubuntu/salary-tracker/releases/1d2c465`；后端和前端均在服务器上从该源码目录构建为 `amd64` 镜像 `salary-backend:1d2c465` 与 `salary-frontend:1d2c465`。
- 发布前完成逻辑备份：`backups/salary-before-1d2c465-20260922-182728.sql.gz`，使用 `mysqldump --no-tablespaces --single-transaction` 并通过 `gzip -t` 校验；旧应用镜像保留为 `salary-backend:pre-1d2c465` 和 `salary-frontend:pre-1d2c465`。
- 仅执行 `up -d --no-deps --force-recreate backend frontend`，MySQL 容器与数据卷未重建。后端启动约 12 秒期间 Nginx 出现短暂 502，随后 `/api/health` 恢复为 `{"ok":true}`，首页返回 HTTP 200。
- Flyway 从 v11 成功应用两条迁移至 v13；`agent_session` 和 `agent_message` 表已在生产库创建。后端日志确认 `Started SalaryTrackerApplication`，未发现应用启动失败。
- 本次上线包含 Agent 服务端文本会话上下文；SSE、可恢复 turn、写入 Agent、MCP、文件与 RAG 仍未开放。

## 健康检查与配置

### 2026-10-01 云端 MCP OAuth 与写入开关

- 云服务器 `/home/ubuntu/salary-tracker/.env` 已开启 `APP_MCP_ENABLED=true`、`APP_MCP_WRITE_ENABLED=true`、`APP_MCP_OAUTH_ENABLED=true`，并设置 `APP_PUBLIC_BASE_URL=http://jsn1024.cn`。
- 后端和前端按 `--no-deps --force-recreate` 重启，MySQL 容器和数据卷未重建；健康检查第 7 次通过，后端正常启动。
- `/.well-known/oauth-protected-resource/mcp`、`/.well-known/oauth-authorization-server` 和 `/.well-known/openid-configuration` 均返回 HTTP 200；未认证 `POST /mcp` 返回带 `resource_metadata` 的 HTTP 401。
- 当前域名 443 端口尚未提供 HTTPS。PAT 可立即用于 WorkBuddy；OAuth discovery 已开启，但正式远程 OAuth 仍应先配置 TLS，然后将 `APP_PUBLIC_BASE_URL` 切换为 `https://jsn1024.cn`。

### 2026-09-30 暗色模式对比度修正发布记录

- 应用提交：`12299cf`，发布目录：`/home/ubuntu/salary-tracker/releases/12299cf`；后端和前端在服务器构建为 `amd64` 镜像 `salary-backend:12299cf` 与 `salary-frontend:12299cf`。
- 发布前完成 `backups/salary-before-12299cf-20260930-221811.sql.gz` 逻辑备份并通过 `gzip -t`；保留旧镜像 `salary-backend:pre-12299cf`、`salary-frontend:pre-12299cf`，MySQL 容器和数据卷未重建。
- Flyway 从 v27 成功应用 V28、V29；发布前后核心数量保持 `app_user=3`、`work_record=46`、`ledger_book=5`、`ledger_transaction=16510`。
- 切换期间出现短暂 502，健康探测第 8 次恢复；后端日志确认 `Started SalaryTrackerApplication`，未发现 ERROR 或迁移失败。服务器 IP 与 `jsn1024.cn` 的首页和 `/api/health` 均返回 HTTP 200。
- 本次发布修正暗色主题按钮默认/hover 对比度、Agent/MCP/审批/随身 AI 操作按钮前景色，以及首页 Agent 模块卡片和账本摘要卡文字对比度。浏览器视觉交互仍按前端手工检查清单由用户验收。

### 2026-10-01 WorkBuddy MCP 2025-11-25 协议兼容热修复

- 应用提交：`1a827a8`，发布目录：`/home/ubuntu/salary-tracker/releases/1a827a8`；仅重建并切换 `salary-backend:1a827a8`，前端继续运行 `salary-frontend:12299cf`，MySQL 容器和数据卷未重建。
- 发布前完成逻辑备份 `backups/salary-before-1a827a8-20261001-233212.sql.gz` 并通过 `gzip -t`；旧后端镜像保留为 `salary-backend:pre-1a827a8`，Compose 文件保留为 `docker-compose.prod.yml.bak.1a827a8`。
- 根因是应用路由层只接受 `2025-06-18`，而 WorkBuddy 5.6.2 发送 `MCP-Protocol-Version: 2025-11-25`；现已与 MCP SDK 2.0.1 对齐接受 `2024-11-05`、`2025-03-26`、`2025-06-18`、`2025-11-25`。
- 切换后 `/api/health` 返回 200；云端内网和 `http://jsn1024.cn/mcp` 在带 `2025-11-25` 请求头但无凭据时均返回预期 401，而不是 400。PAT 需重新创建，OAuth 远程正式接入仍需 HTTPS。

### 2026-09-23 Agent 受控写入与峰谷计价生产发布记录

- 应用提交：`fd08695`，发布目录：`/home/ubuntu/salary-tracker/releases/fd08695`；后端和前端均在服务器上从提交归档构建为 `amd64` 镜像 `salary-backend:fd08695` 与 `salary-frontend:fd08695`。
- 发布前完成逻辑备份：`backups/salary-before-fd08695-20260923-175716.sql.gz`，使用 `mysqldump --no-tablespaces --single-transaction` 并通过 `gzip -t` 校验；旧镜像保留为 `salary-backend:pre-fd08695` 和 `salary-frontend:pre-fd08695`。
- 生产环境原有 `DEEPSEEK_API_KEY` 保持不变；为 V18 用户模型凭据加密功能在服务器本地生成并写入了 `AI_CREDENTIAL_KEY`，密钥值未输出、未上传且未进入 Git。
- 仅执行 `up -d --no-deps --force-recreate backend frontend`，MySQL 容器和数据卷未重建。Flyway 从 v14 连续成功应用 v15、v16、v17、v18、v19，当前 schema 为 v19。
- 首次切换后的健康检查脚本因字符串匹配条件过严，在接口已经持续返回 HTTP 200 时产生误判并触发旧镜像回滚；确认 Flyway 已到 v19 后立即重新切换 `fd08695`，改用 HTTP 状态码和 JSON 解析验收，第 6 次探测恢复健康。最终运行容器的镜像 ID 与 `fd08695` 标签完全一致。
- 发布前后核心数据数量一致：`app_user=3`、`work_record=42`、`ledger_book=5`、`ledger_transaction=16460`；发布后已有 `agent_session=5`，新建 `agent_turn` 初始为空。
- 内网和公网首页、`GET /api/health`、`/v3/api-docs` 均返回 HTTP 200；未认证访问 Agent 会话、模型配置、工具列表、账本和工时设置接口均返回 HTTP 401。线上 OpenAPI 已包含 action 查询、补参、批准、拒绝和提交接口。
- 后端精确错误日志扫描未发现 `ERROR`、启动失败或 Flyway 失败；公网桌面浏览器烟测正常，登录页成功加载本次前端资源，未捕获 4xx/5xx 请求。

### 2026-09-27 Agent 账本写入增强生产发布记录

- 应用提交：`d6ef378`，发布目录：`/home/ubuntu/salary-tracker/releases/d6ef378`；后端和前端均在服务器从提交归档构建为 `amd64` 镜像 `salary-backend:d6ef378` 与 `salary-frontend:d6ef378`。
- 发布前完成逻辑备份 `backups/salary-before-d6ef378-20260927-153651.sql.gz`，使用 `mysqldump --no-tablespaces --single-transaction` 并通过 `gzip -t` 校验；旧应用镜像保留为 `salary-backend:pre-d6ef378` 和 `salary-frontend:pre-d6ef378`。
- 发布前已通过后端 Maven 全量测试、真实 MySQL/Testcontainers 集成测试、前端生产构建和同步引擎 8/8 测试。生产仅执行 `up -d --no-deps --force-recreate backend frontend`，MySQL 容器和数据卷未重建。
- Flyway 从 v19 成功应用 `V20__worktime_lunch_snapshot.sql` 至 v20；发布前后核心数据数量一致：`app_user=3`、`work_record=43`、`ledger_book=5`、`ledger_transaction=16469`。
- 健康检查在第 7 次探测成功，后端日志确认 `Started SalaryTrackerApplication`；启动窗口内出现约 10 秒短暂 502，恢复后未再发现 Nginx 5xx、后端 `ERROR`、Flyway 失败或应用启动失败。
- 内网、服务器 IP 和 `jsn1024.cn` 的首页与 `/api/health` 均返回 HTTP 200，公网 `/v3/api-docs` 返回 200，未认证访问 `/api/v1/agent/sessions` 返回预期 HTTP 401；线上 OpenAPI 包含 77 个路径和 167 个 schema。
- 本次发布包含 Agent 账本完整操作卡片、默认值修正、流水与工时修改/删除受控链路、流式滚动稳定性、两小时 access token、午休变更后的历史工时重算、中文评测安全基线和记账实体消歧。回滚应用时恢复 `docker-compose.prod.yml.bak.d6ef378` 并重建 backend/frontend；数据库备份保留用于迁移异常恢复核验。

### 2026-09-27 Agent 工具协议兼容热修复生产发布记录

- 后端提交：`aad8833`，发布目录：`/home/ubuntu/salary-tracker/releases/aad8833`；仅构建并切换 `amd64` 镜像 `salary-backend:aad8833`，前端继续运行 `salary-frontend:d6ef378`，MySQL 容器和数据卷未重建。
- 发布前完成逻辑备份 `backups/salary-before-aad8833-20260927-160231.sql.gz`，使用 `mysqldump --no-tablespaces --single-transaction` 并通过 `gzip -t` 校验；旧后端镜像保留为 `salary-backend:pre-aad8833`，Compose 配置备份为 `docker-compose.prod.yml.bak.aad8833`。
- Flyway 成功校验 22 条迁移，schema 保持 v20 且无需执行新迁移；后端在第 6 次探测恢复健康，启动日志确认 `Started SalaryTrackerApplication`，近 10 分钟未发现 `ERROR`、应用启动失败或 Flyway 失败。
- 服务器内网、服务器 IP 和 `jsn1024.cn` 的 HTTP `/api/health` 均返回 200，公网 `/v3/api-docs` 返回 200，未认证访问 `/api/v1/agent/sessions` 返回预期 401。当前 Compose 只对外暴露 80 端口，未配置 443 HTTPS 入口。
- 本次热修复兼容 DeepSeek 偶发返回的全角双竖线、标签名前空格和关闭标签反斜杠 DSML 变体；普通响应会恢复结构化工具调用，SSE 会过滤协议片段，避免原始工具调用标记显示在聊天消息中。

### 2026-09-27 Agent 工具调用上限调整生产发布记录

- 后端提交：`06acaad`，发布目录：`/home/ubuntu/salary-tracker/releases/06acaad`；仅构建并切换 `amd64` 镜像 `salary-backend:06acaad`，前端继续运行 `salary-frontend:d6ef378`，MySQL 容器和数据卷未重建。
- 发布前完成逻辑备份 `backups/salary-before-06acaad-20260927-161625.sql.gz`，使用 `mysqldump --no-tablespaces --single-transaction` 并通过 `gzip -t` 校验；旧后端镜像保留为 `salary-backend:pre-06acaad`，Compose 配置备份为 `docker-compose.prod.yml.bak.06acaad`。
- Flyway 成功校验 22 条迁移，schema 保持 v20 且无需执行新迁移；后端在第 6 次探测恢复健康，启动日志确认 `Started SalaryTrackerApplication`，近 10 分钟未发现 `ERROR`、应用启动失败或 Flyway 失败。
- 服务器 IP 和 `jsn1024.cn` 的 HTTP `/api/health` 均返回 200，公网 `/v3/api-docs` 返回 200，未认证访问 `/api/v1/agent/sessions` 返回预期 401。
- 本次发布将单轮 Agent 工具调用上限从 4 次提升到 50 次，普通与 SSE 编排使用同一限制；第 51 次调用不会进入领域工具，随后关闭模型工具目录并进入总结轮，既有权限、Schema 和受控写入边界保持不变。

### 2026-09-27 Thinking Mode 多轮工具调用修复生产发布记录

- 后端提交：`fdc3d4d`，发布目录：`/home/ubuntu/salary-tracker/releases/fdc3d4d`；仅构建并切换 `amd64` 镜像 `salary-backend:fdc3d4d`，前端继续运行 `salary-frontend:d6ef378`，MySQL 容器和数据卷未重建。
- 发布前完成逻辑备份 `backups/salary-before-fdc3d4d-20260927-162254.sql.gz`，使用 `mysqldump --no-tablespaces --single-transaction` 并通过 `gzip -t` 校验；旧后端镜像保留为 `salary-backend:pre-fdc3d4d`，Compose 配置备份为 `docker-compose.prod.yml.bak.fdc3d4d`。
- Flyway 成功校验 22 条迁移，schema 保持 v20 且无需执行新迁移；后端在第 6 次探测恢复健康，启动日志确认 `Started SalaryTrackerApplication`，近 10 分钟未发现 `ERROR`、应用启动失败或 Flyway 失败。
- 服务器 IP 和 `jsn1024.cn` 的 HTTP `/api/health` 均返回 200，公网 `/v3/api-docs` 返回 200，未认证访问 `/api/v1/agent/sessions` 返回预期 401。
- 本次修复解析普通与 SSE 响应中的 `reasoning_content`，并在同一 Agent turn 的后续 assistant 消息中原样回传给思考模型，解决 DeepSeek thinking mode 在第二轮工具调用时报错的问题；思考内容不进入页面正文或长期会话历史。

### 2026-09-23 本地 Agent SSE 增量说明

- 本地后端启动会由 Flyway 从 v14 升级至 v15，新增 `agent_turn`、会话归档字段和消息元数据；不得改写或忽略已应用迁移。
- 本轮只刷新本地开发服务，不执行生产部署。升级后应确认日志显示 schema 为 v15，并检查 `/api/v1/agent/sessions` 与流式 turn 接口可用。
- SSE 客户端断开不会终止后台只读 turn；客户端通过 `GET /api/v1/agent/turns/{turnId}` 查询最终状态。若 SSE 在收到首个事件前不可用，首页才降级到普通 `/api/v1/ai/chat`。
- 回滚应用代码前必须确认旧版本是否能容忍 v15 新增表和列；迁移本身只增加结构，不删除现有会话、工时或账本数据。

- 健康检查：`GET /api/health`，成功响应包含 `{"ok": true}`。
- 后端端口由 `PORT` 控制，默认 `8080`；Compose 内部由 Nginx 代理，无需直接暴露。
- 数据库连接由 `DB_URL`、`DB_USER`、`DB_PASSWORD` 控制。
- 除认证、健康检查和节假日接口外，API 使用 JWT Bearer access token；refresh token 由 HttpOnly Cookie 管理。
- 生产环境必须设置高强度 `JWT_SECRET`，HTTPS 下启用 `COOKIE_SECURE=true`。

生产环境请使用高强度数据库密码和管理员初始密码，不要把 `deploy/.env` 提交到版本库。

## 2026-10-13 任务批量操作与手动排序生产发布

- 应用提交：`2fc62c0`，服务器发布归档 SHA-256 为 `05357a7e2245bac17dd1c409d07080b7ebe5d565d6ab1cd1f49ece421023c835`；构建并切换 amd64 镜像 `salary-backend:2fc62c0` 与 `salary-frontend:2fc62c0`。
- 发布前完成 `backups/salary-before-2fc62c0-20261013-082341.sql.gz`，非空且 `gzip -t` 通过；旧镜像保留为 `salary-backend:pre-2fc62c0` 和 `salary-frontend:pre-2fc62c0`。MySQL 容器和数据卷未重建。
- 仅执行 `up -d --no-deps --force-recreate backend frontend`。线上 `GET /api/health`、首页和 `/v3/api-docs` 返回 200，未认证任务接口返回 401；OpenAPI 含批量接口和排序接口。
- Flyway 保持 V38（`task groups activity`）；核心数据检查为 `app_user=3`、`task=0`、`task_list=1`、`ledger_transaction=16583`。后端日志确认 `Started SalaryTrackerApplication`，近 10 分钟未发现 ERROR、应用启动失败或 Flyway 失败。
- 本轮包含最多 200 项的批量完成/删除/移动/改期/标签/优先级/提醒、revision 全量预校验、清单内手动排序和置顶替代入口。页面视觉和移动端交互仍待按手工检查清单验收。

## HTTP/IP 部署排障记录

本次移动端“服务器拒绝服务”实际不是 80 端口不可达，而是旧生产 Compose 将 `COOKIE_SECURE` 固定为 `true`。站点通过 `http://服务器IP` 访问时，移动端会忽略带 `Secure` 属性的 refresh cookie，日志表现为 `/api/v1/auth/refresh` 连续返回 `401`，刷新后看起来像服务不可用。

排查顺序：

```bash
sudo docker compose -f docker-compose.prod.yml ps
curl -i http://127.0.0.1/api/health
sudo docker logs --tail 100 salary-frontend
sudo docker logs --tail 100 salary-backend
```

HTTP/IP 部署时确认 `deploy/.env` 没有覆盖为 `COOKIE_SECURE=true`，并重新创建后端容器使环境变量生效：

```bash
sudo docker compose --env-file .env -f docker-compose.prod.yml up -d --no-deps backend frontend
```

若切换到 HTTPS，再设置 `COOKIE_SECURE=true` 并确保反代传递 HTTPS；不要在明文 HTTP 站点启用该选项。
## 2026-10-08 操作卡片恢复修复

本轮无数据库迁移、无 OpenAPI 契约变化。普通请求开始保存完整响应，已有 SSE turn 数据可用于历史卡片恢复；完全缺失结构化操作数据的旧消息不做猜测回填。

本地验证：AgentConversationIntegrationTest、ArchitectureBoundaryTest、AgentOrchestratorTest、AgentEvaluationContractTest 定向共 25 项通过，包含独立 Testcontainers MySQL；前端卡片恢复单测、类型检查与生产构建通过。本地打包后重启 salary-backend，更新 frontend/dist 并启动 Vite 5173；服务刷新结果以本轮交付说明为准。未推送或部署云端，前端操作待按手工清单验收。

本轮刷新结果：后端打包及容器重启成功，`http://127.0.0.1:8080/api/health` 返回 `{"ok":true}`；Vite `5173` 与本地 Nginx `80` 首页均返回 HTTP 200。

## HTTPS（2026-11-26）

- 证书：`sudo certbot certonly --standalone -d jsn1024.cn`，产物在 `/etc/letsencrypt/live/jsn1024.cn/`，
  已改为 **webroot** 续期（`/var/www/certbot`，由 80 端口的 `/.well-known/acme-challenge/` 提供），
  续期后 `renew_hook` 自动 `docker exec salary-frontend nginx -s reload`。
- nginx 拆成两个 server：80 只做 ACME 与 `301 https://jsn1024.cn$request_uri`（**固定域名**，
  跳到 IP 会证书不匹配）；443 承载业务。location 抽到 `deploy/nginx-locations.conf`，两处共用。
- compose：frontend 映射 `443:443`，并挂载 `nginx.conf`、`nginx-locations.conf`、
  `/etc/letsencrypt`（只读）、`/var/www/certbot`。
- `.env`：`APP_PUBLIC_BASE_URL=https://jsn1024.cn`、`APP_PUBLIC_URL=https://jsn1024.cn`、`COOKIE_SECURE=true`。
- 排错要点：`proxy_pass` 写死 upstream 主机名时 nginx 在**启动期**解析，容器不在就会 `emerg` 退出并让整站 502；
  需要用 `resolver 127.0.0.11` + 变量写法。

## ntfy 推送服务

### WebSocket 必须透传 Upgrade（2026-11-27）

安卓 App 与部分桌面客户端走 `/{topic}/ws`（WebSocket），SSE 只用于浏览器。
nginx 里写 `proxy_set_header Connection '';`（原本为 SSE 关 keep-alive 而写）会把客户端的
`Connection: Upgrade` 清掉，ntfy 收到不带升级头的 `/ws` 直接返回 **400**，
表现就是 App 里订阅项一直转圈、一个通知也收不到。

正确写法（`map` 放 http 级，即 `nginx.conf` 顶部、server 之外）：

```nginx
map $http_upgrade $connection_upgrade { default upgrade; '' ''; }

location / {
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection $connection_upgrade;
    proxy_buffering off;
    proxy_read_timeout 3600s;
}
```

验证：`curl -i --http1.1 -H "Connection: Upgrade" -H "Upgrade: websocket" -H "Sec-WebSocket-Version: 13" -H "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==" https://ntfy.jsn1024.cn/<topic>/ws`
应返回 **101 Switching Protocols**。注意必须带 `--http1.1`，HTTP/2 不支持普通升级握手（会 400）。


- 容器 `salary-ntfy`（`binwiederhier/ntfy`），仅在 `salary-net` 内监听 80，对外由 nginx 反代。
- **ntfy 不支持子路径部署**（`base-url` 带路径会直接拒绝启动），必须用独立子域名：
  `NTFY_BASE_URL=https://ntfy.jsn1024.cn`，已加 DNS A 记录（`ntfy` → 212.64.29.21），
  并把该域名并入同一张证书（`certbot certonly --webroot -w /var/www/certbot -d jsn1024.cn -d ntfy.jsn1024.cn --expand`，
  当前 SAN：`jsn1024.cn, ntfy.jsn1024.cn`）。nginx 里是独立的 443 server 块，反代到 `salary-ntfy:80`。
- 发布用 JSON：`POST /`，body 带 `topic`，`Content-Type: application/json`。
  `POST /{topic}` 只吃纯文本，塞 JSON 会被原样当正文。

## CalDAV（Radicale，2026-11-26）

- 容器 `salary-radicale`（`tomsquest/docker-radicale:3.3.0.0`），仅 `salary-net` 内监听 5232。
  配置挂载 `./radicale/config`、账号 `./radicale/users`（**含密码，不进仓库**）、数据卷 `radicale-data`。
- 客户端地址 `https://jsn1024.cn/dav/`，账号 `workboard`。集合路径 `/workboard/workboard/`。
- nginx：`/dav/` 保留前缀由 `X-Script-Name` 告知，但 Radicale **不 strip PATH_INFO**，
  必须 `rewrite ^/dav/(.*)$ /$1 break`；且 `set $radicale` 要写在 rewrite **之前**，
  否则 break 终止 rewrite 阶段、变量为空 → `500 invalid URL prefix`。
- 加 `/.well-known/caldav` 301 到 `/dav/`，iOS 加账户时靠它发现。
- `[rights] type = authenticated`（不是 owner_only）：单用户场景根路径也要 PROPFIND 出
  `current-user-principal`，owner_only 会 403 让 iOS 直接失败。
- 镜像未带 passlib/bcrypt/htpasswd，`sha512_crypt`/`bcrypt` 都不可用，只能用 `plain`
  （20 位随机密码 + 全程 HTTPS + 文件 644）。
- 同步：任务 -7~+60 天、倒数日 -7~+365 天，一个实体一个 `.ics`（UID 稳定），
  指纹没变不 PUT。**iCal 的 DTEND 是不含的次日**（与飞书闭区间相反），
  单日全天事件要写 `DTSTART=D`、`DTEND=D+1`。

### CalDAV 双向同步（2026-11-26）

- 回写范围：**标题与日期**（DTSTART/DTEND）。完成状态、优先级、清单归属仍以网站为准。
- 流程：先 pull 后 push。pull 用 `PROPFIND Depth:1` 取 `getetag`，只对 etag 变化的事件回读 ICS；
  解析后逐字段比对，确实不同才 `TaskService.update`（走 oplog，前端能立刻收到增量）。
- **etag 是幂等键**：PUT 成功后记录响应头 etag；回写成功后也记录远端 etag。
  失败时**不更新** etag，否则该事件会被永久跳过。
- `TaskService.update` 要求 `If-Match`（即当前 revision），传 null 会直接抛「If-Match 必填」。
- 语义提醒：iCal 的 DTEND 是**不含的次日**，读回时减一天；只改 DTSTART 而 DTEND 不变时，
  due 不会跟着移动，这是对的。
- 账号密码改动必须同步两处：`~/salary-tracker/radicale/users` 与 `.env` 的 `CALDAV_PASSWORD`，
  否则同步会全线 401（表现为「上次同步失败 N 条」）。

### 每日记录事件（day-*.ics）

- 一天一条全天日程，`UID = day-<yyyy-MM-dd>@workboard`，`SUMMARY = MM-DD 记录`，
  `DESCRIPTION` 分三段：工时（区间 + 净时长 + 加班）、专注（按任务/习惯聚合）、流水（最多 10 笔 + 合计）。
- 只导出**有数据**的日期，窗口为回看 14 天 + 明天；`TRANSP:TRANSPARENT`，不占时间轴。
- 这类事件只读：`pull()` 里对 `day-` 前缀直接跳过，客户端改了也不会回写。
- 实现注意：**不要用 `jdbc.query(sql, lambda, args)` 收集副作用**。第一版写成带 `return null` 的 lambda，
  编译通过、SQL 也有数据，但 map 全是空的（重载在 RowMapper / RowCallbackHandler 之间选了不执行的那个）。
  改用 `jdbc.queryForList(sql, args)` 遍历 Map 之后一次就对了。
