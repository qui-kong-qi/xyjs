package com.xyjs.utils;

import com.xyjs.entity.Voucher;

/**
 * Redis  key 前缀与过期时间常量。
 */
public class RedisConstants {
    // 登录验证码
    public static final String LOGIN_CODE_KEY = "login:code:";
    public static final Long LOGIN_CODE_TTL = 2L;
    // 登录用户 token
    public static final String LOGIN_USER_KEY = "login:token:";
    public static final Long LOGIN_USER_TTL = 36000L;
    // 发帖幂等：保存“幂等键 -> 帖子 ID”，重复请求直接返回同一篇帖子
    public static final String POST_FORUM_IDEMPOTENCY_KEY = "idempotency:forum:post:";
    public static final Long POST_IDEMPOTENCY_TTL = 10L;
    public static final String POST_BLOG_IDEMPOTENCY_KEY = "idempotency:blog:post:";
    public static final String POST_VOUCHER_IDEMPOTENCY_KEY = "idempotency:voucher:post:";
    public static final String POST_TASK_IDEMPOTENCY_KEY = "idempotency:task:post:";
    public static final String POST_TASKORDER_IDEMPOTENCY_KEY = "idempotency:taskorder:post:";
    //帖子发布锁
    public static final String BLOG_IDEMPOTENT_LOCK_KEY = "lock:blog:idempotent:";

    // 空值缓存 TTL（防穿透）
    public static final Long CACHE_NULL_TTL = 2L;

    // 店铺缓存
    public static final Long CACHE_SHOP_TTL = 30L;
    public static final String CACHE_SHOP_KEY = "cache:shop:";

    // 店铺缓存重建锁
    public static final String LOCK_SHOP_KEY = "lock:shop:";
    public static final Long LOCK_SHOP_TTL = 10L;

    // 秒杀券库存预热
    public static final String SECKILL_STOCK_KEY = "seckill:stock:";
    // 笔记点赞 ZSet
    public static final String BLOG_LIKED_KEY = "blog:liked:";
    // 用户 Feed 推送
    public static final String FEED_KEY = "feed:";
    // 用户关注集合
    public static final String FOLLOWING_KEY = "follows:";
    // 校园论坛关注动态 ZSet
    public static final String FORUM_FOLLOW_FEED_KEY = "forum:feed:";
    // 店铺地理位置
    public static final String SHOP_GEO_KEY = "shop:geo:";
    // 用户签到位图
    public static final String USER_SIGN_KEY = "sign:";
    // 论坛点赞 ZSet
    public static final String FORUM_LIKED_KEY = "forum:liked:";
    // 论坛每日热榜 ZSet
    public static final String FORUM_HOT_KEY = "forum:hot:";
    public static final Long FORUM_HOT_TTL = 2L;

    // 任务详情缓存
    public static final String TASK_DETAIL_KEY = "task:v2:detail:";
    public static final Long TASK_DETAIL_TTL = 30L;
    // 待领取任务列表缓存
    public static final String TASK_WAITING_LIST_KEY = "task:v2:waiting:list";
    public static final Long TASK_WAITING_LIST_TTL = 5L;
    // 用户进行中、已完成任务列表缓存
    public static final String TASK_USER_ORDER_KEY = "task:v2:user:";
    public static final Long TASK_USER_ORDER_TTL = 5L;
    // 关注用户发布的待领取任务
    public static final String TASK_FOLLOW_KEY = "task:v2:follow:";
    // 任务领取时的短暂 Redis 锁
    public static final String TASK_CLAIM_LOCK_KEY = "lock:task:claim:";
    public static final Long TASK_CLAIM_LOCK_TTL = 10L;
}
