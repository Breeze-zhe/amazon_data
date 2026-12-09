# Amazon Data

Amazon 运营数据分析平台。本项目是 Flask 版 `amazon_data_view` 的 Java / Vue 重构版本：页面与业务逻辑均在此实现（日数据跟进只做只读展示，不含其爬虫与定时任务），并补上了登录、按角色的权限控制与用户管理。

## 已实现页面

| 页面 | 说明 |
| --- | --- |
| 登录 | 深色科技感登录页：网格背景 + 光晕 + 漂浮粒子 + 数据可视化（柱状图/趋势线动画），左侧品牌介绍、右侧玻璃拟态登录卡片 |
| 数据概览 | 基本信息、待办、库存三组指标卡，点击可带筛选跳转到列表；不含日数据风险与关注 |
| 基本信息 | `amazon_data` 分页、搜索、运营筛选、指标筛选、状态标签渲染、详情、局部编辑、Excel 同步 |
| 待办事项 | 列表（按完成状态/重要程度/截止日期排序）、新增、完成 |
| 日数据跟进 | `asin_day_data` 按日期展示 BSR/价格/星级/评论/库存/Buy Box/跟卖，与上一条有数据的记录对比自动打标签；详情含近 7 天趋势（只读，不含任何拉取逻辑） |
| 库存跟进 | 最新备货日期的库存列表、指标筛选、SKU 历史、Excel 导入 |
| 订单列表 | 近 30 天订单视图（含操作日志标记）、单商品趋势柱状图、xlsx 导入 |
| 商品操作日志 | 分页、类型筛选、搜索、新增、编辑 |
| 基础设置 | 标签组、标签的查询/新增/编辑/停用（逻辑删除） |
| 用户管理 | 账号分页、新增、编辑（含重置密码）、角色分配、停用；仅管理员可见 |
| 广告活动 / 操作日志 | 旧系统即为占位页，保留「敬请期待」 |
| 商品列表 | 脚手架自带的示例模块（`amz_product`），与旧系统无关，保留用于跑通接口 |

**已排除**：日数据的**拉取**（`/api/amazon-day-data/*`、`day_crawler`、定时爬取、登录态续期、补偿重拉等）。日数据跟进页面只做只读展示，`asin_day_data` 由外部采集任务写入。

### 登录页

<img src="docs/login-desktop.png" alt="登录页" width="820" />

窄屏（≤960px）自动隐藏左侧可视化面板，登录卡片居中：

<img src="docs/login-narrow.png" alt="窄屏登录页" width="420" />

### 日数据跟进

<img src="docs/day-data-admin.png" alt="日数据跟进" width="820" />

点「查看详情」可看该商品近 7 天趋势（价格/BSR/评论/星级，分别挂在左右两条数值轴上）：

<img src="docs/day-data-trend.png" alt="日数据趋势" width="820" />

## 技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Spring Boot 3.3.5 · Java 21 · MyBatis-Plus 3.5.7 · MySQL 8 · Apache POI（Excel）· springdoc-openapi |
| 鉴权 | HMAC-SHA256 签名令牌（无状态）+ 登录拦截器 + `@RequirePermission` 注解 |
| 前端 | Vue 3 · TypeScript · Vite · Element Plus · Pinia · Vue Router · Axios |

## 目录结构

```
amazon_data/
├── backend/
│   ├── pom.xml
│   ├── settings.xml                       本机 Maven 镜像配置
│   └── src/main/
│       ├── java/com/amazondata/
│       │   ├── common/                    Result / PageResult / BizException / 异常出口 / 行序列化 / 动态列写入
│       │   ├── config/                    MyBatis-Plus 分页、CORS、鉴权拦截器注册、业务与令牌配置
│       │   ├── auth/                      登录、令牌、权限点、拦截器、当前用户
│       │   ├── user/                      用户管理（账号、角色分配）
│       │   ├── basic/                     基本信息（列表、状态标签、编辑、Excel 同步）
│       │   ├── settings/                  标签组与标签
│       │   ├── stock/                     库存跟进
│       │   ├── todo/                      待办事项
│       │   ├── daydata/                   日数据跟进（只读展示 + 对比打标签）
│       │   ├── order/                     订单列表与订单导入
│       │   ├── oplog/                     商品操作日志
│       │   └── product/                   商品列表示例模块
│       └── resources/
│           ├── application.yml
│           └── mapper/                    MyBatis XML（复杂查询）
├── frontend/
│   └── src/{api,router,stores,types,utils,views,...}
└── db/schema.sql                          建库建表 + 标签/角色/管理员种子数据
```

## 数据库

默认连接 `amazon` 库（旧系统数据所在）。`db/schema.sql` 可重复执行，用于新环境初始化：

