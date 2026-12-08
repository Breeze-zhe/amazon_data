# Amazon Data

Amazon 数据分析平台，前后端分离脚手架。已内置一个可运行的「商品」模块（增删改查 + 分页 + 筛选 + 排序），可直接在此之上扩展选品、竞品、关键词等业务表。

## 技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Spring Boot 3.3.5 · Java 21 · MyBatis-Plus 3.5.7 · MySQL 8 · springdoc-openapi |
| 前端 | Vue 3 · TypeScript · Vite · Element Plus · Pinia · Vue Router · Axios |

## 目录结构

```
amazon_data/
├── backend/                        Spring Boot 服务
│   ├── pom.xml
│   ├── settings.xml                本机 Maven 镜像配置（repo.maven.apache.org 不可达时使用）
│   └── src/main/
│       ├── java/com/amazondata/
│       │   ├── AmazonDataApplication.java
│       │   ├── common/             统一响应、分页、异常出口
│       │   ├── config/             MyBatis-Plus 分页、跨域
│       │   └── product/            商品模块（controller / service / mapper / entity / dto）
│       └── resources/application.yml
├── frontend/                       Vue 3 单页应用
│   ├── vite.config.ts              /api 代理到 8080
│   └── src/
│       ├── api/                    axios 封装与接口定义
│       ├── router/                 路由
│       ├── types/                  与后端对齐的类型
│       └── views/ProductListView.vue
└── db/schema.sql                   建库建表 + 演示数据
```

## 快速启动

### 1. 初始化数据库

```bash
mysql -u root -p < db/schema.sql
```

脚本会创建 `amazon_data` 库、`amz_product` 表，并写入 8 条演示数据（虚构数据，仅用于跑通接口）。

### 2. 启动后端

```bash
cd backend
mvn -s settings.xml spring-boot:run
```

- 服务地址：http://localhost:8080
- 接口文档：http://localhost:8080/swagger-ui.html
- 数据库默认账号 `root`，密码不在仓库里：本机写在 `application-local.yml`（已 gitignore），其他环境用 `DB_PASSWORD` 环境变量。

> `-s settings.xml` 是为了绕开本机访问 `repo.maven.apache.org` 超时的问题，改走 `repo1.maven.org`。如果你的网络正常，可以去掉这个参数。

### 3. 启动前端

```bash
cd frontend
npm install
npm run dev
```

打开 http://localhost:5173 ，开发期 `/api` 由 Vite 代理到 8080，不需要处理跨域。

### 4. 接口自检（可选）

```bash
cd backend
bash smoke-test.sh
```

依次验证新增、重复 ASIN、参数校验、更新、详情、404、删除，跑完数据回到 8 条演示数据。

## 接口约定

统一响应体，HTTP 状态恒为 200，业务结果看 `code`：

```json
{ "code": 0, "message": "ok", "data": {} }
```

分页数据结构：

```json
{ "total": 8, "page": 1, "size": 10, "records": [] }
```

已实现接口：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/products` | 分页查询，支持 `keyword`、`category`、`minPrice`、`maxPrice`、`sortField`、`sortOrder` |
| GET | `/api/products/{id}` | 详情 |
| POST | `/api/products` | 新建 |
| PUT | `/api/products/{id}` | 更新 |
| DELETE | `/api/products/{id}` | 删除 |
| GET | `/api/products/categories` | 类目选项 |

排序字段走白名单（`price` / `rating` / `reviewCount` / `bsr` / `createdAt`），不直接拼接前端传值，避免 SQL 注入。

## 配置项

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://localhost:3306/amazon_data?...` | 数据库地址 |
| `DB_USER` | `root` | 数据库账号 |
| `DB_PASSWORD` | 空 | 数据库密码，CI/生产环境用环境变量注入 |
| `VITE_API_BASE` | 空（走 Vite 代理） | 生产环境后端网关地址 |

本机开发密码放在 `backend/src/main/resources/application-local.yml`（已列入 `.gitignore`，不会提交），默认 profile 就是 `local`，所以本机不用设环境变量；其他环境不加载该文件，用 `DB_PASSWORD` 覆盖。新克隆仓库后需要自己建这个文件：

```yaml
# backend/src/main/resources/application-local.yml
spring:
  datasource:
    password: 你的数据库密码
```

## 构建发布

```bash
cd backend && mvn -s settings.xml -DskipTests package   # 产物 target/amazon-data-backend-1.0.0.jar
cd frontend && npm run build                            # 产物 dist/
```

前端产物可直接交给 Nginx，把 `/api` 反向代理到后端 8080 即可。

## 后续扩展建议

1. 引入 Spring Security + JWT，补齐登录与权限；
2. 按业务拆表：店铺、竞品、关键词、销量历史，各自一个 package；
3. 数据导入：Excel（EasyExcel）或对接 Amazon SP-API，写入前做 ASIN 去重；
4. 前端补 Pinia store、面包屑和统一错误页。
