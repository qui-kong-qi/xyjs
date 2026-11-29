package com.xyjs.utils;



import lombok.Data;

import java.time.LocalDateTime;

/**
 * 缓存数据包装：携带逻辑过期时间。
 */
@Data
public class RedisData {
    private LocalDateTime expireTime;
    private Object data;
}