```bash
mysql -u root -p < db/schema.sql
```

脚本会创建 10 张业务表与 1 张示例表：

| 表 | 用途 |
| --- | --- |
| `amazon_data` | 产品链接主表（基本信息） |
| `amz_tag_group` / `amz_tag` | 标签组 / 标签（`amz_tag.operation` 记录所属运营） |
| `stock_data` | 备货跟进 |
| `asin_day_data` | 链接每天数据（日数据跟进的数据源，由外部采集任务写入） |
| `todo_list` | 待办事项 |
| `amz_order_asin_day` | 订单（按账号 + ASIN+国家 + 下单日唯一） |
| `amz_product_operation_log` | 商品操作记录 |
| `amz_user` | 登录用户（密码为 SHA-256 十六进制） |
| `amz_role` | 角色 |
| `amz_user_role` | 用户与角色关联 |
| `amz_product` | 商品列表示例模块 |

> 所有业务表统一使用 `utf8mb4_unicode_ci`，避免与 `amazon_data` 关联查询时出现 collation 冲突。

### 既有库升级

如果库是旧的（`amz_tag` 还没有 `operation` 列），执行一次迁移脚本即可，脚本可重复执行：

```bash
mysql -u root -p amazon < db/migrations/20261209_tag_operation.sql
```

## 快速启动

### 1. 后端

```bash
cd backend
mvn -s settings.xml spring-boot:run
```

- 服务地址：http://localhost:8080
- 接口文档：http://localhost:8080/swagger-ui.html（Swagger 端点不在 `/api/**` 下，可匿名访问）
- 数据库密码写在本机 `application-local.yml`（已 gitignore），其他环境用 `DB_PASSWORD`。

### 2. 前端

```bash
cd frontend
npm install
npm run dev
```

打开 http://localhost:5173 ，`/api` 由 Vite 代理到 8080。

也可以用根目录的 `start.bat` 一键启动（会打开数据概览页，未登录时自动跳登录），`stop.bat` 停止。

### 3. 初始账号

新环境执行 `schema.sql` 后会写入一个管理员账号：

| 账号 | 密码 | 角色 |
| --- | --- | --- |
| `admin` | `admin123` | 管理员 |

**首次登录后请在「基础设置 → 用户管理」里重置密码。** 既有库不会被脚本覆盖；若忘记密码，可执行：

```sql
UPDATE amz_user SET password = SHA2('新密码', 256) WHERE username = 'admin';
```

## 权限模型

登录与权限完全基于 `amz_user` / `amz_role` / `amz_user_role` 三张表：用户的启用状态、角色变更每次请求都会实时读取，停用账号或调整角色后下一次请求立即生效。

| 角色 | 浏览只读 | 业务数据写入 | 标签组 | 标签 | 用户管理 |
| --- | :---: | :---: | :---: | :---: | :---: |
| 管理员 | ✅ | ✅ | ✅ | ✅（全部标签） | ✅ |
| 运营 | ✅ | ✅ | ❌ | ✅（新增、只能改/停用自己建的） | ❌ |
| 只读 | ✅ | ❌ | ❌ | ❌ | ❌ |

权限点与角色名的映射在代码里维护（`com.amazondata.auth.Permissions`），便于后续扩展：

| 权限点 | 覆盖操作 |
| --- | --- |
| `business:write` | 基本信息编辑与 Excel 同步、待办新增/完成、库存导入、订单导入、商品操作日志、商品示例模块写入 |
| `settings:read` | 标签组下拉（运营建标签时需要选组） |
| `settings:write` | 标签组的新增、编辑、停用 |
| `tag:write` | 标签的新增、编辑、停用 |
| `user:manage` | 用户管理全部接口 |

### 标签归属

`amz_tag` 增加 `operation` 列（所属运营）：

- **新增标签时**：运营账号自动把本人 `username` 写进 `operation`；管理员与只读账号写空。
- **空值 = 全局标签**，所有账号都能看到；运营只能编辑/停用 `operation` 等于自己用户名的标签，尝试改全局或他人的标签返回 `code=403`。
- **查询可见性**：运营看到的标签列表 = 全部全局标签 + 自己的标签；管理员看到全部。
- 标签下拉（基本信息四个状态标签组、商品操作日志的类型选项）同样按此范围过滤。

### 数据权限（按运营隔离）

除功能权限外，查询还受数据范围限制：

| 角色 | 数据范围 |
| --- | --- |
| 管理员 | 全部数据 |
| 运营 | `amazon_data.operation` 为空（全局）+ 等于其登录用户名（`amz_user.username`）的数据 |
| 只读 | 全部数据（只读） |

