package com.xyjs.utils;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Redis 分布式 ID 生成器：31 位时间戳 + 32 位天级自增序列号。
 */
@Component
public class RedisIdWorker {

    // 起始时间戳（2023-01-01）
    private static final long BEGIN_TIMESTAMP = 1672531200L;
    // 序列号位数
    private static final long COUNT_BITS = 32;
    private StringRedisTemplate stringRedisTemplate;

    public RedisIdWorker(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 生成全局唯一 ID：时间戳左移后拼接当天序列号
     */
    public Long nextId(String keyPrefix) {
        //生成时间戳
        LocalDateTime now = LocalDateTime.now();
        // 将本地时间转换为以 UTC 为基准的 Unix 秒级时间戳（距离 1970-01-01T00:00:00 UTC 的秒数）
        long nowSeconds = now.toEpochSecond(ZoneOffset.UTC);
        Long timestamp = nowSeconds - BEGIN_TIMESTAMP;
        //生成序列号
        //获取当前日期，精确到天
        String date = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        //Redis自增长
        Long count = stringRedisTemplate.opsForValue().increment("icr:" + keyPrefix + ":" + date);
        return timestamp << COUNT_BITS | count;
    }
}
