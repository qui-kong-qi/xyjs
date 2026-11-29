package com.xyjs.utils;

import cn.hutool.core.lang.UUID;

import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.Collections;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis 的简易分布式锁。
 * 用于多台服务器（多个 JVM）并发抢同一资源时的互斥，例如秒杀下单。
 */
public class SimpleRedisLock implements ILock {
    private StringRedisTemplate stringRedisTemplate;
    // 锁的业务名称，例如 "order"，用于拼出 Redis 中的锁 key
    private String name;

    public SimpleRedisLock(StringRedisTemplate stringRedisTemplate, String name) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.name = name;
    }

    // Redis 中锁的键名，例如 "lock:order"
    private final String LOCK_KEY = "lock:" + name;
    // 当前实例的唯一前缀（UUID，类加载时只生成一次）。
    // 与线程 id 组合成“锁主人标识”，防止误删别人的锁
    private static final String ID_PREFIX = UUID.randomUUID().toString(true) + "-";
    // 释放锁的 Lua 脚本：把“判断是不是自己的锁 + 删除”合成一个原子操作
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT;

    static {
        UNLOCK_SCRIPT = new DefaultRedisScript<>();
        UNLOCK_SCRIPT.setLocation(new ClassPathResource("unlock.lua"));
        UNLOCK_SCRIPT.setResultType(Long.class);
    }

    // 尝试获取锁：timeoutSec 为锁的过期时间（秒），防止持锁进程崩溃导致死锁
    @Override
    public boolean tryLock(Long timeoutSec) {
        // 锁主人标识 = UUID 前缀 + 当前线程 id
        String threadId = ID_PREFIX + Thread.currentThread().getId();
        // setIfAbsent 对应 Redis 的 SETNX：key 不存在才写入并返回 true（抢到锁），
        // 已存在则返回 false（没抢到）；同时设置过期时间
        Boolean b = stringRedisTemplate.opsForValue().setIfAbsent(LOCK_KEY, threadId, timeoutSec, TimeUnit.SECONDS);

        return Boolean.TRUE.equals(b);
    }

    // 释放锁
    @Override
    public void unlock() {
        // 用 Lua 脚本原子释放：只有当锁的 value 等于自己的 threadId 时才删除，
        // 避免删掉其他线程/其他服务器持有的锁
        stringRedisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(LOCK_KEY), ID_PREFIX + Thread.currentThread().getId());

    }
}
/*
//获取线程id
String threadId = ID_PREFIX + Thread.currentThread().getId();
//在Redis中获取锁的值
String s = stringRedisTemplate.opsForValue().get(LOCK_KEY);
//判断
        if(threadId.equals(s)){
        stringRedisTemplate.delete(LOCK_KEY);
        }*/
