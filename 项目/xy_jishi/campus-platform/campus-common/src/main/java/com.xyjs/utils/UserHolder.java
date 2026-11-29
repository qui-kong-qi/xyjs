package com.xyjs.utils;

import com.xyjs.dto.UserDTO;

/**
 * 基于 ThreadLocal 的登录用户持有器。
 */
public class UserHolder {
    // 当前线程的用户上下文
    private static final ThreadLocal<UserDTO> tl = new ThreadLocal<>();

    /**
     * 保存登录用户
     */
    public static void saveUser(UserDTO user) {
        tl.set(user);
    }

    /**
     * 获取登录用户
     */
    public static UserDTO getUser() {
        return tl.get();
    }

    /**
     * 清除用户上下文，避免内存泄漏
     */
    public static void removeUser() {
        tl.remove();
    }
}
