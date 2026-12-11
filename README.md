# Xyjs 校园集市微服务

面向校园场景的任务协作与内容社区后端项目。项目将认证、任务履约和集市内容拆分为三个业务服务，通过 Gateway 统一接入，使用 Nacos、OpenFeign、Sentinel、Seata、Redis、MySQL 和 Docker Compose 完成服务治理、缓存、幂等、分布式事务及本地容器化部署。

> 当前范围以后端和部署为主。`Xyjs_web` 仅作为演示入口，不在本项目后端评估范围内。

## 项目解决的问题

校园中常见的失物招领、跑腿互助、任务委托、二手交易和内容交流通常散落在聊天群中，存在任务状态不透明、消息重复提交、领取冲突和内容查找困难等问题。

Xyjs 提供以下闭环：

- 用户注册、验证码/密码登录、个人资料与关注关系。
- 任务发布、领取、提交核验、发布人核验、取消和超时处理。
- 校园帖子、评论、点赞、关注动态和每日热榜。
- 探店笔记、评论和点赞。
- 店铺、优惠券和 Redis Stream 异步秒杀订单。

## 技术栈

| 分类 | 技术 |
|---|---|
| 语言与框架 | Java 17、Spring Boot 3.3、Spring Cloud 2023 |
| 微服务 | Spring Cloud Alibaba、Nacos、OpenFeign、Spring Cloud Gateway |
| 容错治理 | Sentinel Feign 熔断与 fallback |
| 分布式事务 | Seata 2.3 AT 模式 |
| 数据库 | MySQL 8、MyBatis-Plus |
| 缓存与并发 | Redis、Redisson、Redis Stream、Lua |
| 部署 | Docker、Docker Compose、Nginx |
| 测试 | JUnit 5、Mockito、AssertJ |

## 服务架构

```mermaid
flowchart LR
    C[Client] --> N[Nginx]
    N --> G[Gateway :9000]
    G --> A[user-service :9002]
    G --> T[task-service :9003]
    G --> M[market :9001]

    A --> U[(xy_user)]
    T --> K[(xy_task)]
    M --> X[(xy_market)]

    A --> R[(Redis)]
    T --> R
    M --> R

    T -. Feign .-> A
    T -. Feign .-> M
    M -. Feign .-> A
    A --> S[Seata Server]
    T --> S
    M --> S
```

### 服务职责

| 服务 | 注册名 | 职责 |
|---|---|---|
| `campus-auth` | `user-service` | 登录、用户资料、公开用户信息、关注统计更新 |
| `campus-task` | `task-service` | 任务状态机、任务领取、完成、核验、取消和超时 |
| `campus-market` | `market` | 校园论坛、探店笔记、关注关系、店铺、优惠券和秒杀 |
| `gateway` | `gateway` | 统一路由、跨域和前端 API 入口 |

## 数据边界

项目使用一个 MySQL 实例中的三个逻辑数据库：

| 数据库 | 主要表 |
|---|---|
| `xy_user` | `tb_user`、`tb_user_info`、`undo_log` |
| `xy_task` | `tb_task`、`tb_task_order`、`tb_task_event`、`undo_log` |
| `xy_market` | 论坛、探店、关注、店铺、优惠券及订单表、`undo_log` |

三个服务通过独立数据源访问各自数据库，不执行跨库 SQL Join。跨服务数据通过 Feign 获取。

## 核心设计

### 1. 幂等

写接口使用 `Idempotency-Key` 识别同一次业务操作：

```text
Idempotency-Key: 9d96b11d-2b41-4e6d-8c0f-9d5e68c80577
```

幂等处理分两层：

- Redis 保存业务范围 + 幂等键 → 结果资源 ID，快速返回重复请求。
- MySQL 使用组合唯一索引做最终防重，冲突后按业务键查询原结果。

已接入幂等的场景包括：

- 发布探店笔记。
- 发布校园帖子。
- 发布任务。
- 领取任务。
- 优惠券秒杀下单。

详细设计见 [docs/IDEMPOTENCY-AND-TRANSACTIONS.md](docs/IDEMPOTENCY-AND-TRANSACTIONS.md)。

### 2. 秒杀

- Lua 脚本原子完成幂等判重、库存判断、一人一单、预扣库存、Stream 入队和幂等缓存写入。
- Redis Stream 异步消费并写入 MySQL。
- MySQL 唯一索引和库存条件更新作为最终兜底。
- 消费者调用代理对象，保证 Spring 事务生效。

