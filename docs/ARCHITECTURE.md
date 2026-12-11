# Xyjs 架构说明

## 1. 总体结构

```mermaid
flowchart TD
    Client --> Nginx
    Nginx --> Gateway
    Gateway --> Auth[user-service]
    Gateway --> Task[task-service]
    Gateway --> Market[market]

    Auth --> UserDB[(xy_user)]
    Task --> TaskDB[(xy_task)]
    Market --> MarketDB[(xy_market)]

    Auth --> Redis[(Redis)]
    Task --> Redis
    Market --> Redis

    Task -->|Feign| Auth
    Task -->|Feign| Market
    Market -->|Feign| Auth

    Auth --> Seata
    Task --> Seata
    Market --> Seata
```

## 2. 服务边界

### user-service

负责用户身份和账号资料：

- 登录与验证码。
- 当前用户资料。
- 用户公开信息。
- 用户关注数、粉丝数持久化。

### task-service

负责任务履约：

- 任务发布。
- 任务领取。
- 完成任务提交。
- 发布人核验。
- 取消和超时状态处理。

### market

负责社区和交易内容：

- 校园论坛和评论。
- 探店笔记和评论。
- 点赞、热榜和关注 Feed。
- 关注关系。
- 店铺、优惠券和秒杀订单。

### gateway

- `/user/**` → `user-service`
- `/task/**` → `task-service`
- 其他业务前缀 → `market`
- 统一 CORS。

## 3. 数据所有权

| 数据 | 所有者 |
|---|---|
| 账号、个人资料、关注统计 | `xy_user` |
| 任务、任务订单、任务事件 | `xy_task` |
| 帖子、笔记、关注关系、店铺、优惠券、订单 | `xy_market` |

禁止在 Mapper 中写死其他数据库名，也禁止跨服务直接修改其他服务的数据表。

## 4. 同步调用

Feign 用于获取其他服务的只读数据：

- Task 获取用户公开信息。
- Task 获取关注列表。
- Market 获取用户公开资料。

关注/取关会同时写 Market 和 User，是当前唯一保留 Seata 全局事务的写链路。

## 5. 缓存与异步

| 场景 | 存储 |
|---|---|
| 登录 Token | Redis String |
| 关注关系 | Redis Set + MySQL |
| 帖子关注动态 | Redis ZSet |
| 点赞关系 | Redis ZSet |
| 每日热榜 | Redis ZSet |
| 秒杀订单队列 | Redis Stream |
| 幂等结果 | Redis String + MySQL 唯一索引 |

## 6. 部署拓扑

Docker Compose 包含：

- MySQL 8
- Redis 7
- Nacos 2.4.2
- Sentinel Dashboard 1.8.8
- Seata Server 2.3.0
- Auth、Task、Market、Gateway
- Nginx

容器内使用服务名通信，不使用 `127.0.0.1`。

## 7. 边界与限制

- 三个数据库位于一个 MySQL 实例，属于逻辑数据拆分。
- Seata、Nacos 和 Sentinel 为单机模式。
- Redis 与 MySQL 之间仍是最终一致，不是单个本地事务。
- 当前没有 Actuator、链路追踪和 CI。