- **运营账号的用户名必须与 `operation` 字段一致**（例如运营「未央」的账号用户名就是「未央」，用户名允许中文，2-64 位）。
- 覆盖范围：基本信息列表与汇总、库存列表与汇总、订单列表、商品操作日志、运营筛选项、商品下拉选项、概览卡片（含日数据的风险项/关注项）、日数据列表与汇总、日数据趋势、单商品订单趋势、库存 SKU 历史。
- 跨范围访问会被拒绝：编辑他人产品、查看他人产品的订单趋势均返回 `code=403`；库存历史按 SKU 查询会返回空结果。
- 登录与 `/me` 响应里的 `data_scope` 会告诉前端当前是否受限（`{"restricted": true, "operation": "未央", "roles": ["运营"]}`），页面顶部与列表工具栏据此显示「数据范围：未央」。
- 说明：基本信息 Excel 同步、库存导入、订单导入属于全量写入操作，仍按 `business:write` 控制，不受数据范围影响。

安全约束：

- 不能停用当前登录账号；
- 修改角色或停用账号时，至少保留一个启用的管理员；
- 用户名唯一，密码长度 6-64 位，停用为逻辑删除（`status=0`）；
- 令牌默认 12 小时过期，签名密钥必须通过 `AUTH_SECRET` 覆盖（默认值仅供开发）。

> 注意：密码哈希沿用 `amz_user.password` 的旧约定（无盐 SHA-256），强度弱于 BCrypt/Argon2。若后续可改表结构，建议迁移到带盐强哈希。

## 接口约定

统一响应体，HTTP 状态恒为 200，业务结果看 `code`（0 成功，400 参数错误，401 未登录/登录失效，403 无权限，404 不存在，409 冲突，500 服务器错误）：

```json
{ "code": 0, "message": "ok", "data": { "rows": [], "total": 0, "page": 1, "page_size": 50, "total_pages": 1 } }
```

行数据沿用数据库列名（snake_case），日期序列化为 `YYYY-MM-DD`，空值输出空串，便于前端直接渲染。

除 `POST /api/auth/login` 外，所有 `/api/**` 都需要请求头：

```
Authorization: Bearer <token>
```

### 接口清单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/login` | 登录，返回令牌、过期时间、用户信息与数据范围 |
| GET | `/api/auth/me` | 当前登录用户（角色、权限点、数据范围） |
| POST | `/api/auth/logout` | 退出（令牌无状态，前端丢弃即可） |
| GET | `/api/users` | 用户分页（`search`） |
| POST | `/api/users` | 新增用户（用户名、密码、角色、状态） |
| PATCH | `/api/users/{id}` | 编辑用户 / 重置密码 |
| DELETE | `/api/users/{id}` | 停用用户 |
| GET | `/api/roles` | 角色列表 |
| GET | `/api/basic-info` | 基本信息分页（`search`、`operation`、`metric`） |
| GET | `/api/basic-info/status-tags` | 四组状态标签 |
| GET | `/api/basic-info/operations` | 运营选项 |
| PATCH | `/api/basic-info/{id}` | 基本信息局部更新 |
| POST | `/api/basic-info/refresh` | 从 Excel 同步基本信息 |
| GET/POST/PATCH/DELETE | `/api/settings/tag-groups[/{id}]` | 标签组 |
| GET/POST/PATCH/DELETE | `/api/settings/tags[/{id}]` | 标签 |
| GET | `/api/day-data` | 日数据分页（`date` 缺省时取库里最新一天，`metric` 支持 all/risk/attention/price_changed/rank_up/star_down/reviews_down/missing） |
| GET | `/api/day-data/trend` | 单商品近 7 天趋势（`data_id`、`end_date`） |
| GET | `/api/stock-data` | 最新日期库存分页 |
| GET | `/api/stock-data/history` | 按 `seller_sku` 查历史 |
| POST | `/api/stock-data/import` | 库存 Excel 导入 |
| GET/POST | `/api/todo-list` | 待办列表 / 新增 |
| PATCH | `/api/todo-list/{id}/complete` | 完成待办 |
| GET | `/api/order-data` | 订单 30 天视图 |
| GET | `/api/order-data/filters` | 运营 / 站点筛选项 |
| GET | `/api/order-data/history` | 单商品订单趋势 |
| POST | `/api/order-data/import` | 订单 xlsx 导入 |
| GET | `/api/product-operation-logs` | 操作日志分页 |
| GET | `/api/product-operation-logs/options` | 表单选项 |
| POST/PATCH | `/api/product-operation-logs[/{id}]` | 新增 / 编辑 |

## 关键业务规则

**基本信息**

