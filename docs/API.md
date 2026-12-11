# Xyjs 核心接口

所有业务请求默认经过 Gateway：

```text
http://localhost:9000
```

需要登录的请求使用：

```http
authorization: <token>
```

## 用户服务

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/user/code` | 发送登录验证码 |
| POST | `/user/login` | 验证码或密码登录 |
| GET | `/user/me` | 当前用户信息 |
| PUT | `/user/profile` | 更新个人资料 |
| PUT | `/user/password` | 修改密码 |

## 任务服务

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/task/page` | 任务大厅 |
| GET | `/task/mine` | 我发布或领取的任务 |
| GET | `/task/{id}` | 任务详情 |
| POST | `/task` | 发布任务 |
| POST | `/task/{id}/claim` | 领取任务 |
| POST | `/task/{id}/complete` | 提交核验 |
| POST | `/task/{id}/verify` | 发布人核验 |
| POST | `/task/{id}/cancel` | 取消任务 |

发布和领取任务需要：

```http
Idempotency-Key: <uuid>
```

## 校园论坛

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/campus/post/page` | 帖子分页 |
| GET | `/campus/post/hot` | 每日热榜 |
| GET | `/campus/post/{id}` | 帖子详情 |
| POST | `/campus/post` | 发布帖子 |
| POST | `/campus/post/{id}/like` | 点赞切换 |
| POST | `/campus/post/{id}/comments` | 发布评论 |

发布帖子需要：

```http
Idempotency-Key: <uuid>
```

## 探店笔记

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/blog/hot` | 热门笔记 |
| GET | `/blog/of/shop` | 店铺笔记 |
| GET | `/blog/{id}` | 笔记详情 |
| POST | `/blog` | 发布笔记 |
| PUT | `/blog/like/{id}` | 点赞切换 |

发布笔记需要：

```http
Idempotency-Key: <uuid>
```

## 关注

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/follow/following` | 关注列表 |
| GET | `/follow/profile/{id}` | 用户公开资料 |
| PUT | `/follow/{id}/{follow}` | 关注或取消关注 |

## 优惠券

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/voucher/list/{shopId}` | 店铺优惠券 |
| POST | `/voucher-order/seckill/{id}` | 秒杀下单 |

秒杀请求需要：

```http
Idempotency-Key: <uuid>
```

## 返回约定

```json
{
  "success": true,
  "errorMsg": null,
  "data": {}
}
```

