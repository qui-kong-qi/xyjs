# 幂等与事务设计

## 1. 幂等键

客户端为同一次业务操作生成稳定幂等键：

```http
Idempotency-Key: 8f52e823-4bf2-46eb-9f28-4d4c21db9f70
```

同一次操作网络重试必须复用同一个键；新操作必须使用新键。

## 2. 幂等范围

幂等键必须和业务操作所有者绑定：

| 操作 | 数据库唯一键 |
|---|---|
| 发布探店笔记 | `(user_id, idempotency_key)` |
| 发布校园帖子 | `(user_id, idempotency_key)` |
| 发布任务 | `(publisher_id, idempotency_key)` |
| 领取任务 | `(task_id, user_id, idempotency_key)` |
| 秒杀订单 | `(user_id, idempotency_key)` |

Redis Key 同样包含业务所有者，例如：

```text
idempotency:blog:post:{userId}:{idempotencyKey}
```

Redis Value 保存结果资源 ID，例如笔记 ID、任务 ID 或订单 ID，不保存用户 ID。

## 3. 处理流程

```text
解析幂等键
→ 查询 Redis 结果
→ 命中则返回结果资源
→ 未命中则加并发锁
→ 再查 Redis
→ 查询数据库唯一键
→ 执行业务
→ 数据库事务提交
→ 写入 Redis 幂等结果
```

如果 Redis 丢失或过期：

- 数据库唯一索引阻止重复插入。
- 捕获唯一键冲突。
- 按用户/业务范围 + 幂等键查询原记录。
- 返回原资源 ID，并修复 Redis 缓存。

## 4. 事务选择

| 场景 | 方案 |
|---|---|
| 单表查询 | 不加事务 |
| 单库多表写入 | `@Transactional` |
| 多个服务/数据库同时写入 | `@GlobalTransactional` |
| 数据库成功但 Redis 失败 | 补偿、重试或最终一致 |

### 不使用 Seata 的场景

- 所有查询接口。
- 仅操作一个数据库的评论、点赞和帖子发布。
- Redis + MySQL 但不涉及多个数据库的普通本地业务。

### 使用 Seata 的场景

当前仅关注/取关保留：

```text
market 写关注关系
→ Feign 更新 user-service 关注数和粉丝数
```

该链路同时写两个服务的数据，因此使用 `@GlobalTransactional`。

### 新增 `@GlobalTransactional` 的步骤

只有“一个业务入口同时写两个或更多数据库”时才需要添加。以跨服务写为例：

```java
@GlobalTransactional(rollbackFor = Exception.class)
@Transactional(rollbackFor = Exception.class)
public Result createBusinessData(...) {
    // 1. 写当前服务自己的数据库
    localMapper.insert(...);

    // 2. 调用其他服务的写接口
    Result<?> remoteResult = remoteFeignClient.write(...);

    // 3. 降级或业务失败必须抛异常，Seata 才会回滚所有分支事务
    if (remoteResult == null || !Boolean.TRUE.equals(remoteResult.getSuccess())) {
        throw new IllegalStateException("远程写入失败");
    }

    return Result.ok();
}
```

添加时检查以下四点：

1. 注解放在 Controller 实际调用的最外层 Service 方法上。
2. 该方法内部既有本地数据库写，也有其他服务的数据库写。
3. 下游写接口必须参与 Seata，且调用链能正确传递全局事务 `XID`。
4. Feign fallback 返回业务失败时，调用方必须主动抛异常。

不要给以下方法添加：

- 只查询数据库或 Redis 的方法。
- 只写当前服务一个数据库的方法，这类方法使用 `@Transactional`。
- 只发消息、但不与数据库写组成同一业务的方法。

Redis 不受 Seata 的 AT 事务管理。数据库与 Redis 的一致性仍依赖提交后更新、重试、补偿或缓存回源。

## 5. Redis 与 MySQL 一致性

本地事务只能覆盖 MySQL，不能回滚 Redis。对于 Redis + MySQL：

- 数据库提交后再写缓存。
- 缓存失效时可回源数据库。
- 秒杀预扣库存后数据库落库失败时，需要补偿 Redis 库存、一人一单标记和幂等缓存。
- 对不能立即补偿的链路，使用定时校验或重建任务。

## 6. 秒杀事务

```text
Lua：
判重 → 判库存 → 判一人一单
→ 预扣库存 → 写 Stream → 写幂等缓存

消费者：
校验已有订单
→ 扣 MySQL 库存
→ 插入订单
→ 失败则回滚本地事务
```

唯一键冲突不能直接吞掉，否则可能出现“库存已扣但订单未写”的不一致。



