package com.xyjs.dto;

import com.xyjs.entity.User;
import lombok.Data;

/**
 * 登录用户信息，存储在 Redis 中。
 */
@Data
public class UserDTO  {
    // 用户ID
    private Long id;
    // 昵称
    private String nickName;
    // 头像
    private String icon;
}
