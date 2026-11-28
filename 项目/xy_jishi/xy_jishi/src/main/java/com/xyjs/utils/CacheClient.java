package com.xyjs.utils;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
/**
 * 缓存工具类：支持空值防穿透、互斥锁与逻辑过期防击穿。
 */
@Component
public class CacheClient {

    private final StringRedisTemplate stringRedisTemplate; // CacheClient类现在依赖于StringRedisTemplate
    public CacheClient(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }
    //缓存数据到Redis
    public void set(String key, Object value, Long time, TimeUnit unit) {
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value), time, unit);
    }
    //逻辑过期缓存
    public void setWithLogicalExpire(String key, Object value, Long time, TimeUnit unit) {
        RedisData redisData = new RedisData();
        redisData.setData(value);
        //设置逻辑过期时间
        //plusSeconds(unit.toSeconds(time))转成秒
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(redisData));
    }
    //从Redis中获取缓存数据
    public <R> R get(String key, Class<R> type) {
        String json = stringRedisTemplate.opsForValue().get(key);
        return JSONUtil.toBean(json, type);
    }
    /** 解决缓存穿透：未命中查库，空结果缓存空值 */
    public   <R, ID> R getWithPassThrough(String keyPrefix, ID id, Class<R> type, Long time, Function<ID,R> function, TimeUnit unit) {
        String key = keyPrefix + id;
        String lockKey = keyPrefix + id + "_lock";
            //在Redis获取缓存
            String json = stringRedisTemplate.opsForValue().get(key);
            //判断是否存在
            //isNotBlank 判断是否不为空，不为空返回true，为空返回false(null,"",换行符)
            if (StringUtils.isNotBlank(json)) {
                //存在直接返回
                R r = JSONUtil.toBean(json, type);
                return r;
            }
            if (json!=null){
                return null;
            }
            //不存在去数据库查询
            R r = function.apply(id);
            if (r == null) {
                //存入空值，防止缓存穿透
                stringRedisTemplate.opsForValue().set(key, " ", time, unit);
                //返回错误信息
                return null;
            }
            //存入Redis
            this.set(key, r, time, unit);

            //返回数据库
            return r;
        }
    /** 互斥锁解决缓存击穿：抢到锁的线程重建缓存，其余等待重试 */
    public <R, ID> R  getWithMutexLock(String keyPrefix, ID id, Class<R> type, Long time, Function<ID,R> function, TimeUnit unit) {
        String key = keyPrefix + id;
        String lockKey = keyPrefix + id + "_lock";
        //在Redis获取缓存
        String json = stringRedisTemplate.opsForValue().get(key);
        //判断是否存在
        //isNotBlank 判断是否不为空，不为空返回true，为空返回false(null,"",换行符)
        if (StringUtils.isNotBlank(json)) {
            //存在直接返回
            R r = JSONUtil.toBean(json, type);
            return r;
        }
        if (json!=null){
            return null;
        }
        R r = null;
        try {
            //获取锁
            boolean isLocked = tryLock(lockKey);
            if (!isLocked) {
                //获取锁失败，等待重试
                Thread.sleep(50);
                return getWithMutexLock(keyPrefix, id, type, time, function, unit);
            }
            //获取锁成功
            if(stringRedisTemplate.opsForValue().get(key) == null) {
                //不存在去数据库查询
                r = function.apply(id);
                if (r == null) {
                    //存入空值，防止缓存穿透
                    this.set(key, " ", time, unit);
                    //返回错误信息
                    return null;
                }
                this.set(key, r, time, unit);
            }
            //返回数据库
            return r;
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        } finally {
            deleteLock(lockKey);
        }

    }
    //获取锁
    private boolean tryLock(String s) {
        return Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(s, "1", 10, TimeUnit.MINUTES));
    }
    // 释放锁
    private void deleteLock(String s) {
        stringRedisTemplate.delete(s);
    }
    /** 逻辑过期解决缓存击穿：过期时异步重建，先返回旧数据 */
    public <R, ID> R getWithLogicalExpire(String keyPrefix, ID id, Class<R> type, Long time, Function<ID,R> function, TimeUnit unit) {
        String key = keyPrefix + id;
        //在Redis获取缓存
        String json = stringRedisTemplate.opsForValue().get(key);
        //判断是否存在
        //isNotBlank 判断是否不为空，不为空返回true，为空返回false(null,"",换行符)
        if (StringUtils.isBlank(json)) {
            return null;
        }
        //命中，反序列化为对象，获取逻辑过期时间
        RedisData redisData = JSONUtil.toBean(json, RedisData.class);
        JSONObject data = (JSONObject) redisData.getData();
        R r = JSONUtil.toBean(data, type);
        LocalDateTime expireTime = redisData.getExpireTime();
        //判断是否过期
        if (expireTime.isAfter(LocalDateTime.now())) {
            //未过期，返回店铺信息
            return r;
        }
        //过期，尝试获取互斥锁
        String lockKey = keyPrefix + id + "_lock";
        boolean isLocked = tryLock(lockKey);
        if (isLocked) {
            //获取成功，开启独立线程，返回过期店铺信息
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    R newR = function.apply(id);
                    this.setWithLogicalExpire(key, newR, time, unit);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {//释放锁
                    deleteLock(lockKey);
                }
            });
        }
        //获取失败，返回过期店铺信息
        return r;
    }
    // 缓存重建专用线程池
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);


}
