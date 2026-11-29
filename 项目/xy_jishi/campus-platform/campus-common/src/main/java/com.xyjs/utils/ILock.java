package com.xyjs.utils;

/**
 * 分布式锁抽象接口。
 */
public interface ILock {
    // 尝试获取锁
    boolean tryLock(Long timeoutSec);

    // 释放锁
    void unlock();
}