### 3. 任务状态机

```text
0 待领取
1 进行中
2 已完成
3 已取消
4 核验中
```

- 领取使用 Redis SETNX 快速互斥，MySQL 条件更新保证最终一致性。
- 领取后超过 `durationMinutes` 未提交，任务回到待领取。
- 提交后进入核验中，发布人确认或超过 24 小时自动完成。

### 4. 分布式事务

Seata 只用于真正跨服务写入的入口。目前保留在关注/取关链路：

```text
market 写关注关系
→ Feign 更新 user-service 的关注数和粉丝数
```

只读查询不使用 `@GlobalTransactional`；单数据库多表写入只使用 Spring `@Transactional`。

## 本地启动

### 方式一：Docker Compose

前提：Docker Desktop 已安装并启动。

```powershell
git clone https://github.com/qui-kong-qi/xyjs.git
Set-Location .\xyjs
Copy-Item .\docker\.env.example .\.env
docker compose config
docker compose build
docker compose up -d
docker compose ps
```

访问入口：

| 组件 | 地址 |
|---|---|
| 前端演示入口 | `http://localhost:8090` |
| Gateway | `http://localhost:9000` |
| Nacos | `http://localhost:18848/nacos` |
| Sentinel | `http://localhost:18858` |
| Seata Console | `http://localhost:17091` |

MySQL 初始化脚本只在数据卷首次创建时执行。修改初始化 SQL 后，需要备份并重建 `xyjs-mysql-data` 数据卷。

### 方式二：IDE 启动

启动顺序：

```text
MySQL → Redis → Nacos → Seata
→ user-service → task-service → market
→ gateway
```

本地默认端口：

| 服务 | 端口 |
|---|---:|
| Gateway | 9000 |
| Market | 9001 |
| Auth | 9002 |
| Task | 9003 |

启动前执行数据库拆分脚本：

```text
docker/mysql/init/00-init.sql
docker/mysql/init/20-split.sql
```

## 配置

主要环境变量：

| 变量 | 说明 |
|---|---|
| `MYSQL_URL` | 当前服务数据库 JDBC 地址 |
| `MYSQL_USERNAME` | MySQL 用户名 |
| `MYSQL_PASSWORD` | MySQL 密码 |
| `REDIS_HOST` | Redis 地址 |
| `REDIS_PORT` | Redis 端口 |
| `NACOS_SERVER_ADDR` | Nacos 地址 |
| `SEATA_HOST` | Seata Server 地址 |
| `SENTINEL_DASHBOARD` | Sentinel Dashboard 地址 |
| `XYJS_UPLOAD_DIR` | Market 图片上传目录 |

本仓库中的默认密码只用于本地开发，生产环境必须全部通过环境变量或密钥管理注入。

## 测试

执行全部后端测试：

```powershell
Set-Location .\项目\xy_jishi
mvn test
```

当前测试重点覆盖：

- 博客发布幂等。
- 校园帖子幂等。
- 任务发布与领取幂等。
- 秒杀重复提交。
- Sentinel 规则加载。
- 上传鉴权、路径穿越、文件类型和用户隔离。

## 项目结构

```text
JL_02/Xyjs
├─ README.md
├─ docker-compose.yaml
├─ docker/
│  └─ mysql/init/          # 三库创建与拆分初始化
├─ docs/
│  ├─ ARCHITECTURE.md
│  ├─ API.md
│  └─ IDEMPOTENCY-AND-TRANSACTIONS.md
├─ 项目/xy_jishi/
│  ├─ Dockerfile
│  ├─ campus-platform/
│  │  ├─ campus-auth/
│  │  ├─ campus-task/
│  │  ├─ campus-market/
│  │  ├─ campus-api/
│  │  ├─ campus-common/
│  │  └─ db/
│  └─ gateway/
└─ Xyjs_web/               # 演示入口，不在后端评估范围
```

## 已知限制

- 当前是开发阶段实现，不是高可用生产架构。
- 一个 MySQL 实例承载三个逻辑数据库，尚未拆分到三个物理实例。
- 用户密码仍使用 MD5，验证码仍写入日志，后续应改为 BCrypt、限流和脱敏。
- 单元测试已覆盖主要幂等分支，但尚未提交 MySQL/Redis Testcontainers 集成测试。
- Seata、Sentinel 和 Nacos 当前为单机部署。
- Docker Compose 适合本地演示和联调，不应直接作为生产部署方案。