- 只展示 `status = 1` 的记录；搜索覆盖名称、ASIN、SKU、国家、小组、备注、链接、标题、五点、A+、活动、库存备注以及四个状态标签名称。
- 指标：`senior_a_missing`（A+ 为「无」）、`deal_active`（活动为「是/开启/已开启」）、`title_unmodified`（标题为「未修改」）。
- 编辑字段有白名单与长度限制；状态标签必须属于对应标签组，且标签与标签组均为启用状态（保持原值时例外）。

**基本信息 Excel 同步**

1. 读取配置路径的首个工作表，按「ASIN + 国家简称」去重（简称取最后一位作为国家代码）；
2. 新键插入，已有键只覆盖 Excel 中有值的字段，并生成商品链接；
3. Excel 中消失的旧记录置 `status=0` 并写入 `obsolete_date`；重新出现的记录恢复 `status=1` 并清空 `obsolete_date`。

**库存导入**：按 `seller_sku` 关联 `amazon_data`，只接受启用商品；导入日期取当天；空行、缺少 SKU、未匹配 SKU 分别计数。

**日数据与标签**

日数据跟进页读 `asin_day_data`，按「选中日期」列出每个启用商品当天的记录，并与**上一条有数据的记录**对比得出标签：

| 标签 | 判定 | 分组 |
| --- | --- | --- |
| 价格变化 | 当天与前次都有 Buy Box，且价格数值不同 | 风险 |
| 购物车无 | 当天 `buy_box = 0` | 风险 |
| 排名上升 | 两次 BSR 都解析成功，且当天更大 | 关注 |
| 星级下降 | 两次星级都解析成功，且当天更低 | 关注 |
| 评论下降 | 两次评论数都解析成功，且当天更少 | 关注 |
| 缺失数据 | `buy_box` 非法，或 BSR/评论/星级（有购物车时还有价格）为空 | 关注 |

- **对比基准**：取该商品在选中日期之前、最近一条存在记录的那一天。中间缺数据的日子会自动跳到更早的一天（例如库里没有 12-06，12-07 就与 12-04 对比），因此不会因为漏采而整天空白。若该商品没有更早的记录，则不打任何对比标签。
- **汇总口径**：风险项 = 命中任一风险标签；关注项 = 命中关注标签且**未**命中风险标签（风险优先，不重复计数）。
- **价格解析**：兼容 `$20.99`、`1,234.5`、`1.234,5` 写法；没有购物车时价格列展示为空，避免误导。
- 页面为纯只读：没有拉取、补偿、定时任务等入口，`asin_day_data` 由外部采集任务写入。

**订单导入**：校验表头、必填列、ASIN+站点 / ASIN+国家 一致性、数值范围与金额两位小数；按「账号 + ASIN+国家 + 下单日」合并，多状态记为 `Mixed`；以命名锁串行化，只替换文件覆盖到的（账号 + 下单日）范围。

**待办排序**：未完成在前，同组按重要程度降序，含截止日期的优先并按日期升序，最后按 ID 倒序。

## 配置项

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://localhost:3306/amazon?...` | 数据库地址；切测试库时改这里 |
| `DB_USER` | `root` | 数据库账号 |
| `DB_PASSWORD` | 空 | 数据库密码（本机用 `application-local.yml`） |
| `AMAZON_EXCEL_PATH` | 桌面「运营链接-模板（全）.xlsx」 | 基本信息同步源文件 |
| `AUTH_SECRET` | 开发用默认串 | 令牌签名密钥，**生产必须覆盖** |
| `AUTH_TTL_HOURS` | `12` | 令牌有效期（小时） |
| `VITE_PROXY_TARGET` | `http://localhost:8080` | 前端开发代理目标 |
| `VITE_DEV_PORT` | `5173` | 前端开发端口 |
| `app.cors.allowed-origins` | `http://localhost:5173` | 跨域白名单（生产环境需收敛） |

## 构建发布

```bash
cd backend && mvn -s settings.xml -DskipTests package   # target/amazon-data-backend-1.0.0.jar
cd frontend && npm run build                            # dist/
```

前端产物交给 Nginx，把 `/api` 反向代理到后端 8080 即可。

## 与旧系统的差异

- 传输层由「HTTP 状态 + `success` 字段」改为统一 `Result` 包装，前端只判断 `code`；
- 页面用 Element Plus 重写，表格、筛选、弹窗、分页的交互与字段与旧版保持一致；
- 新增登录页、令牌鉴权、按角色隐藏菜单与操作按钮、用户管理页面（旧系统没有这三张表的入口）；
- 日数据跟进只保留展示与对比打标签，不含爬虫、定时任务、登录态续期、补偿重拉等所有相关代码；
- 「广告活动」「操作日志」在旧系统中即为占位页，这里同样保留占位。